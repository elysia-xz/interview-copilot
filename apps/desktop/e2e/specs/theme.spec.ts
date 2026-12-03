import { expect, test } from '@playwright/test'

import { launchApp, type LaunchedApp } from '../fixtures/app'

/**
 * E2E-THEME：主题三态（TASK-048）。
 *
 * 断言点：
 * - 默认 system 跟随系统（Electron 可注入 `nativeTheme.themeSource` 模拟系统深/浅）；
 * - 选择 light/dark 后 `<html data-theme>` 立即变化；
 * - 重启后保持所选主题（真实持久化链路）；
 * - 切换不导致页面重载（对比切换前后 `performance.timeOrigin`）。
 */
test.describe('E2E-THEME 主题切换', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  async function htmlTheme(page: LaunchedApp['page']): Promise<string | null> {
    return page.evaluate(() => document.documentElement.getAttribute('data-theme'))
  }

  async function gotoThemeSettings(page: LaunchedApp['page']): Promise<void> {
    await page.getByRole('button', { name: '设置' }).click()
    await expect(page.getByRole('heading', { name: '设置' })).toBeVisible()
  }

  test('E2E-THEME-001 选择深色立即生效、重载后保持、不重载页面', async () => {
    launched = await launchApp({ keepDataDir: true })
    const { page, dataDir } = launched

    await gotoThemeSettings(page)
    const timeOriginBefore = await page.evaluate(() => performance.timeOrigin)

    await page.getByRole('radio', { name: '深色' }).click({ force: true })
    await expect
      .poll(async () => htmlTheme(page), { timeout: 10_000 })
      .toBe('dark')

    // 切换不导致页面重载
    const timeOriginAfter = await page.evaluate(() => performance.timeOrigin)
    expect(timeOriginAfter).toBe(timeOriginBefore)

    // 重启（同数据目录）后仍是深色
    await launched.close()
    launched = await launchApp({ dataDir, keepDataDir: false })
    await expect
      .poll(async () => htmlTheme(launched!.page), { timeout: 20_000 })
      .toBe('dark')
  })

  test('E2E-THEME-002 选择浅色后 data-theme=light 且无 dark class', async () => {
    launched = await launchApp()
    const { page } = launched

    await gotoThemeSettings(page)
    await page.getByRole('radio', { name: '浅色' }).click({ force: true })

    await expect.poll(async () => htmlTheme(page), { timeout: 10_000 }).toBe('light')
    const hasDarkClass = await page.evaluate(() =>
      document.documentElement.classList.contains('dark'),
    )
    expect(hasDarkClass).toBe(false)
  })

  test('E2E-THEME-003 system 模式跟随系统深浅色（无需重启）', async () => {
    launched = await launchApp()
    const { page } = launched

    await gotoThemeSettings(page)
    await page.getByRole('radio', { name: '跟随系统' }).click({ force: true })

    // emulateMedia 会真实触发渲染进程的 `prefers-color-scheme` 变化，
    // 等价于用户在 Windows 设置里切换「应用模式」，且无需重启应用。
    await page.emulateMedia({ colorScheme: 'dark' })
    await expect.poll(async () => htmlTheme(page), { timeout: 10_000 }).toBe('dark')

    await page.emulateMedia({ colorScheme: 'light' })
    await expect.poll(async () => htmlTheme(page), { timeout: 10_000 }).toBe('light')
  })
})
