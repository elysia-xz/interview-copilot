/**
 * 渲染进程统一 HTTP 客户端（TASK-029）。
 *
 * 职责：
 * 1. 从 preload（`window.icp.backend.getEndpoint()`）取 `baseUrl` 与本地令牌，并缓存；
 * 2. 每个请求自动注入 `X-ICP-Token` 与 `Content-Type`；
 * 3. 解析统一响应信封 `{success,data,error,traceId}`，失败时抛 {@link ApiError}；
 * 4. 网络错误 / 超时映射为本地错误码，便于 UI 统一提示。
 *
 * 为什么不用 axios：项目已冻结"零额外 HTTP 依赖"，`fetch` 足够且与 SSE 共用同一套鉴权。
 */

import type { ApiEnvelope, ApiErrorBody, ErrorCode } from '@interview-copilot/shared'

/** 后端连接信息（来自 preload）。 */
export interface Endpoint {
  baseUrl: string
  token: string
}

/**
 * 统一 API 错误。
 *
 * `code` 可能是后端稳定错误码，也可能是本地错误码（`COMMON_NETWORK_ERROR` 等）。
 */
export class ApiError extends Error {
  readonly code: string
  readonly details: Record<string, unknown>
  readonly traceId?: string
  readonly status?: number

  constructor(
    code: string,
    message: string,
    options: { details?: Record<string, unknown>; traceId?: string; status?: number } = {},
  ) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.details = options.details ?? {}
    this.traceId = options.traceId
    this.status = options.status
  }

  /** 是否是可重试错误（网络/限流/超时）。 */
  get retryable(): boolean {
    return RETRYABLE_CODES.has(this.code)
  }
}

const RETRYABLE_CODES = new Set<string>([
  'COMMON_NETWORK_ERROR',
  'COMMON_TIMEOUT',
  'AI_PROVIDER_CONNECT_FAILED',
  'AI_PROVIDER_RATE_LIMITED',
  'AI_PROVIDER_TIMEOUT',
  'AI_STREAM_INTERRUPTED',
])

/** 本地错误码（后端不会返回，仅前端合成）。 */
export const LOCAL_ERROR_CODES = {
  network: 'COMMON_NETWORK_ERROR',
  timeout: 'COMMON_TIMEOUT',
  notReady: 'COMMON_BACKEND_NOT_READY',
} as const

let cachedEndpoint: Endpoint | null = null
let endpointPromise: Promise<Endpoint> | null = null

/** 清空缓存（后端重启/换端口时调用）。 */
export function resetEndpointCache(): void {
  cachedEndpoint = null
  endpointPromise = null
}

/** 依赖注入点：测试可替换（默认读 preload）。 */
/**
 * preload 实际返回的是 shared `BackendEndpoint`：`{ apiBase, token, status }`。
 * 这里做一次归一化，内部统一用 `baseUrl`。
 *
 * **历史缺陷**：早期版本直接把它当作 `{baseUrl}` 使用，导致真实应用里所有请求都抛
 * 「后端连接信息不完整」（单测注入的是 baseUrl 所以没暴露）。E2E 发现并修复。
 */
interface PreloadBackendEndpoint {
  apiBase?: string
  baseUrl?: string
  token?: string
  status?: string
}

function normalizeEndpoint(raw: PreloadBackendEndpoint | null | undefined): Endpoint {
  const baseUrl = raw?.baseUrl ?? raw?.apiBase ?? ''
  return { baseUrl, token: raw?.token ?? '' }
}

let endpointProvider: () => Promise<Endpoint> = async () => {
  const api = (globalThis as unknown as {
    icp?: { backend?: { getEndpoint?: () => Promise<PreloadBackendEndpoint> } }
  }).icp
  if (!api?.backend?.getEndpoint) {
    throw new ApiError(LOCAL_ERROR_CODES.notReady, '后端连接不可用（preload 未就绪）')
  }
  return normalizeEndpoint(await api.backend.getEndpoint())
}

/** 测试用：替换 endpoint 提供者。 */
export function setEndpointProvider(
  provider: () => Promise<Endpoint | PreloadBackendEndpoint>,
): void {
  endpointProvider = async () => normalizeEndpoint(await provider())
  resetEndpointCache()
}

/** 获取端点（带缓存，并发请求只取一次）。 */
export async function getEndpoint(): Promise<Endpoint> {
  if (cachedEndpoint) {
    return cachedEndpoint
  }
  if (!endpointPromise) {
    endpointPromise = endpointProvider()
      .then((endpoint) => {
        if (!endpoint?.baseUrl || !endpoint?.token) {
          throw new ApiError(LOCAL_ERROR_CODES.notReady, '后端连接信息不完整')
        }
        cachedEndpoint = endpoint
        return endpoint
      })
      .catch((error: unknown) => {
        endpointPromise = null
        if (error instanceof ApiError) {
          throw error
        }
        throw new ApiError(LOCAL_ERROR_CODES.notReady, '无法获取后端连接信息')
      })
  }
  return endpointPromise
}

