import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  COPY_FEEDBACK_MS,
  copyText,
  createCopyFeedback,
  extractCodeText,
} from '../src/services/clipboard'

interface MockIcp {
  icp?: { clipboard?: { writeText?: (text: string) => Promise<{ ok: boolean }> } }
}

function setIcp(clipboard?: { writeText?: (text: string) => Promise<{ ok: boolean }> }): void {
  ;(globalThis as unknown as MockIcp).icp = clipboard ? { clipboard } : undefined
}

function setNavigatorClipboard(writeText?: (text: string) => Promise<void>): void {
  Object.defineProperty(globalThis, 'navigator', {
    value: writeText ? { clipboard: { writeText } } : {},
    configurable: true,
    writable: true,
  })
}

describe('UT-COPY-001 复制主通道与降级通道', () => {
  afterEach(() => {
    setIcp(undefined)
    setNavigatorClipboard(undefined)
    vi.restoreAllMocks()
  })

  it('优先使用 Electron 通道', async () => {
    const electron = vi.fn(async () => ({ ok: true }))
    const navigatorFn = vi.fn(async () => {})
    setIcp({ writeText: electron })
    setNavigatorClipboard(navigatorFn)

    const result = await copyText('答案正文')

    expect(result).toEqual({ ok: true, channel: 'electron' })
    expect(electron).toHaveBeenCalledWith('答案正文')
    expect(navigatorFn).not.toHaveBeenCalled()
  })

  it('Electron 返回 ok=false 时降级到 navigator', async () => {
    const electron = vi.fn(async () => ({ ok: false }))
    const navigatorFn = vi.fn(async () => {})
    setIcp({ writeText: electron })
    setNavigatorClipboard(navigatorFn)

    const result = await copyText('x')

    expect(result).toEqual({ ok: true, channel: 'navigator' })
    expect(electron).toHaveBeenCalledTimes(1)
    expect(navigatorFn).toHaveBeenCalledWith('x')
  })

  it('Electron 抛异常时降级到 navigator', async () => {
    const electron = vi.fn(async () => {
      throw new Error('ipc broken')
    })
    const navigatorFn = vi.fn(async () => {})
    setIcp({ writeText: electron })
    setNavigatorClipboard(navigatorFn)

    const result = await copyText('x')

    expect(result.channel).toBe('navigator')
    expect(result.ok).toBe(true)
  })

  it('两通道均失败时返回中文提示且不抛异常', async () => {
    setIcp({
      writeText: async () => {
        throw new Error('ipc broken')
      },
    })
    setNavigatorClipboard(async () => {
      throw new Error('denied')
    })

    const result = await copyText('x')

    expect(result.ok).toBe(false)
    expect(result.channel).toBe('none')
    expect(result.message).toContain('复制失败')
    expect(result.message).toContain('Ctrl+C')
  })

  it('preload 不存在时直接用 navigator', async () => {
    setIcp(undefined)
    const navigatorFn = vi.fn(async () => {})
    setNavigatorClipboard(navigatorFn)

    const result = await copyText('x')

    expect(result.channel).toBe('navigator')
  })

  it('空内容不调用任何通道', async () => {
    const electron = vi.fn(async () => ({ ok: true }))
    setIcp({ writeText: electron })

    const result = await copyText('')

    expect(result.ok).toBe(false)
    expect(result.message).toContain('没有可复制的内容')
    expect(electron).not.toHaveBeenCalled()
  })

  it('两通道都不存在时返回失败', async () => {
    setIcp(undefined)
    setNavigatorClipboard(undefined)

    const result = await copyText('x')

    expect(result.ok).toBe(false)
    expect(result.channel).toBe('none')
  })
})

describe('UT-COPY-001 反馈状态机', () => {
  beforeEach(() => {
    setIcp({ writeText: async () => ({ ok: true }) })
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
    setIcp(undefined)
  })

  it('成功后进入「已复制」态并在 2 s 后复原', async () => {
    const states: Array<{ copied: boolean; error: string | null }> = []
    const feedback = createCopyFeedback((state) => states.push({ ...state }))

    const result = await feedback.run('text')
    expect(result.ok).toBe(true)
    expect(states.at(-1)).toEqual({ copied: true, error: null })

    vi.advanceTimersByTime(COPY_FEEDBACK_MS)
    expect(states.at(-1)).toEqual({ copied: false, error: null })

    feedback.dispose()
  })

  it('失败时给出错误提示并在 2 s 后清除', async () => {
    setIcp({
      writeText: async () => {
        throw new Error('x')
      },
    })
    setNavigatorClipboard(undefined)

    const states: Array<{ copied: boolean; error: string | null }> = []
    const feedback = createCopyFeedback((state) => states.push({ ...state }))

    const result = await feedback.run('text')
    expect(result.ok).toBe(false)
    expect(states.at(-1)?.copied).toBe(false)
    expect(states.at(-1)?.error).toContain('复制失败')

    vi.advanceTimersByTime(COPY_FEEDBACK_MS)
    expect(states.at(-1)?.error).toBeNull()

    feedback.dispose()
  })

  it('连续复制会重置计时器（不会提前复原）', async () => {
    const states: Array<{ copied: boolean; error: string | null }> = []
    const feedback = createCopyFeedback((state) => states.push({ ...state }))

    await feedback.run('a')
    vi.advanceTimersByTime(1500)
    await feedback.run('b')
    vi.advanceTimersByTime(1500)

    // 第二次复制后 1500ms，应仍在「已复制」态
    expect(states.at(-1)?.copied).toBe(true)

    vi.advanceTimersByTime(600)
    expect(states.at(-1)?.copied).toBe(false)

    feedback.dispose()
  })

  it('reset 立即复位', async () => {
    const states: Array<{ copied: boolean; error: string | null }> = []
    const feedback = createCopyFeedback((state) => states.push({ ...state }))

    await feedback.run('a')
    feedback.reset()

    expect(states.at(-1)).toEqual({ copied: false, error: null })
    feedback.dispose()
  })
})

describe('UT-COPY-001 代码块提取', () => {
  it('只取代码内容，不含语言标签', () => {
    const pre = document.createElement('pre')
    const code = document.createElement('code')
    code.className = 'language-java'
    code.textContent = 'int a = 1;'
    pre.appendChild(code)

    expect(extractCodeText(pre)).toBe('int a = 1;')
  })

  it('无 code 子元素时回退 pre 文本', () => {
    const pre = document.createElement('pre')
    pre.textContent = 'plain'

    expect(extractCodeText(pre)).toBe('plain')
  })
})
