import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  RENDER_THROTTLE_MS,
  createThrottledRenderer,
  escapeHtml,
  isSafeUrl,
  renderMarkdown,
  sanitizeHtml,
} from '../src/composables/useMarkdown'

describe('UT-MD-001 基础 Markdown 渲染', () => {
  it('渲染标题/列表/引用/段落', () => {
    const html = renderMarkdown('# 标题\n\n- a\n- b\n\n> 引用\n\n段落')

    expect(html).toContain('<h1>标题</h1>')
    expect(html).toContain('<li>a</li>')
    expect(html).toContain('<blockquote>')
    expect(html).toContain('<p>段落</p>')
  })

  it('渲染表格', () => {
    const html = renderMarkdown('| a | b |\n|---|---|\n| 1 | 2 |')

    expect(html).toContain('<table>')
    expect(html).toContain('<th>a</th>')
    expect(html).toContain('<td>1</td>')
  })

  it('渲染行内代码与代码块，并带高亮语义类', () => {
    const inline = renderMarkdown('这是 `inline` 代码')
    expect(inline).toContain('<code>inline</code>')

    const block = renderMarkdown('```java\nint a = 1;\n```')
    expect(block).toContain('<pre>')
    expect(block).toContain('language-java')
    // 高亮由 hljs 生成 span（hljs-keyword / hljs-number 等）
    expect(block).toMatch(/hljs-/)
  })

  it('未知语言不报错且保留内容', () => {
    const html = renderMarkdown('```unknownlang\nhello\n```')

    expect(html).toContain('hello')
  })

  it('自动链接（linkify）', () => {
    const html = renderMarkdown('访问 https://example.com 查看')
    expect(html).toContain('href="https://example.com"')
  })

  it('空内容返回空字符串', () => {
    expect(renderMarkdown('')).toBe('')
  })
})

describe('UT-MD-002 XSS 清洗', () => {
  it('script 标签被清除', () => {
    const html = renderMarkdown('<script>alert(1)</script>')

    // html:false 使其被转义为文本：既不产生 script 标签，也不会执行
    expect(html).not.toContain('<script')
    expect(html).toContain('&lt;script&gt;')
  })

  it('img onerror 不残留可执行内容', () => {
    const html = renderMarkdown('<img src=x onerror="alert(1)">')

    // 整个标签被转义为文本：不产生 img 元素，因此 onerror 不会被执行
    expect(html).not.toContain('<img')
    expect(html).toContain('&lt;img')
  })

  it('iframe 被清除', () => {
    const html = renderMarkdown('<iframe src="https://evil.example"></iframe>')

    expect(html).not.toContain('<iframe')
  })

  it('javascript: 链接被中和', () => {
    const html = renderMarkdown('[click](javascript:alert(1))')

    // markdown-it 默认拒绝危险协议：不生成 href，只保留文本
    expect(html).not.toContain('href="javascript:')
    expect(html).not.toContain('<a href')
  })

  it('事件属性注入被清除', () => {
    const html = renderMarkdown('<a href="#" onclick="alert(1)">x</a>')

    // 标签被转义为文本：不产生可点击的 a 元素
    expect(html).not.toContain('<a href')
    expect(html).toContain('&lt;a')
  })

  it('SVG/object/embed 被清除', () => {
    const html = sanitizeHtml(
      '<svg onload=alert(1)></svg><object data="x"></object><embed src="y">',
    )

    expect(html).not.toContain('<svg')
    expect(html).not.toContain('<object')
    expect(html).not.toContain('<embed')
  })
})

