/**
 * 本地 AI 上游桩（TASK-042）。
 *
 * 只实现 OpenAI 兼容的最小流式响应：E2E 验证的是**前端→后端→上游→SSE→前端**
 * 的完整链路，不重复三种协议的适配器细节（那些由后端集成测试覆盖）。
 */

import { createServer, type Server } from 'node:http'
import { AddressInfo } from 'node:net'

export interface StubAi {
  baseUrl: string
  /** 已收到的请求数（断言探针/对话是否真的发出）。 */
  hits: () => number
  close: () => Promise<void>
}

const CHUNKS = ['JVM', ' 内存模型', '包含堆、方法区', '、虚拟机栈等']

export async function startStubAi(): Promise<StubAi> {
  let hits = 0

  const server: Server = createServer((request, response) => {
    const url = request.url ?? ''

    // 模型列表（探针/同步用）
    if (url.endsWith('/models')) {
      hits += 1
      const body = JSON.stringify({ data: [{ id: 'e2e-model' }] })
      response.writeHead(200, { 'Content-Type': 'application/json' })
      response.end(body)
      return
    }

    // 对话补全（SSE）
    if (url.includes('/chat/completions')) {
      hits += 1
      response.writeHead(200, {
        'Content-Type': 'text/event-stream;charset=UTF-8',
        'Cache-Control': 'no-cache',
      })
      for (const chunk of CHUNKS) {
        response.write(
          `data: ${JSON.stringify({ choices: [{ delta: { content: chunk } }] })}\n\n`,
        )
      }
      response.write(
        `data: ${JSON.stringify({
          choices: [{ delta: {}, finish_reason: 'stop' }],
          usage: { prompt_tokens: 12, completion_tokens: 8 },
        })}\n\n`,
      )
      response.write('data: [DONE]\n\n')
      response.end()
      return
    }

    response.writeHead(404, { 'Content-Type': 'application/json' })
    response.end('{"error":{"message":"not found"}}')
  })

  await new Promise<void>((resolvePromise) => server.listen(0, '127.0.0.1', resolvePromise))
  const port = (server.address() as AddressInfo).port

  return {
    baseUrl: `http://127.0.0.1:${port}/v1`,
    hits: () => hits,
    close: async () => {
      await new Promise<void>((resolvePromise) => server.close(() => resolvePromise()))
    },
  }
}
