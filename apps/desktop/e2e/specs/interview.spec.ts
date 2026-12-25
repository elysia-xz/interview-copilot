import { expect, test } from '@playwright/test'

import { api, launchApp, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-INTV-001/002：双角色文本工作台（TASK-083）。
 *
 * - 候选人：AI 面试官按计划提问 → 含糊回答触发追问 → 清晰回答推进 → 结束（DISCARD 清理）；
 * - 中途退出（切换页面）再回来可恢复（本地仅保存 interviewId/chatSessionId，不保存转写）；
 * - 面试官：我提问、AI 只扮演我本人回答（证据化），角色标签正确；结束（SAVE）保留记录。
 */
const RESUME_TEXT = `个人简历
工作经历：2021.07-2024.01 某支付公司 后端开发
项目：支付网关重构
负责支付系统缓存重构，使用 Redis 分布式锁
熟悉 Kafka`

const DETAILED_ANSWER =
  '我负责 Redis 缓存重构和 Kafka 消息队列改造，使用分布式锁与消费组优化，' +
  '解决了缓存击穿和订单积压问题，并权衡了性能与一致性。'

test.describe('E2E-INTV 双角色文本工作台', () => {
  let launched: LaunchedApp | null = null
  let stub: StubAi | null = null
  let resumeId = 0
  let jobId = 0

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

  /** 准备：供应商+模型、简历+已确认事实、岗位+两条必备要求。 */
  async function prepareData(endpoint: LaunchedApp['endpoint']): Promise<void> {
    const provider = await api<{ id: number }>(endpoint, '/providers', {
      method: 'POST',
      body: {
        code: `e2e-interview-${Date.now()}`,
        name: 'E2E 面试供应商',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: stub!.baseUrl,
        apiKey: 'sk-e2e-interview-key-1234',
        enabled: true,
        sortOrder: 1,
      },
    })
    await api(endpoint, `/providers/${provider.id}/models`, {
      method: 'POST',
      body: { modelKey: 'e2e-model', displayName: 'E2E 模型', isDefault: true },
    })

    const resume = await api<{ id: number }>(endpoint, '/profile/resumes', {
      method: 'POST',
      body: { title: 'E2E 面试简历', content: RESUME_TEXT },
    })
    await api(endpoint, `/profile/resumes/${resume.id}/parse`, { method: 'POST' })
    const facts = await api<{ items: Array<{ id: number; content: string }> }>(
      endpoint,
      `/profile/resumes/${resume.id}/facts`,
    )
    for (const fact of facts.items) {
      await api(endpoint, `/profile/resumes/facts/${fact.id}/confirm`, {
        method: 'PATCH',
        body: { status: 'CONFIRMED' },
      })
    }
    resumeId = resume.id

    const job = await api<{ job: { id: number } }>(endpoint, '/jobs', {
      method: 'POST',
      body: {
        title: 'E2E 面试岗位',
        rawText: '岗位要求：Redis、Kafka',
        requirements: [
          { category: 'MUST', skill: 'Redis' },
          { category: 'MUST', skill: 'Kafka' },
        ],
      },
    })
    jobId = job.job.id
  }

  test('E2E-INTV-001 候选人：计划→追问→推进→恢复→DISCARD 结束清理', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page, endpoint } = launched
    await prepareData(endpoint)

    // 进入模拟面试
    await page.getByRole('navigation').getByRole('button', { name: '模拟面试' }).click()
    await expect(page.locator('[data-testid="interview-create-form"]')).toBeVisible({
      timeout: 15_000,
    })
    await page.locator('[data-testid="interview-resume-select"]').selectOption(String(resumeId))
    await page.locator('[data-testid="interview-job-select"]').selectOption(String(jobId))
    await page.locator('[data-testid="interview-turns-input"]').fill('2')
    await page.locator('[data-testid="interview-retention-select"]').selectOption('DISCARD')
    await page.locator('[data-testid="interview-start"]').click()

    // 计划预览与首题
    await expect(page.locator('[data-testid="interview-plan"]')).toBeVisible({ timeout: 15_000 })
    await expect(page.locator('[data-testid="interview-plan"] .interview-plan__item')).toHaveCount(2)
    await expect(page.locator('[data-testid="interview-role-tag"]')).toContainText('我（候选人）')
    await expect(page.locator('[data-testid="interview-role-tag"]')).toContainText('AI 面试官')
    await expect(page.locator('[data-testid="interview-session-bar"]')).toContainText('不保存')
    const firstBubble = page.locator('[data-testid="interview-message"]').first()
    await expect(firstBubble).toHaveAttribute('data-role-label', 'AI 面试官')

    // 中途退出（切换页面）再回来可恢复
    await page.getByRole('navigation').getByRole('button', { name: '历史' }).click()
    await page.getByRole('navigation').getByRole('button', { name: '模拟面试' }).click()
    await expect(page.locator('[data-testid="interview-plan"]')).toBeVisible({ timeout: 15_000 })
    await expect(page.locator('[data-testid="interview-plan"] .interview-plan__item')).toHaveCount(2)
    await expect(page.locator('[data-testid="interview-message"]').first()).toHaveAttribute(
      'data-role-label',
      'AI 面试官',
    )

    // 含糊回答 → 展示判定 → 追问
    await page.locator('[data-testid="interview-answer-input"]').fill('还行吧，大概了解')
    await page.locator('[data-testid="interview-submit-answer"]').click()
    await expect(page.locator('[data-testid="answer-analysis"]')).toContainText('偏含糊', {
      timeout: 15_000,
    })
    await page.locator('[data-testid="interview-continue"]').click()
    await expect(
      page.locator('[data-testid="interview-message"]').filter({ hasText: '实际做法' }),
    ).toBeVisible({ timeout: 15_000 })

    // 清晰回答 → 推进到第二题
    await page.locator('[data-testid="interview-answer-input"]').fill(DETAILED_ANSWER)
    await page.locator('[data-testid="interview-submit-answer"]').click()
    await expect(page.locator('[data-testid="answer-analysis"]')).toContainText('清晰', {
      timeout: 15_000,
    })
    await page.locator('[data-testid="interview-continue"]').click()
    await expect(
      page.locator('[data-testid="interview-plan"] .interview-plan__item[data-turn="2"]'),
    ).toHaveAttribute('data-asked', 'true', { timeout: 15_000 })

    // 第二题清晰回答 → 计划完成
    await page.locator('[data-testid="interview-answer-input"]').fill(DETAILED_ANSWER)
    await page.locator('[data-testid="interview-submit-answer"]').click()
    await expect(page.locator('[data-testid="answer-analysis"]')).toContainText('清晰', {
      timeout: 15_000,
    })
    await page.locator('[data-testid="interview-continue"]').click()
    await expect(page.locator('[data-testid="interview-plan-finished"]')).toBeVisible({
      timeout: 15_000,
    })

    const pointer = await page.evaluate(() =>
      JSON.parse(localStorage.getItem('icp.activeInterview.v1') ?? 'null'),
    )
    expect(pointer?.interviewId).toBeTruthy()
    expect(pointer?.chatSessionId).toBeTruthy()

    // 结束（DISCARD）→ 清理会话/消息/面试记录
    await page.locator('[data-testid="interview-finish"]').click()
    await expect(page.locator('[data-testid="interview-finished-notice"]')).toContainText('删除', {
      timeout: 15_000,
    })
    await expect(page.locator('[data-testid="interview-message"]')).toHaveCount(0)
    await expect(page.locator('[data-testid="interview-plan"]')).toHaveCount(0)
    expect(
      await page.evaluate(() => localStorage.getItem('icp.activeInterview.v1')),
    ).toBeNull()

    const messagesAfter = await fetch(
      `${endpoint.apiBase}/chat/sessions/${pointer.chatSessionId}/messages`,
      { headers: { 'X-ICP-Token': endpoint.token } },
    )
    expect(messagesAfter.status).toBe(404)
    const interviewAfter = await fetch(
      `${endpoint.apiBase}/interview/sessions/${pointer.interviewId}`,
      { headers: { 'X-ICP-Token': endpoint.token } },
    )
    expect(interviewAfter.status).toBe(404)
  })

  test('E2E-INTV-002 面试官：AI 只扮演我本人，标签正确，SAVE 结束保留记录', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page, endpoint } = launched
    await prepareData(endpoint)

    await page.getByRole('navigation').getByRole('button', { name: '模拟面试' }).click()
    await expect(page.locator('[data-testid="interview-create-form"]')).toBeVisible({
      timeout: 15_000,
    })
    await page.locator('[data-testid="interview-role-select"]').selectOption('INTERVIEWER')
    await page.locator('[data-testid="interview-retention-select"]').selectOption('SAVE')
    await page.locator('[data-testid="interview-resume-select"]').selectOption(String(resumeId))
    await page.locator('[data-testid="interview-job-select"]').selectOption(String(jobId))
    await page.locator('[data-testid="interview-start"]').click()

    await expect(page.locator('[data-testid="interview-role-tag"]')).toContainText('我（面试官）')
    await expect(page.locator('[data-testid="interview-role-tag"]')).toContainText('AI（模拟我）')
    await expect(page.locator('[data-testid="interview-session-bar"]')).toContainText('保存本场记录')

    // 我提问，AI 以本人身份回答（走证据化链路，只引用已确认事实）
    await page.locator('[data-testid="interview-question-input"]').fill('请介绍 Redis 缓存经验')
    await page.locator('[data-testid="interview-send-question"]').click()
    await expect(
      page.locator('[data-testid="interview-message"]').filter({ hasText: '我负责支付系统缓存重构' }),
    ).toBeVisible({ timeout: 30_000 })

    const bubbles = page.locator('[data-testid="interview-message"]')
    await expect(bubbles).toHaveCount(2)
    await expect(bubbles.first()).toHaveAttribute('data-role-label', '我（面试官）')
    await expect(bubbles.last()).toHaveAttribute('data-role-label', 'AI（模拟我）')

    const pointer = await page.evaluate(() =>
      JSON.parse(localStorage.getItem('icp.activeInterview.v1') ?? 'null'),
    )
    expect(pointer?.interviewId).toBeTruthy()
    expect(pointer?.chatSessionId).toBeTruthy()

    // 结束（SAVE）→ 保留记录
    await page.locator('[data-testid="interview-finish"]').click()
    await expect(page.locator('[data-testid="interview-finished-notice"]')).toContainText('保存', {
      timeout: 15_000,
    })
    await expect(page.locator('[data-testid="interview-message"]')).toHaveCount(2)
    expect(
      await page.evaluate(() => localStorage.getItem('icp.activeInterview.v1')),
    ).toBeNull()

    const messagesAfter = await fetch(
      `${endpoint.apiBase}/chat/sessions/${pointer.chatSessionId}/messages`,
      { headers: { 'X-ICP-Token': endpoint.token } },
    )
    expect(messagesAfter.status).toBe(200)
    const envelope = (await messagesAfter.json()) as {
      data: { items: Array<{ role: string; content: string }> }
    }
    expect(envelope.data.items.length).toBeGreaterThanOrEqual(2)
    expect(envelope.data.items.some((item) => item.content.includes('我负责支付系统缓存重构'))).toBe(
      true,
    )

    const detail = await api<{ status: string; transcriptRetention: string }>(
      endpoint,
      `/interview/sessions/${pointer.interviewId}`,
    )
    expect(detail.status).toBe('FINISHED')
    expect(detail.transcriptRetention).toBe('SAVE')
  })
})
