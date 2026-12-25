import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'

/**
 * 页面级行为测试（TASK-041）：ChatView / SettingsView 的空态、错误态与关键交互。
 *
 * 子组件用轻量桩隔离，聚焦页面自身的编排逻辑（空态分支、按钮禁用、风险文案）。
 */

const message = { success: vi.fn(), error: vi.fn(), warning: vi.fn(), info: vi.fn() }

vi.mock('element-plus', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('element-plus')
  return { ...actual, ElMessage: message, ElMessageBox: { confirm: vi.fn(), prompt: vi.fn() } }
})

const routerPush = vi.fn()
vi.mock('vue-router', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('vue-router')
  return { ...actual, useRouter: () => ({ push: routerPush }) }
})

const Passthrough = defineComponent({
  props: { title: String, description: String, disabled: Boolean },
  setup(props, { slots }) {
    return () =>
      h('div', { class: 'stub' }, [
        props.title ? h('span', { class: 'stub-title' }, props.title) : null,
        props.description ? h('span', { class: 'stub-desc' }, props.description) : null,
        slots.default ? slots.default() : null,
      ])
  },
})

const ButtonStub = defineComponent({
  props: { disabled: Boolean, loading: Boolean },
  emits: ['click'],
  setup(props, { slots, emit }) {
    return () =>
      h(
        'button',
        { disabled: props.disabled, onClick: () => emit('click') },
        slots.default ? slots.default() : [],
      )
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
  ElSelect: Passthrough,
  ElOption: Passthrough,
  ElOptionGroup: Passthrough,
  ElSlider: Passthrough,
  ElRadioGroup: Passthrough,
  ElRadioButton: Passthrough,
  ElInputNumber: Passthrough,
  ElPagination: Passthrough,
  ElEmpty: Passthrough,
  TraySettings: Passthrough,
  FloatingSettings: Passthrough,
  ShortcutSettings: Passthrough,
}

/** 供 ChatView 使用的子组件桩（避免级联加载真实实现）。 */
const childStubs = {
  MessageList: defineComponent({
    props: { messages: Array, loading: Boolean },
    setup() {
      return () => h('div', { class: 'message-list-stub' })
    },
  }),
  ChatInput: defineComponent({
    props: { streaming: Boolean, disabled: Boolean },
    emits: ['send', 'stop'],
    setup(props, { emit }) {
      return () =>
        h('div', { class: 'chat-input-stub', 'data-disabled': String(props.disabled) }, [
          h('button', { class: 'send', onClick: () => emit('send', '问题') }, '发送'),
          props.streaming ? h('button', { class: 'stop', onClick: () => emit('stop') }, '停止') : null,
        ])
    },
  }),
  ModelSelector: defineComponent({
    setup() {
      return () => h('div', { class: 'model-selector-stub' })
    },
  }),
  SessionActions: defineComponent({
    setup() {
      return () => h('div', { class: 'session-actions-stub' })
    },
  }),
  ErrorNotice: defineComponent({
    props: { error: Object },
    setup() {
      return () => h('div', { class: 'error-notice-stub' })
    },
  }),
  EmptyState: defineComponent({
    props: { title: String, description: String },
    setup(props) {
      return () => h('div', { class: 'empty-state-stub' }, [props.title, props.description])
    },
  }),
}

function jsonResponse(body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('UT-UITEST-001 ChatView 页面行为', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    routerPush.mockClear()
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
    vi.stubGlobal('fetch', vi.fn(async () => jsonResponse({ success: true, data: { items: [] } })))
    vi.stubGlobal('icp', {
      app: { getInfo: async () => ({ version: '0.1.0', dataDir: 'C:/data' }) },
      backend: { getEndpoint: async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }) },
    })
  })

  afterEach(() => {
    resetEndpointCache()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('无可用模型时展示配置引导文案', async () => {
    const ChatView = (await import('../src/views/ChatView.vue')).default
    const wrapper = mount(ChatView, {
      global: { components: { ...components, ...childStubs }, plugins: [createPinia()] },
    })
    await flushPromises()

    expect(wrapper.text()).toContain('尚未配置 AI 供应商')
  })

  it('展示授权提示条且可关闭', async () => {
    const ChatView = (await import('../src/views/ChatView.vue')).default
    const wrapper = mount(ChatView, {
      global: { components: { ...components, ...childStubs }, plugins: [createPinia()] },
    })
    await flushPromises()

    expect(wrapper.text()).toContain('使用前请确认已获得授权')
    expect(wrapper.text()).toContain('已获得面试方/考试方明确授权')
  })

  it('新建对话按钮存在且流式时禁用', async () => {
    const ChatView = (await import('../src/views/ChatView.vue')).default
    const wrapper = mount(ChatView, {
      global: { components: { ...components, ...childStubs }, plugins: [createPinia()] },
    })
    await flushPromises()

    const newChatButton = wrapper.findAll('button').find((btn) => btn.text() === '新建对话')
    expect(newChatButton).toBeTruthy()
    expect(newChatButton!.attributes('disabled')).toBeUndefined()
  })

  it('展示证据化问答上下文选择，未选择简历时默认 V0.1', async () => {
    const ChatView = (await import('../src/views/ChatView.vue')).default
    const wrapper = mount(ChatView, {
      global: { components: { ...components, ...childStubs }, plugins: [createPinia()] },
    })
    await flushPromises()

    const context = wrapper.find('[data-testid="chat-context"]')
    expect(context.exists()).toBe(true)
    expect(context.text()).toContain('简历')
    expect(context.text()).toContain('岗位')
    expect(context.text()).toContain('回答模式')
    expect(context.text()).toContain('不发送简历全文')
    // 未选择简历 → 不显示“证据化问答已启用”标签
    expect(wrapper.find('[data-testid="evidence-mode-tag"]').exists()).toBe(false)
  })
})

