import { expect, test } from '@playwright/test'

import { api, launchApp, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-EVID-001：证据化问答（TASK-080）。
 *
 * 先验证未选择简历时保持 V0.1 行为，再选择简历/岗位提问，断言：
 * - 回答状态徽标（有证据支持）；
 * - 证据面板（相关事实、已引用、原文）；
 * - 缺口（缺量化指标）与追问；
 * - 「本次发送内容」查看（模式、岗位要求、通用知识指令），且不发送简历全文。
 *
 * 全程使用本地桩上游（stub-ai 识别三区 Prompt 并返回 ADR-022 结构化 JSON）。
 */
const RESUME_TEXT = `个人简历
工作经历：2021.07-2024.01 某支付公司 后端开发
项目：支付网关重构
负责支付系统缓存重构，使用 Redis 分布式锁
熟悉 Kafka`

test.describe('E2E-EVID 证据化问答', () => {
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

  test('E2E-EVID-001 未选简历保持 V0.1；选简历/岗位后展示证据徽标、缺口与发送范围', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page, endpoint } = launched

    // 准备供应商与模型
    const provider = await api<{ id: number }>(endpoint, '/providers', {
      method: 'POST',
      body: {
        code: `e2e-evidence-${Date.now()}`,
        name: 'E2E 证据问答供应商',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: stub.baseUrl,
        apiKey: 'sk-e2e-evidence-key-1234',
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

    // ---- 1) 未选择简历：保持 V0.1（普通流式回答，无证据面板）----
    const textarea = page.locator('textarea').first()
    await expect(textarea).toBeVisible({ timeout: 15_000 })
    await textarea.fill('请解释 JVM 内存模型')
    await page.getByRole('button', { name: '发送' }).click()
    await expect(page.locator('.markdown-body').first()).toContainText('JVM 内存模型', {
      timeout: 30_000,
    })
    await expect(page.locator('[data-testid="answer-evidence"]')).toHaveCount(0)
    await expect(page.locator('[data-testid="send-scope"]')).toHaveCount(0)

    // ---- 2) 准备简历/事实与岗位 ----
    const resume = await api<{ id: number }>(endpoint, '/profile/resumes', {
      method: 'POST',
      body: { title: 'E2E 证据问答简历', content: RESUME_TEXT },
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
    await api<{ job: { id: number }; requirements: Array<{ id: number; skill: string }> }>(
      endpoint,
      '/jobs',
      {
        method: 'POST',
        body: {
          title: 'E2E 证据问答岗位',
          rawText: '岗位要求：Redis、Kafka',
          requirements: [
            { category: 'MUST', skill: 'Redis' },
            { category: 'NICE', skill: 'Kafka' },
          ],
        },
      },
    )

    // 刷新让问答页重新加载刚创建的简历/岗位选项
    await page.reload()
    await page.waitForLoadState('domcontentloaded')
    await expect(page.locator('[data-testid="chat-context"]')).toBeVisible({ timeout: 15_000 })

    // 选择简历 → 启用证据化问答
    await page.locator('[data-testid="chat-resume-select"]').click()
    await page
      .locator('.el-select-dropdown__item:visible')
      .filter({ hasText: 'E2E 证据问答简历' })
      .first()
      .click()
    await expect(page.locator('[data-testid="evidence-mode-tag"]')).toBeVisible()

    // 选择岗位
    await page.locator('[data-testid="chat-job-select"]').click()
    await page
      .locator('.el-select-dropdown__item:visible')
      .filter({ hasText: 'E2E 证据问答岗位' })
      .first()
      .click()

    // ---- 3) 提问：结构化回答经核查后展示 ----
    const evidenceTextarea = page.locator('textarea').first()
    await evidenceTextarea.fill('请介绍 Redis 缓存经验')
    await page.getByRole('button', { name: '发送' }).click()

    const panel = page.locator('[data-testid="answer-evidence"]').last()
    await expect(panel).toBeVisible({ timeout: 30_000 })
    await expect(panel.locator('[data-testid="answer-status"]')).toContainText('有证据支持')
    await expect(panel.locator('[data-testid="evidence-list"]')).toContainText(
      '负责支付系统缓存重构，使用 Redis 分布式锁',
    )
    await expect(panel.locator('[data-testid="evidence-list"]')).toContainText('已引用')
    await expect(panel.locator('[data-testid="answer-gaps"]')).toContainText('缺量化指标')
    await expect(panel.locator('[data-testid="answer-followups"]')).toContainText(
      '如果缓存雪崩你怎么处理？',
    )
    await expect(page.locator('.markdown-body').last()).toContainText('缓存击穿')
    await expect(page.locator('.markdown-body').last()).not.toContainText('answerMarkdown')

    // ---- 4) 发送范围查看（D6）：仅相关事实/岗位要求 + 通用知识指令 ----
    await panel.locator('[data-testid="send-scope"] summary').click()
    const scope = panel.locator('[data-testid="send-scope"]')
    await expect(scope).toContainText('回答模式：标准')
    await expect(scope).toContainText('#')
    await expect(scope).toContainText('[MUST] Redis')
    await expect(scope).toContainText('[NICE] Kafka')
    await expect(scope).toContainText('不得表述为用户经历')
    // 简历全文（如公司名/其他正文）不应出现在证据面板
    await expect(panel).not.toContainText('某支付公司')
  })
})
