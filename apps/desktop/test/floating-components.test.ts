import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, h } from 'vue'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

/**
 * UT-FLOAT-002：悬浮窗子组件（TASK-044）。
 *
 * - `FloatingInput`：Enter 发送、Shift+Enter 换行、空白不可发、流式显示停止、focusInput 行为；
 * - `FloatingMessages`：只展示最近一组问答、状态标记、复制调用剪贴板。
 */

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

const components = { ElButton: ButtonStub }

describe('UT-FLOAT-003 悬浮窗拖拽区（TASK-092）', () => {
  it('工具栏是拖拽区（icp-drag），按钮与输入区是 no-drag；CSS 声明 -webkit-app-region', async () => {
    const FloatingToolbar = (await import('../src/components/floating/FloatingToolbar.vue'))
      .default
    const toolbar = mount(FloatingToolbar, { global: { components } })
    expect(toolbar.element.className).toContain('icp-drag')
    const button = toolbar.find('button')
    expect(button.exists()).toBe(true)
    expect(button.classes()).toContain('icp-no-drag')

    const FloatingInput = (await import('../src/components/floating/FloatingInput.vue')).default
    const input = mount(FloatingInput, { props: { streaming: false }, global: { components } })
    expect(input.classes()).toContain('icp-no-drag')

    const css = readFileSync(join(__dirname, '../src/styles/tailwind.css'), 'utf-8')
    expect(css).toMatch(/\.icp-drag\s*\{[^}]*-webkit-app-region:\s*drag/)
    expect(css).toMatch(/\.icp-no-drag\s*\{[^}]*-webkit-app-region:\s*no-drag/)
    // 真实鼠标拖动为 Windows 人工验收项（自动化不验证系统拖拽）
  })
})

describe('UT-FLOAT-002 FloatingInput', () => {
  async function mountInput(props: { streaming?: boolean; disabled?: boolean } = {}) {
    const FloatingInput = (await import('../src/components/floating/FloatingInput.vue')).default
    return mount(FloatingInput, {
      props,
      global: { components },
      attachTo: document.body,
    })
  }

  it('Enter 发送并清空', async () => {
    const wrapper = await mountInput()
    const textarea = wrapper.find('textarea')
    await textarea.setValue('悬浮问题')
    await textarea.trigger('keydown', { key: 'Enter' })

    expect(wrapper.emitted('send')?.[0]).toEqual(['悬浮问题'])
    expect((textarea.element as HTMLTextAreaElement).value).toBe('')
    wrapper.unmount()
  })

  it('Shift+Enter 不发送', async () => {
    const wrapper = await mountInput()
    const textarea = wrapper.find('textarea')
    await textarea.setValue('a')
    await textarea.trigger('keydown', { key: 'Enter', shiftKey: true })

    expect(wrapper.emitted('send')).toBeUndefined()
    wrapper.unmount()
  })

  it('IME 组合中不发送', async () => {
    const wrapper = await mountInput()
    const textarea = wrapper.find('textarea')
    await textarea.setValue('拼音')
    await textarea.trigger('keydown', { key: 'Enter', isComposing: true })

    expect(wrapper.emitted('send')).toBeUndefined()
    wrapper.unmount()
  })

  it('空白内容不发送', async () => {
    const wrapper = await mountInput()
    const textarea = wrapper.find('textarea')
    await textarea.setValue('   ')
    await textarea.trigger('keydown', { key: 'Enter' })

    expect(wrapper.emitted('send')).toBeUndefined()
    wrapper.unmount()
  })

  it('流式时显示停止按钮并发出 stop', async () => {
    const wrapper = await mountInput({ streaming: true })
    const stop = wrapper.findAll('button').find((button) => button.text() === '停止')

    expect(stop).toBeTruthy()
    await stop!.trigger('click')
    expect(wrapper.emitted('stop')).toHaveLength(1)
    wrapper.unmount()
  })

  it('focusInput 聚焦并全选但不发送', async () => {
    const wrapper = await mountInput()
    const textarea = wrapper.find('textarea')
    await textarea.setValue('待发送内容')

    const vm = wrapper.vm as unknown as { focusInput: () => void }
    vm.focusInput()

    const element = textarea.element as HTMLTextAreaElement
    expect(document.activeElement).toBe(element)
    expect(element.selectionStart).toBe(0)
    expect(element.selectionEnd).toBe('待发送内容'.length)
    expect(wrapper.emitted('send')).toBeUndefined()
    wrapper.unmount()
  })
})

describe('UT-FLOAT-002 FloatingMessages', () => {
  const clipboardWrite = vi.fn(async () => ({ ok: true }))

  beforeEach(() => {
    vi.stubGlobal('icp', { clipboard: { writeText: clipboardWrite } })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  function message(overrides: Record<string, unknown>) {
    return {
      key: `k-${String(overrides.role)}-${String(overrides.content)}`,
      id: 1,
      role: 'assistant' as const,
      content: '',
      reasoning: '',
      status: 'COMPLETED' as const,
      ...overrides,
    }
  }

  async function mountMessages(messages: unknown[]) {
    const FloatingMessages = (await import('../src/components/floating/FloatingMessages.vue')).default
    return mount(FloatingMessages, {
      props: { messages: messages as never },
      global: { components },
    })
  }

  it('空消息显示引导文案', async () => {
    const wrapper = await mountMessages([])
    expect(wrapper.text()).toContain('悬浮窗可直接提问')
  })

  it('只展示最近一组问答', async () => {
    const wrapper = await mountMessages([
      message({ role: 'user', content: '旧问题' }),
      message({ role: 'assistant', content: '旧回答' }),
      message({ role: 'user', content: '新问题' }),
      message({ role: 'assistant', content: '新回答' }),
    ])

    expect(wrapper.text()).toContain('新问题')
    expect(wrapper.text()).toContain('新回答')
    expect(wrapper.text()).not.toContain('旧问题')
  })

  it('已停止状态显示标记', async () => {
    const wrapper = await mountMessages([
      message({ role: 'user', content: 'q' }),
      message({ role: 'assistant', content: '部分', status: 'CANCELLED' }),
    ])

    expect(wrapper.text()).toContain('已停止')
  })

  it('错误码与信息展示', async () => {
    const wrapper = await mountMessages([
      message({ role: 'user', content: 'q' }),
      message({
        role: 'assistant',
        content: '部分',
        status: 'FAILED',
        errorCode: 'AI_PROVIDER_TIMEOUT',
        errorMessage: '超时',
      }),
    ])

    expect(wrapper.text()).toContain('AI_PROVIDER_TIMEOUT')
    expect(wrapper.text()).toContain('超时')
  })

  it('点击复制调用剪贴板并显示已复制', async () => {
    const wrapper = await mountMessages([
      message({ role: 'user', content: 'q' }),
      message({ role: 'assistant', content: '可复制的回答' }),
    ])

    const copyButton = wrapper.findAll('button').find((button) => button.text() === '复制')
    expect(copyButton).toBeTruthy()
    await copyButton!.trigger('click')
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()

    expect(clipboardWrite).toHaveBeenCalledWith('可复制的回答')
    expect(wrapper.text()).toContain('已复制')
  })
})
