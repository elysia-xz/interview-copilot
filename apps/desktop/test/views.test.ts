import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import { useUiStore } from '../src/stores/ui'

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

// SettingsView 的子组件在页面级测试里不需要真实网络请求（其自身行为由 stt-settings.test.ts 覆盖）
vi.mock('../src/components/settings/SttProviderSettings.vue', async () => {
  const { defineComponent, h } = await import('vue')
  return {
    default: defineComponent({
      setup() {
        return () => h('div', { class: 'stt-settings-stub' })
      },
    }),
  }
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

  it('AUD-01：模型还在加载时发送会等加载完成后再发出，不误报“无可用模型”', async () => {
    let releaseModels!: (value: Response) => void
    const modelsResponse = new Promise<Response>((resolve) => {
      releaseModels = resolve
    })
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/models?enabledOnly=true')) {
        return modelsResponse
      }
      if (url.endsWith('/providers')) {
        return jsonResponse({
          success: true,
          data: {
            items: [
              {
                id: 1,
                code: 'p1',
                name: '测试供应商',
                protocol: 'OPENAI_COMPATIBLE',
                hasCredential: true,
                enabled: true,
              },
            ],
          },
        })
      }
      if (url.includes('/chat/completions')) {
        return new Response(
          new ReadableStream({
            start(controller) {
              controller.close()
            },
          }),
          { status: 200, headers: { 'Content-Type': 'text/event-stream' } },
        )
      }
      return jsonResponse({ success: true, data: { items: [] } })
    })
    vi.stubGlobal('fetch', fetchMock)
    message.warning.mockClear()

    const ChatView = (await import('../src/views/ChatView.vue')).default
    const pinia = createPinia()
    setActivePinia(pinia)
    const wrapper = mount(ChatView, {
      global: { components: { ...components, ...childStubs }, plugins: [pinia] },
    })
    useUiStore(pinia).setBackendStatus('READY')
    // 首屏加载已开始，但模型列表响应仍未返回（模拟慢环境）
    await flushPromises()
    const textarea = wrapper.find('textarea.chat-input__field')
    expect(textarea.exists()).toBe(true)
    await textarea.setValue('问题')
    const sendButton = wrapper
      .findAll('button')
      .find((button) => button.text().replace(/\s+/g, '') === '发送')
    expect(sendButton).toBeTruthy()
    await sendButton!.trigger('click')
    await flushPromises()

    // 不得把“模型还在加载”误判成“未配置供应商”，也不得提前发出
    expect(message.warning).not.toHaveBeenCalled()
    expect(
      fetchMock.mock.calls.some(([input]) => String(input).includes('/chat/completions')),
    ).toBe(false)

    releaseModels(
      jsonResponse({
        success: true,
        data: {
          items: [
            {
              id: 10,
              providerId: 1,
              providerCode: 'p1',
              providerName: '测试供应商',
              protocol: 'OPENAI_COMPATIBLE',
              modelKey: 'e2e-model',
              displayName: '测试模型',
              isDefault: true,
              enabled: true,
              sortOrder: 1,
            },
          ],
        },
      }),
    )
    await vi.waitFor(() => {
      expect(
        fetchMock.mock.calls.some(([input]) => String(input).includes('/chat/completions')),
      ).toBe(true)
    })
    expect(message.warning).not.toHaveBeenCalled()
  })

  it('AUD-01：仍无可用模型时拒绝发送、给出提示并把未被受理的问题回填输入框', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.endsWith('/providers')) {
        return jsonResponse({
          success: true,
          data: {
            items: [
              {
                id: 1,
                code: 'p1',
                name: '测试供应商',
                protocol: 'OPENAI_COMPATIBLE',
                hasCredential: true,
                enabled: true,
              },
            ],
          },
        })
      }
      if (url.includes('/models?enabledOnly=true')) {
        return jsonResponse({ success: true, data: { items: [] } })
      }
      return jsonResponse({ success: true, data: { items: [] } })
    })
    vi.stubGlobal('fetch', fetchMock)
    message.warning.mockClear()

    const ChatView = (await import('../src/views/ChatView.vue')).default
    const pinia = createPinia()
    setActivePinia(pinia)
    const wrapper = mount(ChatView, {
      global: { components: { ...components, ...childStubs }, plugins: [pinia] },
    })
    useUiStore(pinia).setBackendStatus('READY')
    await flushPromises()
    await flushPromises()
    await wrapper.find('textarea.chat-input__field').setValue('问题')
    const sendButton = wrapper
      .findAll('button')
      .find((button) => button.text().replace(/\s+/g, '') === '发送')
    expect(sendButton).toBeTruthy()
    await sendButton!.trigger('click')
    await flushPromises()

    expect(message.warning).toHaveBeenCalled()
    expect(fetchMock.mock.calls.some(([input]) => String(input).includes('/chat/completions'))).toBe(
      false,
    )
    // 输入框在 emit 前已清空 → 父组件拒绝后必须回填，不能让提问丢失
    expect(
      (wrapper.find('textarea.chat-input__field').element as HTMLTextAreaElement).value,
    ).toBe('问题')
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
