/**
 * Markdown 渲染与 XSS 清洗（TASK-031，基线 §9.6/§10）。
 *
 * 三件事：
 * 1. markdown-it 渲染（`html:false` —— 直接禁止原始 HTML，从源头堵住大部分注入）；
 * 2. highlight.js 代码高亮（只注册常用语言，控制包体积）；
 * 3. DOMPurify 二次清洗（白名单 + 禁止 `img`，防止 `javascript:` / 事件属性等残留）。
 *
 * **图片策略**：Markdown 图片语法不渲染成 `<img>`，而是转成可点击链接 ——
 * 避免打开页面就向第三方发起远程请求（隐私 & 追踪）。
 */

import MarkdownIt from 'markdown-it'
import { MARKDOWN_RENDER_THROTTLE_MS } from '@interview-copilot/shared'
import DOMPurify from 'dompurify'
import hljs from 'highlight.js/lib/core'
import javascript from 'highlight.js/lib/languages/javascript'
import typescript from 'highlight.js/lib/languages/typescript'
import java from 'highlight.js/lib/languages/java'
import python from 'highlight.js/lib/languages/python'
import sql from 'highlight.js/lib/languages/sql'
import bash from 'highlight.js/lib/languages/bash'
import json from 'highlight.js/lib/languages/json'
import xml from 'highlight.js/lib/languages/xml'
import css from 'highlight.js/lib/languages/css'
import plaintext from 'highlight.js/lib/languages/plaintext'

/** 只注册常用语言，避免引入全部 ~190 种语言（体积与首屏）。 */
const LANGUAGES: Record<string, Parameters<typeof hljs.registerLanguage>[1]> = {
  javascript,
  typescript,
  java,
  python,
  sql,
  bash,
  json,
  xml,
  css,
  plaintext,
}

let registered = false
function ensureLanguages(): void {
  if (registered) {
    return
  }
  for (const [name, loader] of Object.entries(LANGUAGES)) {
    hljs.registerLanguage(name, loader)
  }
  // 常见别名
  hljs.registerAliases(['js', 'jsx', 'node'], { languageName: 'javascript' })
  hljs.registerAliases(['ts', 'tsx'], { languageName: 'typescript' })
  hljs.registerAliases(['sh', 'shell', 'powershell', 'ps1'], { languageName: 'bash' })
  hljs.registerAliases(['html', 'vue'], { languageName: 'xml' })
  hljs.registerAliases(['yml', 'yaml'], { languageName: 'json' })
  registered = true
}

/** 渲染器实例（惰性创建，避免模块加载即注册语言）。 */
let md: InstanceType<typeof MarkdownIt> | null = null

function createRenderer(): InstanceType<typeof MarkdownIt> {
  ensureLanguages()
  const instance = new MarkdownIt({
    html: false, // 禁止原始 HTML：第一道防线
    linkify: true,
    breaks: true,
    highlight(code, language) {
      try {
        if (language && hljs.getLanguage(language)) {
          return hljs.highlight(code, { language, ignoreIllegals: true }).value
        }
        // 未标注语言时不做自动探测（自动探测在长代码上很慢）
        return escapeHtml(code)
      } catch {
        return escapeHtml(code)
      }
    },
  })

  // 图片 → 链接（不发起远程请求）
  instance.renderer.rules.image = (tokens, idx) => {
    const token = tokens[idx]
    const src = String(token.attrGet('src') ?? '')
    const alt = String(token.content ?? '')
    const label = alt || src
    if (!isSafeUrl(src)) {
      return escapeHtml(label)
    }
    return `<a href="${escapeHtml(src)}" rel="noreferrer noopener" class="md-image-link">🖼 ${escapeHtml(label)}</a>`
  }

  // 链接：补 rel，禁止危险协议
  const defaultLinkOpen =
    instance.renderer.rules.link_open ??
    ((tokens, idx, options, _env, self) => self.renderToken(tokens, idx, options))
  instance.renderer.rules.link_open = (tokens, idx, options, env, self) => {
    const href = String(tokens[idx].attrGet('href') ?? '')
    if (!isSafeUrl(href)) {
      tokens[idx].attrSet('href', '#')
    }
    tokens[idx].attrSet('rel', 'noreferrer noopener')
    return defaultLinkOpen(tokens, idx, options, env, self)
  }

  return instance
}

