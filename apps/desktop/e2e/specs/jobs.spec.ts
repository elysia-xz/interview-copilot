import { expect, test } from '@playwright/test'

import { api, launchApp, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-JOB-001：粘贴 JD → 保存并解析 → 把「加分」改为「必备」→ 保存生效（TASK-072）。
 *
 * 全程使用本地桩上游（`startStubAi` 识别 JD 解析数据区并返回 JSON），不连接真实 AI 服务。
 */
test.describe('E2E-JOB 岗位 JD 管理', () => {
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

  test('E2E-JOB-001 粘贴→解析→加分改必备→保存生效', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page, endpoint } = launched

    // 通过真实后端接口准备供应商与默认模型
    const provider = await api<{ id: number }>(endpoint, '/providers', {
      method: 'POST',
      body: {
        code: `e2e-job-${Date.now()}`,
        name: 'E2E JD 供应商',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: stub.baseUrl,
        apiKey: 'sk-e2e-job-key-1234',
        enabled: true,
        sortOrder: 1,
      },
    })
    await api(endpoint, `/providers/${provider.id}/models`, {
      method: 'POST',
      body: { modelKey: 'e2e-model', displayName: 'E2E 模型', isDefault: true },
    })

    // 进入岗位 JD 页
    await page.getByRole('navigation').getByRole('button', { name: '岗位 JD' }).click()
    await expect(page.locator('.jobs-page')).toBeVisible({ timeout: 15_000 })

    // 粘贴 JD 并保存+解析
    await page.locator('.import-card input[placeholder="岗位名称"]').fill('Java 后端工程师')
    await page.locator('.import-card input[placeholder="公司（可留空）"]').fill('某公司')
    await page
      .locator('.import-card textarea')
      .fill('岗位要求：精通 Java；熟悉 Kafka 优先；3年以上后端经验；电商领域；良好沟通。')
    await page.getByRole('button', { name: '保存并解析' }).click()

    const detail = page.locator('.job-detail')
    await expect(detail).toBeVisible({ timeout: 30_000 })
    await expect(detail).toContainText('已解析', { timeout: 30_000 })

    // 解析后：Kafka 在「加分」列，并显示 AI 给出的原文出处
    const niceColumn = page.locator('.req-column--nice')
    await expect(niceColumn).toContainText('Kafka', { timeout: 15_000 })
    const kafkaNiceCard = niceColumn.locator('.requirement-card').filter({ hasText: 'Kafka' })
    await expect(kafkaNiceCard).toHaveCount(1)

    // 用户纠正 AI 误判：把「加分」改为「必备」
    await kafkaNiceCard.locator('select.requirement-card__category').selectOption('MUST')

    // 卡片立即移动到「必备」列（尚未落库）
    const mustColumn = page.locator('.req-column--must')
    const kafkaMustCard = mustColumn.locator('.requirement-card').filter({ hasText: 'Kafka' })
    await expect(kafkaMustCard).toHaveCount(1)
    await expect(kafkaMustCard.locator('select.requirement-card__category')).toHaveValue('MUST')

    // 点击保存后落库
    await kafkaMustCard.getByRole('button', { name: '保存', exact: true }).click()

    // 通过后端接口确认真实保存（不只是界面状态）
    await expect
      .poll(
        async () => {
          const jobs = await api<{ items: Array<{ id: number; title: string }> }>(endpoint, '/jobs')
          const job = jobs.items.find((item) => item.title === 'Java 后端工程师')
          if (!job) return null
          const jobDetail = await api<{
            requirements: Array<{ skill: string; category: string; confirmStatus: string }>
          }>(endpoint, `/jobs/${job.id}`)
          return jobDetail.requirements.find((item) => item.skill === 'Kafka')?.category ?? null
        },
        { timeout: 15_000 },
      )
      .toBe('MUST')

    // 刷新页面后仍为 MUST，确认不是只改了前端状态
    await page.reload()
    await page.waitForLoadState('domcontentloaded')
    await page.getByRole('navigation').getByRole('button', { name: '岗位 JD' }).click()
    await expect(page.locator('.req-column--must')).toContainText('Kafka', { timeout: 15_000 })
  })
})
