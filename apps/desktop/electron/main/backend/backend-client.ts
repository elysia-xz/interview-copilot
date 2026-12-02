import type { ChildProcess } from 'node:child_process'
import { BrowserWindow } from 'electron'

import {
  API_PREFIX,
  BACKEND_MAX_RESTARTS,
  BACKEND_RESTART_BACKOFF_MS,
  BACKEND_SHUTDOWN_GRACE_MS,
  IPC,
  type BackendEndpoint,
  type BackendStatus,
} from '@interview-copilot/shared'

import { waitForHealthy } from './health'
import {
  killProcessTree,
  requestShutdown,
  spawnBackend,
  waitForExit,
  type BackendHandle,
  type ResolvedPaths,
} from './java-process'
import { pickBackendPort } from './port-picker'
import { generateLocalToken } from './token'

/** READY 后稳定运行该时长即重置崩溃计数（基线：连续失败计数，稳定后清零）。 */
const STABLE_RESET_MS = 30_000

/**
 * 后端进程托管（TASK-011）。
 *
 * 状态机：STOPPED → STARTING → READY →（崩溃）FAILED → STARTING …（最多 3 次）→ STOPPED
 * 每次（重）启动都重新选端口与令牌（ADR-017），渲染层收到 READY 后重新获取 endpoint。
 */
export class BackendManager {
  private status: BackendStatus = 'STOPPED'
  private message = ''
  private port = 0
  private token = ''
  private dbStatus = 'UNKNOWN'
  private handle?: BackendHandle
  private child?: ChildProcess
  private stopping = false
  private restarts = 0
  private readyOnce = false
  private fatalError?: string
  private healthAbort?: AbortController
  private stableTimer?: NodeJS.Timeout

  constructor(
    private readonly paths: ResolvedPaths,
    private readonly isDev: boolean
  ) {}

  getEndpoint(): BackendEndpoint {
    return {
      apiBase: this.port > 0 ? `http://127.0.0.1:${this.port}${API_PREFIX}` : '',
      token: this.token,
      status: this.status,
      ...(this.message ? { message: this.message } : {}),
    }
  }

  getStatus(): BackendStatus {
    return this.status
  }

  /** 启动后端（幂等：已在运行则忽略）。 */
  async start(): Promise<void> {
    if (this.status === 'STARTING' || this.status === 'READY') {
      return
    }
    this.stopping = false
    this.restarts = 0
    await this.launch()
  }

  private async launch(): Promise<void> {
    this.emit(
      'STARTING',
      this.restarts > 0 ? `正在重启本地服务（第 ${this.restarts} 次）` : '正在启动本地服务'
    )

    try {
      this.port = await pickBackendPort()
    } catch (error) {
      this.emit('FAILED', error instanceof Error ? error.message : String(error))
      return
    }

    this.token = generateLocalToken()
    this.healthAbort = new AbortController()
    this.fatalError = undefined

    try {
      this.handle = spawnBackend({
        javaBin: this.paths.javaBin,
        jarPath: this.paths.jarPath,
        dataDir: this.paths.dataDir,
        logDir: this.paths.logDir,
        port: this.port,
        token: this.token,
        isDev: this.isDev,
      })
      this.child = this.handle.process
    } catch (error) {
      this.emit(
        'FAILED',
        `无法启动 Java 进程：${error instanceof Error ? error.message : String(error)}`
      )
      return
    }

    const child = this.child
    child.once('exit', (code, signal) => this.onChildExit(code, signal))
    child.once('error', (error) => {
      // spawn 失败（如 java.exe 路径不存在）：立即失败，不再空等健康检查
      this.fatalError = `Java 进程启动失败：${error.message}`
      this.healthAbort?.abort()
    })

    const probe = await waitForHealthy({
      apiBase: `http://127.0.0.1:${this.port}${API_PREFIX}`,
      signal: this.healthAbort.signal,
    })

    // 期间进程已退出（或已被新的启动取代）：交给退出处理，避免重复上报
    if (this.child !== child) {
      return
    }

    if (this.fatalError) {
      this.emit('FAILED', this.fatalError)
      await this.forceStopChild()
      return
    }

    if (probe.ok) {
      this.readyOnce = true
      this.dbStatus = probe.db ?? 'UNKNOWN'
      this.emit('READY', '本地服务已就绪')
      this.startStableTimer()
      return
    }

    // 启动期失败：不自动重试（避免 3×45s 长时间等待），直接报告
    this.emit('FAILED', probe.message)
    await this.forceStopChild()
  }

  private startStableTimer(): void {
    if (this.stableTimer) {
      clearTimeout(this.stableTimer)
    }
    this.stableTimer = setTimeout(() => {
      this.restarts = 0
    }, STABLE_RESET_MS)
    this.stableTimer.unref?.()
  }

  private onChildExit(code: number | null, signal: NodeJS.Signals | null): void {
    this.handle?.consoleLog.end()
    this.handle = undefined
    this.child = undefined

    if (this.stopping) {
      this.emit('STOPPED', '本地服务已停止')
      return
    }

    const reason = `本地服务意外退出（code=${code ?? 'null'}, signal=${signal ?? 'none'}）`

    // 从未就绪过 = 启动期失败（jar 缺失、Java 路径错误等）：直接报错，不做自动重启
    if (!this.readyOnce) {
      this.emit('FAILED', `${reason}。请检查日志目录中的 server-console.log。`)
      return
    }

    this.emit('FAILED', reason)

    if (this.restarts >= BACKEND_MAX_RESTARTS) {
      this.emit(
        'FAILED',
        `本地服务连续 ${BACKEND_MAX_RESTARTS} 次启动失败，请查看日志目录后重启应用`
      )
      return
    }

    const delay = BACKEND_RESTART_BACKOFF_MS[this.restarts] ?? 10_000
    this.restarts += 1
    setTimeout(() => {
      if (!this.stopping) {
        void this.launch()
      }
    }, delay).unref?.()
  }

  /** 优雅停止：admin/shutdown → 等待 ≤5s → taskkill。 */
  async stop(): Promise<void> {
    if (this.stopping) {
      return
    }
    this.stopping = true
    if (this.stableTimer) {
      clearTimeout(this.stableTimer)
      this.stableTimer = undefined
    }
    this.healthAbort?.abort()

    const child = this.child
    if (!child || child.exitCode !== null) {
      this.emit('STOPPED', '本地服务已停止')
      return
    }

    if (this.port > 0 && this.token) {
      await requestShutdown(`http://127.0.0.1:${this.port}${API_PREFIX}`, this.token)
    }

    const exited = await waitForExit(child, BACKEND_SHUTDOWN_GRACE_MS)
    if (!exited && child.pid) {
      await killProcessTree(child.pid)
      await waitForExit(child, 2_000)
    }
  }

  private async forceStopChild(): Promise<void> {
    const child = this.child
    if (!child) {
      return
    }
    if (child.pid) {
      await killProcessTree(child.pid)
    }
    await waitForExit(child, 2_000)
  }

  private emit(status: BackendStatus, message: string): void {
    this.status = status
    this.message = message
    for (const window of BrowserWindow.getAllWindows()) {
      if (!window.isDestroyed()) {
        window.webContents.send(IPC.backendStatusEvent, { status, message })
      }
    }
  }

  getDbStatus(): string {
    return this.dbStatus
  }
}
