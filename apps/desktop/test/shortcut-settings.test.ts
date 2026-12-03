import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'

import {
  RECORDING_HINT,
  isModifierOnly,
  toAccelerator,
} from '../src/services/shortcut-recorder'
import { formatAccelerator as sharedFormat } from '@interview-copilot/shared'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'

/**
 * UT-SHORT-002：录制/校验/冲突回滚/恢复默认（TASK-046）。
 */

const elMessage = { success: vi.fn(), error: vi.fn(), warning: vi.fn(), info: vi.fn() }
vi.mock('element-plus', async () => {
  const actual = await vi.importActual<Record<string, unknown>>('element-plus')
  return { ...actual, ElMessage: elMessage }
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

const TagStub = defineComponent({
  setup(_, { slots }) {
    return () => h('span', { class: 'tag' }, slots.default ? slots.default() : [])
  },
})

const components = { ElButton: ButtonStub, ElTag: TagStub, ElInput: defineComponent({ setup: () => () => h('div') }) }

describe('UT-SHORT-002 录制转换', () => {
  it('Ctrl+Shift+Space 转 accelerator', () => {
    expect(toAccelerator({ key: ' ', ctrlKey: true, shiftKey: true })).toBe(
      'CommandOrControl+Shift+Space',
    )
  })

  it('Ctrl+Shift+Enter 转 accelerator', () => {
    expect(toAccelerator({ key: 'Enter', ctrlKey: true, shiftKey: true })).toBe(
      'CommandOrControl+Shift+Enter',
    )
  })

  it('Alt 单独 + 字母', () => {
    expect(toAccelerator({ key: 'k', altKey: true })).toBe('Alt+K')
  })

  it('仅修饰键返回 null（等待主键）', () => {
    expect(toAccelerator({ key: 'Control', ctrlKey: true })).toBeNull()
    expect(toAccelerator({ key: 'Shift', shiftKey: true })).toBeNull()
    expect(isModifierOnly('Alt')).toBe(true)
    expect(isModifierOnly('a')).toBe(false)
  })

  it('特殊符号键映射', () => {
    expect(toAccelerator({ key: '/', ctrlKey: true })).toBe('CommandOrControl+Slash')
    expect(toAccelerator({ key: 'ArrowUp', ctrlKey: true })).toBe('CommandOrControl+Up')
    expect(toAccelerator({ key: 'F5', ctrlKey: true })).toBe('CommandOrControl+F5')
  })

  it('展示格式为 Ctrl/Alt/Shift', () => {
    expect(sharedFormat('CommandOrControl+Shift+Space')).toBe('Ctrl + Shift + Space')
    expect(sharedFormat('')).toBe('（未设置）')
  })
})

describe('UT-SHORT-002 ShortcutSettings 组件', () => {
  const shortcuts: Array<{ action: string; accelerator: string; registered: boolean }> = []

  beforeEach(() => {
    setActivePinia(createPinia())
    shortcuts.length = 0
    shortcuts.push(
      { action: 'toggle_floating', accelerator: 'CommandOrControl+Shift+Space', registered: true },
      { action: 'quick_send', accelerator: 'CommandOrControl+Shift+Enter', registered: false },
    )
    elMessage.success.mockClear()
    elMessage.error.mockClear()
    elMessage.warning.mockClear()
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
    vi.stubGlobal('fetch', vi.fn(async () =>
      new Response(JSON.stringify({ success: true, data: {} }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    ))
    vi.stubGlobal('icp', {
      shortcut: {
        list: async () => ({ items: shortcuts }),
        update: async (payload: { action: string; accelerator: string }) => {
          const target = shortcuts.find((item) => item.action === payload.action)!
          target.accelerator = payload.accelerator
          target.registered = true
          return { ok: true }
        },
      },
    })
  })

  afterEach(() => {
    resetEndpointCache()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  async function mountSettings() {
    const ShortcutSettings = (await import('../src/components/settings/ShortcutSettings.vue')).default
    return mount(ShortcutSettings, {
      global: { components, plugins: [createPinia()] },
      attachTo: document.body,
    })
  }

  it('展示两个动作的快捷键与未生效警告', async () => {
    const wrapper = await mountSettings()
    await flushPromises()

    expect(wrapper.text()).toContain('显示/隐藏悬浮窗')
    expect(wrapper.text()).toContain('Ctrl + Shift + Space')
    expect(wrapper.text()).toContain('未生效')
    expect(wrapper.text()).toContain('可能被系统或其他程序占用')
    wrapper.unmount()
  })

  it('点击修改进入录制态并显示提示', async () => {
    const wrapper = await mountSettings()
    await flushPromises()

    const modifyButton = wrapper
      .findAll('button')
      .find((button) => button.text() === '修改')!
    await modifyButton.trigger('click')

    expect(wrapper.text()).toContain('录制中')
    expect(wrapper.text()).toContain(RECORDING_HINT)
    wrapper.unmount()
  })

  it('录制组合键后保存并持久化设置', async () => {
    const wrapper = await mountSettings()
    await flushPromises()

    await wrapper.findAll('button').find((button) => button.text() === '修改')!.trigger('click')
    window.dispatchEvent(
      new KeyboardEvent('keydown', { key: 'k', ctrlKey: true, shiftKey: true, bubbles: true }),
    )
    await flushPromises()

    expect(elMessage.success).toHaveBeenCalled()
    expect(wrapper.text()).toContain('Ctrl + Shift + K')
    wrapper.unmount()
  })

  it('Esc 取消录制且不变更', async () => {
    const wrapper = await mountSettings()
    await flushPromises()

    await wrapper.findAll('button').find((button) => button.text() === '修改')!.trigger('click')
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await flushPromises()

    expect(wrapper.text()).not.toContain('录制中')
    expect(wrapper.text()).toContain('Ctrl + Shift + Space')
    wrapper.unmount()
  })

  it('单键输入被拒绝且不发起 IPC', async () => {
    const updateSpy = vi.fn(async () => ({ ok: true }))
    vi.stubGlobal('icp', {
      shortcut: { list: async () => ({ items: shortcuts }), update: updateSpy },
    })

    const wrapper = await mountSettings()
    await flushPromises()

    await wrapper.findAll('button').find((button) => button.text() === '修改')!.trigger('click')
    // 无修饰键的字母：toAccelerator 返回 'K'，校验应拒绝
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', bubbles: true }))
    await flushPromises()

    expect(elMessage.warning).toHaveBeenCalled()
    expect(updateSpy).not.toHaveBeenCalled()
    wrapper.unmount()
  })

  it('冲突时提示被占用并回滚显示', async () => {
    vi.stubGlobal('icp', {
      shortcut: {
        list: async () => ({ items: shortcuts }),
        update: async () => ({ ok: false, conflict: 'CommandOrControl+Shift+K' }),
      },
    })

    const wrapper = await mountSettings()
    await flushPromises()

    await wrapper.findAll('button').find((button) => button.text() === '修改')!.trigger('click')
    window.dispatchEvent(
      new KeyboardEvent('keydown', { key: 'k', ctrlKey: true, shiftKey: true, bubbles: true }),
    )
    await flushPromises()

    expect(elMessage.error).toHaveBeenCalled()
    expect(wrapper.text()).toContain('被其他程序占用')
    // 回滚：仍显示原快捷键
    expect(wrapper.text()).toContain('Ctrl + Shift + Space')
    wrapper.unmount()
  })

  it('恢复默认调用 update 并成功', async () => {
    const updateSpy = vi.fn(async () => ({ ok: true }))
    vi.stubGlobal('icp', {
      shortcut: { list: async () => ({ items: shortcuts }), update: updateSpy },
    })

    const wrapper = await mountSettings()
    await flushPromises()

    await wrapper.findAll('button').find((button) => button.text() === '恢复默认')!.trigger('click')
    await flushPromises()

    expect(updateSpy).toHaveBeenCalledWith({
      action: 'toggle_floating',
      accelerator: 'CommandOrControl+Shift+Space',
    })
    wrapper.unmount()
  })
})
