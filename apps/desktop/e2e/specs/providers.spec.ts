import { expect, test } from '@playwright/test'

import { api, launchApp, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-PROV-001：新增供应商 → 测试连通 → 同步模型（TASK-049）。
 *
 * 全程使用本地桩上游（`startStubAi`），**不连接真实 AI 服务**。
 */
test.describe('E2E-PROV 供应商管理', () => {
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

  test('E2E-PROV-001 新增供应商→测试连通→同步模型', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page } = launched

    // 进入供应商页
    await page.getByRole('navigation').getByRole('button', { name: '供应商' }).click()
    await expect(page.locator('.page-header h2')).toHaveText('供应商')

    // 新增
    await page.locator('.provider-list').getByRole('button', { name: '新增' }).click()
    await expect(page.getByRole('heading', { name: '新增供应商' })).toBeVisible()

    // 用占位符/类型精确定位，避免命中 el-select 的只读 combobox
    await page.locator('.provider-form input').first().fill(`e2e-prov-${Date.now()}`)
    await page.locator('.provider-form input[placeholder="展示名称"]').fill('E2E 供应商')
    await page
      .locator('.provider-form input[placeholder="https://api.example.com/v1"]')
      .fill(stub.baseUrl)
    await page.locator('.provider-form input[type="password"]').fill('sk-e2e-prov-ui-1234')
    await page.locator('.provider-form').getByRole('button', { name: '保存' }).click()

    // 列表出现该项，且 Key 只显示末四位
    await expect(page.locator('.provider-item--active')).toContainText('E2E 供应商', {
      timeout: 15_000,
    })
    await expect(page.locator('.provider-item--active')).toContainText('末四位 1234')
    await expect(page.locator('body')).not.toContainText('sk-e2e-prov-ui-1234')

    // 测试连通性
    await page.getByRole('button', { name: '测试连通性' }).click()
    await expect(page.locator('.probe-result[data-ok="true"]')).toContainText('连通正常', {
      timeout: 20_000,
    })

    // 同步模型
    await page.getByRole('button', { name: '同步模型' }).click()
    await expect(page.locator('.sync-result')).toContainText('同步完成', { timeout: 20_000 })
    await expect(page.locator('.model-item')).toContainText('e2e-model', { timeout: 15_000 })
  })

  test('E2E-PROV-002 删除供应商需确认且内置供应商有"不会重建"提示', async () => {
    launched = await launchApp()
    const { endpoint, page } = launched

    // 内置供应商检查（种子数据）
    const providers = await api<{ items: Array<{ id: number; isBuiltin: boolean }> }>(
      endpoint,
      '/providers',
    )
    expect(providers.items.some((item) => item.isBuiltin)).toBe(true)

    await page.getByRole('navigation').getByRole('button', { name: '供应商' }).click()
    const firstItem = page.locator('.provider-item').first()
    await firstItem.click()
    await page.getByRole('button', { name: '删除' }).click()

    // 二次确认弹窗包含说明
    const dialog = page.locator('.el-message-box')
    await expect(dialog).toBeVisible()
    await expect(dialog).toContainText('不会')

    // 取消不删除
    await dialog.getByRole('button', { name: '取消' }).click()
    await expect(page.locator('.provider-item')).toHaveCount(providers.items.length)
  })
})
