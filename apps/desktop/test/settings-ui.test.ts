import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'

import { resetEndpointCache, setEndpointProvider } from '../src/services/http'

/**
 * UT-SETUI-001：悬浮窗/托盘设置即时预览与关于页展示（TASK-050）。
 */

const elMessage = { success: vi.fn(), error: vi.fn(), warning: vi.fn(), info: vi.fn() }
vi.mock('element-plus', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('element-plus')
  return { ...actual, ElMessage: elMessage, ElMessageBox: { confirm: vi.fn(), prompt: vi.fn() } }
})

const ButtonStub = defineComponent({
  props: { disabled: Boolean, loading: Boolean },
  emits: ['click'],
  setup(props, { slots, emit }) {
    return () =>
      h('button', { disabled: props.disabled, onClick: () => emit('click') }, slots.default?.() ?? [])
  },
})

const Passthrough = defineComponent({
  setup(_, { slots }) {
    return () => h('div', {}, slots.default?.() ?? [])
  },
})

const SwitchStub = defineComponent({
  props: { modelValue: Boolean },
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    return () =>
      h('button', {
        class: 'switch',
        'data-checked': String(props.modelValue),
        onClick: () => emit('update:modelValue', !props.modelValue),
      })
  },
})

const SliderStub = defineComponent({
  props: { modelValue: Number, min: Number, max: Number },
  emits: ['update:modelValue'],
  setup(props, { emit }) {
    return () =>
      h('input', {
        class: 'slider',
        type: 'range',
        value: props.modelValue,
        min: props.min,
        max: props.max,
        onInput: (event: Event) =>
          emit('update:modelValue', Number((event.target as HTMLInputElement).value)),
      })
  },
})

const components = {
  ElButton: ButtonStub,
  ElTag: Passthrough,
  ElInput: Passthrough,
  ElSwitch: SwitchStub,
  ElSlider: SliderStub,
  ElRadioGroup: Passthrough,
  ElRadioButton: Passthrough,
  ElInputNumber: Passthrough,
}

