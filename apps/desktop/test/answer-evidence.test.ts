import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import type { ChatMessage } from '../src/composables/useSseChat'

/**
 * UT-EVID-UI-001：证据面板（TASK-080）。
 *
 * 断言回答状态徽标、证据列表、缺口、追问、逐条核查与「本次发送内容」；
 * 纯文本渲染（插值，不执行 HTML）；V0.1 消息不渲染任何证据 UI。
 */
function message(overrides: Partial<ChatMessage> = {}): ChatMessage {
  return {
    key: 'k1',
    id: 2,
    role: 'assistant',
    content: '我负责 Redis 缓存重构。',
    reasoning: '',
    status: 'COMPLETED',
    ...overrides,
  }
}

async function mountPanel(overrides: Partial<ChatMessage> = {}) {
  const AnswerEvidence = (await import('../src/components/chat/AnswerEvidence.vue')).default
  return mount(AnswerEvidence, { props: { message: message(overrides) } })
}

describe('UT-EVID-UI-001 证据面板', () => {
  it('V0.1 消息（无证据字段）不渲染面板', async () => {
    const wrapper = await mountPanel()
    expect(wrapper.find('[data-testid="answer-evidence"]').exists()).toBe(false)
  })

  it('展示回答状态、证据、缺口、追问与逐条核查', async () => {
    const wrapper = await mountPanel({
      answerStatus: 'SUPPORTED',
      evidence: [
        {
          factId: 11,
          content: '负责 Redis 缓存重构',
          excerpt: '负责支付系统缓存重构，使用 Redis 分布式锁',
          projectName: '支付网关重构',
          category: 'RESPONSIBILITY',
          confirmStatus: 'CONFIRMED',
          used: true,
        },
        { factId: 12, content: '熟悉 Kafka', confirmStatus: 'PENDING', used: false },
      ],
      gaps: ['缺量化指标：资料中没有对应的性能数据'],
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
    })

    expect(wrapper.find('[data-testid="answer-status"]').text()).toBe('有证据支持')
    expect(wrapper.find('[data-testid="evidence-list"]').text()).toContain('#11')
    expect(wrapper.find('[data-testid="evidence-list"]').text()).toContain('负责 Redis 缓存重构')
    expect(wrapper.find('[data-testid="evidence-list"]').text()).toContain('已引用')
    expect(wrapper.find('[data-testid="evidence-list"]').text()).toContain('未引用')
    expect(wrapper.find('[data-testid="evidence-list"]').text()).toContain('已确认')
    expect(wrapper.find('[data-testid="evidence-list"]').text()).toContain(
      '负责支付系统缓存重构，使用 Redis 分布式锁',
    )
    expect(wrapper.find('[data-testid="answer-gaps"]').text()).toContain('缺量化指标')
    expect(wrapper.find('[data-testid="answer-followups"]').text()).toContain('如果缓存雪崩怎么办？')
    expect(wrapper.find('[data-testid="answer-claims"]').text()).toContain('逐条核查（1）')
    expect(wrapper.find('[data-testid="answer-claims"]').text()).toContain('已支持')
  })

  it('降级回答展示降级提示且状态为未通过校验', async () => {
    const wrapper = await mountPanel({
      answerStatus: 'UNSUPPORTED',
      degraded: true,
      gaps: ['模型返回的结构化回答无法解析，已按纯文本降级展示（未通过证据校验）'],
    })

    expect(wrapper.find('[data-testid="answer-status"]').text()).toBe('未通过证据校验')
    expect(wrapper.find('[data-testid="answer-degraded"]').text()).toContain('已降级为纯文本')
    expect(wrapper.find('[data-testid="answer-gaps"]').text()).toContain('无法解析')
  })

  it('「本次发送内容」展示模式、个人事实、岗位要求与通用知识指令', async () => {
    const wrapper = await mountPanel({
      answerStatus: 'SUPPORTED',
      sendScope: {
        resumeId: 7,
        jobId: 9,
        answerMode: 'STANDARD',
        facts: [
          { factId: 11, content: '负责 Redis 缓存重构', excerpt: '使用 Redis 分布式锁' },
        ],
        jobRequirements: [
          { requirementId: 21, category: 'MUST', skill: 'Redis', level: '精通' },
        ],
        coverage: { returnedCount: 1, candidateCount: 2, jobRequirementCount: 1, hasEvidence: true },
        generalKnowledgeInstruction: '区3 仅使用模型通用知识；不得表述为用户经历。',
      },
    })

    const scope = wrapper.find('[data-testid="send-scope"]')
    expect(scope.exists()).toBe(true)
    expect(scope.text()).toContain('本次发送内容（1 条事实 /')
    expect(scope.text()).toContain('回答模式：标准')
    expect(scope.text()).toContain('#11 负责 Redis 缓存重构')
    expect(scope.text()).toContain('[MUST] Redis')
    expect(scope.text()).toContain('可用事实 1/2 条')
    expect(scope.text()).toContain('不得表述为用户经历')
  })

  it('证据内容按纯文本渲染，不执行 HTML', async () => {
    const wrapper = await mountPanel({
      answerStatus: 'SUPPORTED',
      evidence: [
        {
          factId: 11,
          content: '<img src=x onerror="alert(1)">',
          confirmStatus: 'CONFIRMED',
          used: true,
        },
      ],
    })

    expect(wrapper.html()).not.toContain('<img')
    expect(wrapper.text()).toContain('<img src=x onerror="alert(1)">')
  })

  it('没有任何事实证据时给出明确空态', async () => {
    const wrapper = await mountPanel({ answerStatus: 'GENERAL_KNOWLEDGE', evidence: [] })
    expect(wrapper.text()).toContain('本次未检索到与问题相关的个人事实证据')
    expect(wrapper.find('[data-testid="answer-status"]').text()).toBe('通用知识')
  })
})
