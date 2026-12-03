/**
 * 防抖工具（TASK-033）。
 *
 * 用途：搜索框输入时避免每次按键都请求后端。
 * 与"节流"的区别：防抖只在**停止输入 delay 毫秒后**执行一次。
 */

export interface Debouncer<Args extends unknown[]> {
  /** 触发一次（会重置计时器）。 */
  trigger: (...args: Args) => void
  /** 立即执行待处理的调用（若有）。 */
  flush: () => void
  /** 取消待处理的调用。 */
  cancel: () => void
  /** 当前是否有待处理的调用。 */
  pending: () => boolean
}

export function createDebouncer<Args extends unknown[]>(
  fn: (...args: Args) => void,
  delayMs: number,
): Debouncer<Args> {
  let timer: ReturnType<typeof setTimeout> | null = null
  let lastArgs: Args | null = null

  const clear = (): void => {
    if (timer) {
      clearTimeout(timer)
      timer = null
    }
  }

  return {
    trigger(...args: Args) {
      lastArgs = args
      clear()
      timer = setTimeout(() => {
        timer = null
        const pendingArgs = lastArgs
        lastArgs = null
        if (pendingArgs) {
          fn(...pendingArgs)
        }
      }, delayMs)
    },
    flush() {
      if (!timer) {
        return
      }
      clear()
      const pendingArgs = lastArgs
      lastArgs = null
      if (pendingArgs) {
        fn(...pendingArgs)
      }
    },
    cancel() {
      clear()
      lastArgs = null
    },
    pending() {
      return timer !== null
    },
  }
}

/** 搜索框防抖时长（TASK-033 约定 300 ms）。 */
export const SEARCH_DEBOUNCE_MS = 300
