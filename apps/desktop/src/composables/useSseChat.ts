/**
 * 流式问答状态机（TASK-030）。
 *
 * 把「发送 → 流式增量 → 停止 / 错误 → 重试」这条链路封装成可测试的 composable，
 * 视图层只负责渲染，避免把协议细节散落在组件里。
 *
 * 关键设计：
 * - **批量 flush**（基线 §10）：高频 delta 不逐字触发响应式更新，
 *   而是累计 ≥24 字符或距上次刷新 ≥50 ms 才写入，显著降低重渲染次数；
 * - **取消**：先调 `POST /chat/requests/{id}/cancel`，再 abort 本地流；
 * - **错误**：保留已生成内容，只标记状态与错误信息，允许重试（新 requestId）。
 */

import { onScopeDispose, ref, type Ref } from 'vue'
import type { ApiError } from '../services/http'
import { post } from '../services/http'
import { postSse, type SseEvent } from '../services/sse-parser'
import {
  STREAM_FLUSH_CHARS,
  STREAM_FLUSH_INTERVAL_MS,
  type SseAnswerClaim,
  type SseEvidenceItem,
  type SseSendScope,
} from '@interview-copilot/shared'

export type { SseAnswerClaim, SseEvidenceItem, SseSendScope }

/** 回答状态（V0.2 TASK-080 / ADR-022）。 */
export type AnswerStatus =
  | 'SUPPORTED'
  | 'PARTIALLY_SUPPORTED'
  | 'UNSUPPORTED'
  | 'GENERAL_KNOWLEDGE'

/** 消息状态（与后端 chat_message.status 对齐）。 */
export type ChatStatus = 'PENDING' | 'STREAMING' | 'COMPLETED' | 'FAILED' | 'CANCELLED'

/** 单条消息（前端视图模型）。 */
export interface ChatMessage {
  /** 前端临时 id（本地生成，用于 key；不与会话主键冲突）。 */
  key: string
  /** 服务端消息 id（收到 start/落库后才有）。 */
  id: number | null
  role: 'user' | 'assistant'
  content: string
  reasoning: string
  status: ChatStatus
  errorCode?: string
  errorMessage?: string
  usage?: { promptTokens: number; completionTokens: number; totalTokens: number }
  latencyMs?: number
  /** V0.2 TASK-080：证据化回答的核查状态与证据（V0.1 消息无这些字段）。 */
  answerStatus?: AnswerStatus
  degraded?: boolean
  usedFactIds?: number[]
  gaps?: string[]
  followUps?: string[]
  claims?: SseAnswerClaim[]
  evidence?: SseEvidenceItem[]
  sendScope?: SseSendScope
  answerMode?: string
}

export interface SendOptions {
  sessionId?: number | null
  providerId: number
  modelKey: string
  scene?: string
  promptCode?: string
  temperature?: number
  maxOutputTokens?: number
  /** V0.2 TASK-080：可选证据化问答字段；全部省略时保持 V0.1 行为。 */
  resumeId?: number | null
  jobId?: number | null
  answerMode?: string | null
}

/** 批量 flush 阈值（基线 §10）。 */
// 常量集中在 shared（TASK-053），此处保留同名导出避免破坏既有引用
export const FLUSH_CHARS = STREAM_FLUSH_CHARS
export const FLUSH_INTERVAL_MS = STREAM_FLUSH_INTERVAL_MS
let localSeq = 0
function nextKey(): string {
  localSeq += 1
  return `local-${Date.now()}-${localSeq}`
}

function generateRequestId(): string {
  const cryptoApi = globalThis.crypto as { randomUUID?: () => string } | undefined
  if (cryptoApi?.randomUUID) {
    return `req_${cryptoApi.randomUUID()}`
  }
  return `req_${Date.now()}_${Math.random().toString(16).slice(2, 10)}`
}

