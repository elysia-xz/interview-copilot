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

/**
 * JD 解析桩输出（TASK-072）。
 *
 * 后端系统提示词以 `JD_DATA_START` 数据区标记 JD 原文；检测到该标记时返回合法 JSON，
 * 其余问答仍返回 `CHUNKS`，避免影响既有 E2E。
 */
const JD_PARSE_RESPONSE = JSON.stringify({
  seniority: 'MID',
  yearsRequired: 3,
  domain: '电商',
  requirements: [
    {
      category: 'MUST',
      skill: 'Java',
      level: '精通',
      evidenceHint: '精通 Java',
    },
    {
      category: 'NICE',
      skill: 'Kafka',
      level: '熟悉',
      evidenceHint: '熟悉 Kafka 优先',
    },
  ],
})

/**
 * 简历解析桩输出（TASK-074 E2E 准备事实用）。
 *
 * 每条 excerpt 必须逐字来自 E2E 传入的简历文本（校验器会做原文定位）；
 * 事实默认 PENDING，由测试再通过 API 确认，避免绕过确认流程。
 */
const RESUME_PARSE_RESPONSE = JSON.stringify({
  works: [
    {
      company: '某支付公司',
      position: '后端开发',
      period: '2021.07-2024.01',
      summary: '负责支付系统后端开发',
      excerpt: '工作经历：2021.07-2024.01 某支付公司 后端开发',
    },
  ],
  projects: [
    {
      name: '支付网关重构',
      role: '后端开发',
      period: '2021.07-2024.01',
      techStack: ['Redis', 'Kafka'],
      summary: '负责缓存与消息队列改造',
      excerpt: '项目：支付网关重构',
    },
  ],
  facts: [
    {
      category: 'RESPONSIBILITY',
      content: '负责支付系统缓存重构，使用 Redis 分布式锁',
      projectName: '支付网关重构',
      techTerms: ['Redis'],
      excerpt: '负责支付系统缓存重构，使用 Redis 分布式锁',
    },
    {
      category: 'TECH_USAGE',
      content: '熟悉 Kafka',
      projectName: '支付网关重构',
      techTerms: ['Kafka'],
      excerpt: '熟悉 Kafka',
    },
  ],
})

/**
 * 证据化问答桩输出（TASK-080）。
 *
 * 后端三区 Prompt 以 `ZONE1_USER_FACTS_START` 标记证据区；从请求中读取第一条包含
 * Redis 的 `fact_id`，按 ADR-022 的结构化格式返回（PROJECT 引用该 fact + 一条 GENERAL）。
 * 这样 E2E 验证的是真实核查链路，而不是绕过校验。
 */
function evidenceAnswer(requestBody: string): string {
  const matches = requestBody.matchAll(/fact_id=(\d+)/g)
  let factId: number | null = null
  let firstFactId: number | null = null
  for (const match of matches) {
    const id = Number(match[1])
    if (firstFactId == null) {
      firstFactId = id
    }
    const start = match.index ?? 0
    if (requestBody.slice(start, start + 800).includes('Redis')) {
      factId = id
      break
    }
  }
  if (factId == null) {
    factId = firstFactId
  }
  if (factId == null) {
    return JSON.stringify({
      answerMarkdown: '资料中未找到可直接引用的个人经历。缓存击穿可通过互斥重建解决。',
      usedFactIds: [],
      claims: [
        { text: '缓存击穿可通过互斥重建解决', factId: null, kind: 'GENERAL' },
      ],
      gaps: ['未找到与问题相关的个人经历证据'],
      followUps: [],
    })
  }
  return JSON.stringify({
    answerMarkdown:
      '我负责支付系统缓存重构，使用 Redis 分布式锁。\n\n缓存击穿可通过互斥重建解决。',
    usedFactIds: [factId],
    claims: [
      {
        text: '我负责支付系统缓存重构，使用 Redis 分布式锁',
        factId,
        kind: 'PROJECT',
      },
      { text: '缓存击穿可通过互斥重建解决', factId: null, kind: 'GENERAL' },
    ],
    gaps: ['建议补充该项目的量化指标'],
    followUps: ['如果缓存雪崩你怎么处理？'],
  })
}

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

    // 语音转写（TASK-085/086 E2E）：OpenAI 兼容 /audio/transcriptions
    if (url.includes('/audio/transcriptions')) {
      request.on('data', () => {})
      request.on('end', () => {
        hits += 1
        const body = JSON.stringify({
          text: '请介绍 Redis 缓存经验',
          language: 'zh',
          duration: 2.5,
        })
        response.writeHead(200, { 'Content-Type': 'application/json' })
        response.end(body)
      })
      return
    }

    // 对话补全（SSE）
    if (url.includes('/chat/completions')) {
      let requestBody = ''
      request.on('data', (chunk) => {
        requestBody += chunk
      })
      request.on('end', () => {
        hits += 1
        response.writeHead(200, {
          'Content-Type': 'text/event-stream;charset=UTF-8',
          'Cache-Control': 'no-cache',
        })
        let chunks: string[] = CHUNKS
        if (requestBody.includes('ZONE1_USER_FACTS_START')) {
          chunks = [evidenceAnswer(requestBody)]
        } else if (requestBody.includes('JD_DATA_START')) {
          chunks = [JD_PARSE_RESPONSE]
        } else if (requestBody.includes('RESUME_DATA_START')) {
          chunks = [RESUME_PARSE_RESPONSE]
        }
        if (requestBody.includes('长回答测试')) {
          // E2E-CHAT-002：停止按钮用例需要一个“保持打开”的流。
          // 以 ~120ms 间隔持续输出约 6 秒，保证测试能看到「停止」并点击；连接断开时立刻停止计时器。
          let sent = 0
          const total = 50
          let timer: NodeJS.Timeout | null = null
          const stopTimer = (): void => {
            if (timer) {
              clearInterval(timer)
              timer = null
            }
          }
          response.on('close', stopTimer)
          timer = setInterval(() => {
            if (response.writableEnded || response.destroyed) {
              stopTimer()
              return
            }
            sent += 1
            if (sent >= total) {
              stopTimer()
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
            response.write(
              `data: ${JSON.stringify({ choices: [{ delta: { content: CHUNKS[sent % CHUNKS.length] } }] })}\n\n`,
            )
          }, 120)
          return
        }
        for (const chunk of chunks) {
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
      })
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
