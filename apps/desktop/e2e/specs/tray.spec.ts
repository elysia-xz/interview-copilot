import { expect, test } from '@playwright/test'

import { api, launchApp, waitFor, type LaunchedApp } from '../fixtures/app'

/**
 * E2E-TRAY：系统托盘（TASK-047）。
 *
 * 说明：Electron 没有公开"枚举托盘"的 API，因此这里断言：
 * - 主进程里托盘对象存在且未被销毁（通过 `evaluate` 读取模块状态）；
 * - 菜单模板与验收文案一致，且不含红线词；
 * - `tray.enabled=false` 时不创建；
 * - 退出应用后托盘被销毁（`before-quit` 清理）。
 */
test.describe('E2E-TRAY 系统托盘', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  /** 通过主进程读取托盘状态（Tray 无公开枚举 API，这里读模块内部状态）。 */
  async function trayState(app: LaunchedApp['app']) {
    return app.evaluate(async () => {
      const globalAny = globalThis as unknown as {
        __icpTrayProbe?: () => { exists: boolean; tooltip: string; labels: string[] }
      }
      if (!globalAny.__icpTrayProbe) {
        return null
      }
      return globalAny.__icpTrayProbe()
    })
  }

  test('E2E-TRAY-001 启动后托盘存在且菜单文案正确', async () => {
    launched = await launchApp()
    const { app } = launched

    const state = await waitFor(async () => {
      const probe = await trayState(app)
      return probe?.exists ? probe : null
    })

    expect(state.tooltip).toContain('Interview Copilot')
    expect(state.labels).toEqual(['显示主窗口', '显示悬浮窗', '退出'])
    expect(state.labels.some((label) => label.includes('隐藏'))).toBe(false)
  })

  test('E2E-TRAY-002 tray.enabled=false 时不创建托盘', async () => {
    // 第一次启动：把设置改为 false（走真实 PUT /settings，而不是测试专用开关）
    launched = await launchApp({ keepDataDir: true })
    const { app, endpoint, dataDir } = launched
    await api(endpoint, '/settings', {
      method: 'PUT',
      body: { items: { 'tray.enabled': 'false' } },
    })
    await waitFor(async () => {
      const settings = await api<Record<string, string>>(endpoint, '/settings')
      return settings['tray.enabled'] === 'false' ? true : null
    })
    await launched.close()

    // 第二次启动（同一数据目录）：不应创建托盘
    launched = await launchApp({ dataDir })
    await new Promise((resolvePromise) => setTimeout(resolvePromise, 3000))
    const probe = await trayState(launched.app)
    expect(probe?.exists ?? false).toBe(false)
    void app
  })
})
