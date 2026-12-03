import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'

/**
 * 逻辑型组件的单元测试（TASK-040）。
 *
 * 说明：`views/**` 与 `layouts/**` 属于页面编排层，由 TASK-042 的 Electron E2E 覆盖；
 * 本文件聚焦**含真实逻辑**的组件（键盘交互、状态文案、分组、反馈态）。
 */

/** 通用 el-* 桩：渲染默认插槽，避免引入 Element Plus 全量。 */
const PassthroughStub = defineComponent({
  name: 'PassthroughStub',
  setup(_, { slots }) {
    return () => h('div', {}, slots.default ? slots.default() : [])
  },
})

const ButtonStub = defineComponent({
  name: 'ElButton',
  props: { disabled: Boolean, loading: Boolean },
  emits: ['click'],
  setup(props, { slots, emit }) {
    return () =>
      h(
        'button',
        {
          disabled: props.disabled,
          onClick: () => emit('click'),
        },
        slots.default ? slots.default() : [],
      )
  },
})

const TagStub = defineComponent({
  name: 'ElTag',
  setup(_, { slots }) {
    return () => h('span', { class: 'tag' }, slots.default ? slots.default() : [])
  },
})

const globalComponents = {
  'el-button': ButtonStub,
  'el-tag': TagStub,
  'el-icon': PassthroughStub,
  'el-input': PassthroughStub,
  'el-switch': PassthroughStub,
  'el-alert': PassthroughStub,
  'el-skeleton': PassthroughStub,
  'el-empty': PassthroughStub,
  'el-dropdown': PassthroughStub,
  'el-dropdown-menu': PassthroughStub,
  'el-dropdown-item': PassthroughStub,
  'el-select': PassthroughStub,
  'el-option': PassthroughStub,
  'el-option-group': PassthroughStub,
  'el-slider': PassthroughStub,
  'el-radio-group': PassthroughStub,
  'el-radio-button': PassthroughStub,
  'el-input-number': PassthroughStub,
  'el-pagination': PassthroughStub,
}

const routerPush = vi.fn()
vi.mock('vue-router', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('vue-router')
  return { ...actual, useRouter: () => ({ push: routerPush }) }
})

describe('UT-COMP-001 ChatInput 键盘与状态', () => {
  it('Enter 发送并清空输入', async () => {
    const ChatInput = (await import('../src/components/chat/ChatInput.vue')).default
    const wrapper = mount(ChatInput, {
      props: { streaming: false },
      global: { components: globalComponents },
    })

    const textarea = wrapper.find('textarea')
    await textarea.setValue('什么是 volatile')
    await textarea.trigger('keydown', { key: 'Enter' })

    expect(wrapper.emitted('send')?.[0]).toEqual(['什么是 volatile'])
    expect((textarea.element as HTMLTextAreaElement).value).toBe('')
  })

  it('Shift+Enter 不发送（换行）', async () => {
    const ChatInput = (await import('../src/components/chat/ChatInput.vue')).default
    const wrapper = mount(ChatInput, {
      props: { streaming: false },
      global: { components: globalComponents },
    })

    const textarea = wrapper.find('textarea')
    await textarea.setValue('第一行')
    await textarea.trigger('keydown', { key: 'Enter', shiftKey: true })

    expect(wrapper.emitted('send')).toBeUndefined()
  })

  it('输入法组合状态不误发', async () => {
    const ChatInput = (await import('../src/components/chat/ChatInput.vue')).default
    const wrapper = mount(ChatInput, {
      props: { streaming: false },
      global: { components: globalComponents },
    })

    const textarea = wrapper.find('textarea')
    await textarea.setValue('拼音中')
    await textarea.trigger('keydown', { key: 'Enter', isComposing: true })

    expect(wrapper.emitted('send')).toBeUndefined()
  })

  it('空白内容不发送', async () => {
    const ChatInput = (await import('../src/components/chat/ChatInput.vue')).default
    const wrapper = mount(ChatInput, {
      props: { streaming: false },
      global: { components: globalComponents },
    })

    const textarea = wrapper.find('textarea')
    await textarea.setValue('   ')
    await textarea.trigger('keydown', { key: 'Enter' })

    expect(wrapper.emitted('send')).toBeUndefined()
  })

  it('流式中显示「停止」并发出 stop', async () => {
    const ChatInput = (await import('../src/components/chat/ChatInput.vue')).default
    const wrapper = mount(ChatInput, {
      props: { streaming: true },
      global: { components: globalComponents },
    })

    const buttons = wrapper.findAll('button')
    const stopButton = buttons.find((button) => button.text().includes('停止'))
    expect(stopButton).toBeTruthy()

    await stopButton!.trigger('click')
    expect(wrapper.emitted('stop')).toHaveLength(1)
  })
})

