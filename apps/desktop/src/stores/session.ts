import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { get, post, patch, del } from '../services/http'
import type { PageResult } from '@interview-copilot/shared'

/** 会话与消息（TASK-010 骨架；TASK-026/030 接入 API 与 SSE）。 */
export interface SessionSummary {
  id: number
  title: string
  scene: string
  providerId?: number | null
  modelKey?: string | null
  promptCode?: string | null
  systemPrompt?: string | null
  messageCount?: number
  lastMessageAt?: string | null
  createdAt?: string
  updatedAt?: string
  pinned?: boolean
  archived?: boolean
}

export interface MessageSummary {
  id: number
  sessionId: number
  seq: number
  role: 'system' | 'user' | 'assistant'
  content: string
  reasoningContent?: string | null
  status: 'PENDING' | 'STREAMING' | 'COMPLETED' | 'FAILED' | 'CANCELLED'
  providerId?: number | null
  modelKey?: string | null
  promptTokens?: number | null
  completionTokens?: number | null
  latencyMs?: number | null
  errorCode?: string | null
  errorMessage?: string | null
  createdAt?: string
}

export const useSessionStore = defineStore('session', () => {
  const sessions = ref<SessionSummary[]>([])
  const total = ref(0)
  const currentSessionId = ref<number | null>(null)
  const messages = ref<MessageSummary[]>([])
  const streaming = ref(false)
  const loadingSessions = ref(false)
  const loadingMessages = ref(false)
  const lastError = ref<string | null>(null)

  const currentSession = computed(
    () => sessions.value.find((session) => session.id === currentSessionId.value) ?? null,
  )

  function selectSession(id: number | null): void {
    currentSessionId.value = id
    if (id === null) {
      messages.value = []
    }
  }

  function appendMessage(message: MessageSummary): void {
    messages.value = [...messages.value, message]
  }

  function setStreaming(value: boolean): void {
    streaming.value = value
  }

  /** GET /chat/sessions（分页 + 可选 keyword/archived）。 */
  async function loadSessions(
    params: { page?: number; size?: number; keyword?: string; archived?: boolean } = {},
  ): Promise<void> {
    loadingSessions.value = true
    lastError.value = null
    try {
      const query = new URLSearchParams()
      query.set('page', String(params.page ?? 1))
      query.set('size', String(params.size ?? 50))
      if (params.keyword) {
        query.set('keyword', params.keyword)
      }
      if (params.archived !== undefined) {
        query.set('archived', String(params.archived))
      }
      const page = await get<PageResult<SessionSummary>>(`/chat/sessions?${query.toString()}`)
      sessions.value = page.items
      total.value = page.total
    } catch (error) {
      lastError.value = (error as Error).message
      throw error
    } finally {
      loadingSessions.value = false
    }
  }

  /** POST /chat/sessions。 */
  async function createSession(input: {
    title?: string
    scene?: string
    providerId?: number | null
    modelKey?: string | null
    promptCode?: string | null
  }): Promise<SessionSummary> {
    const created = await post<SessionSummary>('/chat/sessions', input)
    sessions.value = [created, ...sessions.value]
    currentSessionId.value = created.id
    messages.value = []
    return created
  }

  /** GET /chat/sessions/{id}/messages。 */
  async function loadMessages(id: number, afterSeq?: number): Promise<void> {
    loadingMessages.value = true
    lastError.value = null
    try {
      const query = afterSeq === undefined ? '' : `?afterSeq=${afterSeq}`
      const data = await get<{ items: MessageSummary[] }>(`/chat/sessions/${id}/messages${query}`)
      if (afterSeq === undefined) {
        messages.value = data.items
      } else {
        // 增量补拉：按 seq 去重后追加
        const known = new Set(messages.value.map((item) => item.seq))
        messages.value = [...messages.value, ...data.items.filter((item) => !known.has(item.seq))]
      }
      currentSessionId.value = id
    } catch (error) {
      lastError.value = (error as Error).message
      throw error
    } finally {
      loadingMessages.value = false
    }
  }

  /** PATCH /chat/sessions/{id}。 */
  async function updateSession(
    id: number,
    patchBody: { title?: string; pinned?: boolean; archived?: boolean },
  ): Promise<SessionSummary> {
    const updated = await patch<SessionSummary>(`/chat/sessions/${id}`, patchBody)
    sessions.value = sessions.value.map((session) => (session.id === id ? updated : session))
    return updated
  }

  /** DELETE /chat/sessions/{id}。 */
  async function deleteSession(id: number): Promise<void> {
    await del(`/chat/sessions/${id}`)
    sessions.value = sessions.value.filter((session) => session.id !== id)
    if (currentSessionId.value === id) {
      currentSessionId.value = null
      messages.value = []
    }
  }

  /** DELETE /chat/sessions/{id}/messages（清空消息）。 */
  async function clearMessages(id: number): Promise<number> {
    const data = await del<{ sessionId: number; deletedCount: number }>(
      `/chat/sessions/${id}/messages`,
    )
    if (currentSessionId.value === id) {
      messages.value = []
    }
    return data.deletedCount
  }

  return {
    sessions,
    total,
    currentSessionId,
    messages,
    streaming,
    loadingSessions,
    loadingMessages,
    lastError,
    currentSession,
    selectSession,
    appendMessage,
    setStreaming,
    loadSessions,
    createSession,
    loadMessages,
    updateSession,
    deleteSession,
    clearMessages,
  }
})
