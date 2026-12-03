import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'

/**
 * UT-UI-003：空态/加载态/离线横幅（TASK-055）。
 */

const elMessage = { success: vi.fn(), error: vi.fn(), warning: vi.fn(), info: vi.fn() }
vi.mock('element-plus', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('element-plus')
  return { ...actual, ElMessage: elMessage, ElMessageBox: { confirm: vi.fn(), prompt: vi.fn() } }
})

const ButtonStub = defineComponent({
  props: { disabled: Boolean, loading: Boolean, link: Boolean, plain: Boolean, type: String },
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

const components = { ElButton: ButtonStub, ElAlert: Passthrough, ElSkeleton: Passthrough }

describe('UT-UI-003 EmptyState 三态语义', () => {
  async function mountEmpty(props: Record<string, unknown>) {
    const EmptyState = (await import('../src/components/common/EmptyState.vue')).default
    return mount(EmptyState, {
      props: props as never,
      global: { components },
      slots: { default: () => h('button', { class: 'primary-action' }, '主操作') },
    })
  }

  it('默认 empty 语义并渲染标题/说明/操作', async () => {
    const wrapper = await mountEmpty({ title: '暂无数据', description: '说明文字' })

    expect(wrapper.attributes('data-variant')).toBe('empty')
    expect(wrapper.attributes('role')).toBe('status')
    expect(wrapper.text()).toContain('暂无数据')
    expect(wrapper.text()).toContain('说明文字')
    expect(wrapper.find('.primary-action').exists()).toBe(true)
  })

  it('guide 语义（缺配置，需要用户操作）', async () => {
    const wrapper = await mountEmpty({ title: '尚未配置', variant: 'guide' })
    expect(wrapper.attributes('data-variant')).toBe('guide')
  })

  it('error 语义（加载失败）', async () => {
    const wrapper = await mountEmpty({ title: '加载失败', variant: 'error' })
    expect(wrapper.attributes('data-variant')).toBe('error')
  })

  it('无 description 时不渲染说明段落', async () => {
    const wrapper = await mountEmpty({ title: '仅标题' })
    expect(wrapper.find('.empty-state__description').exists()).toBe(false)
  })

  it('文案不含红线表述', async () => {
    const wrapper = await mountEmpty({
      title: '尚未配置供应商',
      description: '添加供应商并填入 API Key，然后同步模型即可开始提问。',
      variant: 'guide',
    })
    const text = wrapper.text()
    for (const forbidden of ['隐藏使用', '规避监考', '不被发现', '防截屏']) {
      expect(text).not.toContain(forbidden)
    }
  })
})

describe('UT-UI-003 LoadingState 可访问性', () => {
  async function mountLoading(props: Record<string, unknown> = {}) {
    const LoadingState = (await import('../src/components/common/LoadingState.vue')).default
    return mount(LoadingState, { props: props as never, global: { components } })
  }

  it('具备 aria-busy 与 role=status', async () => {
    const wrapper = await mountLoading()
    expect(wrapper.attributes('aria-busy')).toBe('true')
    expect(wrapper.attributes('role')).toBe('status')
    expect(wrapper.attributes('aria-live')).toBe('polite')
  })

  it('默认文案与可自定义文案', async () => {
    expect((await mountLoading()).text()).toContain('加载中…')
    expect((await mountLoading({ label: '正在加载历史会话…' })).text()).toContain(
      '正在加载历史会话…',
    )
  })

  it('rows=0 时不渲染骨架条', async () => {
    const wrapper = await mountLoading({ rows: 0 })
    expect(wrapper.findAll('.loading-state__bar')).toHaveLength(0)
  })
})

describe('UT-UI-003 OfflineBanner 离线横幅', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  async function mountBanner(status: string, message?: string) {
    const { useUiStore } = await import('../src/stores/ui')
    useUiStore().setBackendStatus(status as never, message)
    const OfflineBanner = (await import('../src/components/common/OfflineBanner.vue')).default
    return mount(OfflineBanner, { global: { components } })
  }

  it('READY 时不渲染', async () => {
    const wrapper = await mountBanner('READY')
    expect(wrapper.find('.offline-banner').exists()).toBe(false)
  })

  it('STARTING 时不渲染（用标题栏状态条即可）', async () => {
    const wrapper = await mountBanner('STARTING')
    expect(wrapper.find('.offline-banner').exists()).toBe(false)
  })

  it('FAILED 时显示强提示且说明本地数据暂时不可用', async () => {
    const wrapper = await mountBanner('FAILED', '端口被占用')

    expect(wrapper.attributes('role')).toBe('alert')
    expect(wrapper.text()).toContain('后端服务不可用')
    expect(wrapper.text()).toContain('历史会话、设置与问答暂时无法读写')
    expect(wrapper.findAll('button').map((button) => button.text())).toEqual(['重试', '查看日志'])
  })

  it('STOPPED 也视为不可用', async () => {
    const wrapper = await mountBanner('STOPPED')
    expect(wrapper.find('.offline-banner').exists()).toBe(true)
  })

  it('点击重试后刷新状态（恢复 READY 则横幅消失）', async () => {
    vi.stubGlobal('icp', {
      backend: { getEndpoint: async () => ({ status: 'READY', apiKey: '', apiBase: 'http://x', token: 't' }) },
      app: { openLogDir: async () => ({ ok: true }) },
    })

    const wrapper = await mountBanner('FAILED', '原因')
    await wrapper.findAll('button')[0].trigger('click')
    await flushPromises()

    const { useUiStore } = await import('../src/stores/ui')
    expect(useUiStore().backendStatus).toBe('READY')
    expect(wrapper.find('.offline-banner').exists()).toBe(false)
  })

  it('点击查看日志调用 IPC', async () => {
    const openLogDir = vi.fn(async () => ({ ok: true }))
    vi.stubGlobal('icp', { app: { openLogDir }, backend: { getEndpoint: async () => ({}) } })

    const wrapper = await mountBanner('FAILED')
    await wrapper.findAll('button')[1].trigger('click')
    await flushPromises()

    expect(openLogDir).toHaveBeenCalledTimes(1)
  })
})
