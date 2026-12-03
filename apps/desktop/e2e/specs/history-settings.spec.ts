import { expect, test } from '@playwright/test'

import { api, launchApp, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-HIST：产生会话 → 历史页可见 → 点击打开。
 * E2E-SET：修改设置 → 保存 → 重载后保持。
 */
test.describe('E2E-HIST 历史会话', () => {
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

  test('E2E-HIST-001 问答后会话出现在历史页并可打开', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page, endpoint } = launched

    const provider = await api<{ id: number }>(endpoint, '/providers', {
      method: 'POST',
      body: {
        code: `e2e-hist-${Date.now()}`,
        name: 'E2E 历史供应商',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: stub.baseUrl,
        apiKey: 'sk-e2e-hist-1234',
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

    const textarea = page.locator('textarea').first()
    await textarea.fill('历史链路验证问题')
    await page.getByRole('button', { name: '发送' }).click()

    // 等待回答完成（发送按钮回来）
    await expect(page.getByRole('button', { name: '发送' })).toBeVisible({ timeout: 30_000 })

    // 进入历史页
    await page.getByRole('button', { name: '历史' }).click()
    const sessionItem = page.locator('.session-item').first()
    await expect(sessionItem).toBeVisible({ timeout: 15_000 })
    await expect(sessionItem).toContainText('历史链路验证问题')

    // 打开会话：回到问答页并载入消息
    await sessionItem.click()
    // 注意：`.markdown-body` 也会出现在用户气泡里，必须取最后一个（assistant）或整页文本
    await expect(page.locator('main')).toContainText('JVM 内存模型', { timeout: 20_000 })
    await expect(page.locator('.markdown-body').last()).toContainText('虚拟机栈')
  })
})

test.describe('E2E-SET 设置读写', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  test('E2E-SET-001 修改设置并保存，重载后保持', async () => {
    launched = await launchApp()
    const { page, endpoint } = launched

    await page.getByRole('button', { name: '设置' }).click()
    await expect(page.getByRole('heading', { name: '设置' })).toBeVisible()

    // 初始无变更时「保存」禁用
    const saveButton = page.getByRole('button', { name: '保存' })
    await expect(saveButton).toBeDisabled()

    // 注意：主题从 TASK-048 起改为「切换即保存」，不再走「保存」按钮，
    // 因此这里用「上下文消息条数」验证脏值跟踪与保存链路。
    const contextInput = page.locator('input[type="number"]').first()
    await contextInput.fill('30')
    await expect(saveButton).toBeEnabled()
    await saveButton.click()

    // 保存成功提示
    await expect(page.locator('.el-message')).toContainText('设置已保存', { timeout: 10_000 })

    // 后端确实被写入
    const settings = await api<Record<string, string>>(endpoint, '/settings')
    expect(settings['chat.contextMessageLimit']).toBe('30')

    // 重载后仍保持（读取自后端）
    await page.reload()
    await page.waitForLoadState('domcontentloaded')
    await page.getByRole('button', { name: '设置' }).click()
    await expect(page.locator('input[type="number"]').first()).toHaveValue('30', {
      timeout: 15_000,
    })
  })
})
