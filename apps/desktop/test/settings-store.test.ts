import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { ApiError, resetEndpointCache, setEndpointProvider } from '../src/services/http'
import {
  SETTING_DEFAULTS,
  SETTING_LIMITS,
  useSettingsStore,
  validateSetting,
} from '../src/stores/settings'

const ENDPOINT = { baseUrl: 'http://127.0.0.1:18765/api/v1', token: 't' }

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

/** 后端返回的全量设置（12 键）。 */
function serverSettings(overrides: Record<string, string> = {}): Record<string, string> {
  return { ...SETTING_DEFAULTS, 'chat.contextMessageLimit': '30', ...overrides }
}

describe('UT-SET-003 前端校验与后端规则一致', () => {
  it('上下文条数边界', () => {
    expect(validateSetting('chat.contextMessageLimit', '1')).toBeNull()
    expect(validateSetting('chat.contextMessageLimit', '100')).toBeNull()
    expect(validateSetting('chat.contextMessageLimit', '0')).not.toBeNull()
    expect(validateSetting('chat.contextMessageLimit', '101')).not.toBeNull()
    expect(validateSetting('chat.contextMessageLimit', 'abc')).not.toBeNull()
  })

  it('透明度边界', () => {
    expect(validateSetting('ui.floating.opacity', '0.6')).toBeNull()
    expect(validateSetting('ui.floating.opacity', '1.0')).toBeNull()
    expect(validateSetting('ui.floating.opacity', '0.5')).not.toBeNull()
    expect(validateSetting('ui.floating.opacity', '1.1')).not.toBeNull()
  })

  it('主题枚举', () => {
    for (const theme of ['system', 'light', 'dark']) {
      expect(validateSetting('app.theme', theme)).toBeNull()
    }
    expect(validateSetting('app.theme', 'blue')).not.toBeNull()
  })

  it('语言仅 zh-CN', () => {
    expect(validateSetting('app.language', 'zh-CN')).toBeNull()
    expect(validateSetting('app.language', 'en-US')).not.toBeNull()
  })

  it('布尔键', () => {
    for (const key of ['chat.autoTitle', 'ui.floating.alwaysOnTop', 'privacy.logPromptContent', 'tray.enabled']) {
      expect(validateSetting(key, 'true')).toBeNull()
      expect(validateSetting(key, 'false')).toBeNull()
      expect(validateSetting(key, '1')).not.toBeNull()
    }
  })

  it('常量与后端保持一致', () => {
    expect(SETTING_LIMITS.contextMessageLimitMin).toBe(1)
    expect(SETTING_LIMITS.contextMessageLimitMax).toBe(100)
    expect(SETTING_LIMITS.opacityMin).toBe(0.6)
    expect(SETTING_LIMITS.opacityMax).toBe(1.0)
  })
})

describe('UT-SET-003 加载与脏值', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    setEndpointProvider(async () => ENDPOINT)
  })

  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('加载后回显服务端值且无脏值', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => jsonResponse({ success: true, data: serverSettings() })),
    )

    const store = useSettingsStore()
    await store.load()

    expect(store.get('chat.contextMessageLimit')).toBe('30')
    expect(store.isDirty).toBe(false)
    expect(store.loaded).toBe(true)
  })

  it('缺少的键用默认值补齐', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        jsonResponse({ success: true, data: { 'app.theme': 'dark' } }),
      ),
    )

    const store = useSettingsStore()
    await store.load()

    expect(store.get('app.theme')).toBe('dark')
    expect(store.get('app.language')).toBe('zh-CN')
    expect(store.get('privacy.logPromptContent')).toBe('false')
  })

  it('编辑后 dirtyKeys 只含变更键', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => jsonResponse({ success: true, data: serverSettings() })))
    const store = useSettingsStore()
    await store.load()

    store.set('app.theme', 'dark')
    store.set('chat.autoTitle', 'false')

    expect(store.dirtyKeys.sort()).toEqual(['app.theme', 'chat.autoTitle'])
    expect(store.isDirty).toBe(true)
  })

  it('改回原值后不再是脏值', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => jsonResponse({ success: true, data: serverSettings() })))
    const store = useSettingsStore()
    await store.load()

    store.set('app.theme', 'dark')
    store.set('app.theme', 'system')

    expect(store.isDirty).toBe(false)
  })

  it('revert 放弃编辑', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => jsonResponse({ success: true, data: serverSettings() })))
    const store = useSettingsStore()
    await store.load()

    store.set('app.theme', 'dark')
    store.revert()

    expect(store.get('app.theme')).toBe('system')
    expect(store.isDirty).toBe(false)
  })
})

