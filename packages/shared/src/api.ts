/**
 * 本地 API 与错误码类型（与 docs/API.md 对应，TASK-006 起的后端契约）。
 */

/** 稳定错误码（API.md §3.1，22 项）。 */
export const ERROR_CODES = [
  'OK',
  'COMMON_INTERNAL_ERROR',
  'COMMON_VALIDATION_FAILED',
  'COMMON_NOT_FOUND',
  'COMMON_CONFLICT',
  'COMMON_DB_BUSY',
  'SECURITY_UNAUTHORIZED',
  'SECURITY_FORBIDDEN',
  'AI_PROVIDER_NOT_FOUND',
  'AI_PROVIDER_DISABLED',
  'AI_PROVIDER_AUTH_FAILED',
  'AI_PROVIDER_RATE_LIMITED',
  'AI_PROVIDER_TIMEOUT',
  'AI_PROVIDER_CONNECT_FAILED',
  'AI_PROVIDER_BAD_RESPONSE',
  'AI_PROVIDER_CONTEXT_TOO_LONG',
  'AI_STREAM_INTERRUPTED',
  'AI_CANCELLED',
  'CONFIG_KEY_UNAVAILABLE',
  'DOC_UNSUPPORTED_TYPE',
  'DOC_TOO_LARGE',
  'PROFILE_RESUME_NOT_FOUND',
  'PROFILE_PARSE_FAILED',
  'JOB_NOT_FOUND',
  'CONFIG_CREDENTIAL_WRITE_FAILED',
  'CONFIG_CREDENTIAL_DELETE_FAILED',
  'DB_MIGRATION_FAILED',
] as const

export type ErrorCode = (typeof ERROR_CODES)[number]

export interface FieldError {
  field: string
  message: string
}

export interface ApiErrorBody {
  code: string
  message: string
  details: Record<string, unknown>
}

/** 统一响应信封（API.md §2.1）。 */
export interface ApiEnvelope<T> {
  success: boolean
  data?: T
  error?: ApiErrorBody
  traceId?: string
}

export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface HealthData {
  status: string
  version: string
  db: string
  startedAt: string
}

/** SSE 事件名（API.md §7.3）。 */
export const SSE_EVENTS = ['start', 'delta', 'reasoning', 'usage', 'done', 'error'] as const
export type SseEventName = (typeof SSE_EVENTS)[number]

export type FinishReason = 'stop' | 'length' | 'cancelled' | 'error'

export interface SseStartPayload {
  requestId: string
  sessionId: number
  userMessageId: number
  assistantMessageId: number
}

export interface SseDeltaPayload {
  content: string
}

export interface SseUsagePayload {
  promptTokens: number
  completionTokens: number
  totalTokens: number
}

export interface SseDonePayload {
  assistantMessageId: number
  finishReason: FinishReason
  latencyMs: number
}

export interface SseErrorPayload {
  code: string
  message: string
  retryable: boolean
}
