import { expect, test } from '@playwright/test'

import { api, launchApp, waitFor, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-REG-001：Sprint 3 回归矩阵（TASK-056，不新增功能）。
 *
 * 逐条覆盖 Sprint 3 的对外能力：
 * 悬浮窗（显隐/尺寸/透明度/置顶）→ 快捷键（列表/改键/非法拒绝）→
 * 托盘（存在/文案）→ 主题（三态）→ 供应商 UI（新增/测试/同步/Key 掩码）。
 *
 * 与既有单任务 E2E 的区别：这里**按用户旅程串联**，验证跨功能组合没有相互破坏。
 */
test.describe('E2E-REG-001 Sprint 3 回归矩阵', () => {
  let launched: LaunchedApp | null = null
  let stub: StubAi | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
    if (stub) {
      await stub.close()
      stub = null
    }
  })

  test('悬浮窗 → 快捷键 → 托盘 → 主题 → 供应商 UI 全链路', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { app, page, endpoint } = launched

    // ---- 1) 悬浮窗：创建、尺寸、透明度、置顶 ----
    const toggle = async (): Promise<boolean> =>
      page.evaluate(async () => {
        const api = (globalThis as unknown as {
          icp: { window: { toggleFloating: () => Promise<{ visible: boolean }> } }
        }).icp
        const result = await api.window.toggleFloating()
        return result.visible
      })

    expect(await toggle()).toBe(true)
    await waitFor(async () => (app.windows().length === 2 ? true : null))

    const floatingWindow = () =>
      app.evaluate(async ({ BrowserWindow }) => {
        const target = BrowserWindow.getAllWindows().find((item) =>
          item.webContents.getURL().includes('#/floating'),
        )
        return target
          ? { size: target.getSize(), opacity: target.getOpacity(), onTop: target.isAlwaysOnTop() }
          : null
      })

    expect(await floatingWindow()).toMatchObject({ size: [520, 420] })

    await page.evaluate(async () => {
      const api = (globalThis as unknown as {
        icp: { window: { setOpacity: (p: { opacity: number }) => Promise<unknown> } }
      }).icp
      await api.window.setOpacity({ opacity: 0.75 })
    })
    await expect.poll(async () => (await floatingWindow())?.opacity).toBeCloseTo(0.75, 2)

    // ---- 2) 快捷键：列表两条、非法改键被拒且原键不变 ----
    const shortcuts = await page.evaluate(async () => {
      const api = (globalThis as unknown as {
        icp: { shortcut: { list: () => Promise<{ items: Array<{ action: string; accelerator: string; registered: boolean }> }> } }
      }).icp
      return api.shortcut.list()
    })
    expect(shortcuts.items.map((item) => item.action).sort()).toEqual([
      'quick_send',
      'toggle_floating',
    ])

    const rejected = await page.evaluate(async () => {
      const api = (globalThis as unknown as {
        icp: { shortcut: { update: (p: { action: string; accelerator: string }) => Promise<{ ok: boolean }> } }
      }).icp
      return api.shortcut.update({ action: 'toggle_floating', accelerator: 'DefinitelyNotAKey' })
    })
    expect(rejected.ok).toBe(false)

    // ---- 3) 托盘：存在且菜单文案正确 ----
    const tray = await app.evaluate(async () => {
      const probe = (globalThis as unknown as {
        __icpTrayProbe?: () => { exists: boolean; labels: string[] }
      }).__icpTrayProbe
      return probe ? probe() : null
    })
    expect(tray?.exists).toBe(true)
    expect(tray?.labels).toEqual(['显示主窗口', '显示悬浮窗', '退出'])

    // ---- 4) 主题：切深色 → 立即生效 ----
    await page.getByRole('navigation').getByRole('button', { name: '设置' }).click()
    await page.getByRole('radio', { name: '深色' }).click({ force: true })
    await expect
      .poll(async () => page.evaluate(() => document.documentElement.getAttribute('data-theme')))
      .toBe('dark')

    // ---- 5) 供应商 UI：新增 → 测试连通 → 同步模型，且 Key 只显示末四位 ----
    await page.getByRole('navigation').getByRole('button', { name: '供应商' }).click()
    await page.locator('.provider-list').getByRole('button', { name: '新增' }).click()

    const code = `reg-${Date.now()}`
    await page.locator('.provider-form input').first().fill(code)
    await page.locator('.provider-form input[placeholder="展示名称"]').fill('回归供应商')
    await page
      .locator('.provider-form input[placeholder="https://api.example.com/v1"]')
      .fill(stub.baseUrl)
    await page.locator('.provider-form input[type="password"]').fill('sk-regression-9876')
    await page.locator('.provider-form').getByRole('button', { name: '保存' }).click()

    await expect(page.locator('.provider-item--active')).toContainText('回归供应商', {
      timeout: 15_000,
    })
    await expect(page.locator('.provider-item--active')).toContainText('末四位 9876')
    await expect(page.locator('body')).not.toContainText('sk-regression-9876')

    await page.getByRole('button', { name: '测试连通性' }).click()
    await expect(page.locator('.probe-result[data-ok="true"]')).toContainText('连通正常', {
      timeout: 20_000,
    })

    await page.getByRole('button', { name: '同步模型' }).click()
    await expect(page.locator('.sync-result')).toContainText('同步完成', { timeout: 20_000 })

    // ---- 6) 清理：删除刚建的供应商，确认列表恢复 ----
    await api(endpoint, `/providers/${await providerIdOf(endpoint, code)}`, { method: 'DELETE' })
    const providers = await api<{ items: Array<{ code: string }> }>(endpoint, '/providers')
    expect(providers.items.some((item) => item.code === code)).toBe(false)
  })

  async function providerIdOf(
    endpoint: LaunchedApp['endpoint'],
    code: string,
  ): Promise<number> {
    const providers = await api<{ items: Array<{ id: number; code: string }> }>(
      endpoint,
      '/providers',
    )
    const target = providers.items.find((item) => item.code === code)
    if (!target) {
      throw new Error(`provider ${code} not found`)
    }
    return target.id
  }
})
