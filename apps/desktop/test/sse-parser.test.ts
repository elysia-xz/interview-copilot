import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import { SseFrameDecoder, parseData, parseFrame, postSse } from '../src/services/sse-parser'

const ENDPOINT = { baseUrl: 'http://127.0.0.1:18765/api/v1', token: 'test-token' }

/** 用给定文本分片构造一个 SSE 响应体。 */
function sseResponse(chunks: string[], status = 200): Response {
  const encoder = new TextEncoder()
  const stream = new ReadableStream<Uint8Array>({
    start(controller) {
      for (const chunk of chunks) {
        controller.enqueue(encoder.encode(chunk))
      }
      controller.close()
    },
  })
  return new Response(stream, {
    status,
    headers: { 'Content-Type': 'text/event-stream;charset=UTF-8' },
  })
}

describe('UT-HTTP-002 SSE 分帧与解析', () => {
  it('解析单帧事件的 event 与 JSON data', () => {
    const event = parseFrame('event: delta\ndata: {"content":"JVM"}')

    expect(event).toMatchObject({ event: 'delta', data: { content: 'JVM' } })
  })

  it('多行 data 用换行拼接', () => {
    const event = parseFrame('event: delta\ndata: line1\ndata: line2')

    expect(event?.raw).toBe('line1\nline2')
    expect(event?.data).toBe('line1\nline2')
  })

  it('忽略注释心跳行', () => {
    expect(parseFrame(': ping')).toBeNull()
    expect(parseFrame(': ping\ndata: {"content":"a"}')?.data).toEqual({ content: 'a' })
  })

  it('无 data 的帧不产生事件', () => {
    expect(parseFrame('event: ping')).toBeNull()
    expect(parseFrame('')).toBeNull()
  })

  it('无 event 字段时默认 message', () => {
    expect(parseFrame('data: {"a":1}')?.event).toBe('message')
  })

  it('冒号后一个空格被忽略，多余空格保留', () => {
    expect(parseFrame('data:  {"a":1}')?.raw).toBe(' {"a":1}')
  })

  it('非 JSON data 原样返回字符串', () => {
    expect(parseData('plain text')).toBe('plain text')
    expect(parseData('[1,2]')).toEqual([1, 2])
    expect(parseData('{broken')).toBe('{broken')
  })

  it('分帧器按空行切分，多个帧一次返回', () => {
    const decoder = new SseFrameDecoder()
    const frames = decoder.push('event: a\ndata: 1\n\nevent: b\ndata: 2\n\n')

    expect(frames).toHaveLength(2)
    expect(frames[0]).toContain('event: a')
    expect(frames[1]).toContain('event: b')
  })

  it('跨 chunk 被拆开的帧在后续补全后才产出', () => {
    const decoder = new SseFrameDecoder()

    expect(decoder.push('event: delta\ndata: {"con')).toHaveLength(0)
    const frames = decoder.push('tent":"JVM"}\n\n')

    expect(frames).toHaveLength(1)
    expect(parseFrame(frames[0])?.data).toEqual({ content: 'JVM' })
  })

  it('连续空行不产生空帧', () => {
    const decoder = new SseFrameDecoder()
    const frames = decoder.push('\n\n\nevent: a\ndata: 1\n\n\n\n')

    expect(frames).toHaveLength(1)
  })

  it('兼容 CRLF 分隔', () => {
    const decoder = new SseFrameDecoder()
    const frames = decoder.push('event: a\r\ndata: 1\r\n\r\n')

    expect(frames).toHaveLength(1)
    expect(parseFrame(frames[0])?.data).toBe('1')
  })

  it('flush 取出末尾无空行的残帧', () => {
    const decoder = new SseFrameDecoder()
    decoder.push('event: done\ndata: {"finishReason":"stop"}')
    const tail = decoder.flush()

    expect(tail).toHaveLength(1)
    expect(parseFrame(tail[0])?.event).toBe('done')
  })
})