export interface UseSseChatResult {
  messages: Ref<ChatMessage[]>
  isStreaming: Ref<boolean>
  currentRequestId: Ref<string | null>
  error: Ref<ApiError | null>
  sessionId: Ref<number | null>
  /** 发送问题；返回本次 requestId。 */
  send: (question: string, options: SendOptions) => Promise<string>
  /** 停止当前流式回答。 */
  cancel: () => Promise<void>
  /** 用最后一个问题重试。 */
  retry: () => Promise<string | null>
  /** 重置（切换会话时调用）。 */
  reset: () => void
  /** 加载历史消息（进入已有会话时调用）。 */
  setMessages: (items: ChatMessage[]) => void
  /** 测试用：统计 flush 次数。 */
  flushCount: Ref<number>
}

export function useSseChat(): UseSseChatResult {
  const messages = ref<ChatMessage[]>([])
  const isStreaming = ref(false)
  const currentRequestId = ref<string | null>(null)
  const error = ref<ApiError | null>(null)
  const sessionId = ref<number | null>(null)
  const flushCount = ref(0)

  let controller: AbortController | null = null
  let lastQuestion: string | null = null
  let lastOptions: SendOptions | null = null

  // 批量 flush 的缓冲区：按消息 key 累积
  let pendingContent = ''
  let pendingReasoning = ''
  let targetKey: string | null = null
  let flushTimer: ReturnType<typeof setTimeout> | null = null

  function findMessage(key: string): ChatMessage | undefined {
    return messages.value.find((message) => message.key === key)
  }

  /** 真正把缓冲写入响应式状态（一次渲染）。 */
  function flushNow(): void {
    if (flushTimer) {
      clearTimeout(flushTimer)
      flushTimer = null
    }
    if (!targetKey || (!pendingContent && !pendingReasoning)) {
      return
    }
    const message = findMessage(targetKey)
    if (message) {
      if (pendingContent) {
        message.content += pendingContent
      }
      if (pendingReasoning) {
        message.reasoning += pendingReasoning
      }
      flushCount.value += 1
    }
    pendingContent = ''
    pendingReasoning = ''
  }

  function scheduleFlush(): void {
    if (pendingContent.length + pendingReasoning.length >= FLUSH_CHARS) {
      flushNow()
      return
    }
    if (!flushTimer) {
      flushTimer = setTimeout(flushNow, FLUSH_INTERVAL_MS)
    }
  }

  function pushDelta(content: string): void {
    if (!targetKey) {
      return
    }
    pendingContent += content
    scheduleFlush()
  }

  function pushReasoning(content: string): void {
    if (!targetKey) {
      return
    }
    pendingReasoning += content
    scheduleFlush()
  }

  async function send(question: string, options: SendOptions): Promise<string> {
    return run(question, options, true)
  }

  /**
   * @param appendUserMessage 是否追加 user 气泡。重试时传 false，
   *        复用上一次的提问气泡，避免同一问题出现两条。
   */
  async function run(question: string, options: SendOptions, appendUserMessage: boolean): Promise<string> {
    const trimmed = question.trim()
    if (!trimmed) {
      throw new Error('问题不能为空')
    }
    if (isStreaming.value) {
      throw new Error('正在回答中，请先停止或等待完成')
    }

    error.value = null
    lastQuestion = trimmed
    lastOptions = options

    const requestId = generateRequestId()
    currentRequestId.value = requestId
    isStreaming.value = true
    if (options.sessionId != null) {
      sessionId.value = options.sessionId
    }

    const userMessage: ChatMessage = {
      key: nextKey(),
      id: null,
      role: 'user',
      content: trimmed,
      reasoning: '',
      status: 'COMPLETED',
    }
    const assistantMessage: ChatMessage = {
      key: nextKey(),
      id: null,
      role: 'assistant',
      content: '',
      reasoning: '',
      status: 'PENDING',
    }
    messages.value = appendUserMessage
      ? [...messages.value, userMessage, assistantMessage]
      : [...messages.value, assistantMessage]
    targetKey = assistantMessage.key

    controller = new AbortController()

    const payload: Record<string, unknown> = {
      requestId,
      sessionId: options.sessionId ?? null,
      question: trimmed,
      providerId: options.providerId,
      modelKey: options.modelKey,
      scene: options.scene,
      promptCode: options.promptCode,
      temperature: options.temperature,
      maxOutputTokens: options.maxOutputTokens,
      stream: true,
    }
    // 只有显式选择了简历才发送 V0.2 字段，保证未选择时请求体与 V0.1 完全一致
    if (options.resumeId != null) {
      payload.resumeId = options.resumeId
    }
    if (options.jobId != null) {
      payload.jobId = options.jobId
    }
    if (options.answerMode) {
      payload.answerMode = options.answerMode
    }

    try {
      await postSse(
        '/chat/completions',
        payload,
        {
          onStart: (data) => {
            const current = findMessage(assistantMessage.key)
            if (current) {
              current.id = Number(data.assistantMessageId ?? 0) || null
              current.status = 'STREAMING'
              if (typeof data.answerMode === 'string') {
                current.answerMode = data.answerMode
              }
              if (data.sendScope && typeof data.sendScope === 'object') {
                current.sendScope = data.sendScope as SseSendScope
              }
            }
            if (data.sessionId != null) {
              sessionId.value = Number(data.sessionId)
            }
          },
          onDelta: (data) => {
            if (typeof data?.content === 'string') {
              pushDelta(data.content)
            }
          },
          onReasoning: (data) => {
            if (typeof data?.content === 'string') {
              pushReasoning(data.content)
            }
          },
          onUsage: (data) => {
            flushNow()
            const current = findMessage(assistantMessage.key)
            if (current) {
              current.usage = data
            }
          },
          onDone: (data) => {
            flushNow()
            const current = findMessage(assistantMessage.key)
            if (current) {
              current.status = data.finishReason === 'cancelled' ? 'CANCELLED' : 'COMPLETED'
              current.latencyMs = data.latencyMs
              if (data.answerStatus) {
                current.answerStatus = data.answerStatus as AnswerStatus
              }
              if (typeof data.degraded === 'boolean') {
                current.degraded = data.degraded
              }
              if (Array.isArray(data.usedFactIds)) {
                current.usedFactIds = data.usedFactIds
              }
              if (Array.isArray(data.gaps)) {
                current.gaps = data.gaps
              }
              if (Array.isArray(data.followUps)) {
                current.followUps = data.followUps
              }
              if (Array.isArray(data.claims)) {
                current.claims = data.claims
              }
              if (Array.isArray(data.evidence)) {
                current.evidence = data.evidence
              }
            }
            if (data.assistantMessageId) {
              const withId = findMessage(assistantMessage.key)
              if (withId) {
                withId.id = Number(data.assistantMessageId)
              }
            }
          },
          onErrorEvent: (data) => {
            flushNow()
            const current = findMessage(assistantMessage.key)
            if (current) {
              // 保留已生成内容，只标记失败
              current.status = 'FAILED'
              current.errorCode = data.code
              current.errorMessage = data.message
            }
            error.value = {
              name: 'ApiError',
              code: data.code,
              message: data.message,
              details: {},
              retryable: Boolean(data.retryable),
              status: undefined,
            } as ApiError
          },
          onError: (apiError) => {
            flushNow()
            const current = findMessage(assistantMessage.key)
            if (current) {
              current.status = 'FAILED'
              current.errorCode = apiError.code
              current.errorMessage = apiError.message
            }
            error.value = apiError
          },
          onAbort: () => {
            flushNow()
            const current = findMessage(assistantMessage.key)
            if (current && current.status !== 'FAILED') {
              current.status = 'CANCELLED'
            }
          },
          onEvent: (event: SseEvent) => {
            // 未知事件不崩溃，交由具体回调处理
            void event
          },
        },
        controller.signal,
      )
    } finally {
      flushNow()
      const current = findMessage(assistantMessage.key)
      if (current && current.status === 'PENDING') {
        // 未收到任何事件就结束（如立即取消）
        current.status = 'CANCELLED'
      }
      isStreaming.value = false
      currentRequestId.value = null
      controller = null
      targetKey = null
    }

    return requestId
  }

  async function cancel(): Promise<void> {
    const requestId = currentRequestId.value
    if (!requestId) {
      return
    }
    // 先通知服务端（协作式取消），失败也不阻塞本地停止
    try {
      await post(`/chat/requests/${encodeURIComponent(requestId)}/cancel`)
    } catch {
      // 服务端可能已结束或已清理，本地仍继续 abort
    }
    controller?.abort()
  }

  async function retry(): Promise<string | null> {
    if (!lastQuestion || !lastOptions) {
      return null
    }
    // 移除上一条失败的 assistant 消息，避免重复堆叠
    const last = messages.value[messages.value.length - 1]
    if (last?.role === 'assistant' && last.status === 'FAILED') {
      messages.value = messages.value.slice(0, -1)
    }
    return run(lastQuestion, lastOptions, false)
  }

  function reset(): void {
    controller?.abort()
    controller = null
    flushNow()
    messages.value = []
    isStreaming.value = false
    currentRequestId.value = null
    error.value = null
    sessionId.value = null
    lastQuestion = null
    lastOptions = null
    targetKey = null
    pendingContent = ''
    pendingReasoning = ''
    if (flushTimer) {
      clearTimeout(flushTimer)
      flushTimer = null
    }
  }

  function setMessages(items: ChatMessage[]): void {
    messages.value = items.map((item) => ({ ...item }))
  }

  // 组件卸载时清理定时器，避免泄漏
  onScopeDispose(() => {
    if (flushTimer) {
      clearTimeout(flushTimer)
      flushTimer = null
    }
    controller?.abort()
  })

  return {
    messages,
    isStreaming,
    currentRequestId,
    error,
    sessionId,
    send,
    cancel,
    retry,
    reset,
    setMessages,
    flushCount,
  }
}

