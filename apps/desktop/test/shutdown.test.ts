import { createServer, type Server } from 'node:http'
import { afterEach, describe, expect, it } from 'vitest'

import { requestShutdown } from '../electron/main/backend/java-process'

/**
 * IT-HOST-003：`requestShutdown` 必须命中 `/admin/shutdown`（apiBase 已含 `/api/v1`），
 * 且携带 `X-ICP-Token`。
 *
 * 回归背景（TASK-014 实测）：曾出现 `${apiBase}${API_PREFIX}/admin/shutdown` 的双前缀，
 * 请求变成 `/api/v1/api/v1/admin/shutdown` 返回 404，导致优雅关闭失效、
 * 每次退出都退化为 5 秒超时后强制 taskkill。
 */
const cleanup: Array<() => Promise<void>> = []

afterEach(async () => {
  while (cleanup.length > 0) {
    const fn = cleanup.pop()
    if (fn) await fn()
  }
})

function listen(
  handler: (path: string, token: string | undefined) => { status: number; body: string }
): Promise<{ server: Server; port: number; calls: Array<{ path: string; token?: string }> }> {
  const calls: Array<{ path: string; token?: string }> = []
  return new Promise((resolve, reject) => {
    const server = createServer((req, res) => {
      calls.push({ path: req.url ?? '', token: req.headers['x-icp-token'] as string | undefined })
      const result = handler(req.url ?? '', req.headers['x-icp-token'] as string | undefined)
      res.writeHead(result.status, { 'content-type': 'application/json' })
      res.end(result.body)
    })
    server.once('error', reject)
    server.listen(0, '127.0.0.1', () => {
      const address = server.address()
      const port = typeof address === 'object' && address ? address.port : 0
      cleanup.push(
        () =>
          new Promise<void>((done) => {
            server.close(() => done())
          })
      )
      resolve({ server, port, calls })
    })
  })
}

describe('requestShutdown (IT-HOST-003)', () => {
  it('posts to /admin/shutdown exactly once with the token header', async () => {
    const { port, calls } = await listen(() => ({
      status: 200,
      body: JSON.stringify({ success: true, data: { ok: true, firstRequest: true } }),
    }))

    const ok = await requestShutdown(`http://127.0.0.1:${port}/api/v1`, 'test-token-0123456789')

    expect(ok).toBe(true)
    expect(calls).toHaveLength(1)
    // apiBase 已含 /api/v1，故服务端看到的路径应为 /api/v1/admin/shutdown（恰好一层前缀）
    expect(calls[0].path).toBe('/api/v1/admin/shutdown')
    expect(calls[0].path).not.toContain('/api/v1/api/v1')
    expect(calls[0].token).toBe('test-token-0123456789')
  })

  it('never doubles the /api/v1 prefix', async () => {
    const { port, calls } = await listen(() => ({
      status: 200,
      body: JSON.stringify({ success: true, data: { ok: true, firstRequest: true } }),
    }))

    await requestShutdown(`http://127.0.0.1:${port}/api/v1`, 'tok')

    const occurrences = (calls[0].path.match(/\/api\/v1/g) ?? []).length
    expect(occurrences).toBe(1)
  })

  it('returns false when the backend responds with an error status', async () => {
    const { port } = await listen(() => ({ status: 500, body: '{}' }))
    await expect(requestShutdown(`http://127.0.0.1:${port}/api/v1`, 'tok')).resolves.toBe(false)
  })

  it('returns false when the backend is unreachable', async () => {
    await expect(requestShutdown('http://127.0.0.1:1/api/v1', 'tok')).resolves.toBe(false)
  })
})
