import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { resetEndpointCache, setEndpointProvider } from '../src/services/http'
import {
  THEME_LABELS,
  THEME_SETTING_KEY,
  isThemePreference,
  normalizeThemePreference,
  resolveTheme,
} from '../src/services/theme'
import {
  appliedTheme,
  applyThemePreference,
  applyThemeToDocument,
  systemPrefersDark,
  watchSystemTheme,
} from '../src/composables/useTheme'
import { createThemeController } from '../src/composables/useThemeController'

/**
 * UT-THEME-001：主题三态解析与持久化（TASK-048）。
 */

/** 可控的 matchMedia 替身。 */
function stubMatchMedia(initialDark: boolean) {
  const listeners = new Set<(event: MediaQueryListEvent) => void>()
  const state = { matches: initialDark }
  const media = {
    get matches() {
      return state.matches
    },
    media: '(prefers-color-scheme: dark)',
    addEventListener: (_: string, listener: (event: MediaQueryListEvent) => void) => {
      listeners.add(listener)
    },
    removeEventListener: (_: string, listener: (event: MediaQueryListEvent) => void) => {
      listeners.delete(listener)
    },
  }
  vi.stubGlobal('matchMedia', () => media)
  return {
    setDark(value: boolean) {
      state.matches = value
      for (const listener of listeners) {
        listener({ matches: value } as MediaQueryListEvent)
      }
    },
    listenerCount: () => listeners.size,
  }
}

describe('UT-THEME-001 解析规则', () => {
  it('system 跟随系统', () => {
    expect(resolveTheme('system', true)).toBe('dark')
    expect(resolveTheme('system', false)).toBe('light')
  })

  it('light/dark 强制指定', () => {
    expect(resolveTheme('light', true)).toBe('light')
    expect(resolveTheme('dark', false)).toBe('dark')
  })

  it('非法值归一为 system', () => {
    expect(normalizeThemePreference('blue')).toBe('system')
    expect(normalizeThemePreference(null)).toBe('system')
    expect(normalizeThemePreference('')).toBe('system')
    expect(isThemePreference('DARK')).toBe(false)
  })

  it('中文名映射齐全', () => {
    expect(THEME_LABELS.system).toBe('跟随系统')
    expect(THEME_LABELS.light).toBe('浅色')
    expect(THEME_LABELS.dark).toBe('深色')
  })
})

describe('UT-THEME-001 DOM 应用与系统监听', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('applyThemeToDocument 同时设置 data-theme 与 dark class', () => {
    applyThemeToDocument('dark')
    expect(document.documentElement.getAttribute('data-theme')).toBe('dark')
    expect(document.documentElement.classList.contains('dark')).toBe(true)

    applyThemeToDocument('light')
    expect(document.documentElement.getAttribute('data-theme')).toBe('light')
    expect(document.documentElement.classList.contains('dark')).toBe(false)
  })

  it('systemPrefersDark 读取 matchMedia', () => {
    stubMatchMedia(true)
    expect(systemPrefersDark()).toBe(true)
    stubMatchMedia(false)
    expect(systemPrefersDark()).toBe(false)
  })

  it('system 模式下系统切换后立即跟随（无需重启）', () => {
    const media = stubMatchMedia(false)
    const preference = 'system' as const
    const changes: string[] = []
    const watcher = watchSystemTheme(
      () => preference,
      (theme) => changes.push(theme),
    )

    applyThemePreference('system')
    expect(appliedTheme()).toBe('light')

    media.setDark(true)
    expect(changes).toEqual(['dark'])
    expect(appliedTheme()).toBe('dark')
    expect(document.documentElement.getAttribute('data-theme')).toBe('dark')

    watcher.dispose()
    expect(media.listenerCount()).toBe(0)
    void preference
  })

  it('light/dark 模式下系统切换不改变主题', () => {
    const media = stubMatchMedia(false)
    const changes: string[] = []
    const watcher = watchSystemTheme(
      () => 'light',
      (theme) => changes.push(theme),
    )

    media.setDark(true)
    expect(changes).toEqual([])
    watcher.dispose()
  })
})

describe('UT-THEME-001 控制器持久化与回滚', () => {
  let saved: Record<string, string>

  beforeEach(() => {
    setActivePinia(createPinia())
    stubMatchMedia(false)
    saved = { 'app.theme': 'system' }
    setEndpointProvider(async () => ({ baseUrl: 'http://127.0.0.1:1/api/v1', token: 't' }))

    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init: RequestInit) => {
        const method = String(init.method ?? 'GET')
        if (method === 'PUT') {
          const body = JSON.parse(String(init.body)) as { items?: Record<string, string> }
          Object.assign(saved, body.items ?? {})
          return new Response(JSON.stringify({ success: true, data: saved }), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          })
        }
        return new Response(JSON.stringify({ success: true, data: saved }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        })
      }),
    )
    vi.stubGlobal('icp', {
      window: { setNativeTheme: vi.fn(async () => ({ ok: true })) },
    })
  })

  afterEach(() => {
    resetEndpointCache()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('init 读取设置并应用（重启后保持）', async () => {
    saved['app.theme'] = 'dark'
    const controller = createThemeController()
    await controller.init()

    expect(controller.preference.value).toBe('dark')
    expect(controller.resolved.value).toBe('dark')
    expect(document.documentElement.getAttribute('data-theme')).toBe('dark')
    controller.dispose()
  })

  it('setTheme 立即生效并 PUT /settings', async () => {
    const controller = createThemeController()
    await controller.init()

    const ok = await controller.setTheme('light')

    expect(ok).toBe(true)
    expect(document.documentElement.getAttribute('data-theme')).toBe('light')
    expect(saved['app.theme']).toBe('light')
    controller.dispose()
  })

  it('持久化失败时回滚 UI 与设置值', async () => {
    const controller = createThemeController()
    await controller.init()
    const before = controller.resolved.value

    // 让 PUT 失败
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init: RequestInit) => {
        if (String(init.method) === 'PUT') {
          return new Response(JSON.stringify({ success: false, error: { code: 'COMMON_INTERNAL_ERROR' } }), {
            status: 500,
            headers: { 'Content-Type': 'application/json' },
          })
        }
        return new Response(JSON.stringify({ success: true, data: saved }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        })
      }),
    )

    const ok = await controller.setTheme('dark')

    expect(ok).toBe(false)
    expect(controller.resolved.value).toBe(before)
    expect(document.documentElement.getAttribute('data-theme')).toBe(before)
    expect(controller.preference.value).toBe('system')
    controller.dispose()
  })

  it('相同主题不触发保存', async () => {
    const controller = createThemeController()
    await controller.init()
    const fetchMock = vi.fn(async () =>
      new Response(JSON.stringify({ success: true, data: saved }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    vi.stubGlobal('fetch', fetchMock)

    const ok = await controller.setTheme('system')

    expect(ok).toBe(true)
    expect(fetchMock).not.toHaveBeenCalled()
    controller.dispose()
  })

  it('切换时同步主进程原生主题', async () => {
    const setNativeTheme = vi.fn(async () => ({ ok: true }))
    vi.stubGlobal('icp', { window: { setNativeTheme } })

    const controller = createThemeController()
    await controller.init()
    await controller.setTheme('dark')

    expect(setNativeTheme).toHaveBeenCalled()
    controller.dispose()
  })

  it('THEME_SETTING_KEY 与后端设置键一致', () => {
    expect(THEME_SETTING_KEY).toBe('app.theme')
  })
})
