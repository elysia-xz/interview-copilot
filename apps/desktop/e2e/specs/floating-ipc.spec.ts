import { expect, test } from '@playwright/test'

import { api, launchApp, waitFor, type LaunchedApp } from '../fixtures/app'

/**
 * E2E-FLOAT-003：透明度与置顶 IPC 生效并持久化（TASK-051）。
 *
 * 断言点：
 * - `set-opacity` 返回实际生效值并作用于悬浮窗，越界被 clamp；
 * - `set-always-on-top` 只改变悬浮窗；
 * - 悬浮窗未创建时调用返回 `applied:false`（不抛异常）；
 * - 重启后按保存的设置恢复。
 */
test.describe('E2E-FLOAT-003 透明度与置顶', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  async function callIpc<T>(
    page: LaunchedApp['page'],
    method: 'setOpacity' | 'setAlwaysOnTop',
    payload: Record<string, unknown>,
  ): Promise<T> {
    return page.evaluate(
      async ({ method: name, payload: args }) => {
        const api = (globalThis as unknown as {
          icp?: { window?: Record<string, (input: unknown) => Promise<unknown>> }
        }).icp
        return api!.window![name]!(args)
      },
      { method, payload },
    ) as Promise<T>
  }

  test('E2E-FLOAT-003 透明度 clamp 与置顶作用域', async () => {
    launched = await launchApp()
    const { app, page } = launched

    // 未创建悬浮窗时调用：返回未应用但不抛错
    const before = await callIpc<{ ok: boolean; applied: boolean }>(page, 'setOpacity', {
      opacity: 0.8,
    })
    expect(before.ok).toBe(true)
    expect(before.applied).toBe(false)

    // 创建悬浮窗
    await page.evaluate(async () => {
      await (globalThis as unknown as { icp: { window: { toggleFloating: () => Promise<unknown> } } })
        .icp.window.toggleFloating()
    })
    await waitFor(async () => (app.windows().length === 2 ? true : null))

    // 0.8 生效
    const applied = await callIpc<{ ok: boolean; opacity: number; applied: boolean; target: string }>(
      page,
      'setOpacity',
      { opacity: 0.8 },
    )
    expect(applied.opacity).toBe(0.8)
    expect(applied.applied).toBe(true)
    expect(applied.target).toBe('floating')

    await expect
      .poll(async () =>
        app.evaluate(async ({ BrowserWindow }) => {
          const target = BrowserWindow.getAllWindows().find((item) =>
            item.webContents.getURL().includes('#/floating'),
          )
          return target ? Number(target.getOpacity().toFixed(2)) : -1
        }),
      )
      .toBe(0.8)

    // 越界 clamp
    const low = await callIpc<{ opacity: number }>(page, 'setOpacity', { opacity: 0.5 })
    expect(low.opacity).toBe(0.6)
    const high = await callIpc<{ opacity: number }>(page, 'setOpacity', { opacity: 1.5 })
    expect(high.opacity).toBe(1)

    // 置顶：开启后悬浮窗 isAlwaysOnTop 为真，主窗口不受影响
    await callIpc(page, 'setAlwaysOnTop', { enabled: true })
    // Windows 上原生置顶标记可能稍后才可读：用轮询而不是 IPC 返回后立刻断言
    const readFlags = (): Promise<{ floating: boolean | null; main: boolean | null }> =>
      app.evaluate(async ({ BrowserWindow }) => {
        const floating = BrowserWindow.getAllWindows().find((item) =>
          item.webContents.getURL().includes('#/floating'),
        )
        const main = BrowserWindow.getAllWindows().find(
          (item) => !item.webContents.getURL().includes('#/floating'),
        )
        return {
          floating: floating?.isAlwaysOnTop() ?? null,
          main: main?.isAlwaysOnTop() ?? null,
        }
      })
    await expect.poll(async () => (await readFlags()).floating).toBe(true)
    expect((await readFlags()).main).toBe(false)

    // 关闭置顶
    await callIpc(page, 'setAlwaysOnTop', { enabled: false })
    await expect
      .poll(async () =>
        app.evaluate(async ({ BrowserWindow }) => {
          const floating = BrowserWindow.getAllWindows().find((item) =>
            item.webContents.getURL().includes('#/floating'),
          )
          return floating?.isAlwaysOnTop() ?? null
        }),
      )
      .toBe(false)
  })

  test('E2E-FLOAT-004 重启后按设置恢复透明度与置顶', async () => {
    launched = await launchApp({ keepDataDir: true })
    const { page, endpoint, dataDir } = launched

    await api(endpoint, '/settings', {
      method: 'PUT',
      body: { items: { 'ui.floating.opacity': '0.7', 'ui.floating.alwaysOnTop': 'true' } },
    })
    await launched.close()

    launched = await launchApp({ dataDir })
    const restored = await launched.page.evaluate(async () => {
      await (globalThis as unknown as { icp: { window: { toggleFloating: () => Promise<unknown> } } })
        .icp.window.toggleFloating()
      return true
    })
    expect(restored).toBe(true)

    await expect
      .poll(async () =>
        launched!.app.evaluate(async ({ BrowserWindow }) => {
          const target = BrowserWindow.getAllWindows().find((item) =>
            item.webContents.getURL().includes('#/floating'),
          )
          return target
            ? { opacity: Number(target.getOpacity().toFixed(2)), onTop: target.isAlwaysOnTop() }
            : null
        }),
      )
      .toMatchObject({ opacity: 0.7, onTop: true })
  })
})