describe('UT-SETUI-001 悬浮窗设置即时预览', () => {
  const setOpacity = vi.fn(async () => ({ ok: true, opacity: 0.8 }))
  const setAlwaysOnTop = vi.fn(async () => ({ ok: true, enabled: true }))
  const setIgnoreMouseEvents = vi.fn(async () => ({
    ok: true,
    ignore: true,
    applied: true,
    target: 'floating',
  }))

  beforeEach(() => {
    setActivePinia(createPinia())
    setOpacity.mockClear()
    setAlwaysOnTop.mockClear()
    setIgnoreMouseEvents.mockClear()
    setIgnoreMouseEvents.mockImplementation(async () => ({
      ok: true,
      ignore: true,
      applied: true,
      target: 'floating',
    }))
    vi.stubGlobal('icp', { window: { setOpacity, setAlwaysOnTop, setIgnoreMouseEvents } })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  async function mountFloating() {
    const FloatingSettings = (await import('../src/components/settings/FloatingSettings.vue')).default
    return mount(FloatingSettings, { global: { components } })
  }

  it('调整滑块立即调用 setOpacity（含契约字段 opacity）', async () => {
    const wrapper = await mountFloating()
    await wrapper.find('.slider').setValue('0.8')
    await flushPromises()

    expect(setOpacity).toHaveBeenCalledWith({ opacity: 0.8 })
  })

  it('滑块越界被 clamp 到 0.6–1.0', async () => {
    const wrapper = await mountFloating()
    await wrapper.find('.slider').setValue('0.2')
    await flushPromises()

    const calls = setOpacity.mock.calls as unknown as Array<[{ opacity: number }]>
    expect(calls[0][0].opacity).toBe(0.6)
  })

  it('切换置顶立即调用 setAlwaysOnTop（含契约字段 enabled）', async () => {
    const wrapper = await mountFloating()
    await wrapper.find('.switch').trigger('click')
    await flushPromises()

    // 默认值为 true（置顶开），点击后变 false\n    expect(setAlwaysOnTop).toHaveBeenCalledWith({ enabled: false })
  })

  it('IPC 失败时提示但不抛错', async () => {
    setOpacity.mockRejectedValueOnce(new Error('no window'))
    const wrapper = await mountFloating()
    await wrapper.find('.slider').setValue('0.9')
    await flushPromises()

    expect(elMessage.warning).toHaveBeenCalled()
  })

  it('TASK-092：切换点击穿透调用 setIgnoreMouseEvents 并支持恢复', async () => {
    const wrapper = await mountFloating()
    const toggle = wrapper.find('[data-testid="floating-ignore-mouse-switch"]')
    expect(toggle.exists()).toBe(true)

    await toggle.trigger('click')
    await flushPromises()
    expect(setIgnoreMouseEvents).toHaveBeenLastCalledWith({ ignore: true })

    await toggle.trigger('click')
    await flushPromises()
    expect(setIgnoreMouseEvents).toHaveBeenLastCalledWith({ ignore: false })
    // 不持久化为设置项（仅本次运行状态）
    expect(Object.keys(window.localStorage)).toEqual([])
  })

  it('TASK-092：点击穿透 IPC 返回 applied:false 时提示悬浮窗尚未打开', async () => {
    setIgnoreMouseEvents.mockResolvedValueOnce({
      ok: true,
      ignore: true,
      applied: false,
      target: 'floating',
    } as never)
    const wrapper = await mountFloating()
    await wrapper.find('[data-testid="floating-ignore-mouse-switch"]').trigger('click')
    await flushPromises()
    expect(elMessage.info).toHaveBeenCalledWith(
      '悬浮窗尚未打开：点击穿透将在悬浮窗创建时生效',
    )
  })
})

describe('UT-SETUI-001 托盘与隐私设置', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.stubGlobal('icp', {})
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  async function mountTray() {
    const TraySettings = (await import('../src/components/settings/TraySettings.vue')).default
    return mount(TraySettings, { global: { components } })
  }

  it('托盘开关写入设置并提示需重启', async () => {
    const wrapper = await mountTray()
    const { useSettingsStore } = await import('../src/stores/settings')
    const settings = useSettingsStore()

    expect(wrapper.text()).toContain('需重启应用生效')
    await wrapper.findAll('.switch')[0].trigger('click')

    expect(settings.getBoolean('tray.enabled')).toBe(false)
  })

  it('隐私开关默认关闭且含后果说明', async () => {
    const wrapper = await mountTray()
    const { useSettingsStore } = await import('../src/stores/settings')

    expect(useSettingsStore().getBoolean('privacy.logPromptContent')).toBe(false)
    expect(wrapper.text()).toContain('可能泄露面试题目或个人信息')
    expect(wrapper.text()).toContain('回答内容与 API Key 始终不会写入日志')
  })
})

describe('UT-SETUI-001 关于页', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
    vi.stubGlobal('icp', {
      app: {
        getInfo: async () => ({
          version: '0.1.0',
          platform: 'win32',
          dataDir: 'C:\\Users\\u\\AppData\\Roaming\\InterviewCopilot',
          logDir: 'C:\\Users\\u\\AppData\\Roaming\\InterviewCopilot\\logs',
          versions: { electron: '45.5.0', chrome: '140.0.0.0', node: '22.0.0' },
          isDev: false,
        }),
      },
    })
  })

  afterEach(() => {
    resetEndpointCache()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('展示版本、运行时版本与平台', async () => {
    const AboutView = (await import('../src/views/AboutView.vue')).default
    const wrapper = mount(AboutView, { global: { components } })
    await flushPromises()

    expect(wrapper.text()).toContain('0.1.0')
    expect(wrapper.text()).toContain('45.5.0')
    expect(wrapper.text()).toContain('140.0.0.0')
    expect(wrapper.text()).toContain('22.0.0')
    expect(wrapper.text()).toContain('win32')
  })

  it('展示数据目录与日志目录', async () => {
    const AboutView = (await import('../src/views/AboutView.vue')).default
    const wrapper = mount(AboutView, { global: { components } })
    await flushPromises()

    expect(wrapper.text()).toContain('InterviewCopilot')
    expect(wrapper.text()).toContain('logs')
    expect(wrapper.text()).toContain('interview-copilot.db')
  })

  it('含 R-01–R-06 红线摘要且不含反监考能力描述', async () => {
    const AboutView = (await import('../src/views/AboutView.vue')).default
    const wrapper = mount(AboutView, { global: { components } })
    await flushPromises()

    for (const id of ['R-01', 'R-02', 'R-03', 'R-04', 'R-05', 'R-06']) {
      expect(wrapper.text()).toContain(id)
    }
    expect(wrapper.text()).toContain('不实现隐蔽作弊')
    expect(wrapper.text()).toContain('不伪装窗口')
    // 只出现"不..."的否定表述，不出现"提供隐藏能力"类描述
    expect(wrapper.text()).not.toContain('隐藏窗口')
    expect(wrapper.text()).not.toContain('规避检测的能力')
  })

  it('含卸载不删数据的说明', async () => {
    const AboutView = (await import('../src/views/AboutView.vue')).default
    const wrapper = mount(AboutView, { global: { components } })
    await flushPromises()

    expect(wrapper.text()).toContain('不会')
    expect(wrapper.text()).toContain('删除')
  })
})
