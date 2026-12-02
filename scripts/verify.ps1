<#
.SYNOPSIS
    本地质量门禁（TASK-013）：lint → 后端测试 → 前端测试 → 构建校验。

.DESCRIPTION
    串行执行以下步骤，任一失败立即停止并以非 0 退出：
      1. npm run lint
      2. npm run test:server   （Maven 测试）
      3. npm run test:desktop  （Vitest）
      4. npm run build:server  （jar）
      5. npm run build         （electron-vite 三端构建）

    参数：
      -SkipTests   只做 lint + 构建
      -Only <name> 只跑指定步骤（lint|test:server|test:desktop|build:server|build）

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

$results = New-Object System.Collections.ArrayList
$failed = $false

function Invoke-Step {
    param([string]$Name, [string]$Command)

    if (-not [string]::IsNullOrWhiteSpace($Only) -and $Name -ne $Only) {
        return
    }
    if ($SkipTests -and ($Name -eq 'test:server' -or $Name -eq 'test:desktop')) {
        Write-Host ("[SKIP] {0}" -f $Name) -ForegroundColor DarkGray
        return
    }

    Write-Host ''
    Write-Host ("=== {0} ===" -f $Name) -ForegroundColor Cyan
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $exitCode = 1
    try {
        Push-Location $RepoRoot
        & cmd.exe /c "$Command 2>&1"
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
        Write-Host ("[PASS] {0}（{1}s）" -f $Name, $seconds) -ForegroundColor Green
        $null = $results.Add([PSCustomObject]@{ Step = $Name; Result = 'PASS'; Seconds = $seconds })
    }
    else {
        Write-Host ("[FAIL] {0}（exit={1}，{2}s）" -f $Name, $exitCode, $seconds) -ForegroundColor Red
        $null = $results.Add([PSCustomObject]@{ Step = $Name; Result = 'FAIL'; Seconds = $seconds })
        $script:failed = $true
        throw ("步骤失败：{0}（exit={1}）" -f $Name, $exitCode)
    }
}

Write-Host '================ Interview Copilot verify ================' -ForegroundColor Cyan
Write-Host ("仓库: {0}" -f $RepoRoot)

try {
    Invoke-Step 'lint' { }
    Invoke-Step 'test:server' { }
    Invoke-Step 'test:desktop' { }
    Invoke-Step 'build:server' { }
    Invoke-Step 'build' { }
}
catch {
    # 已经在 Invoke-Step 内记录
}

Write-Host ''
Write-Host '---------------- 汇总 ----------------' -ForegroundColor Cyan
$results | Format-Table -AutoSize | Out-String | Write-Host

if ($script:failed) {
    Write-Host '结论：verify 失败' -ForegroundColor Red
    exit 1
}
Write-Host '结论：verify 全部通过' -ForegroundColor Green
exit 0
