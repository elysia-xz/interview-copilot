import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { defineComponent, h } from 'vue'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import type { MatchAnalysis } from '../src/services/match-api'
import type { JobSummary } from '../src/services/job-api'
import type { ProfileFact, ResumeSummary } from '../src/services/profile-api'

/**
 * UT-MATCH-002：匹配矩阵界面（TASK-074）。
 *
 * 用内存假后端驱动 MatchView：读取最近结果、开始匹配、矩阵五状态、点证据展示原文出处、
 * 重新匹配后更新矩阵。真实前后端联调由后端集成测试与 E2E 覆盖。
 */

const message = { success: vi.fn(), warning: vi.fn(), error: vi.fn(), info: vi.fn() }

vi.mock('element-plus', () => ({ ElMessage: message }))

const ElButtonStub = defineComponent({
  props: { disabled: Boolean, loading: Boolean, type: String },
  emits: ['click'],
  setup(props, { slots, emit }) {
    return () =>
      h(
        'button',
        {
          disabled: props.disabled || props.loading,
          onClick: () => emit('click'),
        },
        slots.default ? slots.default() : [],
      )
  },
})

const ElTagStub = defineComponent({
  props: { type: String },
  setup(_props, { slots }) {
    return () => h('span', { class: 'tag' }, slots.default ? slots.default() : [])
  },
})

const stubs = { ElButton: ElButtonStub, ElTag: ElTagStub }

interface Call {
  method: string
  path: string
}

interface FakeBackend {
  resumes: ResumeSummary[]
  jobs: JobSummary[]
  facts: ProfileFact[]
  latest: MatchAnalysis | null
  analyzeResult: MatchAnalysis | null
  calls: Call[]
}

function resume(): ResumeSummary {
  return {
    id: 1,
    title: '测试简历',
    sourceType: 'TEXT',
    parseStatus: 'PARSED',
    active: true,
    createdAt: '2026-12-19T00:00:00.000Z',
    updatedAt: '2026-12-19T00:00:00.000Z',
  }
}

function job(): JobSummary {
  return {
    id: 2,
    title: 'Java 后端',
    active: true,
    parseStatus: 'PARSED',
    createdAt: '2026-12-19T00:00:00.000Z',
    updatedAt: '2026-12-19T00:00:00.000Z',
    requirementCount: 2,
  }
}

function fact(id: number, content: string, excerpt: string, category = 'RESPONSIBILITY'): ProfileFact {
  return {
    id,
    resumeId: 1,
    category,
    content,
    sourceType: 'USER_CONFIRMED',
    confirmStatus: 'CONFIRMED',
    excerpt,
    projectName: '支付网关重构',
  }
}

function analysis(overrides: Partial<MatchAnalysis> = {}): MatchAnalysis {
  return {
    resumeId: 1,
    jobId: 2,
    items: [
      {
        requirementId: 21,
        category: 'MUST',
        skill: 'Redis',
        level: '精通',
        evidenceHint: '精通 Redis',
        status: 'MATCHED',
        factIds: [11],
        gapQuestion: null,
        evidenceScore: 1.0,
      },
      {
        requirementId: 22,
        category: 'NICE',
        skill: 'Kafka',
        level: '熟悉',
        evidenceHint: '熟悉 Kafka 优先',
        status: 'PARTIALLY_MATCHED',
        factIds: [12],
        gapQuestion: '关于「Kafka」，资料中只提到相关技能，缺少具体场景。',
        evidenceScore: 0.5,
      },
    ],
    summary: {
      total: 2,
      matched: 1,
      partiallyMatched: 1,
      notEvidenced: 0,
      needsConfirmation: 0,
      userConfirmedGap: 0,
    },
    focus: [
      {
        requirementId: 21,
        category: 'MUST',
        skill: 'Redis',
        status: 'MATCHED',
        factIds: [11],
        priority: 1,
        priorityLevel: 'HIGH',
        theme: 'Redis',
        reason: '岗位要求「Redis」已有可核对证据，建议准备具体做法、难点与结果。',
        suggestedQuestion: '请结合真实项目说明你在「Redis」上的具体做法、遇到的难点与结果。',
      },
      {
        requirementId: 22,
        category: 'NICE',
        skill: 'Kafka',
        status: 'PARTIALLY_MATCHED',
        factIds: [12],
        priority: 2,
        priorityLevel: 'MEDIUM',
        theme: 'Kafka',
        reason: '岗位要求「Kafka」只有部分证据，面试中可能需要补充具体场景与结果。',
        suggestedQuestion: '关于「Kafka」，资料中只提到相关技能，缺少具体场景。',
      },
    ],
    focusNotice: null,
    ...overrides,
  }
}

