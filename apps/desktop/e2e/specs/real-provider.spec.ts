import { expect, test } from '@playwright/test'

import { api, launchApp, type LaunchedApp } from '../fixtures/app'

/**
 * 真实供应商联调（默认跳过，需显式提供环境变量）。
 *
 * 为什么做成"可选"用例：
 * - 自动化测试不能依赖外网与付费额度（TEST-PLAN 约定：CI 一律用本地桩）；
 * - 但真实供应商的兼容性必须**可复现地**验证，而不是只在报告里写"未验证"。
 *
 * 用法（密钥只从环境变量读取，绝不入库/入日志）：
 * ```
 * $env:ICP_REAL_BASE_URL = 'https://example.com/v1'
 * $env:ICP_REAL_API_KEY  = 'sk-...'
 * $env:ICP_REAL_MODEL    = 'model-id'
 * npx playwright test real-provider.spec.ts
 * ```
 *
 * 用例覆盖：创建供应商 → 连通性测试 → 同步模型 → 真实流式问答（校验 start/delta/done）
 * → 删除供应商（同时清理本机凭据）。**不写入任何仓库文件**。
 */
const BASE_URL = process.env.ICP_REAL_BASE_URL ?? ''
const API_KEY = process.env.ICP_REAL_API_KEY ?? ''
const MODEL = process.env.ICP_REAL_MODEL ?? ''
const ENABLED = Boolean(BASE_URL && API_KEY && MODEL)

test.describe('E2E-REAL 真实供应商联调（可选）', () => {
  let launched: LaunchedApp | null = null

  test.beforeEach(() => {
    test.skip(
      !ENABLED,
      '未提供 ICP_REAL_BASE_URL / ICP_REAL_API_KEY / ICP_REAL_MODEL，跳过真实供应商联调',
    )
  })

  test.afterEach(async () => {
    if (launched) {
      await launched.close()
      launched = null
    }
  })

  test('E2E-REAL-001 真实供应商：探测→同步→流式问答→清理', async () => {
    launched = await launchApp()
    const { endpoint } = launched

    const code = `real-${Date.now()}`
    const created = await api<{ id: number }>(endpoint, '/providers', {
      method: 'POST',
      body: {
        code,
        name: '真实供应商（联调）',
        protocol: 'OPENAI_COMPATIBLE',
        baseUrl: BASE_URL,
        apiKey: API_KEY,
        enabled: true,
        sortOrder: 99,
      },
    })

    try {
      // 1) 连通性测试：必须成功且能列出模型
      const probe = await api<{ ok: boolean; latencyMs: number; models?: string[] }>(
        endpoint,
        `/providers/${created.id}/test`,
        { method: 'POST', body: {} },
      )
      expect(probe.ok).toBe(true)
      expect(probe.latencyMs).toBeGreaterThan(0)
      expect(probe.models?.length ?? 0).toBeGreaterThan(0)
      process.stdout.write(
        `[real] probe ok latency=${probe.latencyMs}ms models=${probe.models?.join(',')}\n`,
      )

      // 2) 同步模型并确认目标模型存在
      const synced = await api<{ imported: number; updated: number; items: Array<{ modelKey: string }> }>(
        endpoint,
        `/providers/${created.id}/models/sync`,
        { method: 'POST', body: {} },
      )
      expect(synced.items.some((item) => item.modelKey === MODEL)).toBe(true)
      process.stdout.write(
        `[real] sync imported=${synced.imported} updated=${synced.updated}\n`,
      )

      // 3) 真实流式问答：校验我们自己的 SSE 契约（start/delta/done）
      const sse = await fetch(`${endpoint.apiBase}/chat/completions`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'X-ICP-Token': endpoint.token,
        },
        body: JSON.stringify({
          // requestId 为必填（服务端用于幂等与取消定位）
          requestId: `real-${Date.now()}`,
          question: '用一句话说明什么是 JVM 内存模型',
          providerId: created.id,
          modelKey: MODEL,
        }),
      })
      expect(sse.ok).toBe(true)

      const text = await sse.text()
      const events = text
        .split('\n\n')
        .map((block) => block.trim())
        .filter(Boolean)
        .map((block) => {
          const name = /^event:\s*(.+)$/m.exec(block)?.[1] ?? ''
          const data = /^data:\s*(.+)$/m.exec(block)?.[1] ?? ''
          return { name, data }
        })

      const names = events.map((item) => item.name)
      expect(names[0]).toBe('start')
      expect(names).toContain('delta')
      expect(names).toContain('done')

      const answer = events
        .filter((item) => item.name === 'delta')
        .map((item) => {
          try {
            return (JSON.parse(item.data) as { content?: string }).content ?? ''
          } catch {
            return ''
          }
        })
        .join('')
      expect(answer.length).toBeGreaterThan(0)
      process.stdout.write(`[real] answer chars=${answer.length} head=${answer.slice(0, 40)}\n`)
    } finally {
      // 4) 清理：删除供应商（同时移除本机凭据），避免残留与费用
      await api(endpoint, `/providers/${created.id}`, { method: 'DELETE' }).catch(() => undefined)
    }

    // 删除后列表中不应再有该供应商
    const providers = await api<{ items: Array<{ code: string }> }>(endpoint, '/providers')
    expect(providers.items.some((item) => item.code === code)).toBe(false)
  })
})