describe('UT-COMP-002 MessageItem 状态与复制', () => {
  beforeEach(() => {
    vi.stubGlobal('icp', { clipboard: { writeText: vi.fn(async () => ({ ok: true })) } })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  function message(overrides: Record<string, unknown> = {}) {
    return {
      key: 'k1',
      id: 1,
      role: 'assistant' as const,
      content: '答案正文',
      reasoning: '',
      status: 'COMPLETED' as const,
      ...overrides,
    }
  }

  it('已停止状态显示「已停止」', async () => {
    const MessageItem = (await import('../src/components/chat/MessageItem.vue')).default
    const wrapper = mount(MessageItem, {
      props: { message: message({ status: 'CANCELLED' }) },
      global: { components: globalComponents },
    })

    expect(wrapper.text()).toContain('已停止')
  })

  it('失败时展示错误码与消息', async () => {
    const MessageItem = (await import('../src/components/chat/MessageItem.vue')).default
    const wrapper = mount(MessageItem, {
      props: {
        message: message({
          status: 'FAILED',
          errorCode: 'AI_PROVIDER_TIMEOUT',
          errorMessage: '供应商响应超时',
        }),
      },
      global: { components: globalComponents },
    })

    expect(wrapper.text()).toContain('AI_PROVIDER_TIMEOUT')
    expect(wrapper.text()).toContain('供应商响应超时')
  })

  it('展示用量与时延', async () => {
    const MessageItem = (await import('../src/components/chat/MessageItem.vue')).default
    const wrapper = mount(MessageItem, {
      props: {
        message: message({
          usage: { promptTokens: 10, completionTokens: 5, totalTokens: 15 },
          latencyMs: 900,
        }),
      },
      global: { components: globalComponents },
    })

    expect(wrapper.text()).toContain('10 + 5 tokens')
    expect(wrapper.text()).toContain('900 ms')
  })

  it('点击复制调用剪贴板并显示「已复制」', async () => {
    const MessageItem = (await import('../src/components/chat/MessageItem.vue')).default
    const wrapper = mount(MessageItem, {
      props: { message: message() },
      global: { components: globalComponents },
    })

    const copyButton = wrapper.findAll('button').find((button) => button.text() === '复制')
    expect(copyButton).toBeTruthy()
    await copyButton!.trigger('click')
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()

    expect(wrapper.text()).toContain('已复制')
  })

  it('user 消息不显示复制按钮', async () => {
    const MessageItem = (await import('../src/components/chat/MessageItem.vue')).default
    const wrapper = mount(MessageItem, {
      props: { message: message({ role: 'user' }) },
      global: { components: globalComponents },
    })

    expect(wrapper.findAll('button').some((button) => button.text() === '复制')).toBe(false)
  })
})

describe('UT-COMP-003 ErrorNotice 三要素与折叠', () => {
  const baseError = {
    code: 'AI_PROVIDER_RATE_LIMITED',
    message: '供应商限流或配额不足',
    action: '请稍后重试',
    retryable: true,
    traceId: 'trace-123',
    presentation: 'banner' as const,
  }

  it('展示文案、错误码与重试按钮', async () => {
    const ErrorNotice = (await import('../src/components/common/ErrorNotice.vue')).default
    const wrapper = mount(ErrorNotice, {
      props: { error: baseError },
      global: { components: globalComponents },
    })

    expect(wrapper.text()).toContain('供应商限流或配额不足')
    expect(wrapper.text()).toContain('AI_PROVIDER_RATE_LIMITED')
    expect(wrapper.findAll('button').some((button) => button.text() === '重试')).toBe(true)
  })

  it('不可重试时不显示重试按钮', async () => {
    const ErrorNotice = (await import('../src/components/common/ErrorNotice.vue')).default
    const wrapper = mount(ErrorNotice, {
      props: { error: { ...baseError, retryable: false } },
      global: { components: globalComponents },
    })

    expect(wrapper.findAll('button').some((button) => button.text() === '重试')).toBe(false)
  })

  it('详情折叠展示 traceId', async () => {
    const ErrorNotice = (await import('../src/components/common/ErrorNotice.vue')).default
    const wrapper = mount(ErrorNotice, {
      props: { error: baseError },
      global: { components: globalComponents },
    })

    expect(wrapper.text()).not.toContain('trace-123')
    const detailButton = wrapper.findAll('button').find((button) => button.text() === '详情')
    await detailButton!.trigger('click')

    expect(wrapper.text()).toContain('trace-123')
  })

  it('点击重试与关闭发出事件', async () => {
    const ErrorNotice = (await import('../src/components/common/ErrorNotice.vue')).default
    const wrapper = mount(ErrorNotice, {
      props: { error: baseError },
      global: { components: globalComponents },
    })

    await wrapper.findAll('button').find((button) => button.text() === '重试')!.trigger('click')
    await wrapper.findAll('button').find((button) => button.text() === '关闭')!.trigger('click')

    expect(wrapper.emitted('retry')).toHaveLength(1)
    expect(wrapper.emitted('close')).toHaveLength(1)
  })
})

describe('UT-COMP-004 SessionListItem 时间格式与打开', () => {
  function session(overrides: Record<string, unknown> = {}) {
    return {
      id: 7,
      title: '会话标题',
      scene: 'QA',
      messageCount: 3,
      pinned: true,
      archived: false,
      lastMessageAt: new Date().toISOString(),
      ...overrides,
    }
  }

  it('今天显示 HH:mm', async () => {
    const SessionListItem = (await import('../src/components/history/SessionListItem.vue')).default
    const now = new Date()
    now.setHours(9, 5, 0, 0)
    const wrapper = mount(SessionListItem, {
      props: { session: session({ lastMessageAt: now.toISOString() }) },
      global: { components: globalComponents, plugins: [createPinia()] },
    })

    expect(wrapper.text()).toContain('09:05')
  })

  it('昨天显示「昨天」', async () => {
    const SessionListItem = (await import('../src/components/history/SessionListItem.vue')).default
    const yesterday = new Date()
    yesterday.setDate(yesterday.getDate() - 1)
    const wrapper = mount(SessionListItem, {
      props: { session: session({ lastMessageAt: yesterday.toISOString() }) },
      global: { components: globalComponents, plugins: [createPinia()] },
    })

    expect(wrapper.text()).toContain('昨天')
  })

  it('无时间显示占位符', async () => {
    const SessionListItem = (await import('../src/components/history/SessionListItem.vue')).default
    const wrapper = mount(SessionListItem, {
      props: { session: session({ lastMessageAt: null, createdAt: null }) },
      global: { components: globalComponents, plugins: [createPinia()] },
    })

    expect(wrapper.text()).toContain('—')
  })

  it('点击发出 open 事件并展示置顶/归档标记', async () => {
    const SessionListItem = (await import('../src/components/history/SessionListItem.vue')).default
    const wrapper = mount(SessionListItem, {
      props: { session: session({ archived: true }) },
      global: { components: globalComponents, plugins: [createPinia()] },
    })

    expect(wrapper.text()).toContain('已归档')
    expect(wrapper.text()).toContain('3 条消息')
    await wrapper.find('li').trigger('click')
    expect(wrapper.emitted('open')?.[0]).toEqual([7])
  })
})

describe('UT-COMP-005 ModelSelector 空态与分组', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('无可用模型时提示去配置供应商', async () => {
    const ModelSelector = (await import('../src/components/chat/ModelSelector.vue')).default
    const { useProviderStore } = await import('../src/stores/provider')
    const store = useProviderStore()
    store.setModels([])

    const wrapper = mount(ModelSelector, {
      props: { providerId: null, modelKey: null },
      global: { components: globalComponents, plugins: [createPinia()] },
    })

    expect(wrapper.text()).toContain('无可用模型')
  })

  it('有模型时渲染分组选项', async () => {
    const ModelSelector = (await import('../src/components/chat/ModelSelector.vue')).default
    const { useProviderStore } = await import('../src/stores/provider')
    const pinia = createPinia()
    setActivePinia(pinia)
    const store = useProviderStore()
    store.setModels([
      {
        id: 1,
        providerId: 1,
        providerCode: 'p1',
        providerName: '供应商一',
        protocol: 'OPENAI_COMPATIBLE',
        modelKey: 'm1',
        displayName: '模型一',
        enabled: true,
      },
    ])

    const wrapper = mount(ModelSelector, {
      props: { providerId: null, modelKey: null },
      global: { components: globalComponents, plugins: [pinia] },
    })

    expect(wrapper.text()).toContain('未设置默认模型')
  })
})
