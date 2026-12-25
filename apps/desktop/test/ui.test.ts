import { describe, expect, it } from 'vitest'

import { DEFAULT_SETTINGS } from '../src/stores/settings'

/**
 * UT-UI-001：路由表与设置默认值与基线一致。
 *
 * 路由使用 hash 模式（基线 §5），页面为 `/`、`/history`、`/providers`、`/settings`、
 * `/about`、`/floating`，未知路径重定向首页。
 */
describe('router table (UT-UI-001)', () => {
  it('declares the six baseline routes', async () => {
    const { router } = await import('../src/router')
    const paths = router.getRoutes().map((route) => route.path)
    expect(paths).toContain('/')
    expect(paths).toContain('/history')
    // V0.2：岗位 JD 管理（TASK-072）、匹配分析（TASK-074）、模拟面试工作台（TASK-083）
    expect(paths).toContain('/jobs')
    expect(paths).toContain('/match')
    expect(paths).toContain('/interview')
    expect(paths).toContain('/training-history')
    expect(paths).toContain('/providers')
    expect(paths).toContain('/settings')
    expect(paths).toContain('/about')
    expect(paths).toContain('/floating')
  })

  it('uses hash history mode', async () => {
    const { router } = await import('../src/router')
    // hash 模式下 base 为 ''，history 类型通过 createWebHashHistory 包装
    expect(router.options.history.createHref(new URL('http://x/#/history'))).toContain('#')
  })

  it('marks the floating route with the floating layout', async () => {
    const { router } = await import('../src/router')
    const floating = router.getRoutes().find((route) => route.path === '/floating')
    expect(floating?.meta.layout).toBe('floating')
  })

  it('redirects unknown paths to home', async () => {
    const { router } = await import('../src/router')
    await router.push('/definitely-not-a-page')
    await router.isReady()
    expect(router.currentRoute.value.path).toBe('/')
  })
})

describe('settings defaults (UT-UI-001)', () => {
  it('matches baseline app_setting keys', () => {
    expect(DEFAULT_SETTINGS['app.theme']).toBe('system')
    expect(DEFAULT_SETTINGS['app.language']).toBe('zh-CN')
    expect(DEFAULT_SETTINGS['ui.floating.opacity']).toBe(0.92)
    expect(DEFAULT_SETTINGS['ui.floating.alwaysOnTop']).toBe(true)
    expect(DEFAULT_SETTINGS['ui.shortcut.toggleFloating']).toBe('CommandOrControl+Shift+Space')
    expect(DEFAULT_SETTINGS['ui.shortcut.quickSend']).toBe('CommandOrControl+Shift+Enter')
    expect(DEFAULT_SETTINGS['privacy.logPromptContent']).toBe(false)
    expect(DEFAULT_SETTINGS['tray.enabled']).toBe(true)
  })
})