describe('UT-SET-003 保存与回滚', () => {
  let calls: Array<{ url: string; method: string; body?: string }>

  beforeEach(() => {
    setActivePinia(createPinia())
    setEndpointProvider(async () => ENDPOINT)
    calls = []
  })

  afterEach(() => {
    vi.restoreAllMocks()
    resetEndpointCache()
  })

  it('只提交变更键', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init: RequestInit) => {
        calls.push({ url: String(url), method: String(init.method), body: init.body as string })
        if (String(init.method) === 'PUT') {
          const items = JSON.parse(String(init.body)).items as Record<string, string>
          return jsonResponse({ success: true, data: { ...serverSettings(), ...items } })
        }
        return jsonResponse({ success: true, data: serverSettings() })
      }),
    )

    const store = useSettingsStore()
    await store.load()
    store.set('app.theme', 'dark')
    store.set('chat.contextMessageLimit', '50')
    await store.save()

    const putCall = calls.find((call) => call.method === 'PUT')
    expect(putCall).toBeTruthy()
    expect(JSON.parse(putCall?.body ?? '{}').items).toEqual({
      'app.theme': 'dark',
      'chat.contextMessageLimit': '50',
    })
  })

  it('无变更时不发请求', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init: RequestInit) => {
        calls.push({ url: String(url), method: String(init.method) })
        return jsonResponse({ success: true, data: serverSettings() })
      }),
    )

    const store = useSettingsStore()
    await store.load()
    await store.save()

    expect(calls.filter((call) => call.method === 'PUT')).toHaveLength(0)
  })

  it('本地校验失败时不发请求且抛 400', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init: RequestInit) => {
        calls.push({ url: String(url), method: String(init.method) })
        return jsonResponse({ success: true, data: serverSettings() })
      }),
    )

    const store = useSettingsStore()
    await store.load()
    store.set('ui.floating.opacity', '0.5')

    await expect(store.save()).rejects.toBeInstanceOf(ApiError)
    expect(calls.filter((call) => call.method === 'PUT')).toHaveLength(0)
  })

  it('服务端 400 时回滚并保留错误', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (_url: string, init: RequestInit) => {
        if (String(init.method) === 'PUT') {
          return jsonResponse(
            {
              success: false,
              error: { code: 'COMMON_VALIDATION_FAILED', message: '参数校验失败', details: {} },
              traceId: 't-1',
            },
            400,
          )
        }
        return jsonResponse({ success: true, data: serverSettings() })
      }),
    )

    const store = useSettingsStore()
    await store.load()
    const original = store.get('app.theme')
    store.set('app.theme', 'dark')

    await expect(store.save()).rejects.toBeTruthy()

    expect(store.get('app.theme')).toBe(original)
    expect(store.lastError?.code).toBe('COMMON_VALIDATION_FAILED')
    expect(store.saving).toBe(false)
  })

  it('网络错误时同样回滚', async () => {
    let putAttempted = false
    vi.stubGlobal(
      'fetch',
      vi.fn(async (_url: string, init: RequestInit) => {
        if (String(init.method) === 'PUT') {
          putAttempted = true
          throw new TypeError('Failed to fetch')
        }
        return jsonResponse({ success: true, data: serverSettings() })
      }),
    )

    const store = useSettingsStore()
    await store.load()
    store.set('chat.autoTitle', 'false')

    await expect(store.save()).rejects.toBeTruthy()
    expect(putAttempted).toBe(true)
    expect(store.get('chat.autoTitle')).toBe('true')
    expect(store.isDirty).toBe(false)
  })

  it('保存成功后快照更新、脏值清空', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (_url: string, init: RequestInit) => {
        if (String(init.method) === 'PUT') {
          const items = JSON.parse(String(init.body)).items as Record<string, string>
          return jsonResponse({ success: true, data: { ...serverSettings(), ...items } })
        }
        return jsonResponse({ success: true, data: serverSettings() })
      }),
    )

    const store = useSettingsStore()
    await store.load()
    store.set('app.theme', 'dark')
    await store.save()

    expect(store.get('app.theme')).toBe('dark')
    expect(store.isDirty).toBe(false)
  })
})
