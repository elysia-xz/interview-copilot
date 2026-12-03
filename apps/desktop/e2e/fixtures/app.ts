/**
 * E2E 应用夹具（TASK-042）。
 *
 * 职责：
 * 1. 用临时 `ICP_DATA_DIR` 启动已构建的 Electron 应用（`out/main/index.js`）；
 * 2. 等待主窗口出现、后端 READY（通过 preload 暴露的 `window.icp.backend.getEndpoint`）；
 * 3. 提供带鉴权的 REST 调用工具（直接打本地后端，用于准备测试数据）；
 * 4. 关闭应用并断言无残留 java/electron 进程。
 */

import { _electron as electron, type ElectronApplication, type Page } from '@playwright/test'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'

/** 与 shared `BackendEndpoint` 对齐：preload 返回的是 `apiBase`。 */
export interface Endpoint {
  apiBase: string
  token: string
  status?: string
}

export interface LaunchedApp {
  app: ElectronApplication
  page: Page
  endpoint: Endpoint
  dataDir: string
  close: () => Promise<void>
}

const DESKTOP_ROOT = resolve(__dirname, '../..')

/**
 * 启动 Electron 应用。
 *
 * 说明：Electron 主进程会自行拉起 Java 后端并完成端口/令牌协商，
 * 因此这里只需等待渲染进程能拿到 endpoint。
 */
export async function launchApp(
  options: { dataDir?: string; keepDataDir?: boolean } = {},
): Promise<LaunchedApp> {
  const dataDir = options.dataDir ?? mkdtempSync(join(tmpdir(), 'icp-e2e-'))

  // 关键：某些环境预设了 ELECTRON_RUN_AS_NODE=1，会让 Electron 以纯 Node 模式运行而无窗口。
  // 必须**删除**该变量而不是置空字符串——空字符串仍会被 Electron 视为"已设置"。
  const env: NodeJS.ProcessEnv = { ...process.env }
  delete env.ELECTRON_RUN_AS_NODE
  env.ICP_DATA_DIR = dataDir
  env.ICP_LOG_DIR = join(dataDir, 'logs')
  env.NODE_ENV = 'production'
  // E2E 诊断钩子开关（主进程据此暴露只读状态探针）
  env.ICP_E2E = '1'

  const app = await electron.launch({
    // 显式指定可执行文件：避免 Playwright 在 monorepo 中解析 electron 包路径失败
    executablePath: join(DESKTOP_ROOT, '../../node_modules/electron/dist/electron.exe'),
    // 传**应用目录**（而非 out/main/index.js）：这样 app.getAppPath() 为 apps/desktop，
    // 开发模式的仓库根推导才正确（否则会算成 apps/desktop，jar 路径错误、后端起不来）。
    args: [DESKTOP_ROOT],
    cwd: DESKTOP_ROOT,
    env,
  })

  /**
   * 等待**主窗口**（不是启动画面）。
   *
   * TASK-058 修复 splash 资源后，`firstWindow()` 会先返回 `splash.html` 窗口，
   * 而该窗口在后端 READY 时被 `destroy()`，此时对它 `evaluate` 会抛
   * "Target page, context or browser has been closed"（曾导致全量 E2E 大量失败）。
   * 因此这里显式挑出 URL 不含 `splash.html` 的窗口，并对"窗口已关闭"做重试。
   */
  const page = await waitFor(
    async () => {
      const windows = app.windows().filter((candidate) => !candidate.isClosed())
      for (const candidate of windows) {
        const url = candidate.url()
        if (url && !url.includes('splash.html')) {
          return candidate
        }
      }
      return null
    },
    { timeoutMs: 60_000, intervalMs: 200 },
  )
  await page.waitForLoadState('domcontentloaded')

  // 通过 preload 暴露的 IPC 读取端点，并**显式逐字段拷贝**：
  // contextBridge 返回的是代理对象，直接整体序列化可能丢失字段。
  const endpoint = await waitFor(
    async () => {
      let value: { apiBase?: string; token?: string; status?: string } | null = null
      try {
        value = await page.evaluate(async () => {
          const api = (globalThis as unknown as {
            icp?: { backend?: { getEndpoint?: () => Promise<unknown> } }
          }).icp
          if (!api?.backend?.getEndpoint) {
            return null
          }
          const raw = (await api.backend.getEndpoint()) as {
            apiBase?: string
            token?: string
            status?: string
          }
          return { apiBase: raw?.apiBase ?? '', token: raw?.token ?? '', status: raw?.status ?? '' }
        })
      } catch {
        // 页面在评估瞬间被关闭（例如窗口重建）：继续重试
        return null
      }
      // 后端未就绪时 apiBase 为空串，继续等
      return value && value.apiBase && value.token ? (value as Endpoint) : null
    },
    { timeoutMs: 60_000, intervalMs: 300 },
  )

  const close = async (): Promise<void> => {
    /**
     * 关闭并**等到进程真正退出**。
     *
     * 为什么必须等：同一个 `dataDir` 上的第二次启动会因 `requestSingleInstanceLock()`
     * 失败而直接 `app.quit()`（表现为页面立刻关闭、等待窗口超时）。
     * `app.close()` 返回并不代表子进程已退出（before-quit 还要优雅关闭后端约 3–5 s）。
     */
    const child = app.process()
    try {
      await app.close()
    } catch {
      // 已关闭
    }
    if (child && child.exitCode === null && !child.killed) {
      await new Promise<void>((resolvePromise) => {
        const timer = setTimeout(() => resolvePromise(), 20_000)
        child.once('exit', () => {
          clearTimeout(timer)
          resolvePromise()
        })
      })
    }
    // keepDataDir：模拟"重启应用"时保留数据目录（几何持久化用例需要）
    if (!options.keepDataDir) {
      try {
        rmSync(dataDir, { recursive: true, force: true })
      } catch {
        // 清理失败不影响结论
      }
    }
  }

  // apiBase 在"端口已分配"时就非空，但此时后端可能仍在启动；必须轮询 /health 确认真正可用
  await waitFor(
    async () => {
      try {
        const response = await fetch(`${endpoint.apiBase}/health`, {
          headers: { 'X-ICP-Token': endpoint.token },
        })
        return response.ok ? true : null
      } catch {
        return null
      }
    },
    { timeoutMs: 90_000, intervalMs: 300 },
  )

  // 启动画面在后端 READY 时被销毁，但销毁是异步的：等它彻底消失，
  // 让"主窗口只有一个"成为后续用例可依赖的稳定前提（否则会出现 2 个窗口的暂时态）。
  await waitFor(
    async () => {
      const alive = app.windows().filter((candidate) => !candidate.isClosed())
      return alive.length === 1 ? true : null
    },
    { timeoutMs: 15_000, intervalMs: 100 },
  )

  return { app, page, endpoint, dataDir, close }
}

