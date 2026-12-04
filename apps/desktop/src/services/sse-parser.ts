/**
 * 基于 `fetch + ReadableStream` 的 SSE 解析器（TASK-029，ADR-007）。
 *
 * 为什么不用原生 `EventSource`：
 * - `EventSource` 只支持 GET，无法发 POST 的问答请求；
 * - 无法自定义 `X-ICP-Token` 头；
 * - 无法携带 JSON 请求体。
 *
 * 因此用 `fetch` 读取流，手工按 SSE 规范分帧。
 */

import type { SseEventName } from '@interview-copilot/shared'
import { ApiError, getEndpoint, joinUrl, parseEnvelope, toApiError } from './http'

/** 单个 SSE 事件。 */
export interface SseEvent<T = unknown> {
  event: string
  data: T
  /** 原始 data 文本（多行已用 \n 拼接）。 */
  raw: string
}

/** 事件处理器集合。 */
export interface SseHandlers {
  /** 任意事件（在具名回调之前调用）。 */
  onEvent?: (event: SseEvent) => void
  onStart?: (data: Record<string, unknown>) => void
  onDelta?: (data: { content: string }) => void
  onReasoning?: (data: { content: string }) => void
  onUsage?: (data: { promptTokens: number; completionTokens: number; totalTokens: number }) => void
  onDone?: (data: { assistantMessageId: number; finishReason: string; latencyMs: number }) => void
  onErrorEvent?: (data: { code: string; message: string; retryable: boolean }) => void
  /** 解析/网络/HTTP 错误（与业务 `error` 事件区分）。 */
  onError?: (error: ApiError) => void
  /** 主动取消时触发一次。 */
  onAbort?: () => void
}

/** SSE 终止事件：收到后停止读取。 */
const TERMINAL_EVENTS = new Set<string>(['done', 'error'])

/**
 * 解析一帧 SSE 文本块（以空行分隔）。
 *
 * 规范要点：
 * - `field: value`，冒号后的**一个**空格会被忽略；
 * - 以 `:` 开头是注释（心跳 `: ping`）；
 * - 多行 `data:` 用 `\n` 拼接；
 * - 无 `event:` 时默认事件名为 `message`；
 * - 无 `data` 的帧不产生事件。
 */
export function parseFrame(frame: string): SseEvent | null {
  const lines = frame.split(/\r?\n/)
  let eventName = ''
  const dataLines: string[] = []

  for (const line of lines) {
    if (!line || line.startsWith(':')) {
      continue
    }
    const colon = line.indexOf(':')
    const field = colon === -1 ? line : line.slice(0, colon)
    let value = colon === -1 ? '' : line.slice(colon + 1)
    if (value.startsWith(' ')) {
      value = value.slice(1)
    }
    if (field === 'event') {
      eventName = value
    } else if (field === 'data') {
      dataLines.push(value)
    }
    // id/retry 字段本项目不使用（V0.1 不支持断点续传）
  }

  if (dataLines.length === 0) {
    return null
  }
  const raw = dataLines.join('\n')
  if (!eventName) {
    eventName = 'message'
  }
  return { event: eventName, data: parseData(raw), raw }
}

/** data 为 JSON 时解析为对象，否则原样返回字符串。 */
export function parseData(raw: string): unknown {
  const trimmed = raw.trim()
  if (!trimmed) {
    return ''
  }
  if (!trimmed.startsWith('{') && !trimmed.startsWith('[')) {
    return raw
  }
  try {
    return JSON.parse(trimmed)
  } catch {
    return raw
  }
}

/**
 * 增量分帧器：把任意切分的文本流还原成完整帧。
 *
 * 关键点：**必须按帧边界（空行）切分**，不能按 chunk 切——网络 chunk 可能把
 * 一帧拆成两半，也可能把多帧塞在一起；UTF-8 多字节字符还可能被切断，
 * 因此解码用 `TextDecoder({stream:true})`。
 */
export class SseFrameDecoder {
  private buffer = ''

  /** 喂入一段文本，返回本次可完整解析的帧。 */
  push(text: string): string[] {
    this.buffer += text
    const frames: string[] = []
    // SSE 帧以空行分隔；兼容 \r\n\r\n 与 \n\n
    let index = this.buffer.search(/\r?\n\r?\n/)
    while (index !== -1) {
      const frame = this.buffer.slice(0, index)
      const match = /\r?\n\r?\n/.exec(this.buffer.slice(index))
      const separatorLength = match ? match[0].length : 2
      this.buffer = this.buffer.slice(index + separatorLength)
      if (frame.trim()) {
        frames.push(frame)
      }
      index = this.buffer.search(/\r?\n\r?\n/)
    }
    return frames
  }

