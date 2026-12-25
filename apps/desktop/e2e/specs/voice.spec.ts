import { expect, test } from '@playwright/test'

import { api, launchApp, type LaunchedApp } from '../fixtures/app'
import { startStubAi, type StubAi } from '../fixtures/stub-ai'

/**
 * E2E-VOICE-001：语音输入工作台（TASK-086）。
 *
 * 真实的麦克风只做打包环境手工验收；这里用 page.addInitScript 注入假的
 * MediaRecorder/getUserMedia（模拟用户显式点击后的录音），验证完整 UI 流程：
 * 开始录音 → 可见指示（工作台 + 标题栏）→ 暂停/继续 → 停止并转写 →
 * 可编辑草稿（未确认不提交）→ 确认使用只填入输入框 → 用户点击提交后才发送。
 */
test.describe('E2E-VOICE 语音输入工作台', () => {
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

  test('E2E-VOICE-001 显式录音→暂停继续→转写→编辑→确认后才提交', async () => {
    stub = await startStubAi()
    launched = await launchApp()
    const { page, endpoint } = launched

    // 准备：STT 供应商（仅本地桩，无真实音频/无真实供应商）
    const stt = await api<{ id: number }>(endpoint, '/stt/providers', {
      method: 'POST',
      body: {
        code: `e2e-stt-${Date.now()}`,
        name: 'E2E 语音 STT',
        protocol: 'OPENAI_STT',
        baseUrl: stub.baseUrl,
        language: 'zh',
        apiKey: 'sk-e2e-stt-key-12345678',
      },
    })

    // TASK-087：语音总开关默认关闭；显式开启后才显示 STT 供应商选项与录音入口
    await api(endpoint, '/settings', {
      method: 'PUT',
      body: { items: { 'privacy.voiceInputEnabled': 'true' } },
    })

    // 注入假的录音能力（用户点击「开始录音」后组件才会调用 getUserMedia）
    await page.addInitScript(() => {
      class FakeMediaRecorder {
        static isTypeSupported = () => true
        state = 'inactive'
        mimeType = 'audio/webm'
        ondataavailable: ((event: { data: Blob }) => void) | null = null
        onstop: ((event: Event) => void) | null = null
        start() {
          this.state = 'recording'
        }
        pause() {
          this.state = 'paused'
        }
        resume() {
          this.state = 'recording'
        }
        stop() {
          this.state = 'inactive'
          this.ondataavailable?.({
            // 合法 webm 魔数（0x1A 0x45 0xDF 0xA3）+ 假音频内容（仅用于本地桩校验）
            data: new Blob([new Uint8Array([0x1a, 0x45, 0xdf, 0xa3, 0x01, 0x02])], {
              type: 'audio/webm',
            }),
          })
          this.onstop?.(new Event('stop'))
        }
      }
      ;(window as unknown as { MediaRecorder: unknown }).MediaRecorder = FakeMediaRecorder
      const fakeDevices = {
        getUserMedia: async () => ({ getTracks: () => [{ stop() {} }] }),
      }
      try {
        Object.defineProperty(navigator, 'mediaDevices', {
          value: fakeDevices,
          configurable: true,
        })
      } catch {
        // 已有 mediaDevices 的情况下覆盖 getUserMedia
        const existing = (navigator as unknown as { mediaDevices?: Record<string, unknown> })
          .mediaDevices
        if (existing) {
          existing.getUserMedia = fakeDevices.getUserMedia
        }
      }
    })

    await page.reload()
    await page.waitForLoadState('domcontentloaded')

    await page.getByRole('navigation').getByRole('button', { name: '模拟面试' }).click()
    await expect(page.locator('[data-testid="interview-create-form"]')).toBeVisible({
      timeout: 15_000,
    })
    await page.locator('[data-testid="interview-stt-provider-select"]').selectOption(String(stt.id))
    await page.locator('[data-testid="interview-start"]').click()

    // 候选人首题（通用问题），语音入口可用
    await expect(page.locator('[data-testid="voice-input"]')).toBeVisible({ timeout: 15_000 })
    const voiceStart = page.locator('[data-testid="voice-start"]')
    await expect(voiceStart).toBeVisible()
    await voiceStart.click()

    // 可见录音指示：工作台内 + 标题栏
    await expect(page.locator('[data-testid="voice-recording-indicator"]')).toHaveText('正在录音')
    await expect(page.locator('[data-testid="titlebar-recording"]')).toHaveText('正在录音')

    // 暂停 / 继续
    await page.locator('[data-testid="voice-pause"]').click()
    await expect(page.locator('[data-testid="voice-recording-indicator"]')).toHaveText('已暂停录音')
    await page.locator('[data-testid="voice-resume"]').click()
    await expect(page.locator('[data-testid="voice-recording-indicator"]')).toHaveText('正在录音')

    // 停止并转写 → 草稿可编辑；未确认前输入框仍为空、消息数不变
    await page.locator('[data-testid="voice-stop"]').click()
    const draft = page.locator('[data-testid="voice-draft"]')
    await expect(draft).toHaveValue('请介绍 Redis 缓存经验', { timeout: 15_000 })
    await expect(page.locator('[data-testid="titlebar-recording"]')).toHaveCount(0)
    const messageCountBefore = await page.locator('[data-testid="interview-message"]').count()
    await expect(page.locator('textarea[data-testid="interview-answer-input"]')).toHaveValue('')

    await draft.fill('我负责过缓存重构（语音已确认）')
    await expect(page.locator('textarea[data-testid="interview-answer-input"]')).toHaveValue('')

    // 确认使用：只填入输入框，不自动发送
    await page.locator('[data-testid="voice-confirm"]').click()
    await expect(page.locator('textarea[data-testid="interview-answer-input"]')).toHaveValue(
      '我负责过缓存重构（语音已确认）',
    )
    await expect(page.locator('[data-testid="interview-message"]')).toHaveCount(messageCountBefore)
    await expect(page.locator('[data-testid="voice-input"] [data-testid="voice-start"]')).toBeVisible()

    // 用户显式点击「提交回答」后才发送
    await page.locator('[data-testid="interview-submit-answer"]').click()
    await expect(
      page.locator('[data-testid="interview-message"]').filter({ hasText: '我负责过缓存重构（语音已确认）' }),
    ).toBeVisible({ timeout: 15_000 })
  })
})
