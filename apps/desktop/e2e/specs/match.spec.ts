import { expect, test } from '@playwright/test'

import { api, launchApp, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-MATCH-001：匹配分析矩阵 → 点证据看原文 → 编辑事实后重新匹配（TASK-074）。
 *
 * 用本地桩上游完成简历解析；匹配引擎是本地确定性算法，不调用上游。
 */
const RESUME_TEXT = `个人简历
工作经历：2021.07-2024.01 某支付公司 后端开发
项目：支付网关重构
负责支付系统缓存重构，使用 Redis 分布式锁
熟悉 Kafka`

test.describe('E2E-MATCH 匹配分析', () => {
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

  test('E2E-MATCH-001 匹配→证据原文→编辑事实后重算', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page, endpoint } = launched

    // 准备一个可用的模型（简历解析会用默认/回退模型；匹配本身不调用 AI）
    const provider = await api<{ id: number }>(endpoint, '/providers', {
      method: 'POST',
      body: {
        code: `e2e-match-${Date.now()}`,
        name: 'E2E 匹配供应商',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: stub.baseUrl,
        apiKey: 'sk-e2e-match-key-1234',
        enabled: true,
        sortOrder: 1,
      },
    })
    await api(endpoint, `/providers/${provider.id}/models`, {
      method: 'POST',
      body: { modelKey: 'e2e-model', displayName: 'E2E 模型', isDefault: true },
    })

    // 简历文本导入 → AI 桩解析 → 确认事实
    const resume = await api<{ id: number }>(endpoint, '/profile/resumes', {
      method: 'POST',
      body: { title: 'E2E 匹配简历', content: RESUME_TEXT },
    })
    await api(endpoint, `/profile/resumes/${resume.id}/parse`, { method: 'POST' })
    const facts = await api<{
      items: Array<{ id: number; content: string; confirmStatus: string }>
    }>(endpoint, `/profile/resumes/${resume.id}/facts`)
    for (const fact of facts.items) {
      await api(endpoint, `/profile/resumes/facts/${fact.id}/confirm`, {
        method: 'PATCH',
        body: { status: 'CONFIRMED' },
      })
    }
    const kafkaFact = facts.items.find((fact) => fact.content === '熟悉 Kafka')
    expect(kafkaFact).toBeTruthy()

    // 岗位 + 要求（直接走 CRUD，避免依赖 JD 解析桩）
    const createdJob = await api<{
      job: { id: number }
      requirements: Array<{ id: number; skill: string }>
    }>(endpoint, '/jobs', {
      method: 'POST',
      body: {
        title: 'E2E 后端岗位',
        rawText: '岗位要求：Redis、Kafka、Go',
        requirements: [
          { category: 'MUST', skill: 'Redis' },
          { category: 'NICE', skill: 'Kafka' },
          { category: 'EXPERIENCE', skill: 'Go' },
        ],
      },
    })
    const redisRequirement = createdJob.requirements.find((item) => item.skill === 'Redis')
    const kafkaRequirement = createdJob.requirements.find((item) => item.skill === 'Kafka')
    const goRequirement = createdJob.requirements.find((item) => item.skill === 'Go')
    expect(redisRequirement && kafkaRequirement && goRequirement).toBeTruthy()

    // 进入匹配分析页：首次还没有结果
    await page.getByRole('navigation').getByRole('button', { name: '匹配分析' }).click()
    await expect(page.locator('.match-page')).toBeVisible({ timeout: 15_000 })
    await expect(page.locator('.match-page')).toContainText('还没有匹配结果', { timeout: 15_000 })

    await page.getByRole('button', { name: '开始匹配' }).click()

    const redisRow = page.locator(
      `.match-row[data-requirement-id="${redisRequirement!.id}"]`,
    )
    const kafkaRow = page.locator(
      `.match-row[data-requirement-id="${kafkaRequirement!.id}"]`,
    )
    const goRow = page.locator(`.match-row[data-requirement-id="${goRequirement!.id}"]`)
    await expect(redisRow).toHaveAttribute('data-status', 'MATCHED', { timeout: 15_000 })
    await expect(kafkaRow).toHaveAttribute('data-status', 'PARTIALLY_MATCHED')
    await expect(goRow).toHaveAttribute('data-status', 'NOT_EVIDENCED')
    await expect(page.locator('.match-page')).not.toContainText('不具备')

    // TASK-075：面试重点可追溯，并按岗位要求/状态排序
    const focusSection = page.locator('[data-testid="focus-section"]')
    await expect(focusSection).toContainText('面试重点')
    await expect(focusSection.locator('.focus-item')).toHaveCount(3)
    const redisFocus = focusSection.locator(
      `.focus-item[data-requirement-id="${redisRequirement!.id}"]`,
    )
    await expect(redisFocus).toContainText('优先级 1')
    await expect(redisFocus).toContainText(`对应岗位要求 #${redisRequirement!.id}`)
    const kafkaFocus = focusSection.locator(
      `.focus-item[data-requirement-id="${kafkaRequirement!.id}"]`,
    )
    await expect(kafkaFocus).toHaveAttribute('data-priority-level', 'MEDIUM')

    // 点证据 → 看到原文出处
    await redisRow.locator('.evidence-chip').first().click()
    const panel = page.locator('.evidence-panel')
    await expect(panel).toContainText('证据原文')
    await expect(panel).toContainText('原文出处')
    await expect(panel).toContainText('负责支付系统缓存重构，使用 Redis 分布式锁')

    // 用户在个人资料里修正 Kafka 事实后，回匹配页重新匹配
    const updatedContent = '负责 Kafka 消息队列改造，解决订单积压问题'
    await api(endpoint, `/profile/resumes/facts/${kafkaFact!.id}`, {
      method: 'PATCH',
      body: { content: updatedContent, category: 'TECH_USAGE' },
    })
    await page.getByRole('button', { name: '重新匹配' }).click()
    await expect(kafkaRow).toHaveAttribute('data-status', 'MATCHED', { timeout: 15_000 })
    await expect(kafkaFocus).toHaveAttribute('data-priority-level', 'LOW')

    const updatedFacts = await api<{
      items: Array<{ id: number; content: string }>
    }>(endpoint, `/profile/resumes/${resume.id}/facts`)
    const updatedKafkaFact = updatedFacts.items.find((fact) => fact.content === updatedContent)
    expect(updatedKafkaFact).toBeTruthy()
    await kafkaRow.locator('.evidence-chip', { hasText: `#${updatedKafkaFact!.id}` }).click()
    await expect(panel).toContainText(updatedContent)

    // 结果确实持久化：直接读后端最近结果
    const persisted = await api<{
      items: Array<{ requirementId: number; status: string }>
    }>(endpoint, `/matching?resumeId=${resume.id}&jobId=${createdJob.job.id}`)
    expect(persisted.items.find((item) => item.requirementId === kafkaRequirement!.id)?.status).toBe(
      'MATCHED',
    )
    expect(persisted.items.find((item) => item.requirementId === goRequirement!.id)?.status).toBe(
      'NOT_EVIDENCED',
    )
  })
})
