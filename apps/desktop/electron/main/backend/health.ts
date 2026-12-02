import {
  HEALTH_POLL_INTERVAL_MS,
  HEALTH_POLL_TIMEOUT_MS,
  type HealthData,
} from '@interview-copilot/shared'

export interface HealthProbeOptions {
  apiBase: string
  intervalMs?: number
  timeoutMs?: number
  /** 外部取消（退出/重启时中止等待）。 */
  signal?: AbortSignal
}

export interface HealthProbeResult {
  ok: boolean
  db?: string
  version?: string
  message: string
  elapsedMs: number
}

/** 单次健康检查：2 秒超时，失败不抛错。 */
async function probeOnce(
  apiBase: string
): Promise<{ ok: boolean; data?: HealthData; message: string }> {
  try {
    const response = await fetch(`${apiBase}/health`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
      signal: AbortSignal.timeout(2_000),
    })
    if (!response.ok) {
      return { ok: false, message: `健康检查返回 HTTP ${response.status}` }
    }
    const body = (await response.json()) as { success?: boolean; data?: HealthData }
    const data = body?.data
    if (!data || data.status !== 'UP') {
      return { ok: false, message: `服务状态异常：${data?.status ?? 'unknown'}` }
    }
    return { ok: true, data, message: 'ready' }
  } catch (error) {
    return { ok: false, message: error instanceof Error ? error.message : String(error) }
  }
}

/**
 * 轮询健康检查直到 READY（基线 §4：间隔 250 ms，总超时 45 s）。
 *
 * READY 条件：HTTP 200 且 `data.status === 'UP'`。`data.db` 允许为 DOWN 但会记录，
 * 由调用方决定是否告警（TASK-007 之后正常应为 UP）。
 */
export async function waitForHealthy(options: HealthProbeOptions): Promise<HealthProbeResult> {
  const interval = options.intervalMs ?? HEALTH_POLL_INTERVAL_MS
  const timeout = options.timeoutMs ?? HEALTH_POLL_TIMEOUT_MS
  const startedAt = Date.now()
  let lastMessage = '后端未就绪'

  while (Date.now() - startedAt < timeout) {
    if (options.signal?.aborted) {
      return {
        ok: false,
        message: '启动已取消',
        elapsedMs: Date.now() - startedAt,
      }
    }
    const result = await probeOnce(options.apiBase)
    if (result.ok) {
      return {
        ok: true,
        db: result.data?.db,
        version: result.data?.version,
        message: 'ready',
        elapsedMs: Date.now() - startedAt,
      }
    }
    lastMessage = result.message
    await new Promise((resolve) => setTimeout(resolve, interval))
  }

  return {
    ok: false,
    message: `后端在 ${Math.round(timeout / 1000)} 秒内未就绪（最后错误：${lastMessage}）`,
    elapsedMs: Date.now() - startedAt,
  }
}
