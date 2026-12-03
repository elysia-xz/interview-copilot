import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { get, post, patch, del } from '../services/http'
import { mergeBySeq } from '../composables/useAutoScroll'
import { buildAutoTitle, isDefaultTitle, DEFAULT_SESSION_TITLE } from '../services/session-title'
import type { PageResult } from '@interview-copilot/shared'

/** 会话与消息（TASK-010 骨架；TASK-026/030 接入 API 与 SSE；TASK-034 管理操作）。 */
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

/** 标题上限（与 API.md §5.6.4 一致）。 */
export const TITLE_MAX_LENGTH = 100

export const useSessionStore = defineStore('session', () => {
  const sessions = ref<SessionSummary[]>([])
  const total = ref(0)
  const currentSessionId = ref<number | null>(null)
  const messages = ref<MessageSummary[]>([])
  const streaming = ref(false)
  const loadingSessions = ref(false)
  const loadingMessages = ref(false)
  const lastError = ref<string | null>(null)
  /** 用户手动改过标题的会话 id（仅 UI 状态，不持久化；TASK-039）。 */
  const manuallyRenamed = ref<Set<number>>(new Set())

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
        // 增量补拉：按 seq 去重并保持升序（后到的覆盖先到的）
        messages.value = mergeBySeq(messages.value, data.items)
      }
      currentSessionId.value = id
    } catch (error) {
      lastError.value = (error as Error).message
      throw error
    } finally {
      loadingMessages.value = false
    }
  }

  /** 新建对话：清空当前会话，进入空态（TASK-039）。 */
  function newChat(): void {
    currentSessionId.value = null
    messages.value = []
    lastError.value = null
  }

  /**
   * 首问后按需自动设置标题（TASK-039）。
   *
   * 条件：开关开启 + 当前标题仍是默认 + 用户未手动改名。
   * 返回是否真的发起了 PATCH。
   */
  async function applyAutoTitle(
    id: number,
    question: string,
    options: { autoTitleEnabled: boolean },
  ): Promise<boolean> {
    if (!options.autoTitleEnabled || manuallyRenamed.value.has(id)) {
      return false
    }
    const session = sessions.value.find((item) => item.id === id)
    if (!session || !isDefaultTitle(session.title)) {
      return false
    }
    const title = buildAutoTitle(question)
    if (title === DEFAULT_SESSION_TITLE || title === session.title) {
      return false
    }
    const updated = await patch<SessionSummary>(`/chat/sessions/${id}`, { title })
    replaceSession(updated)
    return true
  }

  /** 用服务端返回的最新对象替换列表中对应项。 */
  function replaceSession(updated: SessionSummary): void {
    sessions.value = sessions.value.map((session) =>
      session.id === updated.id ? { ...session, ...updated } : session,
    )
  }

  /**
   * PATCH /chat/sessions/{id}（TASK-034）。
   *
   * @throws 400 标题非法；404 会话不存在；409 冲突
   */
  async function updateSession(
    id: number,
    patchBody: { title?: string; pinned?: boolean; archived?: boolean },
  ): Promise<SessionSummary> {
    if (patchBody.title !== undefined) {
      const title = patchBody.title.trim()
      if (!title) {
        throw new Error('标题不能为空')
      }
      if (title.length > TITLE_MAX_LENGTH) {
        throw new Error(`标题不能超过 ${TITLE_MAX_LENGTH} 个字符`)
      }
      patchBody = { ...patchBody, title }
    }
    const updated = await patch<SessionSummary>(`/chat/sessions/${id}`, patchBody)
    replaceSession(updated)
    return updated
  }

  /** 置顶 / 取消置顶。 */
  async function setPinned(id: number, pinned: boolean): Promise<SessionSummary> {
    return updateSession(id, { pinned })
  }

  /** 归档 / 取消归档。 */
  async function setArchived(id: number, archived: boolean): Promise<SessionSummary> {
    return updateSession(id, { archived })
  }

  /** 改名（手动改名后不再被自动标题覆盖）。 */
  async function renameSession(id: number, title: string): Promise<SessionSummary> {
    const updated = await updateSession(id, { title })
    manuallyRenamed.value = new Set([...manuallyRenamed.value, id])
    return updated
  }

  /** DELETE /chat/sessions/{id}（级联删除消息）。 */
  async function deleteSession(id: number): Promise<void> {
    await del(`/chat/sessions/${id}`)
    sessions.value = sessions.value.filter((session) => session.id !== id)
    total.value = Math.max(0, total.value - 1)
    if (currentSessionId.value === id) {
      currentSessionId.value = null
      messages.value = []
    }
  }

  /** DELETE /chat/sessions/{id}/messages（清空消息，保留会话）。 */
  async function clearMessages(id: number): Promise<number> {
    const data = await del<{ sessionId: number; deletedCount: number }>(
      `/chat/sessions/${id}/messages`,
    )
    if (currentSessionId.value === id) {
      messages.value = []
    }
    // 同步列表中的 message_count / lastMessageAt，避免列表与详情不一致
    sessions.value = sessions.value.map((session) =>
      session.id === id
        ? { ...session, messageCount: 0, lastMessageAt: null }
        : session,
    )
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
    newChat,
    applyAutoTitle,
    manuallyRenamed,
    setStreaming,
    loadSessions,
    createSession,
    loadMessages,
    updateSession,
    setPinned,
    setArchived,
    renameSession,
    deleteSession,
    clearMessages,
  }
})
