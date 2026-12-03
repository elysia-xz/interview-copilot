import { describe, expect, it } from 'vitest'
import { execFileSync } from 'node:child_process'
import { resolve } from 'node:path'

/**
 * UT-PERF-001：产物体积门禁脚本（TASK-054）。
 *
 * 用 `--scale` 参数强制超限，验证脚本**真的会失败并指出超限 chunk**——
 * 门禁没红过就不可信。
 */
const ROOT = resolve(__dirname, '../../..')
const SCRIPT = resolve(ROOT, 'scripts/check-bundle-size.mjs')

function run(args: string[]): { code: number; stdout: string; stderr: string } {
  try {
    const stdout = execFileSync(process.execPath, [SCRIPT, ...args], {
      cwd: ROOT,
      encoding: 'utf-8',
      stdio: ['ignore', 'pipe', 'pipe'],
    })
    return { code: 0, stdout, stderr: '' }
  } catch (error) {
    const failure = error as { status?: number; stdout?: string; stderr?: string }
    return {
      code: failure.status ?? 1,
      stdout: failure.stdout ?? '',
      stderr: failure.stderr ?? '',
    }
  }
}

describe('UT-PERF-001 产物体积门禁', () => {
  it('正常情况下通过并列出各分组预算', () => {
    const result = run([])
    expect(result.code).toBe(0)
    expect(result.stdout).toContain('首屏主 chunk')
    expect(result.stdout).toContain('Element Plus 厂商包')
    expect(result.stdout).toContain('体积检查通过')
  })

  it('超限时以非 0 退出并指出具体 chunk', () => {
    const result = run(['--scale=0.01'])
    expect(result.code).not.toBe(0)
    expect(result.stderr).toContain('体积检查未通过')
    expect(result.stderr).toMatch(/index-.*\.js|vendor-element/)
  })

  it('--json 输出可解析的结构', () => {
    const result = run(['--json', '--scale=0.01'])
    const parsed = JSON.parse(result.stdout) as { rows: unknown[]; failures: string[] }
    expect(Array.isArray(parsed.rows)).toBe(true)
    expect(parsed.failures.length).toBeGreaterThan(0)
  })
})