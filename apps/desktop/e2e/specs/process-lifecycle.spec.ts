import { expect, test } from '@playwright/test'
import { execFileSync } from 'node:child_process'
import { rmSync } from 'node:fs'

import { launchApp, type LaunchedApp } from '../fixtures/app'

/**
 * E2E-PROC-001（AUD-06）：Electron 主进程被强杀（崩溃/任务管理器结束进程）后，
 * Java 后端子进程必须自行退出，不得成为继续占用端口与数据库的孤儿进程。
 *
 * 依赖 Windows：用 Get-NetTCPConnection 找到监听后端端口的 java PID。其他平台跳过。
 */
test.describe('E2E-PROC 进程生命周期', () => {
  let launched: LaunchedApp | null = null

  test.afterEach(async () => {
    if (launched) {
      try {
        await launched.close()
      } catch {
        // 进程可能已被杀
      }
      launched = null
    }
  })

  test('E2E-PROC-001 强杀 Electron 主进程后 Java 后端自动退出', async () => {
    test.skip(process.platform !== 'win32', 'Windows only: Get-NetTCPConnection 定位 java PID')
    test.setTimeout(90_000)
    launched = await launchApp()
    const { app, endpoint, dataDir } = launched
    const port = Number(/127\.0\.0\.1:(\d+)\//.exec(endpoint.apiBase)?.[1] ?? 0)
    expect(port).toBeGreaterThan(0)

    const findListeningPid = (): number => {
      const out = execFileSync(
        'powershell.exe',
        [
          '-NoProfile',
          '-Command',
          `(Get-NetTCPConnection -LocalPort ${port} -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1).OwningProcess`,
        ],
        { encoding: 'utf8' },
      ).trim()
      return Number(out) || 0
    }
    const javaPid = findListeningPid()
    expect(javaPid, '应能找到监听后端端口的 java 进程').toBeGreaterThan(0)

    // 拿到真正的 Electron 主进程 PID（app.process() 在此环境不一定是主进程）
    const mainPid = await app.evaluate(() => process.pid)
    expect(mainPid).toBeGreaterThan(0)

    // 只强杀 Electron 主进程（TerminateProcess），不杀进程树
    process.kill(mainPid, 'SIGKILL')

    const alive = (pid: number): boolean => {
      try {
        process.kill(pid, 0)
        return true
      } catch {
        return false
      }
    }
    await expect
      .poll(async () => alive(javaPid), { timeout: 15_000, intervals: [200, 400, 800] })
      .toBe(false)
    expect(alive(mainPid)).toBe(false)

    // 已自行退出：不需要走 launchApp.close()，只需清理临时数据目录
    launched = null
    try {
      rmSync(dataDir, { recursive: true, force: true })
    } catch {
      // 清理失败不影响结论
    }
  })
})
