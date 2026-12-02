import { readFileSync } from 'node:fs'
import { join } from 'node:path'

import { describe, expect, it } from 'vitest'

/**
 * UT-SCRIPT-001：质量门禁脚本存在、编码正确，且根脚本接线为真实命令。
 *
 * 这些断言防止"脚本被误删/改名"或"根脚本又变回占位命令"。
 */
const repoRoot = join(__dirname, '..', '..', '..')

function read(relativePath: string): string {
  return readFileSync(join(repoRoot, relativePath), 'utf-8')
}

const SCRIPTS = [
  'check-env.ps1',
  'verify.ps1',
  'smoke.ps1',
  'build-server.ps1',
  'build-jre.ps1',
  'build-installer.ps1',
]

describe('quality gate scripts (UT-SCRIPT-001)', () => {
  it('all expected scripts exist and are non-empty', () => {
    for (const script of SCRIPTS) {
      expect(read(`scripts/${script}`).length).toBeGreaterThan(0)
    }
  })

  it('PowerShell scripts are UTF-8 with BOM (PS 5.1 requirement)', () => {
    for (const script of SCRIPTS) {
      const buffer = readFileSync(join(repoRoot, 'scripts', script))
      expect([buffer[0], buffer[1], buffer[2]]).toEqual([0xef, 0xbb, 0xbf])
    }
  })

  it('verify.ps1 declares the five gate steps in order', () => {
    const content = read('scripts/verify.ps1')
    const order = ['lint', 'test:server', 'test:desktop', 'build:server', 'build']
    const positions = order.map((name) => content.indexOf(`Name = '${name}'`))
    expect(positions.every((index) => index >= 0)).toBe(true)
    expect([...positions].sort((a, b) => a - b)).toEqual(positions)
  })

  it('smoke.ps1 checks health, db, residual processes and port release', () => {
    const content = read('scripts/smoke.ps1')
    expect(content).toContain('/api/v1/health')
    expect(content).toContain("db -eq 'UP'")
    expect(content).toContain('无残留 java 进程')
    expect(content).toContain('端口释放')
  })

  it('root package.json wires real commands for verify/test/smoke', () => {
    const pkg = JSON.parse(read('package.json')) as { scripts: Record<string, string> }
    expect(pkg.scripts.verify).toContain('scripts/verify.ps1')
    expect(pkg.scripts.smoke).toContain('scripts/smoke.ps1')
    expect(pkg.scripts['test:server']).toContain('mvnw.cmd')
    expect(pkg.scripts['test:desktop']).toContain('@interview-copilot/desktop')
    for (const key of ['verify', 'smoke', 'test:server', 'test:desktop']) {
      expect(pkg.scripts[key]).not.toContain('not implemented')
    }
  })
})
