import { spawn, type ChildProcess } from 'node:child_process'
import { createWriteStream, mkdirSync, type WriteStream } from 'node:fs'
import { existsSync } from 'node:fs'
import { join } from 'node:path'

import { TOKEN_HEADER } from '@interview-copilot/shared'
export interface ResolvedPaths {
  javaBin: string
  jarPath: string
  dataDir: string
  logDir: string
}

export interface SpawnOptions {
  javaBin: string
  jarPath: string
  dataDir: string
  logDir: string
  port: number
  token: string
  isDev: boolean
}

/** 解析 Java 可执行文件与后端 jar 路径（生产走内置 runtime，开发走本地构建产物）。 */
export function resolveJavaPaths(params: {
  isPackaged: boolean
  resourcesPath: string
  appPath: string
  userDataDir: string
  env?: NodeJS.ProcessEnv
}): ResolvedPaths {
  const env = params.env ?? process.env
  const logDir = join(params.userDataDir, 'logs')

  if (params.isPackaged) {
    return {
      javaBin: join(params.resourcesPath, 'runtime', 'bin', 'java.exe'),
      jarPath: join(params.resourcesPath, 'server', 'app.jar'),
      dataDir: params.userDataDir,
      logDir,
    }
  }

  // 开发模式：apps/desktop → 仓库根。
  // 注意：用 `electron <file>` 启动时 appPath 可能是 `apps/desktop/out/main`，
  // 直接 `../..` 会得到 `apps/desktop`（而非仓库根），导致 jar 路径错误。
  // 这里从 appPath 向上找到含 `apps` 目录的层级，兼容两种启动方式。
  const repoRoot = resolveRepoRoot(params.appPath)
  const javaBin =
    env.ICP_JAVA_BIN ?? (env.JAVA_HOME ? join(env.JAVA_HOME, 'bin', 'java.exe') : 'java')
  return {
    javaBin,
    jarPath: join(repoRoot, 'apps', 'server', 'target', 'interview-copilot-server-0.1.0.jar'),
    dataDir: params.userDataDir,
    logDir,
  }
}

export interface BackendHandle {
  process: ChildProcess
  consoleLog: WriteStream
}

/**
 * 启动 Java 后端子进程。
 *
 * 注入环境变量：ICP_DATA_DIR / ICP_PORT / ICP_LOCAL_TOKEN / ICP_LOG_DIR / ICP_ENV。
 * 令牌只通过环境变量传递，**不出现在命令行参数**（避免被 `wmic process get commandline` 读取）。
 * 子进程 stdout/stderr 追加写入 `logs/server-console.log`（Java 自身日志由 logback 写
 * `logs/server.log`，两者分开避免同文件双写）。
 */
export function spawnBackend(options: SpawnOptions): BackendHandle {
  mkdirSync(options.logDir, { recursive: true })
  const consoleLog = createWriteStream(join(options.logDir, 'server-console.log'), { flags: 'a' })

  const args = [
    '-jar',
    options.jarPath,
    `--server.port=${options.port}`,
    '--server.address=127.0.0.1',
  ]

  const child = spawn(options.javaBin, args, {
    env: {
      ...process.env,
      ICP_DATA_DIR: options.dataDir,
      ICP_PORT: String(options.port),
      ICP_LOCAL_TOKEN: options.token,
      ICP_LOG_DIR: options.logDir,
      ICP_ENV: options.isDev ? 'dev' : 'prod',
      // AUD-06：后端守护据此检测 Electron 异常退出（强杀/崩溃）并自行退出，避免残留 java.exe
      ICP_PARENT_PID: String(process.pid),
    },
    windowsHide: true,
    stdio: ['ignore', 'pipe', 'pipe'],
  })

  child.stdout?.pipe(consoleLog, { end: false })
  child.stderr?.pipe(consoleLog, { end: false })

  return { process: child, consoleLog }
}

/**
 * 请求后端优雅关闭；返回是否被受理。
 *
 * @param apiBase 已含 `/api/v1` 前缀的 Base URL（如 `http://127.0.0.1:18765/api/v1`）。
 *                **不得**再次拼接前缀，否则会得到 `/api/v1/api/v1/admin/shutdown` 而 404
 *                （TASK-014 实测发现，会导致优雅关闭退化为 5 秒超时后强制结束进程）。
 */
export async function requestShutdown(apiBase: string, token: string): Promise<boolean> {
  try {
    const response = await fetch(`${apiBase}/admin/shutdown`, {
      method: 'POST',
      headers: { [TOKEN_HEADER]: token },
      signal: AbortSignal.timeout(3_000),
    })
    return response.ok
  } catch {
    return false
  }
}

/** 强制结束进程树（Windows：taskkill /PID <pid> /T /F）。 */
export async function killProcessTree(pid: number): Promise<void> {
  await new Promise<void>((resolve) => {
    const killer = spawn('taskkill', ['/PID', String(pid), '/T', '/F'], {
      windowsHide: true,
      stdio: 'ignore',
    })
    killer.once('exit', () => resolve())
    killer.once('error', () => resolve())
  })
}

/** 等待子进程退出；超时返回 false。 */
export function waitForExit(child: ChildProcess, timeoutMs: number): Promise<boolean> {
  if (child.exitCode !== null) {
    return Promise.resolve(true)
  }
  return new Promise((resolve) => {
    const timer = setTimeout(() => {
      cleanup()
      resolve(false)
    }, timeoutMs)
    const onExit = (): void => {
      cleanup()
      resolve(true)
    }
    function cleanup(): void {
      clearTimeout(timer)
      child.removeListener('exit', onExit)
    }
    child.once('exit', onExit)
  })
}

/** 从 appPath 向上定位仓库根（含 `apps` 目录的那一层）。 */
function resolveRepoRoot(appPath: string): string {
  let current = appPath
  for (let depth = 0; depth < 6; depth += 1) {
    if (existsSync(join(current, 'apps', 'server'))) {
      return current
    }
    const parent = join(current, '..')
    if (parent === current) {
      break
    }
    current = parent
  }
  // 兜底：保持旧行为（appPath/../..）
  return join(appPath, '..', '..')
}