/** 带鉴权的 REST 调用（准备测试数据用）。 */
export async function api<T>(
  endpoint: Endpoint,
  path: string,
  init: { method?: string; body?: unknown } = {},
): Promise<T> {
  const response = await fetch(`${endpoint.apiBase}${path}`, {
    method: init.method ?? 'GET',
    headers: {
      'Content-Type': 'application/json',
      'X-ICP-Token': endpoint.token,
    },
    body: init.body === undefined ? undefined : JSON.stringify(init.body),
  })
  const text = await response.text()
  const envelope = text ? (JSON.parse(text) as { success: boolean; data?: T; error?: unknown }) : null
  if (!response.ok || envelope?.success === false) {
    throw new Error(`API ${path} failed: ${response.status} ${text.slice(0, 300)}`)
  }
  return envelope?.data as T
}

/** 轮询等待某个条件成立。 */
export async function waitFor<T>(
  fn: () => Promise<T | null>,
  options: { timeoutMs?: number; intervalMs?: number } = {},
): Promise<T> {
  const timeoutMs = options.timeoutMs ?? 15_000
  const intervalMs = options.intervalMs ?? 200
  const startedAt = Date.now()
  while (Date.now() - startedAt < timeoutMs) {
    const value = await fn()
    if (value) {
      return value
    }
    await new Promise((resolvePromise) => setTimeout(resolvePromise, intervalMs))
  }
  throw new Error('waitFor timeout')
}
