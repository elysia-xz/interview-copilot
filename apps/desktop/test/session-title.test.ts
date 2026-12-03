import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import {
  AUTO_TITLE_MAX_CHARS,
  DEFAULT_SESSION_TITLE,
  buildAutoTitle,
  charLength,
  isDefaultTitle,
} from '../src/services/session-title'
import { useSessionStore } from '../src/stores/session'

const ENDPOINT = { baseUrl: 'http://127.0.0.1:18765/api/v1', token: 't' }

describe('UT-SESS-003 自动标题截断规则', () => {
  it('短问题原样使用', () => {
    expect(buildAutoTitle('什么是 volatile')).toBe('什么是 volatile')
  })

  it('恰好 30 字符不截断', () => {
    const text = 'a'.repeat(AUTO_TITLE_MAX_CHARS)
    expect(buildAutoTitle(text)).toBe(text)
  })

  it('超过 30 字符被截断', () => {
    const text = 'a'.repeat(AUTO_TITLE_MAX_CHARS + 10)
    expect(buildAutoTitle(text)).toHaveLength(AUTO_TITLE_MAX_CHARS)
  })

  it('含换行时折叠为空格', () => {
    expect(buildAutoTitle('第一行\n第二行')).toBe('第一行 第二行')
    expect(buildAutoTitle('a\r\n\r\nb')).toBe('a b')
    expect(buildAutoTitle('a\t\tb')).toBe('a b')
  })

  it('去首尾空白', () => {
    expect(buildAutoTitle('   问题   ')).toBe('问题')
  })

  it('空/全空白返回默认标题', () => {
    expect(buildAutoTitle('')).toBe(DEFAULT_SESSION_TITLE)
    expect(buildAutoTitle('   \n\t ')).toBe(DEFAULT_SESSION_TITLE)
    expect(buildAutoTitle(null)).toBe(DEFAULT_SESSION_TITLE)
    expect(buildAutoTitle(undefined)).toBe(DEFAULT_SESSION_TITLE)
  })

  it('emoji 不被切成乱码（按码点截断）', () => {
    const emoji = '😀'.repeat(AUTO_TITLE_MAX_CHARS + 5)
    const title = buildAutoTitle(emoji)

    // 码点长度恰为 30，且不含"半个代理对"（孤立的 U+FFFD 或落单代理）
    expect(charLength(title)).toBe(AUTO_TITLE_MAX_CHARS)
    expect(title).not.toContain('\uFFFD')
    expect(title).toBe('😀'.repeat(AUTO_TITLE_MAX_CHARS))
  })

  it('中英混排在字符边界截断', () => {
    const text = '一二三四五六七八九十'.repeat(5)
    const title = buildAutoTitle(text)
    expect(charLength(title)).toBe(AUTO_TITLE_MAX_CHARS)
    expect(title).toBe('一二三四五六七八九十'.repeat(3))
  })

  it('charLength 按码点计数', () => {
    expect(charLength('abc')).toBe(3)
    expect(charLength('😀')).toBe(1)
    expect(charLength('中文😀')).toBe(3)
  })
})

describe('UT-SESS-003 默认标题判定', () => {
  it('空 / 新对话 / 新会话 视为默认', () => {
    expect(isDefaultTitle(null)).toBe(true)
    expect(isDefaultTitle('')).toBe(true)
    expect(isDefaultTitle('新对话')).toBe(true)
    expect(isDefaultTitle('新会话')).toBe(true)
    expect(isDefaultTitle('  新对话  ')).toBe(true)
  })

  it('用户自定义标题不算默认', () => {
    expect(isDefaultTitle('JVM 内存模型')).toBe(false)
    expect(isDefaultTitle('  ')).toBe(true)
  })
})

