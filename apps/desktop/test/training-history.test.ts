import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { defineComponent, h } from 'vue'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'

/** UT-TRAIN-UI-001：训练记录与并列对比页面（TASK-090）。 */
vi.mock('element-plus', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('element-plus')
  return {
    ...actual,
    ElMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn(), info: vi.fn() },
  }
})

const ErrorNoticeStub = defineComponent({
  setup() {
    return () => h('div', { class: 'error-stub' })
  },
})

function report(id: number, title: string, empty: boolean) {
  return {
    interviewId: id,
    title,
    userRole: 'CANDIDATE',
    status: 'FINISHED',
    evaluatedTurns: empty ? 0 : 1,
    empty,
    notice: empty ? '本场还没有可评价的回答' : '不计算总分或百分比，不虚构趋势。',
    evaluations: empty
      ? []
      : [
          {
            turnNo: 1,
            dimensions: [
              {
                dimension: 'TECH_DEPTH',
                label: '技术深度',
                score: 2,
                rationale: '回答偏浅',
                quote: '我负责 Redis',
              },
            ],
          },
        ],
    blindSpots: empty
      ? []
      : [{ topic: '技术原理与取舍', dimension: 'TECH_DEPTH', score: 2, evidence: '我负责 Redis', reason: '得分较低' }],
    gaps: [],
    suggestions: empty ? [] : [{ order: 1, topic: '技术原理与取舍', action: '补充原理', reason: '得分较低' }],
    nextRound: empty ? [] : [{ order: 1, topic: 'Redis', reason: '岗位要求' }],
  }
}

describe('UT-TRAIN-UI-001 训练记录页面', () => {
  beforeEach(() => {
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('空列表展示引导文案', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify({ success: true, data: { items: [] } }), { status: 200 })),
    )
    const View = (await import('../src/views/TrainingHistoryView.vue')).default
    const wrapper = mount(View, { global: { components: { ErrorNotice: ErrorNoticeStub } } })
    await flushPromises()
    expect(wrapper.find('[data-testid="training-empty"]').text()).toContain('还没有训练记录')
  })

  it('列表展示角色/评价数；选择两次训练后并列展示报告与“不虚构进步曲线”说明', async () => {
    const calls: string[] = []
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL) => {
        const url = String(input)
        calls.push(url)
        if (url.endsWith('/interview/sessions')) {
          return new Response(
            JSON.stringify({
              success: true,
              data: {
                items: [
                  { interviewId: 12, title: '第二轮', userRole: 'CANDIDATE', status: 'FINISHED', evaluatedTurns: 1, hasReport: true },
                  { interviewId: 11, title: '第一轮', userRole: 'CANDIDATE', status: 'FINISHED', evaluatedTurns: 1, hasReport: true },
                ],
              },
            }),
            { status: 200 },
          )
        }
        if (url.includes('/interview/sessions/compare')) {
          return new Response(
            JSON.stringify({
              success: true,
              data: {
                leftId: 11,
                rightId: 12,
                left: report(11, '第一轮', true),
                right: report(12, '第二轮', false),
                notice: '两场训练仅并列展示各自已保存的评价、盲区与建议；不计算分数差值、不绘制进步曲线，也不推断能力提升。',
              },
            }),
            { status: 200 },
          )
        }
        return new Response(JSON.stringify({ success: true, data: {} }), { status: 200 })
      }),
    )
    const View = (await import('../src/views/TrainingHistoryView.vue')).default
    const wrapper = mount(View, { global: { components: { ErrorNotice: ErrorNoticeStub } } })
    await flushPromises()

    const rows = wrapper.findAll('[data-testid="training-row"]')
    expect(rows).toHaveLength(2)
    expect(rows[0].text()).toContain('第二轮')
    expect(rows[0].text()).toContain('我（候选人）')
    expect(rows[0].find('[data-testid="training-open-report"]').attributes('disabled')).toBeUndefined()
    expect(rows[1].text()).toContain('第一轮')

    await wrapper.find('[data-testid="training-compare"]').trigger('click')
    await flushPromises()
    expect(calls.some((url) => url.includes('/interview/sessions/compare?left=11&right=12'))).toBe(true)
    const comparison = wrapper.find('[data-testid="training-comparison"]')
    expect(comparison.text()).toContain('不绘制进步曲线')
    expect(comparison.find('[data-testid="training-left"]').text()).toContain('本场还没有可评价的回答')
    expect(comparison.find('[data-testid="training-right"]').text()).toContain('技术原理与取舍')
    expect(comparison.find('[data-testid="training-right"]').text()).toContain('补充原理')
    expect(comparison.find('[data-testid="training-right"]').text()).toContain('Redis')
  })
})
