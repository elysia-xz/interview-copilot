<#
.SYNOPSIS
    本地质量门禁（TASK-013）：lint → 后端测试 → 前端测试 → 构建校验。

.DESCRIPTION
    串行执行以下步骤，任一失败立即停止并以非 0 退出：
      1. lint          npm run lint
      2. test:server   npm run test:server（Maven 测试）
      3. test:desktop  npm run test:desktop（Vitest）
3.1 coverage     npm run test:coverage（前端 v8 + 后端 JaCoCo 门禁）
      4. build:server  npm run build:server（jar + 复制到 build/server）
      5. build         npm run build（electron-vite 三端构建）

    参数：
      -SkipTests   跳过步骤 2、3
      -Only <name> 只执行指定步骤（lint|version|test:server|test:desktop|coverage|build:server|build|bundle）

    兼容 Windows PowerShell 5.1；不修改系统。

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify.ps1

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify.ps1 -Only lint
#>
[CmdletBinding()]
param(
    [string]$RepoRoot = '',
    [switch]$SkipTests,
    [switch]$IncludeE2E,
    [string]$Only = ''
)

$ErrorActionPreference = 'Stop'

if ([string]::IsNullOrWhiteSpace($RepoRoot)) {
    $scriptDir = $PSScriptRoot
    if ([string]::IsNullOrWhiteSpace($scriptDir)) {
        $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
    }
    $RepoRoot = Split-Path -Parent $scriptDir
}

# 步骤表：顺序即执行顺序
$steps = @(
    @{ Name = 'lint'; Command = 'npm.cmd run lint' },
    @{ Name = 'version'; Command = 'powershell -NoProfile -ExecutionPolicy Bypass -File scripts/check-version-consistency.ps1' },
    @{ Name = 'test:server'; Command = 'npm.cmd run test:server' },
    @{ Name = 'test:desktop'; Command = 'npm.cmd run test:desktop' },
    @{ Name = 'coverage'; Command = 'npm.cmd run test:coverage' },
    @{ Name = 'test:e2e'; Command = 'npm.cmd run test:e2e' },
    @{ Name = 'build:server'; Command = 'npm.cmd run build:server' },
    @{ Name = 'build'; Command = 'npm.cmd run build' },
    @{ Name = 'bundle'; Command = 'node scripts/check-bundle-size.mjs' }
)

# E2E 属“发布前可选”步骤：默认不执行，保持日常 verify 快速；发布前用 -IncludeE2E
if (-not $IncludeE2E) {
    $steps = @($steps | Where-Object { $_.Name -ne 'test:e2e' })
}

$results = New-Object System.Collections.ArrayList
$failed = $false

Write-Host '================ Interview Copilot verify ================' -ForegroundColor Cyan
Write-Host ("仓库: {0}" -f $RepoRoot)

foreach ($step in $steps) {
    $name = $step.Name
    $command = $step.Command

    if (-not [string]::IsNullOrWhiteSpace($Only) -and $name -ne $Only) {
        continue
    }
    if ($SkipTests -and ($name -eq 'test:server' -or $name -eq 'test:desktop')) {
        Write-Host ("[SKIP] {0}" -f $name) -ForegroundColor DarkGray
    # E2E 属“发布前可选”步骤：默认跳过，仅 -IncludeE2E 时执行（TEST-PLAN 约定）
    if ($name -eq 'test:e2e' -and -not $IncludeE2E) {
        Write-Host ("[SKIP] {0}（发布前用 -IncludeE2E 执行）" -f $name) -ForegroundColor DarkGray
        continue
    }
        continue
    }

    Write-Host ''
    Write-Host ("=== {0} ===" -f $name) -ForegroundColor Cyan
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $exitCode = 1
    try {
        Push-Location $RepoRoot
        & cmd.exe /c "$command 2>&1"
        $exitCode = $LASTEXITCODE
    }
    catch {
        Write-Host $_.Exception.Message -ForegroundColor Red
        $exitCode = 1
    }
    finally {
        Pop-Location
    }
    $sw.Stop()
    $seconds = [math]::Round($sw.Elapsed.TotalSeconds, 1)

    if ($exitCode -eq 0) {
        Write-Host ("[PASS] {0}（{1}s）" -f $name, $seconds) -ForegroundColor Green
        $null = $results.Add([PSCustomObject]@{ Step = $name; Result = 'PASS'; Seconds = $seconds })
    }
    else {
        Write-Host ("[FAIL] {0}（exit={1}，{2}s）" -f $name, $exitCode, $seconds) -ForegroundColor Red
        $null = $results.Add([PSCustomObject]@{ Step = $name; Result = 'FAIL'; Seconds = $seconds })
        $failed = $true
        break
    }
}

Write-Host ''
Write-Host '---------------- 汇总 ----------------' -ForegroundColor Cyan
$results | Format-Table -AutoSize | Out-String | Write-Host

if ($failed) {
    Write-Host '结论：verify 失败' -ForegroundColor Red
    exit 1
}
Write-Host '结论：verify 全部通过' -ForegroundColor Green
exit 0
