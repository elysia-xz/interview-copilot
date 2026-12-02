import { createServer } from 'node:net'

import { BACKEND_PORT_FALLBACK_COUNT, BACKEND_PORT_MIN } from '@interview-copilot/shared'

/** 探测端口是否可用（仅绑定 127.0.0.1，与后端实际监听地址一致）。 */
export function isPortAvailable(port: number, host = '127.0.0.1'): Promise<boolean> {
  return new Promise((resolve) => {
    const server = createServer()
    server.unref()
    server.once('error', () => resolve(false))
    server.once('listening', () => {
      server.close(() => resolve(true))
    })
    server.listen({ port, host, exclusive: true })
  })
}

/**
 * 选择后端端口（基线 §4）：默认 18765，占用则依次尝试 18766–18774。
 *
 * 共 10 次尝试（1 + 9），全部不可用时抛出可读错误。
 */
export async function pickBackendPort(
  startPort: number = BACKEND_PORT_MIN,
  host = '127.0.0.1'
): Promise<number> {
  const attempts = BACKEND_PORT_FALLBACK_COUNT + 1
  const tried: number[] = []
  for (let i = 0; i < attempts; i += 1) {
    const port = startPort + i
    tried.push(port)
    if (await isPortAvailable(port, host)) {
      return port
    }
  }
  throw new Error(
    `端口 ${tried[0]}–${tried[tried.length - 1]} 均被占用，无法启动本地服务。` +
      '请关闭占用端口的程序（netstat -ano | findstr :18765）后重试。'
  )
}
