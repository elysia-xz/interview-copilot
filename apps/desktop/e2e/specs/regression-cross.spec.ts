import { expect, test } from '@playwright/test'

import { api, launchApp, waitFor, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-REG-002：跨 Sprint 关键链路回归（TASK-056）。
 *
 * 旅程：启动 → 配置供应商 → 真实流式问答（本地桩）→ 历史可见 → 开悬浮窗提问
 *      → 退出无残留 → 重启后数据仍在。
 *
 * 这是"用户真正会走的主路径"，用于防止单个 Sprint 内部测试都过、串起来却断链。
 */
test.describe('E2E-REG-002 跨 Sprint 主路径', () => {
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

  test('启动→问答→历史→悬浮窗→退出→重启数据仍在', async () => {
    stub = await startStubAi()
    launched = await launchApp({ keepDataDir: true })
    const { page, endpoint, dataDir } = launched

    // 1) 配置供应商与模型（走真实后端接口）
    const provider = await api<{ id: number }>(endpoint, '/providers', {
      method: 'POST',
      body: {
        code: `reg2-${Date.now()}`,
        name: '回归主路径供应商',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: stub.baseUrl,
        apiKey: 'sk-reg2-1234',
        enabled: true,
        sortOrder: 1,
      },
    })
    await api(endpoint, `/providers/${provider.id}/models`, {
      method: 'POST',
      body: { modelKey: 'e2e-model', displayName: '回归模型', isDefault: true },
    })

    await page.reload()
    await page.waitForLoadState('domcontentloaded')

    // 2) 主窗口问答
    const textarea = page.locator('textarea').first()
    await expect(textarea).toBeVisible({ timeout: 20_000 })
    await textarea.fill('回归主路径问题')
    await page.getByRole('button', { name: '发送' }).click()
    // 注意：.markdown-body 也出现在用户气泡里，取 last() 才是回答
    await expect(page.locator('.markdown-body').last()).toContainText('JVM', { timeout: 30_000 })
    await expect(page.getByRole('button', { name: '发送' })).toBeVisible({ timeout: 30_000 })

    // 3) 历史页可见该会话
    await page.getByRole('navigation').getByRole('button', { name: '历史' }).click()
    const sessionItem = page.locator('.session-item').first()
    await expect(sessionItem).toBeVisible({ timeout: 15_000 })
    await expect(sessionItem).toContainText('回归主路径问题')

    // 4) 悬浮窗独立提问（不污染主窗口会话）
    await page.evaluate(async () => {
      const api = (globalThis as unknown as {
        icp: { window: { toggleFloating: () => Promise<unknown> } }
      }).icp
      await api.window.toggleFloating()
    })
    const floating = await waitFor(async () => {
      const windows = launched!.app.windows()
      return windows.length === 2 ? windows[1] : null
    })
    await floating.waitForLoadState('domcontentloaded')

    const floatingTextarea = floating.locator('textarea').first()
    await expect(floatingTextarea).toBeVisible({ timeout: 20_000 })
    await floatingTextarea.fill('悬浮窗回归问题')
    await floating.getByRole('button', { name: '发送' }).click()
    await expect(floating.locator('.floating-messages__answer')).toContainText('JVM', {
      timeout: 30_000,
    })

    // 5) 退出：关闭应用（afterEach 亦会关闭；此处提前关闭以便验证重启）
    await launched.close()
    launched = null

    // 6) 重启（同数据目录）：历史会话仍在
    launched = await launchApp({ dataDir })
    await launched.page.getByRole('navigation').getByRole('button', { name: '历史' }).click()
    await expect(launched.page.locator('main')).toContainText('回归主路径问题', { timeout: 20_000 })
    // 悬浮窗产生的独立会话也应留痕（证明两条链路都写入了本地库）
    await expect(launched.page.locator('main')).toContainText('悬浮窗回归问题')

    // 7) 设置持久化（主题）在同一数据目录下仍为之前的值（默认 system，此处仅验证可读）
    const settings = await api<Record<string, string>>(launched.endpoint, '/settings')
    expect(settings['app.theme']).toBeTruthy()
  })
})