export interface RequestOptions extends Omit<RequestInit, 'body'> {
  /** JSON 请求体（自动序列化）。 */
  body?: unknown
  /** 超时毫秒（默认 30 s；SSE 不走此通道）。 */
  timeoutMs?: number
}

/**
 * 发起一次 JSON 请求。
 *
 * @returns 响应信封中的 `data`
 * @throws ApiError 后端返回 `success=false`、HTTP 非 2xx、网络错误或超时
 */
export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const endpoint = await getEndpoint()
  const { body, timeoutMs = 30_000, headers, signal, ...rest } = options

  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), timeoutMs)
  // 外部 signal 与内部超时合并：任一触发都中止
  const onExternalAbort = () => controller.abort()
  signal?.addEventListener('abort', onExternalAbort, { once: true })

  try {
    const response = await fetch(joinUrl(endpoint.baseUrl, path), {
      ...rest,
      headers: {
        Accept: 'application/json',
          // FormData 必须由浏览器生成 multipart boundary，故不设 Content-Type
          ...(body !== undefined && !(body instanceof FormData)
            ? { 'Content-Type': 'application/json;charset=UTF-8' }
            : {}),
        'X-ICP-Token': endpoint.token,
        ...(headers as Record<string, string> | undefined),
      },
        body: body === undefined ? undefined : body instanceof FormData ? body : JSON.stringify(body),
      signal: controller.signal,
    })

    const text = await response.text()
    const envelope = parseEnvelope<T>(text)

    if (!response.ok || envelope?.success === false) {
      throw toApiError(envelope, response.status)
    }
    return envelope?.data as T
  } catch (error) {
    if (error instanceof ApiError) {
      throw error
    }
    if (isAbortError(error)) {
      // 外部取消与超时都表现为 AbortError，用 signal 区分
      throw signal?.aborted
        ? new ApiError(LOCAL_ERROR_CODES.network, '请求已取消')
        : new ApiError(LOCAL_ERROR_CODES.timeout, '请求超时，请检查后端服务是否运行')
    }
    throw new ApiError(LOCAL_ERROR_CODES.network, '网络请求失败，请检查后端服务是否运行')
  } finally {
    clearTimeout(timer)
    signal?.removeEventListener('abort', onExternalAbort)
  }
}

/** GET 便捷方法。 */
export function get<T>(path: string, options: RequestOptions = {}): Promise<T> {
  return request<T>(path, { ...options, method: 'GET' })
}

/** POST 便捷方法。 */
export function post<T>(path: string, body?: unknown, options: RequestOptions = {}): Promise<T> {
  return request<T>(path, { ...options, method: 'POST', body })
}

/** PUT 便捷方法。 */
export function put<T>(path: string, body?: unknown, options: RequestOptions = {}): Promise<T> {
  return request<T>(path, { ...options, method: 'PUT', body })
}

/** PATCH 便捷方法。 */
export function patch<T>(path: string, body?: unknown, options: RequestOptions = {}): Promise<T> {
  return request<T>(path, { ...options, method: 'PATCH', body })
}

/** DELETE 便捷方法。 */
export function del<T>(path: string, options: RequestOptions = {}): Promise<T> {
  return request<T>(path, { ...options, method: 'DELETE' })
}

// ---------------------------------------------------------------------------

/** 拼接 baseUrl 与路径，避免双斜杠。 */
export function joinUrl(baseUrl: string, path: string): string {
  const base = baseUrl.endsWith('/') ? baseUrl.slice(0, -1) : baseUrl
  const suffix = path.startsWith('/') ? path : `/${path}`
  return `${base}${suffix}`
}

/** 安全解析信封（非 JSON 时返回 null，而不是抛错）。 */
export function parseEnvelope<T>(text: string): ApiEnvelope<T> | null {
  if (!text) {
    return null
  }
  try {
    return JSON.parse(text) as ApiEnvelope<T>
  } catch {
    return null
  }
}

/** 把错误信封转换为 {@link ApiError}。 */
export function toApiError(envelope: ApiEnvelope<unknown> | null, status: number): ApiError {
  const body: ApiErrorBody | undefined = envelope?.error
  if (!body) {
    return new ApiError(
      status >= 500 ? 'COMMON_INTERNAL_ERROR' : 'COMMON_VALIDATION_FAILED',
      `请求失败（HTTP ${status}）`,
      { status, traceId: envelope?.traceId },
    )
  }
  return new ApiError(body.code, body.message, {
    details: body.details ?? {},
    traceId: envelope?.traceId,
    status,
  })
}

function isAbortError(error: unknown): boolean {
  return (
    typeof error === 'object' &&
    error !== null &&
    ((error as { name?: string }).name === 'AbortError' ||
      (error as { code?: number }).code === 20)
  )
}

/** 供 UI 判断错误码是否属于已知稳定码。 */
export function isKnownErrorCode(code: string): code is ErrorCode {
  return !code.startsWith('COMMON_') || code === 'COMMON_INTERNAL_ERROR'
}
