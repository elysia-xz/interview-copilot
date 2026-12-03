/**
 * 剪贴板服务（TASK-032）。
 *
 * 双通道设计：
 * 1. **主通道**：`window.icp.clipboard.writeText`（Electron 主进程 clipboard，最可靠）；
 * 2. **降级通道**：`navigator.clipboard.writeText`（浏览器 API，在 preload 不可用时兜底）。
 *
 * 两通道都失败时返回 `{ ok: false }` 并给出中文提示，**不抛未捕获异常**。
 *
 * 隐私：本模块**不记录任何被复制的内容**到日志。
 */

export interface CopyResult {
  ok: boolean
  /** 实际生效的通道，便于诊断与测试断言。 */
  channel: 'electron' | 'navigator' | 'none'
  /** 失败时的中文提示。 */
  message?: string
}

interface IcpClipboard {
  writeText?: (text: string) => Promise<{ ok: boolean; message?: string }>
}

function getElectronClipboard(): IcpClipboard | undefined {
  const api = (globalThis as unknown as { icp?: { clipboard?: IcpClipboard } }).icp
  return api?.clipboard
}

function getNavigatorClipboard(): { writeText?: (text: string) => Promise<void> } | undefined {
  const nav = (globalThis as { navigator?: { clipboard?: { writeText?: (text: string) => Promise<void> } } })
    .navigator
  return nav?.clipboard
}

/**
 * 复制文本。
 *
 * @param text 要复制的纯文本（消息正文 / 代码内容）
 */
export async function copyText(text: string): Promise<CopyResult> {
  const value = typeof text === 'string' ? text : ''
  if (!value) {
    return { ok: false, channel: 'none', message: '没有可复制的内容' }
  }

  // 1) 主通道：Electron
  const electron = getElectronClipboard()
  if (electron?.writeText) {
    try {
      const result = await electron.writeText(value)
      if (result?.ok) {
        return { ok: true, channel: 'electron' }
      }
    } catch {
      // 主通道异常 → 继续尝试降级通道
    }
  }

  // 2) 降级通道：navigator.clipboard
  const nav = getNavigatorClipboard()
  if (nav?.writeText) {
    try {
      await nav.writeText(value)
      return { ok: true, channel: 'navigator' }
    } catch {
      // 落到统一失败返回
    }
  }

  return { ok: false, channel: 'none', message: '复制失败，请手动选择文本后按 Ctrl+C' }
}

/** 反馈状态机：复制后 2 s 内显示「已复制」，随后复原（TASK-032）。 */
export const COPY_FEEDBACK_MS = 2000

export interface CopyFeedback {
  /** 当前是否处于「已复制」态。 */
  copied: boolean
  /** 失败提示（成功时为 null）。 */
  error: string | null
  /** 执行复制并驱动状态。 */
  run: (text: string) => Promise<CopyResult>
  /** 立即复位（组件卸载时调用）。 */
  reset: () => void
  /** 清理定时器。 */
  dispose: () => void
}

/**
 * 创建复制反馈状态机。
 *
 * @param onStateChange 状态变化回调（Vue 中用于更新 ref）
 */
export function createCopyFeedback(
  onStateChange: (state: { copied: boolean; error: string | null }) => void,
  feedbackMs: number = COPY_FEEDBACK_MS,
): CopyFeedback {
  let copied = false
  let error: string | null = null
  let timer: ReturnType<typeof setTimeout> | null = null

  const emit = (): void => onStateChange({ copied, error })

  const clearTimer = (): void => {
    if (timer) {
      clearTimeout(timer)
      timer = null
    }
  }

  return {
    get copied() {
      return copied
    },
    get error() {
      return error
    },
    async run(text: string) {
      const result = await copyText(text)
      clearTimer()
      if (result.ok) {
        copied = true
        error = null
        emit()
        timer = setTimeout(() => {
          copied = false
          timer = null
          emit()
        }, feedbackMs)
      } else {
        copied = false
        error = result.message ?? '复制失败'
        emit()
        // 失败提示 2 s 后自动消失，避免长期占据 UI
        timer = setTimeout(() => {
          error = null
          timer = null
          emit()
        }, feedbackMs)
      }
      return result
    },
    reset() {
      clearTimer()
      copied = false
      error = null
      emit()
    },
    dispose() {
      clearTimer()
    },
  }
}

/**
 * 从渲染后的 Markdown DOM 中提取代码块文本（代码块复制按钮使用）。
 *
 * 只取 `<pre><code>` 的 `textContent`，天然不含语言标签与行号。
 */
export function extractCodeText(preElement: Element): string {
  const code = preElement.querySelector('code')
  return (code ?? preElement).textContent ?? ''
}