describe('UT-SESS-003 新建对话与自动标题联动', () => {
  let calls: Array<{ url: string; method: string; body?: string }>

  beforeEach(() => {
    setActivePinia(createPinia())
    setEndpointProvider(async () => ENDPOINT)
    calls = []
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init: RequestInit) => {
        calls.push({ url: String(url), method: String(init.method), body: init.body as string })
        const method = String(init.method)
        if (method === 'PATCH') {
          const patchBody = JSON.parse(String(init.body)) as Record<string, unknown>
          return new Response(
            JSON.stringify({
              success: true,
              data: { id: 5, title: '新对话', scene: 'QA', ...patchBody },
            }),
            { status: 200, headers: { 'Content-Type': 'application/json' } },
          )
        }
        if (method === 'POST') {
          return new Response(
            JSON.stringify({ success: true, data: { id: 5, title: '新对话', scene: 'QA' } }),
            { status: 200, headers: { 'Content-Type': 'application/json' } },
          )
        }
        return new Response(
          JSON.stringify({
            success: true,
            data: { items: [{ id: 5, title: '新对话', scene: 'QA', messageCount: 0 }], total: 1 },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        )
      }),
    )
  })

  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  async function seedSession(): Promise<void> {
    const store = useSessionStore()
    await store.loadSessions()
    expect(store.sessions).toHaveLength(1)
  }

  it('newChat 清空当前会话与消息', async () => {
    await seedSession()
    const store = useSessionStore()
    store.selectSession(5)
    store.appendMessage({
      id: 1,
      sessionId: 5,
      seq: 1,
      role: 'user',
      content: 'q',
      status: 'COMPLETED',
    })

    store.newChat()

    expect(store.currentSessionId).toBeNull()
    expect(store.messages).toEqual([])
  })

  it('开启自动标题时首问改写默认标题', async () => {
    await seedSession()
    const store = useSessionStore()

    const applied = await store.applyAutoTitle(5, '请解释 JVM 内存模型', { autoTitleEnabled: true })

    expect(applied).toBe(true)
    const patchCall = calls.find((call) => call.method === 'PATCH')
    expect(JSON.parse(patchCall?.body ?? '{}')).toEqual({ title: '请解释 JVM 内存模型' })
    expect(store.sessions[0].title).toBe('请解释 JVM 内存模型')
  })

  it('关闭自动标题时不发 PATCH', async () => {
    await seedSession()
    const store = useSessionStore()

    const applied = await store.applyAutoTitle(5, '问题', { autoTitleEnabled: false })

    expect(applied).toBe(false)
    expect(calls.filter((call) => call.method === 'PATCH')).toHaveLength(0)
  })

  it('标题已是自定义时不覆盖', async () => {
    await seedSession()
    const store = useSessionStore()
    // 模拟服务端已有自定义标题
    store.sessions[0].title = '我的自定义标题'

    const applied = await store.applyAutoTitle(5, '新问题', { autoTitleEnabled: true })

    expect(applied).toBe(false)
    expect(calls.filter((call) => call.method === 'PATCH')).toHaveLength(0)
  })

  it('用户手动改名后不再自动覆盖', async () => {
    await seedSession()
    const store = useSessionStore()

    await store.renameSession(5, '手动标题')
    const applied = await store.applyAutoTitle(5, '新问题', { autoTitleEnabled: true })

    expect(applied).toBe(false)
    expect(store.sessions[0].title).toBe('手动标题')
    // 只有手动改名那一次 PATCH
    expect(calls.filter((call) => call.method === 'PATCH')).toHaveLength(1)
  })

  it('空问题不产生标题变更', async () => {
    await seedSession()
    const store = useSessionStore()

    const applied = await store.applyAutoTitle(5, '   ', { autoTitleEnabled: true })

    expect(applied).toBe(false)
    expect(calls.filter((call) => call.method === 'PATCH')).toHaveLength(0)
  })

  it('会话不存在时不报错也不发 PATCH', async () => {
    await seedSession()
    const store = useSessionStore()

    const applied = await store.applyAutoTitle(999, '问题', { autoTitleEnabled: true })

    expect(applied).toBe(false)
    expect(calls.filter((call) => call.method === 'PATCH')).toHaveLength(0)
  })
})
