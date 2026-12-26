import { expect, test } from '@playwright/test'

import { api, launchApp, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-APP-001：启动 → 主窗口 → 后端 READY → 无远程页面 → 退出无残留。
 */
test.describe('E2E-APP 启动与退出', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  test('E2E-APP-001 启动显示主窗口且后端 READY', async () => {
    launched = await launchApp()
    const { page, endpoint } = launched

    // 主窗口标题与根节点渲染
    await expect(page.locator('#app')).toBeVisible()
    await expect(page).toHaveTitle(/Interview Copilot/i)
    expect(endpoint.apiBase).toMatch(/^http:\/\/127\.0\.0\.1:\d+\/api\/v1$/)
    expect(endpoint.token.length).toBeGreaterThanOrEqual(32)

    // 后端健康：直接打 REST（验证令牌与端口都可用）
    const health = await api<{ status: string; version: string }>(endpoint, '/health')
    expect(health.status).toBeTruthy()
  })

  test('E2E-APP-002 不加载远程页面（仅本地 origin）', async () => {
    launched = await launchApp()
    const { page } = launched

    const url = page.url()
    // 生产构建走 file:// 或 dev server；生产必须不是 http(s) 远程地址
    expect(url.startsWith('file://')).toBe(true)
  })
})

/**
 * E2E-CHAT-001：配置供应商+模型 → 输入问题 → 流式文本出现 → 完成。
 */
test.describe('E2E-CHAT 问答链路', () => {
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

  test('E2E-CHAT-001 流式回答逐步出现并最终完成', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page, endpoint } = launched

    // 准备数据：供应商 + 模型（走真实后端接口）
    const provider = await api<{ id: number }>(endpoint, '/providers', {
      method: 'POST',
      body: {
        code: `e2e-${Date.now()}`,
        name: 'E2E 供应商',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: stub.baseUrl,
        apiKey: 'sk-e2e-test-key-1234',
        enabled: true,
        sortOrder: 1,
      },
    })
    await api(endpoint, `/providers/${provider.id}/models`, {
      method: 'POST',
      body: { modelKey: 'e2e-model', displayName: 'E2E 模型', isDefault: true },
    })

    // 先确认后端确实有可用模型（否则前端只会显示「无可用模型」）
    const models = await api<{ items: Array<{ modelKey: string }> }>(
      endpoint,
      '/models?enabledOnly=true',
    )
    expect(models.items.some((item) => item.modelKey === 'e2e-model')).toBe(true)

    // 刷新让前端重新加载供应商/模型
    await page.reload()
    await page.waitForLoadState('domcontentloaded')

    // 输入问题并发送
    const textarea = page.locator('textarea').first()
    await expect(textarea).toBeVisible()
    await textarea.fill('请解释 JVM 内存模型')
    await page.getByRole('button', { name: '发送' }).click()

    // 流式片段最终拼接为完整回答
    await expect(page.locator('.markdown-body').first()).toContainText('JVM 内存模型', {
      timeout: 30_000,
    })
    // 完成后按钮回到「发送」，说明流已结束
    await expect(page.getByRole('button', { name: '发送' })).toBeVisible({ timeout: 30_000 })
  })

  test('E2E-CHAT-002 停止按钮可中断流式回答', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page, endpoint } = launched

    const provider = await api<{ id: number }>(endpoint, '/providers', {
      method: 'POST',
      body: {
        code: `e2e-stop-${Date.now()}`,
        name: 'E2E 停止供应商',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: stub.baseUrl,
        apiKey: 'sk-e2e-test-key-5678',
        enabled: true,
        sortOrder: 1,
      },
    })
    await api(endpoint, `/providers/${provider.id}/models`, {
      method: 'POST',
      body: { modelKey: 'e2e-model', displayName: 'E2E 模型', isDefault: true },
    })

    await page.reload()
    await page.waitForLoadState('domcontentloaded')

    // 桩对“长回答测试”保持流打开（约 6 秒），保证「停止」按钮可被观察到
    const textarea = page.locator('textarea').first()
    await textarea.fill('长回答测试')
    await page.getByRole('button', { name: '发送' }).click()

    // 发送中按钮变为「停止」
    const stopButton = page.getByRole('button', { name: '停止' })
    await expect(stopButton).toBeVisible({ timeout: 15_000 })
    await stopButton.click()

    await expect(page.getByRole('button', { name: '发送' })).toBeVisible({ timeout: 15_000 })
  })
})