function ok(data: unknown): Response {
  return new Response(JSON.stringify({ success: true, data }), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

function errorResponse(status: number, code: string, msg: string): Response {
  return new Response(
    JSON.stringify({ success: false, error: { code, message: msg }, traceId: 't' }),
    { status, headers: { 'Content-Type': 'application/json' } },
  )
}

function installBackend(backend: FakeBackend): void {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string, init?: RequestInit) => {
      const parsed = new URL(url)
      const path = parsed.pathname.replace(/^\/api\/v1/, '')
      const method = (init?.method ?? 'GET').toUpperCase()
      backend.calls.push({ method, path: path + parsed.search })

      if (method === 'GET' && path === '/jobs') {
        return ok({ items: backend.jobs })
      }
      if (method === 'GET' && path === '/profile/resumes') {
        return ok({ items: backend.resumes })
      }
      if (method === 'GET' && /^\/profile\/resumes\/\d+\/facts$/.test(path)) {
        return ok({ items: backend.facts })
      }
      if (method === 'GET' && path === '/matching') {
        if (!backend.latest) {
          return errorResponse(404, 'MATCH_NOT_READY', '尚未生成匹配结果')
        }
        return ok(backend.latest)
      }
      if (method === 'POST' && path === '/matching/analyze') {
        backend.latest = backend.analyzeResult
        return backend.latest
          ? ok(backend.latest)
          : errorResponse(500, 'COMMON_INTERNAL_ERROR', '未配置测试分析结果')
      }
      return errorResponse(404, 'COMMON_NOT_FOUND', `未匹配测试路由 ${method} ${path}`)
    }),
  )
}

function prepare(overrides: Partial<FakeBackend> = {}): FakeBackend {
  setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
  const backend: FakeBackend = {
    resumes: [resume()],
    jobs: [job()],
    facts: [
      fact(11, '负责支付系统缓存重构，使用 Redis 分布式锁解决重复支付问题',
        '负责支付系统缓存重构，使用 Redis 分布式锁'),
      fact(12, '熟悉 Kafka', '熟悉 Kafka', 'TECH_USAGE'),
    ],
    latest: null,
    analyzeResult: null,
    calls: [],
    ...overrides,
  }
  installBackend(backend)
  return backend
}

async function mountMatch() {
  const MatchView = (await import('../src/views/MatchView.vue')).default
  return mount(MatchView, { global: { stubs } })
}

