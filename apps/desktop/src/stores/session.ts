import { defineStore } from 'pinia'
import { computed, ref } from 'vue'

/** 会话与消息（TASK-010 骨架；TASK-026/030 接入 API 与 SSE）。 */
export interface SessionSummary {
  id: number
  title: string
  scene: string
  lastMessageAt?: string
  pinned?: boolean
  archived?: boolean
}

export interface MessageSummary {
  id: number
  sessionId: number
  seq: number
  role: 'system' | 'user' | 'assistant'
  content: string
  status: 'PENDING' | 'STREAMING' | 'COMPLETED' | 'FAILED' | 'CANCELLED'
}

export const useSessionStore = defineStore('session', () => {
  const sessions = ref<SessionSummary[]>([])
  const currentSessionId = ref<number | null>(null)
  const messages = ref<MessageSummary[]>([])
  const streaming = ref(false)

  const currentSession = computed(
    () => sessions.value.find((session) => session.id === currentSessionId.value) ?? null
  )

  function selectSession(id: number | null): void {
    currentSessionId.value = id
    messages.value = []
  }

  function appendMessage(message: MessageSummary): void {
    messages.value = [...messages.value, message]
  }

  /** 预留给 TASK-026：GET /chat/sessions。 */
  async function loadSessions(): Promise<void> {
    sessions.value = sessions.value ?? []
  }

  return {
    sessions,
    currentSessionId,
    messages,
    streaming,
    currentSession,
    selectSession,
    appendMessage,
    loadSessions,
  }
})
