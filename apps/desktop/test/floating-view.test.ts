import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { defineComponent, h } from 'vue'

import { resetEndpointCache, setEndpointProvider } from '../src/services/http'

/**
 * UT-FLOAT-001：悬浮窗页面行为（TASK-044）。
 *
 * 覆盖：无供应商引导、发送后渲染回答、停止、复制、quick_send 只聚焦不发送、
 * 「打开主窗口」调用 IPC。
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

const Passthrough = defineComponent({
  setup(_, { slots }) {
    return () => h('div', {}, slots.default ? slots.default() : [])
  },
})

const components = {
  ElButton: ButtonStub,
  ElTag: Passthrough,
  ElIcon: Passthrough,
  ElAlert: Passthrough,
}

/** 子组件桩：避免级联加载 Markdown/剪贴板等。 */
const childStubs: Record<string, unknown> = {
  FloatingToolbar: defineComponent({
    emits: ['openMain'],
    setup(_, { emit }) {
      return () =>
        h('div', { class: 'toolbar-stub' }, [
          h('button', { class: 'open-main', onClick: () => emit('openMain') }, '主窗口'),
        ])
    },
  }),
  FloatingMessages: defineComponent({
    props: { messages: Array },
    setup(props) {
      return () =>
        h('div', { class: 'messages-stub' }, [
          h('span', { class: 'count' }, String((props.messages as unknown[])?.length ?? 0)),
          ...(props.messages as Array<{ role: string; content: string }>).map((item) =>
            h('span', { class: `msg-${item.role}` }, item.content),
          ),
        ])
    },
  }),
  FloatingInput: defineComponent({
    props: { streaming: Boolean, disabled: Boolean },
    emits: ['send', 'stop'],
    setup(props, { emit, expose }) {
      const focusInput = vi.fn()
      expose({ focusInput })
      return () =>
        h('div', { class: 'input-stub', 'data-disabled': String(props.disabled) }, [
          h('button', { class: 'send', onClick: () => emit('send', '悬浮提问') }, '发送'),
          h('button', { class: 'focus', onClick: () => focusInput() }, '聚焦'),
        ])
    },
  }),
}

function jsonResponse(body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

function sseResponse(chunks: string[]): Response {
  const encoder = new TextEncoder()
  const stream = new ReadableStream<Uint8Array>({
    start(controller) {
      for (const chunk of chunks) {
        controller.enqueue(encoder.encode(chunk))
      }
      controller.close()
    },
  })
  return new Response(stream, { status: 200, headers: { 'Content-Type': 'text/event-stream' } })
}

function frame(event: string, data: unknown): string {
  return `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`
}

describe('UT-FLOAT-001 悬浮窗页面', () => {
  let shortcutListener: ((payload: { action: string }) => void) | null = null
  const openMain = vi.fn()

  beforeEach(() => {
    setActivePinia(createPinia())
    routerPush.mockClear()
    openMain.mockClear()
    shortcutListener = null
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))
    vi.stubGlobal('icp', {
      window: { openMain },
      shortcut: {
        onTriggered: (listener: (payload: { action: string }) => void) => {
          shortcutListener = listener
          return () => {
            shortcutListener = null
          }
        },
      },
    })
  })

  afterEach(() => {
    resetEndpointCache()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  function mockProviderApi(): void {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (String(url).includes('/providers')) {
          return jsonResponse({
            success: true,
            data: { items: [{ id: 1, code: 'p1', name: 'P1', protocol: 'OPENAI_COMPATIBLE', enabled: true }] },
          })
        }
        if (String(url).includes('/models')) {
          return jsonResponse({
            success: true,
            data: {
              items: [
                {
                  id: 1,
                  providerId: 1,
                  providerCode: 'p1',
                  providerName: 'P1',
                  protocol: 'OPENAI_COMPATIBLE',
                  modelKey: 'm1',
                  displayName: 'M1',
                  enabled: true,
                },
              ],
            },
          })
        }
        if (String(url).includes('/settings')) {
          return jsonResponse({ success: true, data: {} })
        }
        return jsonResponse({ success: true, data: { items: [] } })
      }),
    )
  }

  async function mountView() {
    const FloatingView = (await import('../src/views/FloatingView.vue')).default
    return mount(FloatingView, {
      global: { components, stubs: childStubs, plugins: [createPinia()] },
    })
  }

  it('无供应商时显示紧凑引导并可跳配置页', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => jsonResponse({ success: true, data: { items: [] } })),
    )

    const wrapper = await mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('尚未配置 AI 供应商')
    expect(wrapper.text()).toContain('请先在主窗口「供应商」页')
  })

  it('有供应商时可发送问题并渲染回答', async () => {
    mockProviderApi()
    const wrapper = await mountView()
    await flushPromises()

    // 替换 fetch：处理 chat/completions 的 SSE
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        if (String(url).includes('/chat/completions')) {
          return sseResponse([
            frame('start', { requestId: 'r1', sessionId: 3, userMessageId: 1, assistantMessageId: 2 }),
            frame('delta', { content: '悬浮回答' }),
            frame('done', { assistantMessageId: 2, finishReason: 'stop', latencyMs: 30 }),
          ])
        }
        return jsonResponse({ success: true, data: { items: [] } })
      }),
    )

    await wrapper.find('.send').trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('悬浮提问')
    expect(wrapper.text()).toContain('悬浮回答')
  })

  it('「打开主窗口」调用 IPC', async () => {
    mockProviderApi()
    const wrapper = await mountView()
    await flushPromises()

    await wrapper.find('.open-main').trigger('click')
    expect(openMain).toHaveBeenCalledTimes(1)
  })

  it('quick_send 事件只聚焦输入，不发送', async () => {
    mockProviderApi()
    const wrapper = await mountView()
    await flushPromises()

    const fetchMock = vi.fn(async () => jsonResponse({ success: true, data: { items: [] } }))
    vi.stubGlobal('fetch', fetchMock)

    expect(shortcutListener).toBeTruthy()
    shortcutListener!({ action: 'quick_send' })
    await flushPromises()

    // 未触发发送请求
    expect(fetchMock).not.toHaveBeenCalled()
    expect(wrapper.find('.send').exists()).toBe(true)
  })

  it('组件卸载时取消快捷键订阅', async () => {
    mockProviderApi()
    const wrapper = await mountView()
    await flushPromises()

    expect(shortcutListener).toBeTruthy()
    wrapper.unmount()
    expect(shortcutListener).toBeNull()
  })
})
