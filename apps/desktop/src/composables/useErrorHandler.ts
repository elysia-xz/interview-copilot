/**
 * 统一错误展示（TASK-036）。
 *
 * 目标：把「错误 → 用户看到的界面」这条路径收口到一处，
 * 避免每个页面各写一套 toast / alert / 文案。
 *
 * 三种展示形态：
 * - `inline`：表单/字段级错误（就地显示，不打扰全局）；
 * - `toast`：轻量操作失败（几秒后消失）；
 * - `banner`：整块区域/会话级错误（常驻直到用户处理，带重试）。
 */

import { computed, ref, type Ref } from 'vue'
import { ElMessage } from 'element-plus'
import { describeErrorCode } from '@interview-copilot/shared'
import { ApiError } from '../services/http'

/** 展示形态。 */
export type ErrorPresentation = 'inline' | 'toast' | 'banner'

/** 一次可展示的错误。 */
export interface PresentedError {
  code: string
  /** 面向用户的中文说明。 */
  message: string
  /** 建议动作。 */
  action: string
  /** 是否可重试。 */
  retryable: boolean
  /** 后端 traceId（便于报障）。 */
  traceId?: string
  /** 字段级明细（校验失败时）。 */
  fields?: Array<{ field: string; message: string }>
  /** 展示形态。 */
  presentation: ErrorPresentation
  /** 原始 message（通常是后端返回的，已由服务端脱敏）。 */
  rawMessage?: string
}

/** 从任意异常构造 {@link PresentedError}。 */
export function present(error: unknown, presentation: ErrorPresentation = 'toast'): PresentedError {
  if (error instanceof ApiError) {
    const meta = describeErrorCode(error.code)
    return {
      code: error.code,
      // 后端 message 更贴近具体原因，优先使用；但若为空则用文案表
      message: error.message || meta.message,
      action: meta.action,
      retryable: error.retryable || meta.retryable,
      traceId: error.traceId,
      fields: extractFields(error.details),
      presentation,
      rawMessage: error.message,
    }
  }

  if (error instanceof Error) {
    return {
      code: 'COMMON_INTERNAL_ERROR',
      message: error.message || '发生未知错误',
      action: '请重试；若持续出现，请查看日志',
      retryable: false,
      presentation,
      rawMessage: error.message,
    }
  }

  return {
    code: 'COMMON_INTERNAL_ERROR',
    message: '发生未知错误',
    action: '请重试；若持续出现，请查看日志',
    retryable: false,
    presentation,
  }
}

/** 从 `details.fields` 提取字段错误（校验失败）。 */
export function extractFields(
  details: Record<string, unknown> | undefined,
): Array<{ field: string; message: string }> | undefined {
  const fields = details?.fields
  if (!Array.isArray(fields)) {
    return undefined
  }
  const result: Array<{ field: string; message: string }> = []
  for (const item of fields) {
    if (item && typeof item === 'object') {
      const field = (item as { field?: unknown }).field
      const message = (item as { message?: unknown }).message
      if (typeof field === 'string') {
        result.push({ field, message: typeof message === 'string' ? message : '取值不合法' })
      }
    }
  }
  return result.length > 0 ? result : undefined
}

/**
 * 兜底过滤：即使后端（或未来的某个适配器）误把密钥/上游报文带进 message，
 * 也不在界面上展示。
 */
export function scrubSensitive(text: string | undefined): string {
  if (!text) {
    return ''
  }
  return text
    // 常见密钥形态
    .replace(/\b(sk-[A-Za-z0-9_-]{6,})/g, 'sk-***')
    .replace(/\b(AIza[A-Za-z0-9_-]{10,})/g, 'AIza***')
    .replace(/\b(Bearer\s+)[A-Za-z0-9._-]{8,}/gi, '$1***')
    // 过长内容可能是上游原始报文
    .slice(0, 500)
}

export interface UseErrorHandlerResult {
  /** 当前 banner 错误（无则 null）。 */
  banner: Ref<PresentedError | null>
  /** 表单内联错误。 */
  inline: Ref<PresentedError | null>
  /** 统一入口：按形态展示，返回可展示对象。 */
  present: (error: unknown, presentation?: ErrorPresentation) => PresentedError
  /** 清理 banner / inline。 */
  clear: () => void
  /** 是否有可重试错误。 */
  canRetry: Ref<boolean>
}

/**
 * 错误处理 composable。
 *
 * @param notify toast 实现（默认 ElMessage，测试可注入）
 */
export function useErrorHandler(
  notify: (text: string) => void = (text) => ElMessage.error(text),
): UseErrorHandlerResult {
  const banner = ref<PresentedError | null>(null)
  const inline = ref<PresentedError | null>(null)

  const canRetry = computed(() => Boolean(banner.value?.retryable))

  function presentError(
    error: unknown,
    presentation: ErrorPresentation = 'toast',
  ): PresentedError {
    const presented = present(error, presentation)
    presented.message = scrubSensitive(presented.message)
    if (presented.rawMessage) {
      presented.rawMessage = scrubSensitive(presented.rawMessage)
    }

    if (presentation === 'banner') {
      banner.value = presented
    } else if (presentation === 'inline') {
      inline.value = presented
    } else {
      notify(`${presented.message}${presented.code ? `（${presented.code}）` : ''}`)
    }
    return presented
  }

  function clear(): void {
    banner.value = null
    inline.value = null
  }

  return { banner, inline, present: presentError, clear, canRetry }
}

/**
 * 全局兜底：未捕获异常与未处理 Promise rejection。
 *
 * 返回卸载函数，便于测试/热重载清理。
 */
export function installGlobalErrorHandlers(options: {
  onError?: (error: unknown, source: 'vue' | 'promise' | 'window') => void
  notify?: (text: string) => void
} = {}): () => void {
  const notify = options.notify ?? ((text: string) => ElMessage.error(text))
  const onError = options.onError ?? (() => {})

  const handle = (error: unknown, source: 'vue' | 'promise' | 'window'): void => {
    const presented = present(error, 'toast')
    notify(`${presented.message}（${presented.code}）`)
    onError(error, source)
  }

  const onRejection = (event: PromiseRejectionEvent): void => {
    // 阻止默认的控制台报错噪音；仍然上报
    event.preventDefault?.()
    handle(event.reason, 'promise')
  }
  const onWindowError = (event: ErrorEvent): void => {
    handle(event.error ?? event.message, 'window')
  }

  globalThis.addEventListener?.('unhandledrejection', onRejection as EventListener)
  globalThis.addEventListener?.('error', onWindowError as EventListener)

  return () => {
    globalThis.removeEventListener?.('unhandledrejection', onRejection as EventListener)
    globalThis.removeEventListener?.('error', onWindowError as EventListener)
  }
}

/** 供 Vue `app.config.errorHandler` 使用。 */
export function createVueErrorHandler(
  onError: (error: unknown) => void = () => {},
  notify: (text: string) => void = (text) => ElMessage.error(text),
): (error: unknown) => void {
  return (error: unknown) => {
    const presented = present(error, 'toast')
    notify(`${presented.message}（${presented.code}）`)
    onError(error)
  }
}
