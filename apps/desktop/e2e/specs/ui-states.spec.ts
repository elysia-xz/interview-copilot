import { expect, test } from '@playwright/test'

import { launchApp, type LaunchedApp } from '../fixtures/app'

/**
 * E2E-UI-002：空态/引导态（TASK-055）。
 *
 * 覆盖：无供应商→引导可跳转；无历史→空态含「去提问」；后端不可用→全局横幅。
 * 说明：后端"不可用"用渲染层状态注入模拟（不真的杀后端进程，避免影响其它用例）。
 */
test.describe('E2E-UI 空态与引导', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  test('E2E-UI-002 无可用模型时问答页引导，供应商页提示未配置 Key', async () => {
    launched = await launchApp()
    const { page } = launched

    // 问答页：种子供应商未配置 Key → 无可用模型 → 引导可跳转
    await expect(page.locator('main')).toContainText('尚未配置 AI 供应商', { timeout: 20_000 })
    await expect(page.getByRole('button', { name: '去配置供应商' })).toHaveCount(1)

    // 点击引导跳到供应商页
    await page.getByRole('button', { name: '去配置供应商' }).click()
    await expect(page.locator('.provider-list')).toBeVisible({ timeout: 15_000 })

    // 内置供应商已存在（种子数据），且全部提示「未配置 Key」
    const items = page.locator('.provider-item')
    await expect(items.first()).toBeVisible()
    expect(await items.count()).toBeGreaterThanOrEqual(1)
    await expect(page.locator('.provider-list')).toContainText('未配置 Key')
  })

  test('E2E-UI-003 无历史会话时显示空态与「去提问」', async () => {
    launched = await launchApp()
    const { page } = launched

    await page.getByRole('navigation').getByRole('button', { name: '历史' }).click()
    const empty = page.locator('.empty-state')
    await expect(empty).toBeVisible({ timeout: 15_000 })
    await expect(empty).toContainText('暂无历史会话')
    await expect(empty.getByRole('button', { name: '去提问' })).toHaveCount(1)
  })

  test('E2E-UI-004 后端不可用时出现全局横幅并可重试', async () => {
    launched = await launchApp()
    const { app, page } = launched

    // 正常态：横幅与状态条都不出现
    await expect(page.locator('.offline-banner')).toHaveCount(0)
    await expect(page.locator('.status-bar')).toHaveCount(0)

    // 经主进程广播一次 FAILED 事件（真实事件通道，非直接改前端 state）
    await app.evaluate(async () => {
      const probe = (globalThis as unknown as {
        __icpEmitBackendStatus?: (status: string, message?: string) => void
      }).__icpEmitBackendStatus
      probe?.('FAILED', '模拟后端不可用')
    })

    const banner = page.locator('.offline-banner')
    await expect(banner).toBeVisible({ timeout: 10_000 })
    await expect(banner).toContainText('后端服务不可用')
    await expect(banner).toContainText('历史会话、设置与问答暂时无法读写')
    await expect(banner.getByRole('button', { name: '重试' })).toHaveCount(1)
    await expect(banner.getByRole('button', { name: '查看日志' })).toHaveCount(1)

    // 恢复 READY 后横幅消失
    await app.evaluate(async () => {
      const probe = (globalThis as unknown as {
        __icpEmitBackendStatus?: (status: string, message?: string) => void
      }).__icpEmitBackendStatus
      probe?.('READY')
    })
    await expect(page.locator('.offline-banner')).toHaveCount(0, { timeout: 10_000 })
  })
})