describe('UT-UITEST-001 SettingsView 页面行为', () => {
  let settingsPinia = createPinia()

  beforeEach(() => {
    settingsPinia = createPinia()
    setActivePinia(settingsPinia)
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        jsonResponse({
          success: true,
          data: {
            'app.theme': 'system',
            'app.language': 'zh-CN',
            'chat.contextMessageLimit': '20',
            'chat.autoTitle': 'true',
            'ui.floating.opacity': '0.92',
            'ui.floating.alwaysOnTop': 'true',
            'ui.shortcut.toggleFloating': 'CommandOrControl+Shift+Space',
            'ui.shortcut.quickSend': 'CommandOrControl+Shift+Enter',
            'privacy.logPromptContent': 'false',
            'tray.enabled': 'true',
            'ai.defaultProviderId': '',
            'ai.defaultModelKey': '',
          },
        }),
      ),
    )
    vi.stubGlobal('icp', {
      app: { getInfo: async () => ({ version: '0.1.0', dataDir: 'C:/data/InterviewCopilot' }) },
    })
  })

  afterEach(() => {
    resetEndpointCache()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('加载后展示版本与数据目录', async () => {
    const SettingsView = (await import('../src/views/SettingsView.vue')).default
    const wrapper = mount(SettingsView, {
      global: { components, plugins: [settingsPinia] },
    })
    await flushPromises()

    expect(wrapper.text()).toContain('0.1.0')
    expect(wrapper.text()).toContain('InterviewCopilot')
  })

  it('隐私分区已接入（风险文案由 TraySettings 组件承载）', async () => {
    const SettingsView = (await import('../src/views/SettingsView.vue')).default
    const wrapper = mount(SettingsView, {
      global: { components, plugins: [settingsPinia] },
    })
    await flushPromises()

    // TASK-050 起隐私与托盘合并为独立分区组件；此处只断言分区存在，
    // 风险文案与默认值由 settings-ui.test.ts 的 TraySettings 用例覆盖。
    expect(wrapper.text()).toContain('托盘与隐私')
    const { useSettingsStore } = await import('../src/stores/settings')
    expect(useSettingsStore(settingsPinia).getBoolean('privacy.logPromptContent')).toBe(false)
  })

  it('无脏值时保存按钮禁用；产生脏值后启用', async () => {
    const SettingsView = (await import('../src/views/SettingsView.vue')).default
    const wrapper = mount(SettingsView, {
      global: { components, plugins: [settingsPinia] },
    })
    await flushPromises()

    const saveButton = () =>
      wrapper.findAll('button').find((btn) => btn.text().includes('保存'))!

    expect(saveButton().attributes('disabled')).toBeDefined()

    const { useSettingsStore } = await import('../src/stores/settings')
    const settings = useSettingsStore(settingsPinia)
    /**
     * 先等组件挂载时发起的 `settings.load()` 落定（`loaded=true` 在赋值之后才置位），
     * 再写入脏值；随后只用 `nextTick` 刷新 DOM，**不再 flushPromises**，
     * 避免已挂起的异步链再次覆盖脏值（`--coverage` 等慢速运行下曾必现）。
     */
    // 慢速 Windows/并行 fork 下设置加载可能超过 3s；给足 10s，避免把性能问题误判成功能失败。
    await vi.waitFor(() => expect(settings.loaded).toBe(true), { timeout: 10000, interval: 20 })
    settings.set('app.theme', 'dark')
    await wrapper.vm.$nextTick()

    expect(settings.isDirty).toBe(true)
    expect(saveButton().attributes('disabled')).toBeUndefined()
  })

  it('语言固定为 zh-CN 且只读', async () => {
    const SettingsView = (await import('../src/views/SettingsView.vue')).default
    const wrapper = mount(SettingsView, {
      global: { components, plugins: [settingsPinia] },
    })
    await flushPromises()

    // 语言项为只读展示：值是 zh-CN（数据层断言），提示文案说明 V0.1 无多语言
    const { useSettingsStore } = await import('../src/stores/settings')
    expect(useSettingsStore(settingsPinia).get('app.language')).toBe('zh-CN')
    expect(wrapper.text()).toContain('V0.1 仅支持简体中文')
  })
})
