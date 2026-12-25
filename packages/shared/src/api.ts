/**
 * 本地 API 与错误码类型（与 docs/API.md 对应，TASK-006 起的后端契约）。
 */

/** 稳定错误码（V0.1 22 项 + V0.2 追加）。 */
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
  'MATCH_NOT_READY',
  'INTERVIEW_SESSION_CLOSED',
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
  /** V0.2 TASK-080：证据化问答时出现。 */
  answerMode?: string
  sendScope?: SseSendScope
}

/** 证据化问答“本次发送范围”（D6）。字段均可缺省，兼容 V0.1。 */
export interface SseSendScope {
  resumeId?: number
  jobId?: number | null
  answerMode?: string
  facts?: SseEvidenceItem[]
  jobRequirements?: SseJobRequirementScope[]
  coverage?: Record<string, unknown>
  generalKnowledgeInstruction?: string
}

export interface SseJobRequirementScope {
  requirementId: number
  category: string
  skill: string
  level?: string | null
  evidenceHint?: string | null
}

/** 证据化问答中的证据事实（仅相关事实片段，不含简历全文）。 */
export interface SseEvidenceItem {
  factId: number
  content?: string | null
  excerpt?: string | null
  projectName?: string | null
  category?: string | null
  sourceType?: string | null
  confirmStatus?: string | null
  used?: boolean
}

export interface SseAnswerClaim {
  text: string
  factId?: number | null
  kind?: string | null
  support?: string | null
  reason?: string | null
  stripped?: boolean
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
  /** V0.2 TASK-080：证据化问答时出现；V0.1 响应不含这些字段。 */
  answerStatus?: 'SUPPORTED' | 'PARTIALLY_SUPPORTED' | 'UNSUPPORTED' | 'GENERAL_KNOWLEDGE'
  degraded?: boolean
  usedFactIds?: number[]
  gaps?: string[]
  followUps?: string[]
  claims?: SseAnswerClaim[]
  evidence?: SseEvidenceItem[]
}

export interface SseErrorPayload {
  code: string
  message: string
  retryable: boolean
}