  /** 流结束时取出残余内容（有些服务端最后一帧不带空行）。 */
  flush(): string[] {
    const rest = this.buffer
    this.buffer = ''
    return rest.trim() ? [rest] : []
  }
}

/**
 * 发起一次 SSE 请求。
 *
 * @param path   相对路径（如 `/chat/completions`）
 * @param body   JSON 请求体
 * @param handlers 回调集合
 * @param signal 外部取消信号
 */
export async function postSse(
  path: string,
  body: unknown,
  handlers: SseHandlers,
  signal?: AbortSignal,
): Promise<void> {
  const endpoint = await getEndpoint()
  const controller = new AbortController()
  const onExternalAbort = () => controller.abort()
  signal?.addEventListener('abort', onExternalAbort, { once: true })

  let aborted = false
  const markAborted = () => {
    if (!aborted) {
      aborted = true
      handlers.onAbort?.()
    }
  }

  try {
    const response = await fetch(joinUrl(endpoint.baseUrl, path), {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json;charset=UTF-8',
        // 必须同时接受 application/json：后端在 SSE 开始前发现可预期错误（如未配置 API Key）
      // 会返回 JSON 错误信封；只写 text/event-stream 会导致内容协商失败，
      // 最终退化成 HTTP 500 + 空响应体，前端只能显示 COMMON_INTERNAL_ERROR（D-122）。
      Accept: 'text/event-stream, application/json',
        'X-ICP-Token': endpoint.token,
      },
      body: JSON.stringify(body),
      signal: controller.signal,
    })

    if (!response.ok) {
      // 非 2xx：后端返回统一 JSON 错误体（不是 SSE）
      const text = await response.text()
      const error = toApiError(parseEnvelope(text), response.status)
      handlers.onError?.(error)
      return
    }
    if (!response.body) {
      handlers.onError?.(new ApiError('COMMON_NETWORK_ERROR', '响应流不可用'))
      return
    }

    const reader = response.body.getReader()
    const decoder = new TextDecoder('utf-8')
    const frames = new SseFrameDecoder()

    try {
      while (true) {
        const { value, done } = await reader.read()
        if (done) {
          break
        }
        // stream:true 保证被切断的多字节字符不会解码成乱码
        const text = decoder.decode(value, { stream: true })
        if (!deliver(frames.push(text), handlers)) {
          break
        }
      }
      if (!aborted) {
        const tail = decoder.decode()
        deliver(frames.push(tail), handlers)
        deliver(frames.flush(), handlers)
      }
    } finally {
      // 取消后释放底层连接，避免悬挂
      try {
        await reader.cancel()
      } catch {
        // 已关闭
      }
      reader.releaseLock()
    }

    if (controller.signal.aborted) {
      markAborted()
    }
  } catch (error) {
    if (isAbortError(error) || controller.signal.aborted) {
      markAborted()
      return
    }
    handlers.onError?.(
      error instanceof ApiError
        ? error
        : new ApiError('COMMON_NETWORK_ERROR', '流式连接中断，请检查后端服务是否运行'),
    )
  } finally {
    signal?.removeEventListener('abort', onExternalAbort)
  }
}

/** 分发一批帧；返回是否应继续读取（遇到终止事件则停止）。 */
function deliver(frames: string[], handlers: SseHandlers): boolean {
  for (const frame of frames) {
    const event = parseFrame(frame)
    if (!event) {
      continue
    }
    dispatch(event, handlers)
    if (TERMINAL_EVENTS.has(event.event)) {
      return false
    }
  }
  return true
}

/** 按事件名分派到对应回调。 */
function dispatch(event: SseEvent, handlers: SseHandlers): void {
  handlers.onEvent?.(event)
  const name = event.event as SseEventName
  switch (name) {
    case 'start':
      handlers.onStart?.(event.data as Record<string, unknown>)
      break
    case 'delta':
      handlers.onDelta?.(event.data as { content: string })
      break
    case 'reasoning':
      handlers.onReasoning?.(event.data as { content: string })
      break
    case 'usage':
      handlers.onUsage?.(
        event.data as { promptTokens: number; completionTokens: number; totalTokens: number },
      )
      break
    case 'done':
      handlers.onDone?.(
        event.data as { assistantMessageId: number; finishReason: string; latencyMs: number },
      )
      break
    case 'error':
      handlers.onErrorEvent?.(
        event.data as { code: string; message: string; retryable: boolean },
      )
      break
    default:
      // 未知事件：已通过 onEvent 透出，UI 应容忍
      break
  }
}

function isAbortError(error: unknown): boolean {
  return (
    typeof error === 'object' &&
    error !== null &&
    ((error as { name?: string }).name === 'AbortError' ||
      (error as { code?: number }).code === 20)
  )
}
