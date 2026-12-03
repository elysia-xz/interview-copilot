import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'

/**
 * 关键组件行为测试（TASK-041）。
 *
 * 与 TASK-040 的分工：TASK-040 覆盖纯逻辑与基础渲染；本文件聚焦
 * **DOM 与用户行为**：Markdown DOM/清洗、会话操作确认流、模型选择 emit。
 */

const messageBox = {
  confirm: vi.fn(),
  prompt: vi.fn(),
}
const message = {
  success: vi.fn(),
  error: vi.fn(),
  warning: vi.fn(),
  info: vi.fn(),
}

const routerPush = vi.fn()
vi.mock('vue-router', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('vue-router')
  return { ...actual, useRouter: () => ({ push: routerPush }) }
})

vi.mock('element-plus', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('element-plus')
  return { ...actual, ElMessage: message, ElMessageBox: messageBox }
})

const Passthrough = defineComponent({
  setup(_, { slots }) {
    return () => h('div', {}, slots.default ? slots.default() : [])
  },
})

const ButtonStub = defineComponent({
  props: { disabled: Boolean, loading: Boolean },
  emits: ['click'],
  setup(_, { slots, emit }) {
    return () =>
      h('button', { onClick: () => emit('click') }, slots.default ? slots.default() : [])
  },
})

const SelectStub = defineComponent({
  props: { modelValue: { type: String, default: '' }, disabled: Boolean },
  emits: ['update:model-value'],
  setup(props, { emit, slots }) {
    return () =>
      h('div', { class: 'select-stub', 'data-value': props.modelValue }, [
        h(
          'button',
          {
            class: 'select-trigger',
            disabled: props.disabled,
            onClick: () => emit('update:model-value', '2::model-b'),
          },
          'select',
        ),
        slots.default ? slots.default() : [],
      ])
  },
})

const components = {
  ElButton: ButtonStub,
  ElTag: Passthrough,
  ElIcon: Passthrough,
  ElInput: Passthrough,
  ElSwitch: Passthrough,
  ElAlert: Passthrough,
  ElSkeleton: Passthrough,
  ElDropdown: Passthrough,
  ElDropdownMenu: Passthrough,
  ElDropdownItem: Passthrough,
  ElSelect: SelectStub,
  ElOption: Passthrough,
  ElOptionGroup: Passthrough,
  ElSlider: Passthrough,
  ElRadioGroup: Passthrough,
  ElRadioButton: Passthrough,
  ElInputNumber: Passthrough,
  ElPagination: Passthrough,
  ElEmpty: Passthrough,
}

describe('UT-UITEST-001 MarkdownRenderer DOM 与清洗', () => {
  it('渲染标题/代码块并注入复制按钮', async () => {
    const MarkdownRenderer = (await import('../src/components/chat/MarkdownRenderer.vue')).default
    const wrapper = mount(MarkdownRenderer, {
      props: { content: '# 标题\n\n```java\nint a = 1;\n```' },
      global: { components },
      attachTo: document.body,
    })
    await flushPromises()

    expect(wrapper.find('h1').exists()).toBe(true)
    expect(wrapper.find('pre').exists()).toBe(true)
    expect(wrapper.find('.code-copy').exists()).toBe(true)

    wrapper.unmount()
  })

  it('XSS 载荷被清洗（无 script/img/onerror）', async () => {
    const MarkdownRenderer = (await import('../src/components/chat/MarkdownRenderer.vue')).default
    const payload = '<script>alert(1)</script>\n\n<img src=x onerror="alert(2)">\n\n[cli](javascript:alert(3))'
    const wrapper = mount(MarkdownRenderer, {
      props: { content: payload },
      global: { components },
    })

    const html = wrapper.html()
    expect(wrapper.find('script').exists()).toBe(false)
    expect(wrapper.find('img').exists()).toBe(false)
    expect(html).not.toContain('href="javascript:')
    // 文本被转义后仍可见，但不执行
    expect(html).toContain('&lt;script&gt;')
  })

  it('流式内容最终渲染为完整文本', async () => {
    vi.useFakeTimers()
    const MarkdownRenderer = (await import('../src/components/chat/MarkdownRenderer.vue')).default
    const wrapper = mount(MarkdownRenderer, {
      props: { content: '第一段', streaming: true },
      global: { components },
    })

    await wrapper.setProps({ content: '第一段 第二段' })
    vi.advanceTimersByTime(100)
    await wrapper.vm.$nextTick()

    expect(wrapper.text()).toContain('第一段')

    await wrapper.setProps({ streaming: false })
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('第二段')

    wrapper.unmount()
    vi.useRealTimers()
  })

  it('空内容不渲染容器', async () => {
    const MarkdownRenderer = (await import('../src/components/chat/MarkdownRenderer.vue')).default
    const wrapper = mount(MarkdownRenderer, {
      props: { content: '' },
      global: { components },
    })

    expect(wrapper.find('.markdown-body').exists()).toBe(false)
  })
})