describe('UT-MATCH-002 匹配分析界面（TASK-074）', () => {
  afterEach(() => {
    resetEndpointCache()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
    message.success.mockClear()
    message.warning.mockClear()
    message.error.mockClear()
  })

  it('renders the persisted matrix and shows the original excerpt when evidence is clicked', async () => {
    prepare({ latest: analysis() })
    const wrapper = await mountMatch()
    await flushPromises()

    expect(wrapper.text()).toContain('有证据')
    expect(wrapper.text()).toContain('部分匹配')
    expect(wrapper.find('.match-row[data-requirement-id="21"]').attributes('data-status')).toBe(
      'MATCHED',
    )
    expect(wrapper.find('.match-row[data-requirement-id="22"]').attributes('data-status')).toBe(
      'PARTIALLY_MATCHED',
    )
    expect(wrapper.text()).not.toContain('%')

    const focusSection = wrapper.find('[data-testid="focus-section"]')
    expect(focusSection.text()).toContain('面试重点')
    expect(focusSection.text()).toContain('优先级 1')
    expect(focusSection.text()).toContain('对应岗位要求 #21')
    expect(wrapper.findAll('.focus-item')).toHaveLength(2)

    const chip = wrapper.findAll('.evidence-chip').find((button) => button.text().includes('#11'))
    expect(chip).toBeTruthy()
    await chip!.trigger('click')

    const panel = wrapper.find('.evidence-panel')
    expect(panel.exists()).toBe(true)
    expect(panel.text()).toContain('证据原文')
    expect(panel.text()).toContain('原文出处')
    expect(panel.text()).toContain('负责支付系统缓存重构，使用 Redis 分布式锁')
    wrapper.unmount()
  })

  it('starts matching when no result exists yet', async () => {
    const backend = prepare({ latest: null, analyzeResult: analysis() })
    const wrapper = await mountMatch()
    await flushPromises()

    expect(wrapper.text()).toContain('还没有匹配结果')
    const analyzeButton = wrapper.findAll('button').find((button) => button.text().includes('开始匹配'))
    expect(analyzeButton).toBeTruthy()
    await analyzeButton!.trigger('click')
    await flushPromises()

    expect(backend.calls.some((call) => call.method === 'POST' && call.path === '/matching/analyze')).toBe(
      true,
    )
    expect(wrapper.find('.match-row[data-requirement-id="21"]').attributes('data-status')).toBe(
      'MATCHED',
    )
    expect(wrapper.text()).toContain('有证据')
    wrapper.unmount()
  })

  it('re-matches and updates the matrix after facts change', async () => {
    const backend = prepare({
      latest: analysis(),
      analyzeResult: analysis({
        items: [
          {
            requirementId: 21,
            category: 'MUST',
            skill: 'Redis',
            level: '精通',
            evidenceHint: '精通 Redis',
            status: 'MATCHED',
            factIds: [11],
            gapQuestion: null,
          },
          {
            requirementId: 22,
            category: 'NICE',
            skill: 'Kafka',
            level: '熟悉',
            evidenceHint: '熟悉 Kafka 优先',
            status: 'MATCHED',
            factIds: [13],
            gapQuestion: null,
          },
        ],
        summary: {
          total: 2,
          matched: 2,
          partiallyMatched: 0,
          notEvidenced: 0,
          needsConfirmation: 0,
          userConfirmedGap: 0,
        },
      }),
    })
    backend.facts = [
      ...backend.facts,
      fact(13, '负责 Kafka 消息队列改造，解决订单积压问题',
        '负责 Kafka 消息队列改造，解决订单积压问题', 'TECH_USAGE'),
    ]
    const wrapper = await mountMatch()
    await flushPromises()
    expect(wrapper.find('.match-row[data-requirement-id="22"]').attributes('data-status')).toBe(
      'PARTIALLY_MATCHED',
    )

    const rematchButton = wrapper.findAll('button').find((button) => button.text().includes('重新匹配'))
    expect(rematchButton).toBeTruthy()
    await rematchButton!.trigger('click')
    await flushPromises()

    expect(backend.calls.some((call) => call.method === 'POST' && call.path === '/matching/analyze')).toBe(
      true,
    )
    expect(wrapper.find('.match-row[data-requirement-id="22"]').attributes('data-status')).toBe(
      'MATCHED',
    )
    expect(wrapper.find('.match-row[data-requirement-id="22"]').text()).toContain('查看原文 #13')
    wrapper.unmount()
  })

  it('shows an explicit notice instead of focus items when there is no JD', async () => {
    prepare({
      latest: analysis({
        items: [],
        summary: {
          total: 0,
          matched: 0,
          partiallyMatched: 0,
          notEvidenced: 0,
          needsConfirmation: 0,
          userConfirmedGap: 0,
        },
        focus: [],
        focusNotice: '当前岗位还没有 JD 原文，无法生成面试重点。请先在「岗位 JD」粘贴或上传 JD 并解析要求。',
      }),
    })
    const wrapper = await mountMatch()
    await flushPromises()

    expect(wrapper.find('.focus-notice').text()).toContain('当前岗位还没有 JD 原文')
    expect(wrapper.findAll('.focus-item')).toHaveLength(0)
    expect(wrapper.text()).toContain('没有可匹配的岗位要求')
    wrapper.unmount()
  })
})
