import { expect, test } from '@playwright/test'

import { api, launchApp, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-SEND-001：AUD-01 回归 —— 模型列表仍在加载时立即发送，不得丢失问题或误报“未配置供应商”。
 *
 * 通过 page.route 延迟首个 `/models?enabledOnly=true` 约 1.5 秒放大“首屏加载”窗口，
 * 然后立即填写并点击发送：按修复后的行为应等待模型加载完成后真正发出并得到回答。
 */
test.describe('E2E-SEND 模型就绪与发送', () => {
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

  test('E2E-SEND-001 模型加载中立即发送会等待就绪后发出，不丢问题', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page, endpoint } = launched

    const provider = await api<{ id: number }>(endpoint, '/providers', {
      method: 'POST',
      body: {
        code: `e2e-send-${Date.now()}`,
        name: 'E2E 发送就绪供应商',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: stub.baseUrl,
        apiKey: 'sk-e2e-send-key-1234',
        enabled: true,
        sortOrder: 1,
      },
    })
    await api(endpoint, `/providers/${provider.id}/models`, {
      method: 'POST',
      body: { modelKey: 'e2e-model', displayName: 'E2E 发送模型', isDefault: true },
    })

    let delayed = false
    await page.route(/\/api\/v1\/models\?/, async (route) => {
      if (!delayed) {
        delayed = true
        await new Promise((resolve) => setTimeout(resolve, 1500))
      }
      await route.continue()
    })

    await page.reload()
    await page.waitForLoadState('domcontentloaded')
    // 与失败用例相同的时序：不等模型下拉/就绪状态，直接填问题并发送
    await page.locator('textarea').first().fill('加载中发送的问题')
    await page.getByRole('button', { name: '发送' }).click()

    await expect(page.locator('.markdown-body').last()).toContainText('JVM', { timeout: 30_000 })
    await expect(page.getByRole('button', { name: '发送' })).toBeVisible({ timeout: 30_000 })
    await expect(page.locator('body')).not.toContainText('请先在「供应商」页配置并启用一个 AI 供应商与模型')
    expect(delayed).toBe(true)
  })
})