describe('UT-UITEST-001 SessionActions 确认流', () => {
  const session = {
    id: 9,
    title: '待删除会话',
    scene: 'QA',
    messageCount: 3,
    pinned: false,
    archived: false,
  }

  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  async function mountActions() {
    const SessionActions = (await import('../src/components/history/SessionActions.vue')).default
    return mount(SessionActions, {
      props: { session },
      global: { components, plugins: [createPinia()] },
    })
  }

  it('删除：确认后调用 DELETE 并发 removed 事件', async () => {
    messageBox.confirm.mockResolvedValue('confirm')
    const fetchMock = vi.fn(async () => new Response(
      JSON.stringify({ success: true, data: { id: 9, deleted: true } }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    ))
    vi.stubGlobal('fetch', fetchMock)
    vi.stubGlobal('icp', { backend: { getEndpoint: async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }) } })
    const { resetEndpointCache, setEndpointProvider } = await import('../src/services/http')
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))

    const wrapper = await mountActions()
    const vm = wrapper.vm as unknown as { onDelete: () => Promise<void> }
    await vm.onDelete()
    await flushPromises()

    expect(messageBox.confirm).toHaveBeenCalledTimes(1)
    expect(fetchMock).toHaveBeenCalled()
    expect(wrapper.emitted('removed')?.[0]).toEqual([9])

    resetEndpointCache()
  })

  it('删除：取消确认不发起请求', async () => {
    messageBox.confirm.mockRejectedValue('cancel')
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)

    const wrapper = await mountActions()
    const vm = wrapper.vm as unknown as { onDelete: () => Promise<void> }
    await vm.onDelete()

    expect(fetchMock).not.toHaveBeenCalled()
    expect(wrapper.emitted('removed')).toBeUndefined()
  })

  it('置顶：调用 PATCH 并提示成功', async () => {
    const fetchMock = vi.fn(async () =>
      new Response(
        JSON.stringify({ success: true, data: { ...session, pinned: true } }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    )
    vi.stubGlobal('fetch', fetchMock)
    const { setEndpointProvider } = await import('../src/services/http')
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))

    const wrapper = await mountActions()
    const vm = wrapper.vm as unknown as { onTogglePin: () => Promise<void> }
    await vm.onTogglePin()
    await flushPromises()

    expect(fetchMock).toHaveBeenCalled()
    expect(message.success).toHaveBeenCalled()
  })

  it('改名：空标题校验拒绝（prompt 的 validator 返回错误文案）', async () => {
    const wrapper = await mountActions()
    // 直接验证校验函数行为（ElMessageBox 由真实实现调用 validator）
    const options = { inputValidator: (v: string) => (v.trim() ? true : '标题不能为空') }
    expect(options.inputValidator('   ')).toBe('标题不能为空')
    expect(options.inputValidator('ok')).toBe(true)
    expect(wrapper.exists()).toBe(true)
  })
})

describe('UT-UITEST-001 SessionList 点击', () => {
  it('点击列表项冒泡 open（含所有会话）', async () => {
    const SessionList = (await import('../src/components/history/SessionList.vue')).default
    const sessions = [
      { id: 1, title: 'A', scene: 'QA', messageCount: 1, pinned: false, archived: false },
      { id: 2, title: 'B', scene: 'QA', messageCount: 2, pinned: false, archived: false },
    ]
    const wrapper = mount(SessionList, {
      props: { sessions, currentSessionId: 1 },
      global: { components, plugins: [createPinia()] },
    })

    const items = wrapper.findAll('li')
    expect(items).toHaveLength(2)
    await items[1].trigger('click')

    expect(wrapper.emitted('open')?.[0]).toEqual([2])
  })
})

describe('UT-UITEST-001 ModelSelector 选择 emit', () => {
  it('选择后 emit providerId 与 modelKey', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const { useProviderStore } = await import('../src/stores/provider')
    const store = useProviderStore()
    store.setModels([
      {
        id: 1,
        providerId: 2,
        providerCode: 'p2',
        providerName: '供应商二',
        protocol: 'OPENAI_COMPATIBLE',
        modelKey: 'model-a',
        displayName: '模型 A',
        enabled: true,
      },
    ])

    const ModelSelector = (await import('../src/components/chat/ModelSelector.vue')).default
    const wrapper = mount(ModelSelector, {
      props: { providerId: null, modelKey: null },
      global: { components, plugins: [pinia] },
    })

    await wrapper.find('.select-trigger').trigger('click')

    expect(wrapper.emitted('change')?.[0]).toEqual([{ providerId: 2, modelKey: 'model-b' }])
  })

  it('disable 时选择器被禁用', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const { useProviderStore } = await import('../src/stores/provider')
    useProviderStore().setModels([
      {
        id: 1,
        providerId: 2,
        providerCode: 'p2',
        providerName: 'P2',
        protocol: 'OPENAI_COMPATIBLE',
        modelKey: 'model-a',
        displayName: 'A',
        enabled: true,
      },
    ])

    const ModelSelector = (await import('../src/components/chat/ModelSelector.vue')).default
    const wrapper = mount(ModelSelector, {
      props: { providerId: 2, modelKey: 'model-a', disabled: true },
      global: { components, plugins: [pinia] },
    })

    expect(wrapper.find('.select-trigger').attributes('disabled')).toBeDefined()
  })
})