describe('UT-MD-003 图片转链接与外链安全', () => {
  it('Markdown 图片渲染为链接而非 img', () => {
    const html = renderMarkdown('![架构图](https://cdn.example.com/a.png)')

    expect(html).not.toContain('<img')
    expect(html).toContain('md-image-link')
    expect(html).toContain('架构图')
    expect(html).toContain('href="https://cdn.example.com/a.png"')
  })

  it('外链带 rel=noreferrer noopener', () => {
    const html = renderMarkdown('[文档](https://example.com/doc)')

    expect(html).toContain('rel="noreferrer noopener"')
  })

  it('data: 图片链接被降级为纯文本', () => {
    const html = renderMarkdown('![x](data:image/png;base64,AAAA)')

    expect(html).not.toContain('<img')
    expect(html).not.toContain('data:image')
  })

  it('isSafeUrl 判定', () => {
    expect(isSafeUrl('https://a.com')).toBe(true)
    expect(isSafeUrl('http://a.com')).toBe(true)
    expect(isSafeUrl('mailto:a@b.com')).toBe(true)
    expect(isSafeUrl('#anchor')).toBe(true)
    expect(isSafeUrl('javascript:alert(1)')).toBe(false)
    expect(isSafeUrl('data:text/html,<script>')).toBe(false)
    expect(isSafeUrl('vbscript:msgbox')).toBe(false)
    expect(isSafeUrl('')).toBe(false)
  })
})

describe('UT-MD-004 容错与转义', () => {
  it('escapeHtml 转义五类字符', () => {
    expect(escapeHtml('<a href="x">&\'')).toBe('&lt;a href=&quot;x&quot;&gt;&amp;&#39;')
  })

  it('超长内容不抛异常', () => {
    const long = 'a'.repeat(50_000)
    expect(() => renderMarkdown(long)).not.toThrow()
    expect(renderMarkdown(long).length).toBeGreaterThan(0)
  })

  it('非法 Markdown 结构不抛异常', () => {
    expect(() => renderMarkdown('```\nunclosed')).not.toThrow()
    expect(() => renderMarkdown('[broken](')).not.toThrow()
  })
})

describe('UT-MD-005 增量渲染节流', () => {
  afterEach(() => {
    vi.useRealTimers()
  })

  it('80ms 内多次 push 只渲染一次', () => {
    vi.useFakeTimers()
    const renders: string[] = []
    const renderer = createThrottledRenderer((html) => renders.push(html))

    renderer.push('a')
    renderer.push('ab')
    renderer.push('abc')
    expect(renders).toHaveLength(0)

    vi.advanceTimersByTime(RENDER_THROTTLE_MS)
    expect(renders).toHaveLength(1)
    expect(renders[0]).toContain('abc')
    expect(renderer.renderCount()).toBe(1)

    renderer.dispose()
  })

  it('跨多个时间窗分别渲染', () => {
    vi.useFakeTimers()
    const renders: string[] = []
    const renderer = createThrottledRenderer((html) => renders.push(html))

    renderer.push('a')
    vi.advanceTimersByTime(RENDER_THROTTLE_MS)
    renderer.push('ab')
    vi.advanceTimersByTime(RENDER_THROTTLE_MS)

    expect(renders).toHaveLength(2)
    renderer.dispose()
  })

  it('内容未变化不重复渲染', () => {
    vi.useFakeTimers()
    const renders: string[] = []
    const renderer = createThrottledRenderer((html) => renders.push(html))

    renderer.push('same')
    vi.advanceTimersByTime(RENDER_THROTTLE_MS)
    renderer.flush()

    expect(renders).toHaveLength(1)
    renderer.dispose()
  })

  it('flush 立即渲染最后一次内容', () => {
    vi.useFakeTimers()
    const renders: string[] = []
    const renderer = createThrottledRenderer((html) => renders.push(html))

    renderer.push('final')
    renderer.flush()

    expect(renders).toHaveLength(1)
    expect(renders[0]).toContain('final')
    renderer.dispose()
  })

  it('dispose 后不再渲染', () => {
    vi.useFakeTimers()
    const renders: string[] = []
    const renderer = createThrottledRenderer((html) => renders.push(html))

    renderer.push('x')
    renderer.dispose()
    vi.advanceTimersByTime(RENDER_THROTTLE_MS * 2)

    expect(renders).toHaveLength(0)
  })
})