/** DOMPurify 配置：禁止 img/iframe/script，只允许安全标签与属性。 */
const PURIFY_CONFIG = {
  ALLOWED_TAGS: [
    'p', 'br', 'strong', 'em', 'del', 'code', 'pre', 'span',
    'ul', 'ol', 'li', 'blockquote',
    'h1', 'h2', 'h3', 'h4', 'h5', 'h6',
    'table', 'thead', 'tbody', 'tr', 'th', 'td',
    'a', 'hr',
  ],
  ALLOWED_ATTR: ['href', 'rel', 'class', 'target'],
  FORBID_TAGS: ['img', 'iframe', 'script', 'style', 'form', 'input', 'object', 'embed'],
  FORBID_ATTR: ['onerror', 'onload', 'onclick', 'style', 'srcset', 'src'],
  ALLOW_DATA_ATTR: false,
}

/**
 * 清洗 HTML。
 *
 * 额外兜底：DOMPurify 在非浏览器环境（如 Node 单测未装 jsdom）可能不可用，
 * 此时退化为"禁用所有标签"的纯文本，绝不返回未清洗的 HTML。
 */
export function sanitizeHtml(html: string): string {
  try {
    if (typeof DOMPurify?.sanitize !== 'function') {
      return escapeHtml(stripTags(html))
    }
    return DOMPurify.sanitize(html, PURIFY_CONFIG)
  } catch {
    return escapeHtml(stripTags(html))
  }
}

/** Markdown → 安全 HTML。任何异常都回退为纯文本。 */
export function renderMarkdown(source: string): string {
  if (!source) {
    return ''
  }
  try {
    if (!md) {
      md = createRenderer()
    }
    return sanitizeHtml(md.render(source))
  } catch {
    // 渲染失败回退纯文本，保证不崩溃
    return escapeHtml(source)
  }
}

/** 判断 URL 是否安全（仅允许 http/https/mailto 与站内锚点）。 */
export function isSafeUrl(url: string): boolean {
  if (!url) {
    return false
  }
  const trimmed = url.trim()
  if (trimmed.startsWith('#')) {
    return true
  }
  const lower = trimmed.toLowerCase()
  if (lower.startsWith('javascript:') || lower.startsWith('data:') || lower.startsWith('vbscript:')) {
    return false
  }
  return /^(https?:|mailto:)/i.test(trimmed)
}

/** HTML 转义。 */
export function escapeHtml(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

function stripTags(html: string): string {
  return html.replace(/<[^>]*>/g, '')
}

/**
 * 增量渲染节流（基线 §10：80 ms）。
 *
 * 流式内容每 80 ms 最多重渲染一次，避免每个 delta 都全量重排。
 */
// 常量集中在 shared（TASK-053）
export const RENDER_THROTTLE_MS = MARKDOWN_RENDER_THROTTLE_MS

export interface ThrottledRenderer {
  /** 提交新内容，返回是否立即触发；真实渲染通过 {@link onRender} 回调。 */
  push: (content: string) => void
  /** 立即渲染最后一次提交（结束/取消时调用）。 */
  flush: () => void
  /** 已渲染次数（测试断言用）。 */
  renderCount: () => number
  /** 取消定时器。 */
  dispose: () => void
}

/** 创建节流渲染器。 */
export function createThrottledRenderer(
  onRender: (html: string) => void,
  intervalMs: number = RENDER_THROTTLE_MS,
): ThrottledRenderer {
  let lastContent = ''
  let lastRendered = ''
  let timer: ReturnType<typeof setTimeout> | null = null
  let count = 0

  const render = (): void => {
    if (timer) {
      clearTimeout(timer)
      timer = null
    }
    if (lastContent === lastRendered) {
      return
    }
    lastRendered = lastContent
    count += 1
    onRender(renderMarkdown(lastRendered))
  }

  return {
    push(content: string) {
      lastContent = content
      if (!timer) {
        timer = setTimeout(() => {
          timer = null
          render()
        }, intervalMs)
      }
    },
    flush() {
      render()
    },
    renderCount() {
      return count
    },
    dispose() {
      if (timer) {
        clearTimeout(timer)
        timer = null
      }
    },
  }
}
