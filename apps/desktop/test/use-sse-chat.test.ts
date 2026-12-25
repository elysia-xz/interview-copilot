import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick } from 'vue'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import {
  FLUSH_CHARS,
  fromPersisted,
  useSseChat,
  type UseSseChatResult,
} from '../src/composables/useSseChat'

const ENDPOINT = { baseUrl: 'http://127.0.0.1:18765/api/v1', token: 'test-token' }

const OPTIONS = { sessionId: null, providerId: 1, modelKey: 'm1' }

/** 构造 SSE 响应。 */
function sse(chunks: string[]): Response {
  const encoder = new TextEncoder()
  const stream = new ReadableStream<Uint8Array>({
    start(controller) {
      for (const chunk of chunks) {
        controller.enqueue(encoder.encode(chunk))
      }
      controller.close()
    },
  })
  return new Response(stream, { status: 200, headers: { 'Content-Type': 'text/event-stream' } })
}

function frame(event: string, data: unknown): string {
  return `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`
}

describe('UT-CHAT-001 useSseChat 状态机', () => {
  let scope: ReturnType<typeof effectScope>
  let chat: UseSseChatResult

  beforeEach(() => {
    setEndpointProvider(async () => ENDPOINT)
    scope = effectScope()
    chat = scope.run(() => useSseChat()) as UseSseChatResult
  })

  afterEach(() => {
    scope.stop()
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('正常流：start→delta→usage→done，内容拼接且状态 COMPLETED', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        sse([
          frame('start', { requestId: 'r1', sessionId: 9, userMessageId: 1, assistantMessageId: 2 }),
          frame('delta', { content: 'JVM' }),
          frame('delta', { content: ' 内存模型' }),
          frame('usage', { promptTokens: 10, completionTokens: 5, totalTokens: 15 }),
          frame('done', { assistantMessageId: 2, finishReason: 'stop', latencyMs: 120 }),
        ]),
      ),
    )

    await chat.send('请解释 JVM', OPTIONS)

    expect(chat.messages.value).toHaveLength(2)
    const [user, assistant] = chat.messages.value
    expect(user).toMatchObject({ role: 'user', content: '请解释 JVM', status: 'COMPLETED' })
    expect(assistant.role).toBe('assistant')
    expect(assistant.content).toBe('JVM 内存模型')
    expect(assistant.status).toBe('COMPLETED')
    expect(assistant.id).toBe(2)
    expect(assistant.usage).toMatchObject({ totalTokens: 15 })
    expect(chat.sessionId.value).toBe(9)
    expect(chat.isStreaming.value).toBe(false)
  })

  it('推理片段单独存储，不混入正文', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        sse([
          frame('start', { requestId: 'r', sessionId: 1, userMessageId: 1, assistantMessageId: 2 }),
          frame('reasoning', { content: '先分析问题' }),
          frame('delta', { content: '答案' }),
          frame('done', { assistantMessageId: 2, finishReason: 'stop', latencyMs: 10 }),
        ]),
      ),
    )

    await chat.send('q', OPTIONS)
    const assistant = chat.messages.value[1]

    expect(assistant.reasoning).toBe('先分析问题')
    expect(assistant.content).toBe('答案')
  })

  it('批量 flush：100 个单字符 delta 不产生 100 次渲染', async () => {
    const chunks = [
      frame('start', { requestId: 'r', sessionId: 1, userMessageId: 1, assistantMessageId: 2 }),
      ...Array.from({ length: 100 }, () => frame('delta', { content: 'x' })),
      frame('done', { assistantMessageId: 2, finishReason: 'stop', latencyMs: 5 }),
    ]
    vi.stubGlobal('fetch', vi.fn(async () => sse(chunks)))

    await chat.send('q', OPTIONS)

    const assistant = chat.messages.value[1]
    expect(assistant.content).toHaveLength(100)
    // 理论最少 ceil(100/24)=5 次；给足余量但必须远小于 100
    expect(chat.flushCount.value).toBeLessThanOrEqual(12)
    expect(chat.flushCount.value).toBeGreaterThanOrEqual(Math.ceil(100 / FLUSH_CHARS) - 1)
  })

  it('取消：调用 cancel 接口一次，消息 CANCELLED 且保留已生成内容', async () => {
    const calls: string[] = []
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init: RequestInit) => {
        calls.push(String(url))
        if (String(url).includes('/cancel')) {
          return new Response(JSON.stringify({ success: true, data: { cancelled: true } }), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          })
        }
        // 长流：只在 abort 时结束
        const abortError = Object.assign(new Error('aborted'), { name: 'AbortError' })
        if (init.signal?.aborted) {
          throw abortError
        }
        const encoder = new TextEncoder()
        const stream = new ReadableStream<Uint8Array>({
          start(controller) {
            controller.enqueue(
              encoder.encode(
                frame('start', {
                  requestId: 'r',
                  sessionId: 1,
                  userMessageId: 1,
                  assistantMessageId: 2,
                }) + frame('delta', { content: '部分内容' }),
              ),
            )
            init.signal?.addEventListener('abort', () => controller.error(abortError))
          },
        })
        return new Response(stream, { status: 200 })
      }),
    )

    const pending = chat.send('q', OPTIONS)
    await new Promise((resolve) => setTimeout(resolve, 0))
    await nextTick()
    await chat.cancel()
    await pending

    const assistant = chat.messages.value[1]
    expect(calls.filter((url) => url.includes('/cancel'))).toHaveLength(1)
    expect(assistant.content).toBe('部分内容')
    expect(assistant.status).toBe('CANCELLED')
    expect(chat.isStreaming.value).toBe(false)
  })

  it('流内错误：保留内容、标记 FAILED、暴露错误码与可重试', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        sse([
          frame('start', { requestId: 'r', sessionId: 1, userMessageId: 1, assistantMessageId: 2 }),
          frame('delta', { content: '已生成部分' }),
          frame('error', { code: 'AI_STREAM_INTERRUPTED', message: '上游中断', retryable: true }),
        ]),
      ),
    )

    await chat.send('q', OPTIONS)

    const assistant = chat.messages.value[1]
    expect(assistant.status).toBe('FAILED')
    expect(assistant.content).toBe('已生成部分')
    expect(assistant.errorCode).toBe('AI_STREAM_INTERRUPTED')
    expect(chat.error.value?.code).toBe('AI_STREAM_INTERRUPTED')
    expect(chat.error.value?.retryable).toBe(true)
  })

  it('重试生成新的 requestId 且不重复堆叠失败消息', async () => {
    const requestIds: string[] = []
    let attempt = 0
    vi.stubGlobal(
      'fetch',
      vi.fn(async (_url: string, init: RequestInit) => {
        const body = JSON.parse(String(init.body)) as { requestId: string }
        requestIds.push(body.requestId)
        attempt += 1
        if (attempt === 1) {
          return sse([
            frame('start', { requestId: body.requestId, sessionId: 1, userMessageId: 1, assistantMessageId: 2 }),
            frame('error', { code: 'AI_PROVIDER_TIMEOUT', message: '超时', retryable: true }),
          ])
        }
        return sse([
          frame('start', { requestId: body.requestId, sessionId: 1, userMessageId: 1, assistantMessageId: 2 }),
          frame('delta', { content: '成功' }),
          frame('done', { assistantMessageId: 2, finishReason: 'stop', latencyMs: 8 }),
        ])
      }),
    )

    await chat.send('q', OPTIONS)
    expect(chat.messages.value).toHaveLength(2)

    await chat.retry()

    expect(requestIds).toHaveLength(2)
    expect(requestIds[0]).not.toBe(requestIds[1])
    // 失败的那条被替换，最终仍是 user + assistant
    expect(chat.messages.value).toHaveLength(2)
    expect(chat.messages.value[1].content).toBe('成功')
    expect(chat.messages.value[1].status).toBe('COMPLETED')
  })

  it('空问题抛错且不发请求', async () => {
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)

    await expect(chat.send('   ', OPTIONS)).rejects.toThrow('问题不能为空')
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('流式期间重复发送被拒绝', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init: RequestInit) => {
        // 取消接口返回普通 JSON，否则读无限流会挂住
        if (String(url).includes('/cancel')) {
          return new Response(JSON.stringify({ success: true, data: { cancelled: true } }), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          })
        }
        const abortError = Object.assign(new Error('aborted'), { name: 'AbortError' })
        const stream = new ReadableStream<Uint8Array>({
          start(controller) {
            init.signal?.addEventListener('abort', () => controller.error(abortError))
          },
        })
        return new Response(stream, { status: 200 })
      }),
    )

    const pending = chat.send('q', OPTIONS)
    await nextTick()

    await expect(chat.send('q2', OPTIONS)).rejects.toThrow('正在回答中')
    await chat.cancel()
    await pending
  })

  it('reset 清空全部状态', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        sse([
          frame('start', { requestId: 'r', sessionId: 1, userMessageId: 1, assistantMessageId: 2 }),
          frame('done', { assistantMessageId: 2, finishReason: 'stop', latencyMs: 1 }),
        ]),
      ),
    )
    await chat.send('q', OPTIONS)

    chat.reset()

    expect(chat.messages.value).toEqual([])
    expect(chat.sessionId.value).toBeNull()
    expect(chat.error.value).toBeNull()
    expect(chat.isStreaming.value).toBe(false)
  })

  it('证据化问答：保存发送范围、回答状态、证据与缺口（TASK-080）', async () => {
    let capturedBody: Record<string, unknown> | null = null
    vi.stubGlobal(
      'fetch',
      vi.fn(async (_url: string, init: RequestInit) => {
        capturedBody = JSON.parse(String(init.body)) as Record<string, unknown>
        return sse([
          frame('start', {
            requestId: 'r1',
            sessionId: 3,
            userMessageId: 1,
            assistantMessageId: 2,
            answerMode: 'STANDARD',
            sendScope: {
              resumeId: 7,
              jobId: 9,
              answerMode: 'STANDARD',
              facts: [{ factId: 11, content: '负责 Redis 缓存重构', confirmStatus: 'CONFIRMED' }],
              jobRequirements: [{ requirementId: 21, category: 'MUST', skill: 'Redis' }],
              coverage: { returnedCount: 1, candidateCount: 1, hasEvidence: true },
              generalKnowledgeInstruction: '不得表述为用户经历。',
            },
          }),
          frame('delta', { content: '我负责 Redis 缓存重构。' }),
          frame('done', {
            assistantMessageId: 2,
            finishReason: 'stop',
            latencyMs: 30,
            answerStatus: 'SUPPORTED',
            degraded: false,
            usedFactIds: [11],
            gaps: ['缺量化指标'],
            followUps: ['如果缓存雪崩怎么办？'],
            claims: [
              {
                text: '我负责 Redis 缓存重构',
                factId: 11,
                kind: 'PROJECT',
                support: 'SUPPORTED',
                reason: '通过 C1–C5',
                stripped: false,
              },
            ],
            evidence: [{ factId: 11, content: '负责 Redis 缓存重构', used: true }],
          }),
        ])
      }),
    )

    await chat.send('请介绍 Redis 经验', {
      ...OPTIONS,
      resumeId: 7,
      jobId: 9,
      answerMode: 'STANDARD',
    })

    expect(capturedBody).toMatchObject({ resumeId: 7, jobId: 9, answerMode: 'STANDARD' })
    const assistant = chat.messages.value[1]
    expect(assistant.content).toBe('我负责 Redis 缓存重构。')
    expect(assistant.answerMode).toBe('STANDARD')
    expect(assistant.sendScope?.facts?.[0].factId).toBe(11)
    expect(assistant.sendScope?.jobRequirements?.[0].skill).toBe('Redis')
    expect(assistant.answerStatus).toBe('SUPPORTED')
    expect(assistant.degraded).toBe(false)
    expect(assistant.usedFactIds).toEqual([11])
    expect(assistant.gaps).toEqual(['缺量化指标'])
    expect(assistant.followUps).toEqual(['如果缓存雪崩怎么办？'])
    expect(assistant.claims?.[0].support).toBe('SUPPORTED')
    expect(assistant.evidence?.[0].used).toBe(true)
  })

  it('未选择简历时请求体不包含 V0.2 可选字段（保持 V0.1 行为）', async () => {
    let capturedBody: Record<string, unknown> | null = null
    vi.stubGlobal(
      'fetch',
      vi.fn(async (_url: string, init: RequestInit) => {
        capturedBody = JSON.parse(String(init.body)) as Record<string, unknown>
        return sse([
          frame('done', { assistantMessageId: 2, finishReason: 'stop', latencyMs: 1 }),
        ])
      }),
    )

    await chat.send('q', OPTIONS)

    expect(capturedBody).not.toBeNull()
    expect(capturedBody).not.toHaveProperty('resumeId')
    expect(capturedBody).not.toHaveProperty('jobId')
    expect(capturedBody).not.toHaveProperty('answerMode')
  })
})
describe('UT-CHAT-002 历史消息映射（fromPersisted）', () => {
  it('按 seq 排序并生成稳定 key', () => {
    const messages = fromPersisted([
      { id: 2, seq: 2, role: 'assistant', content: '答案', status: 'COMPLETED' },
      { id: 1, seq: 1, role: 'user', content: '问题', status: 'COMPLETED' },
    ])

    expect(messages.map((m) => m.seq ?? m.id)).toEqual([1, 2])
    expect(messages[0].key).toBe('db-1')
    expect(messages[0].role).toBe('user')
    expect(messages[1].content).toBe('答案')
  })

  it('过滤 system 角色', () => {
    const messages = fromPersisted([
      { id: 1, seq: 1, role: 'system', content: '系统提示', status: 'COMPLETED' },
      { id: 2, seq: 2, role: 'user', content: 'q', status: 'COMPLETED' },
    ])

    expect(messages).toHaveLength(1)
    expect(messages[0].role).toBe('user')
  })

  it('保留推理、错误与用量', () => {
    const [message] = fromPersisted([
      {
        id: 3,
        seq: 1,
        role: 'assistant',
        content: '部分内容',
        reasoningContent: '思考',
        status: 'FAILED',
        promptTokens: 10,
        completionTokens: 4,
        latencyMs: 900,
        errorCode: 'AI_PROVIDER_TIMEOUT',
        errorMessage: '超时',
      },
    ])

    expect(message.reasoning).toBe('思考')
    expect(message.status).toBe('FAILED')
    expect(message.errorCode).toBe('AI_PROVIDER_TIMEOUT')
    expect(message.usage).toEqual({ promptTokens: 10, completionTokens: 4, totalTokens: 14 })
    expect(message.latencyMs).toBe(900)
  })

  it('缺失 token 时不构造 usage', () => {
    const [message] = fromPersisted([
      { id: 4, seq: 1, role: 'assistant', content: 'x', status: 'COMPLETED' },
    ])
    expect(message.usage).toBeUndefined()
    expect(message.reasoning).toBe('')
  })
})