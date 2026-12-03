import { expect, test } from '@playwright/test'

import { launchApp, type LaunchedApp } from '../fixtures/app'

/**
 * E2E-SET2：设置页完善与关于页（TASK-050）。
 */
test.describe('E2E-SET2 设置与关于', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  async function openSettings(page: LaunchedApp['page']): Promise<void> {
    await page.getByRole('navigation').getByRole('button', { name: '设置' }).click()
    await expect(page.getByRole('heading', { name: '设置' })).toBeVisible()
  }

  test('E2E-SET2-001 透明度滑块实时作用于悬浮窗并可重启保持', async () => {
    launched = await launchApp({ keepDataDir: true })
    const { app, page, dataDir } = launched

    // 先打开悬浮窗，便于观察生效
    await page.evaluate(async () => {
      await (globalThis as unknown as { icp: { window: { toggleFloating: () => Promise<unknown> } } })
        .icp.window.toggleFloating()
    })

    await openSettings(page)

    // 调整透明度（0.6–1.0）：Element Plus 滑块句柄是 role=slider 的可聚焦容器
    const slider = page.getByRole('slider')
    await expect(slider).toBeVisible()
    await slider.focus()
    for (let index = 0; index < 8; index += 1) {
      await page.keyboard.press('ArrowLeft')
    }

    // 主进程侧读到的不透明度应随之变化（不等同于默认 1.0）
    await expect
      .poll(
        async () =>
          app.evaluate(async ({ BrowserWindow }) => {
            const target = BrowserWindow.getAllWindows().find((item) =>
              item.webContents.getURL().includes('#/floating'),
            )
            return target ? target.getOpacity() : -1
          }),
        { timeout: 10_000 },
      )
      .toBeLessThan(1)

    // 保存
    await page.getByRole('button', { name: '保存' }).click()
    await expect(page.locator('.el-message')).toContainText('设置已保存', { timeout: 10_000 })

    // 重启后设置仍为调整后的值
    await launched.close()
    launched = await launchApp({ dataDir })
    await openSettings(launched.page)
    const hint = await launched.page.locator('.floating-settings .settings-row__hint').first().textContent()
    expect(hint).not.toContain('1.00')
  })

  test('E2E-SET2-002 关于页展示版本/目录/红线声明', async () => {
    launched = await launchApp()
    const { page, dataDir } = launched

    await page.getByRole('navigation').getByRole('button', { name: '关于' }).click()
    await expect(page.locator('.page-header h2')).toHaveText('关于')

    await expect(page.locator('.about-page')).toContainText('0.1.0')
    await expect(page.locator('.about-page')).toContainText('win32')
    // 数据目录真实展示（与临时数据目录一致）
    await expect(page.locator('.about-page')).toContainText(dataDir)
    // 红线摘要
    for (const id of ['R-01', 'R-02', 'R-03', 'R-04', 'R-05', 'R-06']) {
      await expect(page.locator('.about-page')).toContainText(id)
    }
    await expect(page.locator('.about-page')).toContainText('不实现隐蔽作弊')
  })

  test('E2E-SET2-003 打开数据目录返回成功', async () => {
    launched = await launchApp()
    const { page } = launched

    await openSettings(page)
    const result = await page.evaluate(async () => {
      const api = (globalThis as unknown as {
        icp?: { app?: { openDataDir?: () => Promise<{ ok: boolean }> } }
      }).icp
      return api!.app!.openDataDir!()
    })
    expect(result.ok).toBe(true)
  })
})
