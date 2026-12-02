<#
.SYNOPSIS
    构建后端 jar 并复制到 build/server/app.jar（TASK-012）。

.DESCRIPTION
    1. 调用 apps/server/mvnw.cmd -DskipTests package；
    2. 校验产物 apps/server/target/interview-copilot-server-0.1.0.jar；
    3. 复制到 build/server/app.jar（供 electron-builder extraResources 使用）。

    只读外部环境，不修改系统；兼容 Windows PowerShell 5.1。

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-server.ps1
#>
[CmdletBinding()]
param(
    [string]$RepoRoot
)

$ErrorActionPreference = 'Stop'

# 兼容 PS 5.1：$PSScriptRoot 在 param 默认值中可能为空，这里显式解析仓库根目录
if ([string]::IsNullOrWhiteSpace($RepoRoot)) {
    $scriptDir = $PSScriptRoot
    if ([string]::IsNullOrWhiteSpace($scriptDir)) {
        $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
    }
    $RepoRoot = Split-Path -Parent $scriptDir
}

$serverDir = Join-Path $RepoRoot 'apps\server'
$jarName = 'interview-copilot-server-0.1.0.jar'
$jarPath = Join-Path $serverDir "target\$jarName"
$outDir = Join-Path $RepoRoot 'build\server'
$outJar = Join-Path $outDir 'app.jar'

Write-Host '[1/3] 构建后端 jar ...' -ForegroundColor Cyan
Push-Location $serverDir
try {
    & cmd.exe /c "mvnw.cmd -B -DskipTests package 2>&1"
    if ($LASTEXITCODE -ne 0) {
        throw "Maven 构建失败（exit=$LASTEXITCODE）"
    }
}
finally {
    Pop-Location
}

Write-Host '[2/3] 校验产物 ...' -ForegroundColor Cyan
if (-not (Test-Path $jarPath)) {
    throw "未找到产物：$jarPath"
}
$sizeMb = [math]::Round((Get-Item $jarPath).Length / 1MB, 1)
Write-Host ("      OK: {0} ({1} MB)" -f $jarPath, $sizeMb) -ForegroundColor Green

Write-Host '[3/3] 复制到 build/server/app.jar ...' -ForegroundColor Cyan
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
Copy-Item -Path $jarPath -Destination $outJar -Force
Write-Host ("      OK: {0}" -f $outJar) -ForegroundColor Green

Write-Host 'build:server 完成。' -ForegroundColor Green
exit 0