describe('UT-HTTP-002 SSE 六类事件回调', () => {
  beforeEach(() => setEndpointProvider(async () => ENDPOINT))
  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('start/delta/reasoning/usage/done 依次回调且字段正确', async () => {
    const body = [
      'event: start\ndata: {"requestId":"r1","sessionId":1,"userMessageId":2,"assistantMessageId":3}\n\n',
      'event: reasoning\ndata: {"content":"先分析"}\n\n',
      'event: delta\ndata: {"content":"JVM"}\n\n',
      'event: delta\ndata: {"content":" 内存"}\n\n',
      'event: usage\ndata: {"promptTokens":10,"completionTokens":5,"totalTokens":15}\n\n',
      'event: done\ndata: {"assistantMessageId":3,"finishReason":"stop","latencyMs":120}\n\n',
    ]
    vi.stubGlobal('fetch', vi.fn(async () => sseResponse(body)))

    const calls: string[] = []
    let text = ''
    let donePayload: unknown

    await postSse(
      '/chat/completions',
      { requestId: 'r1' },
      {
        onEvent: (event) => calls.push(event.event),
        onStart: (data) => expect(data).toMatchObject({ requestId: 'r1', assistantMessageId: 3 }),
        onDelta: (data) => {
          text += data.content
        },
        onReasoning: (data) => expect(data.content).toBe('先分析'),
        onUsage: (data) => expect(data).toMatchObject({ promptTokens: 10, totalTokens: 15 }),
        onDone: (data) => {
          donePayload = data
        },
      },
    )

    expect(calls).toEqual(['start', 'reasoning', 'delta', 'delta', 'usage', 'done'])
    expect(text).toBe('JVM 内存')
    expect(donePayload).toMatchObject({ finishReason: 'stop', latencyMs: 120 })
  })

  it('error 事件被回调且不被吞掉', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        sseResponse([
          'event: start\ndata: {"requestId":"r1","sessionId":1,"userMessageId":2,"assistantMessageId":3}\n\n',
          'event: error\ndata: {"code":"AI_STREAM_INTERRUPTED","message":"中断","retryable":true}\n\n',
        ]),
      ),
    )

    const onErrorEvent = vi.fn()
    await postSse('/chat/completions', {}, { onErrorEvent })

    expect(onErrorEvent).toHaveBeenCalledWith({
      code: 'AI_STREAM_INTERRUPTED',
      message: '中断',
      retryable: true,
    })
  })

  it('done 之后停止读取，不再回调后续帧', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        sseResponse([
          'event: done\ndata: {"assistantMessageId":3,"finishReason":"stop","latencyMs":1}\n\n',
          'event: delta\ndata: {"content":"不应出现"}\n\n',
        ]),
      ),
    )

    const onDelta = vi.fn()
    const onDone = vi.fn()
    await postSse('/chat/completions', {}, { onDelta, onDone })

    expect(onDone).toHaveBeenCalledTimes(1)
    expect(onDelta).not.toHaveBeenCalled()
  })

  it('UTF-8 多字节字符被 chunk 切断时仍正确解码', async () => {
    const encoder = new TextEncoder()
    const full = 'event: delta\ndata: {"content":"内存模型"}\n\n'
    const bytes = encoder.encode(full)
    // 在中文中间切断（"内" 占 3 字节，切在第 1 个中文字符的第 2 字节）
    const cut = full.indexOf('内') + 1
    const firstBytes = bytes.slice(0, cut)
    const secondBytes = bytes.slice(cut)

    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(firstBytes)
        controller.enqueue(secondBytes)
        controller.close()
      },
    })
    vi.stubGlobal('fetch', vi.fn(async () => new Response(stream, { status: 200 })))

    let text = ''
    await postSse('/chat/completions', {}, { onDelta: (data) => (text += data.content) })

    expect(text).toBe('内存模型')
  })
})

describe('UT-HTTP-003 取消与非 2xx', () => {
  beforeEach(() => setEndpointProvider(async () => ENDPOINT))
  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('AbortController 取消后触发一次 onAbort 且不再回调事件', async () => {
    const controller = new AbortController()
    vi.stubGlobal(
      'fetch',
      vi.fn(async (_url: string, init: RequestInit) => {
        const abortError = Object.assign(new Error('aborted'), { name: 'AbortError' })
        // signal 已中止时监听器不会再触发，必须显式短路，否则测试会挂住
        if (init.signal?.aborted) {
          throw abortError
        }
        // 模拟长流：只在被 abort 时结束
        const stream = new ReadableStream<Uint8Array>({
          start(streamController) {
            init.signal?.addEventListener('abort', () => streamController.error(abortError))
          },
        })
        return new Response(stream, { status: 200 })
      }),
    )

    const onAbort = vi.fn()
    const onDelta = vi.fn()
    const pending = postSse('/chat/completions', {}, { onAbort, onDelta }, controller.signal)

    // 等 fetch 真正建立后再取消，覆盖"读取中被取消"的路径
    await new Promise((resolve) => setTimeout(resolve, 0))
    controller.abort()
    await pending

    expect(onAbort).toHaveBeenCalledTimes(1)
    expect(onDelta).not.toHaveBeenCalled()
  })

  it('非 2xx 携带统一错误体时回调 onError 并保留错误码', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(
        async () =>
          new Response(
            JSON.stringify({
              success: false,
              error: { code: 'CONFIG_KEY_UNAVAILABLE', message: '未配置 Key', details: {} },
              traceId: 't-2',
            }),
            { status: 409, headers: { 'Content-Type': 'application/json' } },
          ),
      ),
    )

    const onError = vi.fn()
    await postSse('/chat/completions', {}, { onError })

    expect(onError).toHaveBeenCalledTimes(1)
    expect(onError.mock.calls[0][0]).toMatchObject({
      code: 'CONFIG_KEY_UNAVAILABLE',
      message: '未配置 Key',
      status: 409,
    })
  })

  it('网络异常回调 onError 而不是抛出未处理 rejection', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new TypeError('Failed to fetch')
      }),
    )

    const onError = vi.fn()
    await expect(postSse('/chat/completions', {}, { onError })).resolves.toBeUndefined()

    expect(onError).toHaveBeenCalledTimes(1)
    expect(onError.mock.calls[0][0]).toMatchObject({ code: 'COMMON_NETWORK_ERROR' })
  })

  it('请求带 X-ICP-Token 与 Accept: text/event-stream, application/json', async () => {
    const fetchMock = vi.fn(async () => sseResponse(['event: done\ndata: {"finishReason":"stop"}\n\n']))
    vi.stubGlobal('fetch', fetchMock)

    await postSse('/chat/completions', { a: 1 }, {})

    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    const headers = init.headers as Record<string, string>
    expect(headers['X-ICP-Token']).toBe(ENDPOINT.token)
    // D-122：必须同时声明 application/json，否则后端在 SSE 开始前返回的 JSON 错误信封
    // 会因内容协商失败退化成 HTTP 500 + 空响应体（界面只能显示 COMMON_INTERNAL_ERROR）。
    expect(headers.Accept).toContain('text/event-stream')
    expect(headers.Accept).toContain('application/json')
    expect(init.method).toBe('POST')
    expect(init.body).toBe('{"a":1}')
  })
})
