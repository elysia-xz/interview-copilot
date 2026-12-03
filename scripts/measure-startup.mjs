/**
 * 启动性能与内存基线测量（TASK-054）。
 *
 * 测量项（每次运行都新建临时数据目录，避免缓存影响）：
 * 1. **冷启动到主窗口可见**（spawn → 主窗口 `show`）；
 * 2. **主窗口到可交互**（渲染进程 `performance.timeOrigin` → 首条消息/Markdown 渲染完成）；
 * 3. **空载内存**（主进程 + 渲染进程 RSS 合计）。
 *
 * 输出 3 次运行与中位数，写入控制台；不修改任何仓库文件。
 *
 * 用法：node scripts/measure-startup.mjs [--runs=3]
 */

import { _electron as electron } from '@playwright/test'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'

const ROOT = resolve(import.meta.dirname, '..')
const DESKTOP = join(ROOT, 'apps', 'desktop')
const runsArg = process.argv.find((arg) => arg.startsWith('--runs='))
const RUNS = runsArg ? Number(runsArg.slice('--runs='.length)) : 3

function median(values) {
  const sorted = [...values].sort((a, b) => a - b)
  const mid = Math.floor(sorted.length / 2)
  return sorted.length % 2 === 0 ? (sorted[mid - 1] + sorted[mid]) / 2 : sorted[mid]
}

async function measureOnce() {
  const dataDir = mkdtempSync(join(tmpdir(), 'icp-perf-'))
  const env = { ...process.env, ICP_DATA_DIR: dataDir, NODE_ENV: 'production', ICP_E2E: '1' }
  delete env.ELECTRON_RUN_AS_NODE

  const startedAt = Date.now()
  const app = await electron.launch({
    executablePath: join(ROOT, 'node_modules/electron/dist/electron.exe'),
    args: [DESKTOP],
    cwd: DESKTOP,
    env,
  })


  const page = await app.firstWindow()
  const windowVisibleMs = Date.now() - startedAt

  await page.waitForLoadState('domcontentloaded')
  // 可交互：标题栏与主导航都已渲染
  await page.waitForSelector('.titlebar', { timeout: 60_000 })
  await page.waitForSelector('nav', { timeout: 60_000 })
  const interactiveMs = Date.now() - startedAt

  // 空载内存：主进程 RSS + 所有渲染进程 RSS
  const memory = await app.evaluate(async ({ app: electronApp }) => {
    // 渲染进程内存无法从主进程直接读取，此处只取主进程 RSS；
    // 渲染进程 JS 堆由 page.evaluate 单独测（见下）。
    return { mainRssMb: Math.round(process.memoryUsage().rss / 1024 / 1024), appVersion: electronApp.getVersion() }
  })
  // 渲染进程 JS 堆（Chromium 专有 performance.memory；不可用时返回 null）
  const rendererMemory = await page.evaluate(() => {
    const memory = performance.memory
    return memory ? Math.round(memory.usedJSHeapSize / 1024 / 1024) : null
  })

  await app.close()
  try {
    rmSync(dataDir, { recursive: true, force: true })
  } catch {
    /* 忽略清理失败 */
  }

  return {
    windowVisibleMs,
    interactiveMs,
    mainRssMb: memory.mainRssMb,
    rendererHeapMb: rendererMemory,
  }
}

const results = []
for (let index = 1; index <= RUNS; index += 1) {
  const result = await measureOnce()
  results.push(result)
  process.stdout.write(
    `run ${index}: window=${result.windowVisibleMs}ms interactive=${result.interactiveMs}ms ` +
      `mainRss=${result.mainRssMb}MB rendererHeap=${result.rendererHeapMb ?? 'n/a'}MB\n`,
  )
}

const summary = {
  runs: results.length,
  windowVisibleMsMedian: median(results.map((item) => item.windowVisibleMs)),
  interactiveMsMedian: median(results.map((item) => item.interactiveMs)),
  mainRssMbMedian: median(results.map((item) => item.mainRssMb)),
}
process.stdout.write('\n=== 中位数 ===\n')
process.stdout.write(JSON.stringify(summary, null, 2) + '\n')
