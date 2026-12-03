import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'

/**
 * UT-WIN-003：标题栏按钮与最大化状态同步、状态条分支（TASK-052）。
 */

const ButtonStub = defineComponent({
  props: { disabled: Boolean, loading: Boolean, text: Boolean },
  emits: ['click'],
  setup(props, { slots, emit }) {
    return () =>
      h('button', { disabled: props.disabled, onClick: () => emit('click') }, slots.default?.() ?? [])
  },
})

const components = { ElButton: ButtonStub }

describe('UT-WIN-003 AppTitleBar', () => {
  let maximizeListener: ((payload: { maximized: boolean }) => void) | null = null
  const minimize = vi.fn(async () => ({ ok: true }))
  const maximize = vi.fn(async () => ({ ok: true }))
  const close = vi.fn(async () => ({ ok: true }))
  const isMaximized = vi.fn(async () => ({ maximized: false }))

  beforeEach(() => {
    setActivePinia(createPinia())
    maximizeListener = null
    vi.clearAllMocks()
    vi.stubGlobal('icp', {
      window: {
        minimize,
        maximize,
        close,
        isMaximized,
        onWindowMaximized: (listener: (payload: { maximized: boolean }) => void) => {
          maximizeListener = listener
          return () => {
            maximizeListener = null
          }
        },
      },
    })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  async function mountBar() {
    const AppTitleBar = (await import('../src/components/common/AppTitleBar.vue')).default
    return mount(AppTitleBar, { global: { components } })
  }

  it('常显产品名与「AI 辅助」标识', async () => {
    const wrapper = await mountBar()
    await flushPromises()

    expect(wrapper.text()).toContain('Interview Copilot')
    expect(wrapper.text()).toContain('AI 辅助')
  })

  it('三个窗口按钮分别调用最小化/最大化/关闭', async () => {
    const wrapper = await mountBar()
    await flushPromises()

    const buttons = wrapper.findAll('button')
    expect(buttons).toHaveLength(3)

    await buttons[0].trigger('click')
    await buttons[1].trigger('click')
    await buttons[2].trigger('click')

    expect(minimize).toHaveBeenCalledTimes(1)
    expect(maximize).toHaveBeenCalledTimes(1)
    expect(close).toHaveBeenCalledTimes(1)
  })

  it('挂载时读取初始最大化状态', async () => {
    isMaximized.mockResolvedValueOnce({ maximized: true })
    const wrapper = await mountBar()
    await flushPromises()

    expect(wrapper.find('[data-maximized="true"]').exists()).toBe(true)
    expect(wrapper.find('[data-maximized="true"]').attributes('aria-label')).toBe('还原')
  })

  it('主进程事件驱动最大化状态切换（无轮询）', async () => {
    const wrapper = await mountBar()
    await flushPromises()

    expect(wrapper.find('[data-maximized="false"]').exists()).toBe(true)

    maximizeListener!({ maximized: true })
    await flushPromises()
    expect(wrapper.find('[data-maximized="true"]').exists()).toBe(true)

    maximizeListener!({ maximized: false })
    await flushPromises()
    expect(wrapper.find('[data-maximized="false"]').exists()).toBe(true)
  })

  it('双击标题栏切换最大化', async () => {
    const wrapper = await mountBar()
    await flushPromises()

    await wrapper.find('header').trigger('dblclick')
    expect(maximize).toHaveBeenCalled()
  })

  it('卸载时取消订阅', async () => {
    const wrapper = await mountBar()
    await flushPromises()
    expect(maximizeListener).toBeTruthy()

    wrapper.unmount()
    expect(maximizeListener).toBeNull()
  })

  it('拖拽区与按钮区的 app-region 正确', async () => {
    const wrapper = await mountBar()
    await flushPromises()

    expect(wrapper.find('header').classes()).toContain('icp-drag')
    for (const button of wrapper.findAll('button')) {
      expect(button.classes()).toContain('icp-no-drag')
    }
  })
})

describe('UT-WIN-003 BackendStatusBar', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.stubGlobal('icp', {
      backend: { getEndpoint: async () => ({ status: 'READY', token: 't', apiBase: 'http://x' }) },
      app: { openLogDir: vi.fn(async () => ({ ok: true })) },
    })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  async function mountBar(status: string, message?: string) {
    const { useUiStore } = await import('../src/stores/ui')
    const ui = useUiStore()
    ui.setBackendStatus(status as never, message)
    const BackendStatusBar = (await import('../src/components/common/BackendStatusBar.vue')).default
    return mount(BackendStatusBar, { global: { components } })
  }

  it('READY 时不渲染状态条', async () => {
    const wrapper = await mountBar('READY')
    expect(wrapper.find('.status-bar').exists()).toBe(false)
  })

  it('STARTING 显示启动提示且无重试按钮', async () => {
    const wrapper = await mountBar('STARTING')
    expect(wrapper.text()).toContain('正在启动本地服务')
    expect(wrapper.findAll('button')).toHaveLength(0)
  })

  it('FAILED 显示原因并提供重试与打开日志目录', async () => {
    const wrapper = await mountBar('FAILED', '端口被占用')
    expect(wrapper.text()).toContain('本地服务启动失败')
    expect(wrapper.text()).toContain('端口被占用')

    const buttons = wrapper.findAll('button')
    expect(buttons.map((button) => button.text())).toEqual(['重试', '打开日志目录'])
  })

  it('点击「打开日志目录」调用 IPC', async () => {
    const openLogDir = vi.fn(async () => ({ ok: true }))
    vi.stubGlobal('icp', { app: { openLogDir }, backend: { getEndpoint: async () => ({}) } })

    const wrapper = await mountBar('FAILED', '原因')
    await wrapper.findAll('button')[1].trigger('click')
    await flushPromises()

    expect(openLogDir).toHaveBeenCalledTimes(1)
  })

  it('点击「重试」刷新后端状态', async () => {
    const wrapper = await mountBar('FAILED', '原因')
    await wrapper.findAll('button')[0].trigger('click')
    await flushPromises()

    const { useUiStore } = await import('../src/stores/ui')
    expect(useUiStore().backendStatus).toBe('READY')
  })
})
