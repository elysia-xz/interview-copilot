import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import { TITLE_MAX_LENGTH, useSessionStore } from '../src/stores/session'

const ENDPOINT = { baseUrl: 'http://127.0.0.1:18765/api/v1', token: 't' }

interface FetchCall {
  url: string
  method: string
  body?: string
}

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

const SESSION = {
  id: 7,
  title: 'JVM 内存模型',
  scene: 'QA',
  messageCount: 4,
  pinned: false,
  archived: false,
  lastMessageAt: '2026-12-03T01:00:00.000Z',
}

describe('UT-SESS-ACT 会话管理 action', () => {
  let calls: FetchCall[]

  beforeEach(() => {
    setActivePinia(createPinia())
    setEndpointProvider(async () => ENDPOINT)
    calls = []
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init: RequestInit) => {
        calls.push({
          url: String(url),
          method: String(init.method),
          body: init.body === undefined ? undefined : String(init.body),
        })
        const method = String(init.method)
        if (method === 'PATCH') {
          const patchBody = JSON.parse(String(init.body)) as Record<string, unknown>
          return jsonResponse({ success: true, data: { ...SESSION, ...patchBody } })
        }
        if (method === 'DELETE') {
          if (String(url).endsWith('/messages')) {
            return jsonResponse({ success: true, data: { sessionId: 7, deletedCount: 4 } })
          }
          return jsonResponse({ success: true, data: { id: 7, deleted: true } })
        }
        return jsonResponse({ success: true, data: { items: [SESSION], total: 1 } })
      }),
    )
  })

  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  async function seed(): Promise<void> {
    const store = useSessionStore()
    await store.loadSessions()
    expect(store.sessions).toHaveLength(1)
  }

  it('置顶调用 PATCH 且更新列表项', async () => {
    await seed()
    const store = useSessionStore()

    await store.setPinned(7, true)

    expect(calls.at(-1)?.method).toBe('PATCH')
    expect(calls.at(-1)?.url).toContain('/chat/sessions/7')
    expect(JSON.parse(calls.at(-1)?.body ?? '{}')).toEqual({ pinned: true })
    expect(store.sessions[0].pinned).toBe(true)
  })

  it('取消置顶传 pinned=false', async () => {
    await seed()
    const store = useSessionStore()
    await store.setPinned(7, true)

    await store.setPinned(7, false)

    expect(JSON.parse(calls.at(-1)?.body ?? '{}')).toEqual({ pinned: false })
    expect(store.sessions[0].pinned).toBe(false)
  })

  it('归档 / 取消归档', async () => {
    await seed()
    const store = useSessionStore()

    await store.setArchived(7, true)
    expect(JSON.parse(calls.at(-1)?.body ?? '{}')).toEqual({ archived: true })
    expect(store.sessions[0].archived).toBe(true)

    await store.setArchived(7, false)
    expect(store.sessions[0].archived).toBe(false)
  })

  it('改名去首尾空格后提交', async () => {
    await seed()
    const store = useSessionStore()

    await store.renameSession(7, '  新标题  ')

    expect(JSON.parse(calls.at(-1)?.body ?? '{}')).toEqual({ title: '新标题' })
    expect(store.sessions[0].title).toBe('新标题')
  })

  it('空标题被本地拒绝且不发请求', async () => {
    await seed()
    const store = useSessionStore()
    const before = calls.length

    await expect(store.renameSession(7, '   ')).rejects.toThrow('标题不能为空')
    expect(calls.length).toBe(before)
  })

  it('超长标题被本地拒绝且不发请求', async () => {
    await seed()
    const store = useSessionStore()
    const before = calls.length

    await expect(store.renameSession(7, 'x'.repeat(TITLE_MAX_LENGTH + 1))).rejects.toThrow(
      `标题不能超过 ${TITLE_MAX_LENGTH} 个字符`,
    )
    expect(calls.length).toBe(before)
  })

  it('边界：恰好 100 字符允许', async () => {
    await seed()
    const store = useSessionStore()
    const title = 'x'.repeat(TITLE_MAX_LENGTH)

    await store.renameSession(7, title)

    expect(store.sessions[0].title).toBe(title)
  })

  it('删除会话：调用 DELETE 并移除列表项、清空当前会话', async () => {
    await seed()
    const store = useSessionStore()
    store.selectSession(7)
    store.appendMessage({
      id: 1,
      sessionId: 7,
      seq: 1,
      role: 'user',
      content: 'q',
      status: 'COMPLETED',
    })

    await store.deleteSession(7)

    expect(calls.at(-1)?.method).toBe('DELETE')
    expect(calls.at(-1)?.url).toContain('/chat/sessions/7')
    expect(store.sessions).toHaveLength(0)
    expect(store.total).toBe(0)
    expect(store.currentSessionId).toBeNull()
    expect(store.messages).toEqual([])
  })

  it('删除非当前会话不清空当前消息', async () => {
    await seed()
    const store = useSessionStore()
    store.selectSession(999)
    store.appendMessage({
      id: 1,
      sessionId: 999,
      seq: 1,
      role: 'user',
      content: 'keep',
      status: 'COMPLETED',
    })

    await store.deleteSession(7)

    expect(store.currentSessionId).toBe(999)
    expect(store.messages).toHaveLength(1)
  })

  it('清空消息：调用 DELETE /messages 并同步 messageCount/lastMessageAt', async () => {
    await seed()
    const store = useSessionStore()
    store.selectSession(7)
    store.appendMessage({
      id: 1,
      sessionId: 7,
      seq: 1,
      role: 'user',
      content: 'q',
      status: 'COMPLETED',
    })

    const deleted = await store.clearMessages(7)

    expect(deleted).toBe(4)
    expect(calls.at(-1)?.url).toContain('/chat/sessions/7/messages')
    expect(store.messages).toEqual([])
    expect(store.sessions[0].messageCount).toBe(0)
    expect(store.sessions[0].lastMessageAt).toBeNull()
  })

  it('404 与 409 错误原样抛出，供 UI 提示', async () => {
    await seed()
    const store = useSessionStore()
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        jsonResponse(
          {
            success: false,
            error: { code: 'COMMON_CONFLICT', message: '数据已被修改', details: {} },
          },
          409,
        ),
      ),
    )

    await expect(store.setPinned(7, true)).rejects.toMatchObject({ code: 'COMMON_CONFLICT' })
  })
})
