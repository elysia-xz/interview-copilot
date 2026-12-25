import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'

/**
 * UT-INTV-UI-001：双角色文本工作台（TASK-083）。
 *
 * 覆盖：候选人创建→计划→追问→结束清理；面试官提问→证据化回答→SAVE 留存；
 * 角色标签来自 roleLabels；本地指针恢复与失效清理。
 */
vi.mock('element-plus', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('element-plus')
  return {
    ...actual,
    ElMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn(), info: vi.fn() },
  }
})

vi.mock('vue-router', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('vue-router')
  return { ...actual, useRouter: () => ({ push: vi.fn() }) }
})

const ChildStub = defineComponent({
  setup() {
    return () => h('div', { class: 'child-stub' })
  },
})

const PassthroughStub = defineComponent({
  setup(_, { slots }) {
    return () => h('div', {}, slots.default ? slots.default() : [])
  },
})

const components = {
  ModelSelector: ChildStub,
  ErrorNotice: ChildStub,
  ElSelect: PassthroughStub,
  ElOption: PassthroughStub,
  ElOptionGroup: PassthroughStub,
  ElTag: PassthroughStub,
  ElButton: PassthroughStub,
}

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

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

function baseEndpoints(url: string): Response | null {
  if (url.includes('/profile/resumes')) {
    return json({ success: true, data: { items: [{ id: 1, title: '简历A', active: true }] } })
  }
  if (url.endsWith('/jobs')) {
    return json({ success: true, data: { items: [{ id: 2, title: '岗位A', active: true }] } })
  }
  if (url.endsWith('/providers')) {
    return json({
      success: true,
      data: {
        items: [
          {
            id: 5,
            code: 'x',
            name: 'X',
            protocol: 'OPENAI_COMPATIBLE',
            baseUrl: '',
            enabled: true,
            isBuiltin: false,
            sortOrder: 0,
          },
        ],
      },
    })
  }
  if (url.includes('/models?enabledOnly=true')) {
    return json({
      success: true,
      data: {
        items: [
          {
            id: 1,
            providerId: 5,
            providerCode: 'x',
            providerName: 'X',
            protocol: 'OPENAI_COMPATIBLE',
            modelKey: 'm1',
            displayName: 'M1',
            enabled: true,
            isDefault: true,
          },
        ],
      },
    })
  }
  if (url.endsWith('/settings')) {
    return json({ success: true, data: {} })
  }
  return null
}

function installFetch(
  handler: (url: string, init?: RequestInit) => Response | Promise<Response>,
) {
  const mock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) =>
    handler(String(input), init),
  )
  vi.stubGlobal('fetch', mock)
  return mock
}

function sessionCandidate() {
  return {
    id: 10,
    sessionId: 100,
    title: '模拟面试',
    scene: 'MOCK_INTERVIEW',
    promptCode: 'MOCK_INTERVIEWER',
    mode: 'MOCK_INTERVIEW',
    userRole: 'CANDIDATE',
    aiPersona: 'SELF',
    roleLabels: { user: '我（候选人）', assistant: 'AI 面试官' },
    transcriptRetention: 'DISCARD',
    voiceEnabled: false,
    status: 'ACTIVE',
  }
}

function plan(asked: boolean) {
  return {
    configuredTurns: 2,
    totalTurns: 2,
    notice: null,
    items: [
      {
        turnNo: 1,
        category: 'MUST',
        skill: 'Redis',
        status: 'MATCHED',
        question: '请说明 Redis 做法？',
        asked,
      },
      {
        turnNo: 2,
        category: 'MUST',
        skill: 'Kafka',
        status: 'PARTIALLY_MATCHED',
        question: '请说明 Kafka 做法？',
        asked: false,
      },
    ],
  }
}

async function mountView() {
  const pinia = createPinia()
  setActivePinia(pinia)
  const InterviewView = (await import('../src/views/InterviewView.vue')).default
  return mount(InterviewView, {
    global: { plugins: [pinia], components },
  })
}