/** 后端持久化消息（chat_message）的最小形状。 */
export interface PersistedMessage {
  id: number
  seq: number
  role: 'system' | 'user' | 'assistant'
  content: string
  reasoningContent?: string | null
  status: ChatStatus
  promptTokens?: number | null
  completionTokens?: number | null
  latencyMs?: number | null
  errorCode?: string | null
  errorMessage?: string | null
}

/**
 * 把历史消息映射为问答页视图模型（TASK-042 修复）。
 *
 * 背景：TASK-035 只把历史消息加载到 `sessionStore.messages`，
 * 但问答页渲染的是 `useSseChat` 的 `messages`，导致**打开历史会话后界面是空的**。
 * 该函数负责桥接两者；`system` 角色不展示。
 */
export function fromPersisted(messages: PersistedMessage[]): ChatMessage[] {
  return messages
    .filter((message) => message.role !== 'system')
    .sort((a, b) => a.seq - b.seq)
    .map((message) => ({
      key: `db-${message.id}`,
      id: message.id,
      role: message.role as 'user' | 'assistant',
      content: message.content ?? '',
      reasoning: message.reasoningContent ?? '',
      status: message.status,
      errorCode: message.errorCode ?? undefined,
      errorMessage: message.errorMessage ?? undefined,
      usage:
        message.promptTokens != null && message.completionTokens != null
          ? {
              promptTokens: message.promptTokens,
              completionTokens: message.completionTokens,
              totalTokens: message.promptTokens + message.completionTokens,
            }
          : undefined,
      latencyMs: message.latencyMs ?? undefined,
    }))
}
