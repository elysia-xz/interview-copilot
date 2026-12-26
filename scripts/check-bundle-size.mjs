/**
 * 渲染进程产物体积预算检查（TASK-054）。
 *
 * 为什么需要它：`manualChunks` 拆分后，很容易在后续迭代里"悄悄"把大依赖塞进首屏，
 * 而肉眼看不出来。这里把体积阈值固化成门禁，超限即让 `npm run verify` 失败。
 *
 * 用法：node scripts/check-bundle-size.mjs [--json]
 * 退出码：0 通过；1 超预算或产物缺失。
 */

import { readdirSync, readFileSync, statSync } from 'node:fs'
import { join, resolve } from 'node:path'

const ROOT = resolve(import.meta.dirname, '..')
const ASSETS = join(ROOT, 'apps', 'desktop', 'out', 'renderer', 'assets')

/** 预算缩放系数：仅用于自检门禁本身（--scale=0.01 会强制失败）。 */
const scaleArg = process.argv.find((arg) => arg.startsWith('--scale='))
const scale = scaleArg ? Number(scaleArg.slice('--scale='.length)) : 1

/** 单文件体积上限（KB）。数值依据 2026-12-03 实测值上浮约 10%。 */
const FILE_BUDGETS = [
  // 首屏主 chunk：只含应用入口与布局，必须很小
  { match: /^index-.*\.js$/, maxKb: 80 * scale, label: '首屏主 chunk' },
  // 厂商包：允许较大，但设上限防止"再塞一个库"
  { match: /^vendor-element-.*\.js$/, maxKb: 950 * scale, label: 'Element Plus 厂商包' },
  { match: /^vendor-markdown-.*\.js$/, maxKb: 480 * scale, label: 'Markdown 渲染链' },
  { match: /^vendor-vue-.*\.js$/, maxKb: 120 * scale, label: 'Vue 运行时' },
  { match: /^vendor-misc-.*\.js$/, maxKb: 260 * scale, label: '其它三方依赖' },
]

/**
 * 全部资源合计上限（KB），含 CSS。
 *
 * 2026-12-26（V0.2 收口）：按发布前审查 AUD-02 新增「STT 语音供应商」设置界面
 * （SettingsView + SttProviderSettings，约 +12.4 KB）。单文件预算不变；
 * 合计预算由 1900 调整为 1910（+0.5%）并记录在 docs/reports/ACCEPTANCE-0.2.0.md，
 * 这是显式的门禁调整而非静默超限。后续如再新增前端功能应先做体积优化。
 */
const TOTAL_BUDGET_KB = 1910

function kb(bytes) {
  return Math.round((bytes / 1024) * 10) / 10
}

function listAssets() {
  try {
    return readdirSync(ASSETS)
      .filter((name) => name.endsWith('.js') || name.endsWith('.css'))
      .map((name) => ({ name, size: statSync(join(ASSETS, name)).size }))
  } catch {
    return null
  }
}

const assets = listAssets()
if (!assets) {
  process.stderr.write(
    `[bundle] 未找到构建产物：${ASSETS}\n请先执行 \`npm run build\`。\n`,
  )
  process.exit(1)
}

const failures = []
const rows = []

for (const budget of FILE_BUDGETS) {
  const matched = assets.filter((asset) => budget.match.test(asset.name))
  if (matched.length === 0) {
    // 未匹配到不算失败（例如 vendor-misc 可能恰好不存在），但要在输出中提示
    rows.push({ label: budget.label, files: 0, sizeKb: 0, budgetKb: budget.maxKb, ok: true })
    continue
  }
  const size = matched.reduce((sum, asset) => sum + asset.size, 0)
  const ok = kb(size) <= budget.maxKb
  rows.push({ label: budget.label, files: matched.length, sizeKb: kb(size), budgetKb: budget.maxKb, ok })
  if (!ok) {
    for (const asset of matched) {
      failures.push(
        `${budget.label} 超预算：${asset.name} 合计 ${kb(size)} KB > ${budget.maxKb} KB`,
      )
    }
  }
}

const totalBytes = assets.reduce((sum, asset) => sum + asset.size, 0)
const totalKb = kb(totalBytes)
if (totalKb > TOTAL_BUDGET_KB) {
  failures.push(`产物总量超预算：${totalKb} KB > ${TOTAL_BUDGET_KB} KB`)
}

const print = process.argv.includes('--json')
  ? () => undefined
  : (line) => process.stdout.write(line + '\n')

print('=== 渲染进程产物体积（TASK-054 预算）===')
for (const row of rows) {
  print(
    `${row.ok ? 'OK  ' : 'FAIL'}  ${row.label.padEnd(18)} ${String(row.sizeKb).padStart(8)} KB / ${row.budgetKb} KB` +
      (row.files === 0 ? '  （未匹配，跳过）' : ''),
  )
}
print(`${totalKb <= TOTAL_BUDGET_KB ? 'OK  ' : 'FAIL'}  ${'合计'.padEnd(18)} ${String(totalKb).padStart(8)} KB / ${TOTAL_BUDGET_KB} KB`)

if (print === undefined || process.argv.includes('--json')) {
  process.stdout.write(
    JSON.stringify({ rows, totalKb, totalBudgetKb: TOTAL_BUDGET_KB, failures }, null, 2) + '\n',
  )
}

if (failures.length > 0) {
  process.stderr.write('\n[bundle] 体积检查未通过：\n')
  for (const failure of failures) {
    process.stderr.write(`  - ${failure}\n`)
  }
  process.exit(1)
}

process.stdout.write('\n[bundle] 体积检查通过\n')
