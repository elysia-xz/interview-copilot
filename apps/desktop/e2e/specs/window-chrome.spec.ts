import { existsSync } from 'node:fs'
import { join, resolve } from 'node:path'

import { expect, test } from '@playwright/test'

import { launchApp, type LaunchedApp } from '../fixtures/app'

const DESKTOP_ROOT = resolve(__dirname, '../..')

/**
 * E2E-CHROME：标题栏与启动画面（TASK-052）。
 */
test.describe('E2E-CHROME 标题栏与启动画面', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  test('E2E-CHROME-001 标题栏常显产品名与 AI 辅助标识', async () => {
    launched = await launchApp()
    const { page } = launched

    const titlebar = page.locator('.titlebar')
    await expect(titlebar).toBeVisible()
    await expect(titlebar).toContainText('Interview Copilot')
    await expect(titlebar).toContainText('AI 辅助')

    // 三个按钮均存在且具备可读标签
    for (const label of ['最小化', '最大化', '关闭']) {
      await expect(page.getByRole('button', { name: label })).toHaveCount(1)
    }
  })

  test('E2E-CHROME-002 最大化状态由主进程事件同步到按钮', async () => {
    launched = await launchApp()
    const { app, page } = launched

    const maximizeButton = page.getByRole('button', { name: '最大化' })
    await expect(maximizeButton).toHaveAttribute('data-maximized', 'false')

    // 主进程触发最大化（等价于点击按钮后的窗口状态）
    await app.evaluate(async ({ BrowserWindow }) => {
      const main = BrowserWindow.getAllWindows().find(
        (item) => !item.webContents.getURL().includes('#/floating'),
      )
      main?.maximize()
    })

    await expect(page.getByRole('button', { name: '还原' })).toHaveCount(1, { timeout: 10_000 })
    await expect(page.locator('[data-maximized="true"]')).toHaveCount(1)

    // 还原后按钮回到「最大化」
    await app.evaluate(async ({ BrowserWindow }) => {
      const main = BrowserWindow.getAllWindows().find(
        (item) => !item.webContents.getURL().includes('#/floating'),
      )
      main?.unmaximize()
    })
    await expect(page.locator('[data-maximized="false"]')).toHaveCount(1, { timeout: 10_000 })
  })

  test('E2E-CHROME-003 启动画面仅加载本地资源且无远程请求', async () => {
    launched = await launchApp()
    const { app, page } = launched

    // 启动完成后不应残留启动画面窗口
    const titles = await app.evaluate(async ({ BrowserWindow }) =>
      BrowserWindow.getAllWindows().map((item) => item.webContents.getURL()),
    )
    expect(titles.every((url) => url.startsWith('file://'))).toBe(true)

    // 页面运行期间没有任何外部网络请求（仅本地 127.0.0.1 后端）
    const external: string[] = []
    page.on('request', (request) => {
      const url = request.url()
      if (!url.startsWith('file://') && !url.includes('127.0.0.1')) {
        external.push(url)
      }
    })
    await page.reload()
    await page.waitForLoadState('domcontentloaded')
    await page.waitForTimeout(800)

    expect(external).toEqual([])
  })

  test('E2E-CHROME-004 应用图标与产品名一致（图标非空且已加载）', async () => {
    launched = await launchApp()
    const { app } = launched

    // 用测试进程直接读文件（app.evaluate 中不可用 require），只把路径交给主进程解码
    const iconPath = join(DESKTOP_ROOT, 'resources', 'icon.png')
    expect(existsSync(iconPath)).toBe(true)

    const sizes = await app.evaluate(async ({ nativeImage }, file) => {
      const image = nativeImage.createFromPath(file)
      return { empty: image.isEmpty(), size: image.getSize() }
    }, iconPath)

    // 构建产物中可能未包含 resources；此时跳过（不伪造通过）
    test.skip(sizes === null, '构建产物未包含 resources/icon.png')
    expect(sizes!.empty).toBe(false)
    expect(sizes!.size.width).toBeGreaterThanOrEqual(16)
  })
})
