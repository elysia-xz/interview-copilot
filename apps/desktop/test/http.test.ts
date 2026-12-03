import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  ApiError,
  LOCAL_ERROR_CODES,
  del,
  get,
  getEndpoint,
  joinUrl,
  parseEnvelope,
  post,
  request,
  resetEndpointCache,
  setEndpointProvider,
  toApiError,
} from '../src/services/http'

const ENDPOINT = { baseUrl: 'http://127.0.0.1:18765/api/v1', token: 'test-token-0123456789' }

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('UT-HTTP-001 响应信封与 ApiError', () => {
  beforeEach(() => {
    setEndpointProvider(async () => ENDPOINT)
  })

  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('成功响应返回 data', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => jsonResponse({ success: true, data: { id: 7 }, traceId: 't-1' })),
    )

    const data = await request<{ id: number }>('/ping')

    expect(data).toEqual({ id: 7 })
  })

  it('自动注入 X-ICP-Token 与 URL 前缀', async () => {
    const fetchMock = vi.fn(async () => jsonResponse({ success: true, data: null }))
    vi.stubGlobal('fetch', fetchMock)

    await get('/settings')

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('http://127.0.0.1:18765/api/v1/settings')
    expect((init.headers as Record<string, string>)['X-ICP-Token']).toBe(ENDPOINT.token)
  })

  it('success=false 时抛 ApiError，含 code/message/details/traceId', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        jsonResponse(
          {
            success: false,
            error: {
              code: 'COMMON_VALIDATION_FAILED',
              message: '参数校验失败',
              details: { fields: [{ field: 'size', message: '越界' }] },
            },
            traceId: 'trace-9',
          },
          400,
        ),
      ),
    )

    try {
      await request('/chat/sessions')
      throw new Error('应当抛错')
    } catch (error) {
      expect(error).toBeInstanceOf(ApiError)
      const apiError = error as ApiError
      expect(apiError.code).toBe('COMMON_VALIDATION_FAILED')
      expect(apiError.message).toBe('参数校验失败')
      expect(apiError.traceId).toBe('trace-9')
      expect(apiError.details).toHaveProperty('fields')
      expect(apiError.status).toBe(400)
      expect(apiError.retryable).toBe(false)
    }
  })

  it('网络异常映射为 COMMON_NETWORK_ERROR 且可重试', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new TypeError('Failed to fetch')
      }),
    )

    await expect(request('/ping')).rejects.toMatchObject({
      code: LOCAL_ERROR_CODES.network,
      retryable: true,
    })
  })

  it('超时映射为 COMMON_TIMEOUT', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(
        (_url: string, init: RequestInit) =>
          new Promise((_resolve, reject) => {
            init.signal?.addEventListener('abort', () => {
              const error = new Error('aborted')
              error.name = 'AbortError'
              reject(error)
            })
          }),
      ),
    )

    await expect(request('/slow', { timeoutMs: 10 })).rejects.toMatchObject({
      code: LOCAL_ERROR_CODES.timeout,
    })
  })

  it('非 JSON 错误体降级为 HTTP 状态描述', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response('boom', { status: 500 })))

    await expect(request('/x')).rejects.toMatchObject({ code: 'COMMON_INTERNAL_ERROR', status: 500 })
  })

  it('POST 自动序列化 JSON 并设置 Content-Type', async () => {
    const fetchMock = vi.fn(async () => jsonResponse({ success: true, data: { ok: true } }))
    vi.stubGlobal('fetch', fetchMock)

    await post('/chat/sessions', { title: 't' })

    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(init.method).toBe('POST')
    expect(init.body).toBe('{"title":"t"}')
    expect((init.headers as Record<string, string>)['Content-Type']).toContain('application/json')
  })

  it('DELETE 不带 body', async () => {
    const fetchMock = vi.fn(async () => jsonResponse({ success: true, data: { deleted: true } }))
    vi.stubGlobal('fetch', fetchMock)

    await del('/chat/sessions/1')

    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(init.method).toBe('DELETE')
    expect(init.body).toBeUndefined()
  })

  it('接受 preload 的 apiBase 形态（回归：曾因字段名不匹配导致全部请求失败）', async () => {
    setEndpointProvider(async () => ({ apiBase: ENDPOINT.baseUrl, token: ENDPOINT.token }) as never)
    const fetchMock = vi.fn(async () => jsonResponse({ success: true, data: { ok: true } }))
    vi.stubGlobal('fetch', fetchMock)

    await request('/ping')

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(`${ENDPOINT.baseUrl}/ping`)
    expect((init.headers as Record<string, string>)['X-ICP-Token']).toBe(ENDPOINT.token)
  })

  it('endpoint 未就绪时给出明确错误', async () => {
    setEndpointProvider(async () => {
      throw new ApiError(LOCAL_ERROR_CODES.notReady, '未就绪')
    })

    await expect(getEndpoint()).rejects.toMatchObject({ code: LOCAL_ERROR_CODES.notReady })
  })

  it('endpoint 只取一次（并发共享同一 Promise）', async () => {
    const provider = vi.fn(async () => ENDPOINT)
    setEndpointProvider(provider)
    vi.stubGlobal('fetch', vi.fn(async () => jsonResponse({ success: true, data: null })))

    await Promise.all([request('/a'), request('/b'), request('/c')])

    expect(provider).toHaveBeenCalledTimes(1)
  })

  it('resetEndpointCache 后重新获取', async () => {
    const provider = vi.fn(async () => ENDPOINT)
    setEndpointProvider(provider)
    vi.stubGlobal('fetch', vi.fn(async () => jsonResponse({ success: true, data: null })))

    await request('/a')
    resetEndpointCache()
    await request('/b')

    expect(provider).toHaveBeenCalledTimes(2)
  })
})

describe('UT-HTTP-001 纯函数', () => {
  it('joinUrl 处理尾部与首部斜杠', () => {
    expect(joinUrl('http://h/api/v1', '/settings')).toBe('http://h/api/v1/settings')
    expect(joinUrl('http://h/api/v1/', '/settings')).toBe('http://h/api/v1/settings')
    expect(joinUrl('http://h/api/v1', 'settings')).toBe('http://h/api/v1/settings')
  })

  it('parseEnvelope 对非法 JSON 返回 null', () => {
    expect(parseEnvelope('not json')).toBeNull()
    expect(parseEnvelope('')).toBeNull()
    expect(parseEnvelope('{"success":true}')).toEqual({ success: true })
  })

  it('toApiError 在无错误体时按状态码合成', () => {
    expect(toApiError(null, 503).code).toBe('COMMON_INTERNAL_ERROR')
    expect(toApiError(null, 400).code).toBe('COMMON_VALIDATION_FAILED')
  })

  it('retryable 覆盖网络/限流/超时类错误码', () => {
    for (const code of [
      'COMMON_NETWORK_ERROR',
      'COMMON_TIMEOUT',
      'AI_PROVIDER_RATE_LIMITED',
      'AI_PROVIDER_TIMEOUT',
      'AI_PROVIDER_CONNECT_FAILED',
      'AI_STREAM_INTERRUPTED',
    ]) {
      expect(new ApiError(code, 'x').retryable).toBe(true)
    }
    expect(new ApiError('AI_PROVIDER_AUTH_FAILED', 'x').retryable).toBe(false)
    expect(new ApiError('COMMON_VALIDATION_FAILED', 'x').retryable).toBe(false)
  })
})
