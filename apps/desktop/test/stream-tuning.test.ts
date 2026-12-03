import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { defineComponent, h } from 'vue'

import {
  AUTO_SCROLL_BOTTOM_THRESHOLD_PX,
  MARKDOWN_RENDER_THROTTLE_MS,
  STREAM_FLUSH_CHARS,
  STREAM_FLUSH_INTERVAL_MS,
  STREAM_GENERATING_LABEL,
  STREAM_PENDING_LABEL,
} from '@interview-copilot/shared'

/**
 * UT-STREAM-001：流式渲染参数集中化与推理折叠（TASK-053）。
 */

const ButtonStub = defineComponent({
  props: { disabled: Boolean, loading: Boolean, link: Boolean },
  emits: ['click'],
  setup(props, { slots, emit }) {
    return () =>
      h('button', { disabled: props.disabled, onClick: () => emit('click') }, slots.default?.() ?? [])
  },
})

const MarkdownStub = defineComponent({
  props: { content: String, streaming: Boolean },
  setup(props) {
    return () => h('div', { class: 'markdown-stub' }, props.content ?? '')
  },
})

describe('UT-STREAM-001 常量集中化', () => {
  it('共享常量取值符合基线（24 字符 / 50 ms / 80 ms / 48 px）', () => {
    expect(STREAM_FLUSH_CHARS).toBe(24)
    expect(STREAM_FLUSH_INTERVAL_MS).toBe(50)
    expect(MARKDOWN_RENDER_THROTTLE_MS).toBe(80)
    expect(AUTO_SCROLL_BOTTOM_THRESHOLD_PX).toBe(48)
  })

  it('composable 导出的常量与共享层一致（不存在两份魔法值）', async () => {
    const sse = await import('../src/composables/useSseChat')
    const md = await import('../src/composables/useMarkdown')
    const scroll = await import('../src/composables/useAutoScroll')

    expect(sse.FLUSH_CHARS).toBe(STREAM_FLUSH_CHARS)
    expect(sse.FLUSH_INTERVAL_MS).toBe(STREAM_FLUSH_INTERVAL_MS)
    expect(md.RENDER_THROTTLE_MS).toBe(MARKDOWN_RENDER_THROTTLE_MS)
    expect(scroll.SCROLL_BOTTOM_THRESHOLD_PX).toBe(AUTO_SCROLL_BOTTOM_THRESHOLD_PX)
  })

  it('生成中占位文案常量化', () => {
    expect(STREAM_PENDING_LABEL).toBe('思考中…')
    expect(STREAM_GENERATING_LABEL).toBe('正在生成…')
  })
})

describe('UT-STREAM-001 MessageItem 状态与推理折叠', () => {
  beforeEach(() => {
    vi.stubGlobal('icp', { clipboard: { writeText: vi.fn(async () => ({ ok: true })) } })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  function message(overrides: Record<string, unknown> = {}) {
    return {
      key: 'k',
      id: 1,
      role: 'assistant' as const,
      content: '',
      reasoning: '',
      status: 'COMPLETED' as const,
      ...overrides,
    }
  }

  async function mountItem(overrides: Record<string, unknown>) {
    const MessageItem = (await import('../src/components/chat/MessageItem.vue')).default
    return mount(MessageItem, {
      props: { message: message(overrides) as never },
      global: { components: { ElButton: ButtonStub }, stubs: { MarkdownRenderer: MarkdownStub } },
    })
  }

  it('PENDING 显示「思考中…」', async () => {
    const wrapper = await mountItem({ status: 'PENDING' })
    expect(wrapper.text()).toContain('思考中…')
  })

  it('STREAMING 且无内容显示「正在生成…」', async () => {
    const wrapper = await mountItem({ status: 'STREAMING' })
    expect(wrapper.text()).toContain('正在生成…')
  })

  it('推理内容默认折叠：不渲染正文，只显示字数', async () => {
    const wrapper = await mountItem({ reasoning: '这是一段思考过程', content: '答案' })

    expect(wrapper.text()).toContain('展开思考过程（8 字）')
    expect(wrapper.text()).not.toContain('这是一段思考过程')
    expect(wrapper.find('.reasoning__body').exists()).toBe(false)
    expect(wrapper.find('[aria-expanded="false"]').exists()).toBe(true)
  })

  it('点击后展开推理正文，再次点击收起', async () => {
    const wrapper = await mountItem({ reasoning: '思考内容', content: '答案' })

    await wrapper.find('.reasoning__toggle').trigger('click')
    expect(wrapper.find('.reasoning__body').exists()).toBe(true)
    expect(wrapper.text()).toContain('思考内容')
    expect(wrapper.text()).toContain('收起思考过程')

    await wrapper.find('.reasoning__toggle').trigger('click')
    expect(wrapper.find('.reasoning__body').exists()).toBe(false)
  })

  it('推理不计入正文（复制只复制 content）', async () => {
    const writeText = vi.fn(async () => ({ ok: true }))
    vi.stubGlobal('icp', { clipboard: { writeText } })

    const wrapper = await mountItem({ reasoning: '思考内容', content: '正式答案' })
    const copyButton = wrapper.findAll('button').find((button) => button.text() === '复制')!
    await copyButton.trigger('click')
    await flushPromises()

    expect(writeText).toHaveBeenCalledWith('正式答案')
  })
})
