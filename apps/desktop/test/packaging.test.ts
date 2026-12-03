import { readFileSync } from 'node:fs'
import { join } from 'node:path'

import { describe, expect, it } from 'vitest'

/**
 * UT-BUILD-001：版本号三处一致、artifactName 模板与 electron-builder.yml 关键字段
 * 与基线 §11 逐项一致。
 */
const desktopDir = join(__dirname, '..')
const repoRoot = join(desktopDir, '..', '..')

function read(relativePath: string): string {
  return readFileSync(join(repoRoot, relativePath), 'utf-8')
}

function json(relativePath: string): Record<string, unknown> {
  return JSON.parse(read(relativePath)) as Record<string, unknown>
}

describe('version consistency (UT-BUILD-001)', () => {
  it('root / desktop / server share version 0.1.0', () => {
    const rootVersion = json('package.json').version
    const desktopVersion = json('apps/desktop/package.json').version
    const pom = read('apps/server/pom.xml')
    const projectVersion = pom.match(
      /<artifactId>interview-copilot-server<\/artifactId>\s*<version>([^<]+)<\/version>/
    )?.[1]

    expect(rootVersion).toBe('0.1.0')
    expect(desktopVersion).toBe('0.1.0')
    expect(projectVersion).toBe('0.1.0')
  })
})

describe('electron-builder.yml fields (UT-BUILD-001)', () => {
  const config = read('apps/desktop/electron-builder.yml')

  it('has baseline app identity', () => {
    expect(config).toContain('appId: com.interviewcopilot.desktop')
    expect(config).toContain('productName: Interview Copilot')
  })

  it('uses the required artifact name template', () => {
    expect(config).toContain('artifactName: InterviewCopilot-${version}-${arch}-setup.${ext}')
  })

  it('outputs to repository dist directory', () => {
    expect(config).toContain('output: ../../dist')
  })

  it('packages only build output and only the runtime-needed node_modules', () => {
    expect(config).toContain('- out/**')
    // TASK-058：显式整体排除 node_modules，仅放行主进程唯一运行时依赖 electron-log。
    // 断言的是"排除规则存在 + 没有其它依赖被放行"，而不是"完全不提 node_modules"。
    expect(config).toMatch(/- '?!node_modules\/\*\*'?/)
    const allowed = [...config.matchAll(/^\s*-\s*node_modules\/([^/\s]+)/gm)].map((m) => m[1])
    expect(allowed).toEqual(['electron-log'])
  })

  it('enables asar', () => {
    expect(config).toMatch(/^asar: true$/m)
  })

  it('maps backend jar and bundled JRE as extra resources', () => {
    expect(config).toContain('from: ../../build/server/app.jar')
    expect(config).toContain('to: server/app.jar')
    expect(config).toContain('from: ../../build/jre')
    expect(config).toContain('to: runtime')
  })

  it('configures NSIS per baseline (non-oneClick, per-user, keep app data)', () => {
    expect(config).toMatch(/oneClick: false/)
    expect(config).toMatch(/perMachine: false/)
    expect(config).toMatch(/allowToChangeInstallationDirectory: true/)
    expect(config).toMatch(/createDesktopShortcut: true/)
    expect(config).toMatch(/createStartMenuShortcut: true/)
    expect(config).toMatch(/deleteAppDataOnUninstall: false/)
  })

  it('does not configure code signing (ADR-011)', () => {
    // 剔除注释行后再断言，避免文档性说明触发匹配
    const withoutComments = config
      .split(/\r?\n/)
      .filter((line) => !line.trim().startsWith('#'))
      .join('\n')
    expect(withoutComments).not.toMatch(/certificateFile|certificateSubjectName|cscLink/)
    expect(withoutComments).not.toMatch(/^sign:/m)
  })
})
