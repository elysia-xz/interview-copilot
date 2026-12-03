import { readFileSync } from 'node:fs'
import { join } from 'node:path'

import { expect, test } from '@playwright/test'

import { launchApp, waitFor, type LaunchedApp } from '../fixtures/app'

/**
 * E2E-WIN：悬浮窗（TASK-043）。
 *
 * 断言点：
 * - toggle 创建并显示第二个窗口，标题包含「AI 辅助」；
 * - 再次 toggle 隐藏但**不销毁**；
 * - `close()` 只隐藏（窗口仍在）；
 * - 几何写入 `window-state.json` 的 `floating` 键，重载应用后恢复。
 */
test.describe('E2E-WIN 悬浮窗', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  async function toggle(appPage: LaunchedApp['page']): Promise<boolean> {
    return appPage.evaluate(async () => {
      const api = (globalThis as unknown as {
        icp?: { window?: { toggleFloating?: () => Promise<{ visible: boolean }> } }
      }).icp
      const result = await api!.window!.toggleFloating!()
      return result.visible
    })
  }

  test('E2E-WIN-001 toggle 显示/隐藏悬浮窗且关闭仅隐藏', async () => {
    launched = await launchApp()
    const { app, page } = launched

    // 初始只有主窗口
    expect(app.windows()).toHaveLength(1)

    // 第一次 toggle：创建并显示
    expect(await toggle(page)).toBe(true)
    const floating = await waitFor(async () => {
      const windows = app.windows()
      return windows.length === 2 ? windows[1] : null
    })
    await floating.waitForLoadState('domcontentloaded')
    // 用 URL hash 识别悬浮窗（页面 <title> 不可靠）
    const urls = await app.evaluate(async ({ BrowserWindow }) =>
      BrowserWindow.getAllWindows().map((item) => item.webContents.getURL()),
    )
    expect(urls.some((url) => url.includes('#/floating'))).toBe(true)

    // 窗口尺寸符合 520×420
    const size = await app.evaluate(async ({ BrowserWindow }) => {
      const target = BrowserWindow.getAllWindows().find((item) =>
        item.webContents.getURL().includes('#/floating'),
      )
      return target ? target.getSize() : null
    })
    expect(size).toEqual([520, 420])

    // 第二次 toggle：隐藏但不销毁
    expect(await toggle(page)).toBe(false)
    await waitFor(async () => {
      const hidden = await app.evaluate(async ({ BrowserWindow }) => {
        const target = BrowserWindow.getAllWindows().find((item) =>
          item.webContents.getURL().includes('#/floating'),
        )
        return target ? !target.isVisible() : null
      })
      return hidden ? true : null
    })
    expect(app.windows()).toHaveLength(2)

    // 关闭事件只隐藏
    await app.evaluate(async ({ BrowserWindow }) => {
      const target = BrowserWindow.getAllWindows().find((item) =>
        item.webContents.getURL().includes('#/floating'),
      )
      target?.close()
    })
    await new Promise((resolvePromise) => setTimeout(resolvePromise, 500))
    const stillThere = await app.evaluate(async ({ BrowserWindow }) =>
      Boolean(
        BrowserWindow.getAllWindows().find((item) =>
          item.webContents.getURL().includes('#/floating'),
        ),
      ),
    )
    expect(stillThere).toBe(true)
  })

  test('E2E-WIN-002 几何写入 window-state.json 并在重启后恢复', async () => {
    launched = await launchApp({ keepDataDir: true })
    const { app, page, dataDir } = launched

    expect(await toggle(page)).toBe(true)
    await waitFor(async () => (app.windows().length === 2 ? true : null))

    // 移动到已知位置并缩放
    await app.evaluate(async ({ BrowserWindow }) => {
      const target = BrowserWindow.getAllWindows().find((item) =>
        item.webContents.getURL().includes('#/floating'),
      )
      target?.setBounds({ x: 200, y: 160, width: 640, height: 500 })
    })
    await new Promise((resolvePromise) => setTimeout(resolvePromise, 800))

    // 直接读临时数据目录下的状态文件（避免在 app.evaluate 里做动态 import）
    const stateFileContent = readFileSync(join(dataDir, 'window-state.json'), 'utf-8')
    const parsed = JSON.parse(stateFileContent) as {
      floating?: { x?: number; y?: number; width?: number; height?: number }
    }
    expect(parsed.floating).toMatchObject({ width: 640, height: 500 })

    // 重启后恢复：重新启动应用并 toggle，检查几何
    await launched.close()
    launched = await launchApp({ dataDir, keepDataDir: false })
    expect(await toggle(launched.page)).toBe(true)
    await waitFor(async () => (launched!.app.windows().length === 2 ? true : null))

    const restored = await launched.app.evaluate(async ({ BrowserWindow }) => {
      const target = BrowserWindow.getAllWindows().find((item) =>
        item.webContents.getURL().includes('#/floating'),
      )
      return target ? target.getBounds() : null
    })
    expect(restored).toMatchObject({ width: 640, height: 500 })
  })
})