describe('UT-INTV-UI-001 模拟面试工作台', () => {
  beforeEach(() => {
    localStorage.clear()
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
  })

  afterEach(() => {
    localStorage.clear()
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
    resetEndpointCache()
  })

  it('候选人：创建→计划/提问→回答判定→追问→结束清理（DISCARD）', async () => {
    const messages: Array<Record<string, unknown>> = []
    let seq = 0
    const addMessage = (role: string, content: string) => {
      seq += 1
      messages.push({ id: seq, seq, role, content, status: 'COMPLETED', reasoningContent: null })
    }
    let nextCalls = 0
    const createMock = vi.fn()

    installFetch((url, init) => {
      const method = (init?.method ?? 'GET').toUpperCase()
      const base = baseEndpoints(url)
      if (base) return base
      if (method === 'POST' && url.endsWith('/interview/sessions')) {
        createMock()
        return json({ success: true, data: sessionCandidate() })
      }
      if (method === 'POST' && url.endsWith('/next')) {
        nextCalls += 1
        if (nextCalls === 1) {
          addMessage('assistant', '请说明 Redis 做法？')
          return json({
            success: true,
            data: {
              kind: 'QUESTION',
              question: '请说明 Redis 做法？',
              turnNo: 1,
              followUpNo: 0,
              followUpLimit: 3,
              finished: false,
              plan: plan(true),
              notice: null,
            },
          })
        }
        addMessage('assistant', '能具体说说你在 Redis 上的实际做法吗？')
        return json({
          success: true,
          data: {
            kind: 'FOLLOW_UP',
            question: '能具体说说你在 Redis 上的实际做法吗？',
            turnNo: 1,
            followUpNo: 1,
            followUpLimit: 3,
            finished: false,
            plan: plan(true),
            analysis: {
              verdict: 'VAGUE',
              correctness: 'OK',
              depth: 'SHALLOW',
              authenticity: 'UNVERIFIED',
              tradeoff: 'MISSING',
              reason: '回答偏简短且包含含糊表述。',
              referencedFactIds: [],
            },
          },
        })
      }
      if (method === 'POST' && url.endsWith('/answers')) {
        const answer = (JSON.parse(String(init?.body)) as { answer: string }).answer
        addMessage('user', answer)
        return json({
          success: true,
          data: {
            turnNo: 1,
            followUpNo: 0,
            followUpExpected: true,
            followUpLimit: 3,
            analysis: {
              verdict: 'VAGUE',
              correctness: 'OK',
              depth: 'SHALLOW',
              authenticity: 'UNVERIFIED',
              tradeoff: 'MISSING',
              reason: '回答偏简短且包含含糊表述。',
              referencedFactIds: [],
            },
          },
        })
      }
      if (method === 'POST' && url.endsWith('/finish')) {
        return json({
          success: true,
          data: {
            id: 10,
            sessionId: 100,
            status: 'FINISHED',
            transcriptRetention: 'DISCARD',
            transcriptDeleted: true,
          },
        })
      }
      if (url.includes('/chat/sessions/100/messages')) {
        return json({ success: true, data: { items: messages.map((item) => ({ ...item })) } })
      }
      throw new Error(`unexpected ${method} ${url}`)
    })

    const wrapper = await mountView()
    await flushPromises()

    // 创建表单
    expect(wrapper.find('[data-testid="interview-create-form"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="interview-role-select"]').element).toHaveProperty(
      'value',
      'CANDIDATE',
    )
    await wrapper.find('[data-testid="interview-start"]').trigger('click')
    await flushPromises()

    expect(createMock).toHaveBeenCalledTimes(1)
    expect(wrapper.find('[data-testid="interview-role-tag"]').text()).toContain('我（候选人）')
    expect(wrapper.find('[data-testid="interview-role-tag"]').text()).toContain('AI 面试官')
    expect(wrapper.find('[data-testid="interview-plan"]').text()).toContain('第1题')
    expect(wrapper.find('[data-testid="interview-plan"]').text()).toContain('Redis')
    expect(wrapper.find('[data-testid="interview-session-bar"]').text()).toContain('不保存')
    let bubbles = wrapper.findAll('[data-testid="interview-message"]')
    expect(bubbles).toHaveLength(1)
    expect(bubbles[0].attributes('data-role-label')).toBe('AI 面试官')
    expect(bubbles[0].text()).toContain('请说明 Redis 做法？')
    expect(localStorage.getItem('icp.activeInterview.v1')).toContain('10')

    // 提交含糊回答 → 显示四维判定与继续按钮
    const input = wrapper.find('textarea[data-testid="interview-answer-input"]')
    await input.setValue('还行吧，大概了解')
    await wrapper.find('[data-testid="interview-submit-answer"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="answer-analysis"]').text()).toContain('偏含糊')
    expect(wrapper.find('[data-testid="answer-analysis"]').text()).toContain('正确性：与主题一致')
    expect(wrapper.find('[data-testid="answer-analysis"]').text()).toContain('深度：偏浅')
    expect(wrapper.find('[data-testid="answer-analysis"]').text()).toContain('取舍：未提及取舍')
    expect(wrapper.find('[data-testid="interview-continue"]').exists()).toBe(true)

    // 继续 → 追问写入并展示
    await wrapper.find('[data-testid="interview-continue"]').trigger('click')
    await flushPromises()
    bubbles = wrapper.findAll('[data-testid="interview-message"]')
    expect(bubbles).toHaveLength(3)
    expect(bubbles[1].attributes('data-role-label')).toBe('我（候选人）')
    expect(bubbles[2].attributes('data-role-label')).toBe('AI 面试官')
    expect(bubbles[2].text()).toContain('能具体说说你在 Redis 上的实际做法吗？')
    expect(wrapper.find('textarea[data-testid="interview-answer-input"]').exists()).toBe(true)

    // 结束（DISCARD）→ 清理消息/计划，展示提示，允许新建
    await wrapper.find('[data-testid="interview-finish"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="interview-finished-notice"]').text()).toContain('删除')
    expect(wrapper.findAll('[data-testid="interview-message"]')).toHaveLength(0)
    expect(wrapper.find('[data-testid="interview-plan"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="interview-new"]').exists()).toBe(true)
    expect(localStorage.getItem('icp.activeInterview.v1')).toBeNull()
  })

  it('面试官：按 roleLabels 展示标签，发送时携带简历/岗位/回答模式，SAVE 结束保留记录', async () => {
    localStorage.clear()
    let sseBody = ''
    installFetch((url, init) => {
      const method = (init?.method ?? 'GET').toUpperCase()
      const base = baseEndpoints(url)
      if (base) return base
      if (method === 'POST' && url.endsWith('/interview/sessions')) {
        return json({
          success: true,
          data: {
            id: 20,
            sessionId: 200,
            title: '模拟面试',
            scene: 'MOCK_INTERVIEW',
            promptCode: 'QA_DEFAULT',
            mode: 'MOCK_INTERVIEW',
            userRole: 'INTERVIEWER',
            aiPersona: 'SELF',
            roleLabels: { user: '我（面试官）', assistant: 'AI（模拟我）' },
            transcriptRetention: 'SAVE',
            voiceEnabled: false,
            resumeId: 1,
            jobId: 2,
            answerMode: 'PRINCIPLE',
            status: 'ACTIVE',
          },
        })
      }
      if (method === 'POST' && url.endsWith('/finish')) {
        return json({
          success: true,
          data: {
            id: 20,
            sessionId: 200,
            status: 'FINISHED',
            transcriptRetention: 'SAVE',
            transcriptDeleted: false,
          },
        })
      }
      if (method === 'GET' && url.includes('/chat/sessions/200/messages')) {
        return json({ success: true, data: { items: [] } })
      }
      if (method === 'POST' && url.endsWith('/chat/completions')) {
        sseBody = String(init?.body)
        return sse([
          frame('start', { requestId: 'r1', sessionId: 200, userMessageId: 1, assistantMessageId: 2 }),
          frame('delta', { content: '我负责支付系统缓存重构。' }),
          frame('done', { assistantMessageId: 2, finishReason: 'stop', latencyMs: 20 }),
        ])
      }
      throw new Error(`unexpected ${method} ${url}`)
    })

    const wrapper = await mountView()
    await flushPromises()

    await wrapper.find('[data-testid="interview-role-select"]').setValue('INTERVIEWER')
    await wrapper.find('[data-testid="interview-retention-select"]').setValue('SAVE')
    await wrapper.find('[data-testid="interview-start"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-testid="interview-role-tag"]').text()).toContain('我（面试官）')
    expect(wrapper.find('[data-testid="interview-role-tag"]').text()).toContain('AI（模拟我）')
    expect(wrapper.find('[data-testid="interview-session-bar"]').text()).toContain('保存本场记录')
    expect(wrapper.find('textarea[data-testid="interview-question-input"]').exists()).toBe(true)

    await wrapper
      .find('textarea[data-testid="interview-question-input"]')
      .setValue('请介绍 Redis 缓存经验')
    await wrapper.find('[data-testid="interview-send-question"]').trigger('click')
    await flushPromises()

    const body = JSON.parse(sseBody) as Record<string, unknown>
    expect(body).toMatchObject({
      sessionId: 200,
      resumeId: 1,
      jobId: 2,
      answerMode: 'PRINCIPLE',
    })

    const bubbles = wrapper.findAll('[data-testid="interview-message"]')
    expect(bubbles).toHaveLength(2)
    expect(bubbles[0].attributes('data-role-label')).toBe('我（面试官）')
    expect(bubbles[1].attributes('data-role-label')).toBe('AI（模拟我）')
    expect(bubbles[1].text()).toContain('我负责支付系统缓存重构。')

    await wrapper.find('[data-testid="interview-finish"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="interview-finished-notice"]').text()).toContain('保存')
    // SAVE 结束后消息仍保留在工作台
    expect(wrapper.findAll('[data-testid="interview-message"]')).toHaveLength(2)
    expect(localStorage.getItem('icp.activeInterview.v1')).toBeNull()
  })

  it('恢复未完成的面试：读取详情 + /next + 历史消息', async () => {
    localStorage.setItem('icp.activeInterview.v1', JSON.stringify({ interviewId: 11 }))
    const createMock = vi.fn()
    installFetch((url, init) => {
      const method = (init?.method ?? 'GET').toUpperCase()
      const base = baseEndpoints(url)
      if (base) return base
      if (method === 'GET' && url.endsWith('/interview/sessions/11')) {
        return json({
          success: true,
          data: {
            ...sessionCandidate(),
            id: 11,
            status: 'ACTIVE',
          },
        })
      }
      if (method === 'POST' && url.endsWith('/next')) {
        return json({
          success: true,
          data: {
            kind: 'QUESTION',
            question: '恢复后的问题',
            turnNo: 1,
            followUpNo: 0,
            followUpLimit: 3,
            finished: false,
            plan: {
              configuredTurns: 2,
              totalTurns: 2,
              items: [
                {
                  turnNo: 1,
                  category: 'MUST',
                  skill: 'Redis',
                  status: 'MATCHED',
                  question: '恢复后的问题',
                  asked: true,
                },
              ],
              notice: null,
            },
          },
        })
      }
      if (url.includes('/chat/sessions/100/messages')) {
        return json({
          success: true,
          data: {
            items: [
              {
                id: 1,
                seq: 1,
                role: 'assistant',
                content: '恢复后的问题',
                status: 'COMPLETED',
              },
            ],
          },
        })
      }
      if (method === 'POST' && url.endsWith('/interview/sessions')) {
        createMock()
        return json({ success: true, data: sessionCandidate() })
      }
      throw new Error(`unexpected ${method} ${url}`)
    })

    const wrapper = await mountView()
    await flushPromises()

    expect(createMock).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="interview-plan"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="interview-plan"]').text()).toContain('恢复后的问题')
    const bubbles = wrapper.findAll('[data-testid="interview-message"]')
    expect(bubbles).toHaveLength(1)
    expect(bubbles[0].attributes('data-role-label')).toBe('AI 面试官')
    expect(localStorage.getItem('icp.activeInterview.v1')).toContain('11')
  })

  it('失效的本地指针会被清理并回到创建表单', async () => {
    localStorage.setItem('icp.activeInterview.v1', JSON.stringify({ interviewId: 12 }))
    installFetch((url, init) => {
      const method = (init?.method ?? 'GET').toUpperCase()
      const base = baseEndpoints(url)
      if (base) return base
      if (method === 'GET' && url.endsWith('/interview/sessions/12')) {
        return json(
          {
            success: false,
            error: { code: 'COMMON_NOT_FOUND', message: '面试会话不存在', details: {} },
            traceId: 't1',
          },
          404,
        )
      }
      throw new Error(`unexpected ${method} ${url}`)
    })

    const wrapper = await mountView()
    await flushPromises()

    expect(wrapper.find('[data-testid="interview-create-form"]').exists()).toBe(true)
    expect(localStorage.getItem('icp.activeInterview.v1')).toBeNull()
  })
})
