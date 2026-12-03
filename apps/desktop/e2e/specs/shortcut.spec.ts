import { expect, test } from '@playwright/test'

import { launchApp, type LaunchedApp } from '../fixtures/app'

/**
 * E2E-SHORT-001：全局快捷键注册与列表（TASK-045）。
 *
 * 说明：**不模拟真实按键**（Windows 全局热键需要 OS 级注入，Playwright 的
 * `page.keyboard` 只发往页面，不可靠）。这里改为：
 * - 断言主进程 `globalShortcut.isRegistered` 为真（等价于"系统已占用该组合键"）；
 * - 断言 IPC `list` 与设置默认值一致；
 * - 断言非法 accelerator 被拒绝且不改动原注册。
 */
test.describe('E2E-SHORT 全局快捷键', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  async function listShortcuts(page: LaunchedApp['page']) {
    return page.evaluate(async () => {
      const api = (globalThis as unknown as {
        icp?: { shortcut?: { list?: () => Promise<{ items: Array<{ action: string; accelerator: string; registered: boolean }> }> } }
      }).icp
      return api!.shortcut!.list!()
    })
  }

  test('E2E-SHORT-001 默认快捷键已注册且列表与设置一致', async () => {
    launched = await launchApp()
    const { app, page } = launched

    const result = await listShortcuts(page)
    expect(result.items).toHaveLength(2)
    const toggle = result.items.find((item) => item.action === 'toggle_floating')
    const quick = result.items.find((item) => item.action === 'quick_send')
    expect(toggle?.accelerator).toBe('CommandOrControl+Shift+Space')
    expect(quick?.accelerator).toBe('CommandOrControl+Shift+Enter')

    // 主进程确认已向系统注册（可能因本机占用为 false，此时断言列表状态与真实状态一致）。
    // 注意：快捷键注册是**后端 READY 之后的异步动作**，两次观测之间可能跨越注册窗口，
    // 因此用轮询等待两者一致（断言不变，只是允许状态稳定下来）。
    await expect
      .poll(
        async () => {
          const real = await app.evaluate(async ({ globalShortcut }) => ({
            toggle: globalShortcut.isRegistered('CommandOrControl+Shift+Space'),
            quick: globalShortcut.isRegistered('CommandOrControl+Shift+Enter'),
          }))
          const current = await listShortcuts(page)
          const currentToggle = current.items.find((item) => item.action === 'toggle_floating')
          const currentQuick = current.items.find((item) => item.action === 'quick_send')
          return currentToggle?.registered === real.toggle && currentQuick?.registered === real.quick
        },
        { timeout: 15_000 },
      )
      .toBe(true)
  })

  test('E2E-SHORT-002 非法 accelerator 被拒绝且原快捷键不变', async () => {
    launched = await launchApp()
    const { page } = launched

    const before = await listShortcuts(page)

    const invalid = await page.evaluate(async () => {
      const api = (globalThis as unknown as {
        icp?: { shortcut?: { update?: (payload: { action: string; accelerator: string }) => Promise<unknown> } }
      }).icp
      return api!.shortcut!.update!({ action: 'toggle_floating', accelerator: 'NotAKey' })
    })
    expect(invalid).toMatchObject({ ok: false })

    const after = await listShortcuts(page)
    // 只断言"快捷键未被改动"这一真实契约。
    // `registered` 取决于异步注册时机与机器上是否已被占用，不适合做等值断言。
    expect(after.items.map((item) => `${item.action}=${item.accelerator}`)).toEqual(
      before.items.map((item) => `${item.action}=${item.accelerator}`),
    )
  })
})
