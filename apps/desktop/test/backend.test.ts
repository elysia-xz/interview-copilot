import { createServer, type Server } from 'node:http'
import { createServer as createNetServer, type Server as NetServer } from 'node:net'

import { afterEach, describe, expect, it } from 'vitest'

import { isPortAvailable, pickBackendPort } from '../electron/main/backend/port-picker'
import {
  generateLocalToken,
  isValidTokenFormat,
  TOKEN_HEX_LENGTH,
} from '../electron/main/backend/token'
import { waitForHealthy } from '../electron/main/backend/health'

const cleanup: Array<() => Promise<void>> = []

afterEach(async () => {
  while (cleanup.length > 0) {
    const fn = cleanup.pop()
    if (fn) {
      await fn()
    }
  }
})

function listenNet(port: number): Promise<NetServer> {
  return new Promise((resolve, reject) => {
    const server = createNetServer()
    server.once('error', reject)
    server.listen({ port, host: '127.0.0.1' }, () => resolve(server))
  })
}

function listenHttp(
  port: number,
  handler: (url: string) => { status: number; body: string }
): Promise<Server> {
  return new Promise((resolve, reject) => {
    const server = createServer((req, res) => {
      const result = handler(req.url ?? '')
      res.writeHead(result.status, { 'content-type': 'application/json' })
      res.end(result.body)
    })
    server.once('error', reject)
    server.listen({ port, host: '127.0.0.1' }, () => resolve(server))
  })
}

describe('port picker (UT-HOST-001)', () => {
  it('returns the first port when available', async () => {
    const port = await pickBackendPort(19100)
    expect(port).toBe(19100)
  })

  it('falls back to the next port when the first is occupied', async () => {
    const blocker = await listenNet(19110)
    cleanup.push(
      () =>
        new Promise<void>((resolve) => {
          blocker.close(() => resolve())
        })
    )
    expect(await isPortAvailable(19110)).toBe(false)
    expect(await pickBackendPort(19110)).toBe(19111)
  })

  it('throws a readable error when all 10 candidate ports are occupied', async () => {
    const servers: NetServer[] = []
    for (let i = 0; i < 10; i += 1) {
      servers.push(await listenNet(19130 + i))
    }
    cleanup.push(async () => {
      await Promise.all(
        servers.map(
          (server) =>
            new Promise<void>((resolve) => {
              server.close(() => resolve())
            })
        )
      )
    })

    await expect(pickBackendPort(19130)).rejects.toThrow(/均被占用/)
  })
})

describe('local token (UT-HOST-002)', () => {
  it('generates 64 lowercase hex chars (32 bytes)', () => {
    const token = generateLocalToken()
    expect(token).toHaveLength(TOKEN_HEX_LENGTH)
    expect(token).toMatch(/^[0-9a-f]{64}$/)
  })

  it('generates a different token each time', () => {
    const tokens = new Set(Array.from({ length: 50 }, () => generateLocalToken()))
    expect(tokens.size).toBe(50)
  })

  it('validates token format', () => {
    expect(isValidTokenFormat(generateLocalToken())).toBe(true)
    expect(isValidTokenFormat('short')).toBe(false)
    expect(isValidTokenFormat('A'.repeat(64))).toBe(false)
    expect(isValidTokenFormat(undefined)).toBe(false)
  })
})

describe('health polling (IT-HOST-001)', () => {
  it('becomes ready when backend reports UP', async () => {
    const server = await listenHttp(19150, (url) =>
      url.endsWith('/health')
        ? {
            status: 200,
            body: JSON.stringify({
              success: true,
              data: { status: 'UP', db: 'UP', version: '0.1.0' },
            }),
          }
        : { status: 404, body: '{}' }
    )
    cleanup.push(
      () =>
        new Promise<void>((resolve) => {
          server.close(() => resolve())
        })
    )

    const result = await waitForHealthy({
      apiBase: 'http://127.0.0.1:19150/api/v1',
      intervalMs: 50,
      timeoutMs: 2_000,
    })
    expect(result.ok).toBe(true)
    expect(result.db).toBe('UP')
    expect(result.version).toBe('0.1.0')
  })

  it('reports DOWN database but still ready', async () => {
    const server = await listenHttp(19151, () => ({
      status: 200,
      body: JSON.stringify({ success: true, data: { status: 'UP', db: 'DOWN' } }),
    }))
    cleanup.push(
      () =>
        new Promise<void>((resolve) => {
          server.close(() => resolve())
        })
    )

    const result = await waitForHealthy({
      apiBase: 'http://127.0.0.1:19151/api/v1',
      intervalMs: 50,
      timeoutMs: 2_000,
    })
    expect(result.ok).toBe(true)
    expect(result.db).toBe('DOWN')
  })

  it('times out with a readable message when backend never becomes healthy', async () => {
    const server = await listenHttp(19152, () => ({ status: 503, body: '{}' }))
    cleanup.push(
      () =>
        new Promise<void>((resolve) => {
          server.close(() => resolve())
        })
    )

    const result = await waitForHealthy({
      apiBase: 'http://127.0.0.1:19152/api/v1',
      intervalMs: 50,
      timeoutMs: 600,
    })
    expect(result.ok).toBe(false)
    expect(result.message).toContain('未就绪')
  })

  it('can be cancelled by signal', async () => {
    const controller = new AbortController()
    const pending = waitForHealthy({
      apiBase: 'http://127.0.0.1:19153/api/v1',
      intervalMs: 50,
      timeoutMs: 5_000,
      signal: controller.signal,
    })
    controller.abort()
    const result = await pending
    expect(result.ok).toBe(false)
    expect(result.message).toContain('取消')
  })
})
