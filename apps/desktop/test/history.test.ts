import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'
import { SEARCH_DEBOUNCE_MS, createDebouncer } from '../src/services/debounce'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import { useSessionStore } from '../src/stores/session'

const ENDPOINT = { baseUrl: 'http://127.0.0.1:18765/api/v1', token: 't' }

describe('UT-HIST-001 搜索防抖', () => {
  afterEach(() => vi.useRealTimers())

  it('连续输入只触发一次', () => {
    vi.useFakeTimers()
    const fn = vi.fn()
    const debouncer = createDebouncer(fn, SEARCH_DEBOUNCE_MS)

    debouncer.trigger('J')
    debouncer.trigger('JV')
    debouncer.trigger('JVM')
    expect(fn).not.toHaveBeenCalled()

    vi.advanceTimersByTime(SEARCH_DEBOUNCE_MS)
    expect(fn).toHaveBeenCalledTimes(1)
    expect(fn).toHaveBeenCalledWith('JVM')
  })

  it('间隔超过窗口时各触发一次', () => {
    vi.useFakeTimers()
    const fn = vi.fn()
    const debouncer = createDebouncer(fn, SEARCH_DEBOUNCE_MS)

    debouncer.trigger('a')
    vi.advanceTimersByTime(SEARCH_DEBOUNCE_MS)
    debouncer.trigger('b')
    vi.advanceTimersByTime(SEARCH_DEBOUNCE_MS)

    expect(fn).toHaveBeenCalledTimes(2)
  })

  it('cancel 后不再触发（清空搜索时立即请求）', () => {
    vi.useFakeTimers()
    const fn = vi.fn()
    const debouncer = createDebouncer(fn, SEARCH_DEBOUNCE_MS)

    debouncer.trigger('a')
    debouncer.cancel()
    vi.advanceTimersByTime(SEARCH_DEBOUNCE_MS * 2)

    expect(fn).not.toHaveBeenCalled()
    expect(debouncer.pending()).toBe(false)
  })

  it('flush 立即执行待处理调用且只执行一次', () => {
    vi.useFakeTimers()
    const fn = vi.fn()
    const debouncer = createDebouncer(fn, SEARCH_DEBOUNCE_MS)

    debouncer.trigger('x')
    debouncer.flush()
    expect(fn).toHaveBeenCalledTimes(1)

    vi.advanceTimersByTime(SEARCH_DEBOUNCE_MS)
    expect(fn).toHaveBeenCalledTimes(1)
  })
})

describe('UT-HIST-002 会话列表 action', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    setEndpointProvider(async () => ENDPOINT)
  })

  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  function pageOf(items: unknown[], total = items.length): Response {
    return new Response(JSON.stringify({ success: true, data: { items, total, page: 1, size: 20 } }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    })
  }

  it('分页参数正确传递给后端', async () => {
    const fetchMock = vi.fn(async () => pageOf([]))
    vi.stubGlobal('fetch', fetchMock)

    await useSessionStore().loadSessions({ page: 2, size: 20, keyword: 'JVM', archived: false })

    const url = String(fetchMock.mock.calls[0][0])
    expect(url).toContain('page=2')
    expect(url).toContain('size=20')
    expect(url).toContain('keyword=JVM')
    expect(url).toContain('archived=false')
  })

  it('省略 keyword/archived 时不出现在 query 中', async () => {
    const fetchMock = vi.fn(async () => pageOf([]))
    vi.stubGlobal('fetch', fetchMock)

    await useSessionStore().loadSessions({ page: 1, size: 20 })

    const url = String(fetchMock.mock.calls[0][0])
    expect(url).not.toContain('keyword=')
    expect(url).not.toContain('archived=')
  })

  it('写入 items 与 total', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        pageOf([{ id: 1, title: '会话一', scene: 'QA', messageCount: 2 }], 42),
      ),
    )

    const store = useSessionStore()
    await store.loadSessions()

    expect(store.sessions).toHaveLength(1)
    expect(store.sessions[0].title).toBe('会话一')
    expect(store.total).toBe(42)
    expect(store.loadingSessions).toBe(false)
  })

  it('失败时记录 lastError 并抛出', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(
        async () =>
          new Response(
            JSON.stringify({
              success: false,
              error: { code: 'COMMON_INTERNAL_ERROR', message: 'boom', details: {} },
            }),
            { status: 500, headers: { 'Content-Type': 'application/json' } },
          ),
      ),
    )

    const store = useSessionStore()
    await expect(store.loadSessions()).rejects.toBeTruthy()
    expect(store.lastError).toContain('boom')
    expect(store.loadingSessions).toBe(false)
  })

  it('翻页时替换列表，不累加（无重复/遗漏）', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(pageOf([{ id: 1, title: 'a', scene: 'QA' }], 40))
      .mockResolvedValueOnce(pageOf([{ id: 2, title: 'b', scene: 'QA' }], 40))
    vi.stubGlobal('fetch', fetchMock)

    const store = useSessionStore()
    await store.loadSessions({ page: 1 })
    await store.loadSessions({ page: 2 })

    expect(store.sessions).toHaveLength(1)
    expect(store.sessions[0].id).toBe(2)
    expect(store.total).toBe(40)
  })
})

describe('UT-HIST-003 打开会话与消息载入', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    setEndpointProvider(async () => ENDPOINT)
  })

  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  function messagesOf(items: unknown[]): Response {
    return new Response(JSON.stringify({ success: true, data: { items } }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    })
  }

  it('loadMessages 全量载入并设置当前会话', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        messagesOf([
          { id: 10, sessionId: 5, seq: 1, role: 'user', content: 'q', status: 'COMPLETED' },
          { id: 11, sessionId: 5, seq: 2, role: 'assistant', content: 'a', status: 'COMPLETED' },
        ]),
      ),
    )

    const store = useSessionStore()
    await store.loadMessages(5)

    expect(store.currentSessionId).toBe(5)
    expect(store.messages).toHaveLength(2)
    expect(store.messages[1].content).toBe('a')
  })

  it('afterSeq 增量按 seq 去重追加', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(
        messagesOf([{ id: 1, sessionId: 5, seq: 1, role: 'user', content: 'a', status: 'COMPLETED' }]),
      )
      .mockResolvedValueOnce(
        messagesOf([
          { id: 1, sessionId: 5, seq: 1, role: 'user', content: 'a', status: 'COMPLETED' },
          { id: 2, sessionId: 5, seq: 2, role: 'assistant', content: 'b', status: 'COMPLETED' },
        ]),
      )
    vi.stubGlobal('fetch', fetchMock)

    const store = useSessionStore()
    await store.loadMessages(5)
    await store.loadMessages(5, 1)

    expect(store.messages).toHaveLength(2)
    expect(store.messages.map((m) => m.seq)).toEqual([1, 2])
    expect(String(fetchMock.mock.calls[1][0])).toContain('afterSeq=1')
  })

  it('selectSession(null) 清空消息', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        messagesOf([{ id: 1, sessionId: 5, seq: 1, role: 'user', content: 'a', status: 'COMPLETED' }]),
      ),
    )
    const store = useSessionStore()
    await store.loadMessages(5)

    store.selectSession(null)

    expect(store.currentSessionId).toBeNull()
    expect(store.messages).toEqual([])
  })
})
