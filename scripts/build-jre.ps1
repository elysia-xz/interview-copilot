<#
.SYNOPSIS
    用 jlink 构建裁剪后的 JRE 到 build/jre，并验证它能启动后端（TASK-012）。

.DESCRIPTION
    1. 从 $env:JAVA_HOME\jmods 执行 jlink（模块与参数见基线 §11）；
    2. 校验 build/jre/bin/java.exe；
    3. 用该 java 启动 build/server/app.jar，轮询 /api/v1/health 断言 200 且 status=UP；
    4. 任一步失败 → 回退复制完整 JRE，并**显式打印**回退原因与体积差异（不静默替换）。

    兼容 Windows PowerShell 5.1。

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-jre.ps1
#>
[CmdletBinding()]
param(
    [string]$RepoRoot,
    [int]$ProbePort = 18790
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

$jreDir = Join-Path $RepoRoot 'build\jre'
$jarPath = Join-Path $RepoRoot 'build\server\app.jar'
$modules = 'java.base,java.logging,java.naming,java.management,java.sql,java.net.http,jdk.crypto.ec,jdk.unsupported,java.security.jgss,java.xml,java.desktop,java.instrument'

function Get-DirSizeMb([string]$path) {
    if (-not (Test-Path $path)) { return 0 }
    $bytes = (Get-ChildItem $path -Recurse -File -ErrorAction SilentlyContinue | Measure-Object -Property Length -Sum).Sum
    if ($null -eq $bytes) { return 0 }
    return [math]::Round($bytes / 1MB, 1)
}

function Test-JreStartsBackend([string]$javaExe) {
    <# 用给定 java 启动 jar，轮询健康检查；返回是否成功。 #>
    if (-not (Test-Path $javaExe)) { return $false }
    if (-not (Test-Path $jarPath)) {
        Write-Host '      跳过验证：build/server/app.jar 不存在（请先执行 build:server）' -ForegroundColor Yellow
        return $false
    }

    $probeDataDir = Join-Path $env:TEMP ("icp-jre-probe-" + [guid]::NewGuid().ToString('N').Substring(0, 8))
    New-Item -ItemType Directory -Force -Path $probeDataDir | Out-Null
    $token = -join ((48..57) + (97..102) | Get-Random -Count 64 | ForEach-Object { [char]$_ })

    $env:ICP_DATA_DIR = $probeDataDir
    $env:ICP_PORT = "$ProbePort"
    $env:ICP_LOCAL_TOKEN = $token
    $env:ICP_LOG_DIR = (Join-Path $probeDataDir 'logs')
    $env:ICP_ENV = 'prod'

    $proc = Start-Process -FilePath $javaExe -ArgumentList @('-jar', $jarPath) -PassThru -WindowStyle Hidden `
        -RedirectStandardOutput (Join-Path $probeDataDir 'out.log') `
        -RedirectStandardError (Join-Path $probeDataDir 'err.log')

    $ok = $false
    try {
        for ($i = 0; $i -lt 90; $i++) {
            Start-Sleep -Milliseconds 500
            try {
                $resp = Invoke-WebRequest -Uri ("http://127.0.0.1:{0}/api/v1/health" -f $ProbePort) -UseBasicParsing -TimeoutSec 2
                if ($resp.StatusCode -eq 200 -and $resp.Content -match '"status":"UP"') {
                    $ok = $true
                    break
                }
            }
            catch { }
        }
    }
    finally {
        if (-not $proc.HasExited) {
            try { Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue } catch { }
        }
        Start-Sleep -Milliseconds 500
        Remove-Item -Recurse -Force $probeDataDir -ErrorAction SilentlyContinue
    }
    return $ok
}

Write-Host '[1/3] 检查 jmods 与 jlink ...' -ForegroundColor Cyan
if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
    throw 'JAVA_HOME 未设置，无法执行 jlink（需要完整 JDK，而非 JRE）'
}
$jlink = Join-Path $env:JAVA_HOME 'bin\jlink.exe'
$jmods = Join-Path $env:JAVA_HOME 'jmods'
if (-not (Test-Path $jlink)) { throw "未找到 jlink：$jlink" }
if (-not (Test-Path $jmods)) { throw "未找到 jmods：$jmods（需要完整 JDK）" }

Write-Host '[2/3] 执行 jlink ...' -ForegroundColor Cyan
if (Test-Path $jreDir) { Remove-Item -Recurse -Force $jreDir }

# jlink 会把 "--compress=2 已弃用" 之类的告警写到 stderr；
# PS 5.1 在 ErrorActionPreference=Stop 下会把它当成终止错误，因此局部降级为 Continue。
$prevPreference = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
try {
    $jlinkOutput = & $jlink --add-modules $modules --output $jreDir --strip-debug --no-header-files --no-man-pages --compress=2 2>&1
    $jlinkExit = $LASTEXITCODE
}
finally {
    $ErrorActionPreference = $prevPreference
}
if ($jlinkOutput) {
    Write-Verbose (($jlinkOutput | Out-String))
}
if ($jlinkExit -ne 0) {
    throw ("jlink 失败（exit={0}）：{1}" -f $jlinkExit, (($jlinkOutput | Out-String).Trim()))
}

$javaExe = Join-Path $jreDir 'bin\java.exe'
if (-not (Test-Path $javaExe)) {
    throw "jlink 未产出 java.exe：$javaExe"
}
$jreSize = Get-DirSizeMb $jreDir
Write-Host ("      OK: {0}（{1} MB）" -f $javaExe, $jreSize) -ForegroundColor Green

Write-Host '[3/3] 用裁剪后的 JRE 启动后端验证 ...' -ForegroundColor Cyan
if (Test-JreStartsBackend $javaExe) {
    Write-Host '      OK: /api/v1/health 返回 200 且 status=UP' -ForegroundColor Green
    Write-Host 'build:jre 完成（jlink 模式）。' -ForegroundColor Green
    exit 0
}

# ---- 回退：复制完整 JRE（必须显式告知，不静默替换）----
Write-Host '      FAIL: 裁剪 JRE 无法启动后端，回退为完整 JRE' -ForegroundColor Yellow
$fullJreSize = Get-DirSizeMb $env:JAVA_HOME
Remove-Item -Recurse -Force $jreDir -ErrorAction SilentlyContinue
$sourceJdk = $env:JAVA_HOME.TrimEnd('\\'); & robocopy $sourceJdk $jreDir /E /NFL /NDL /NJH /NJS /NP | Out-Null
if ($LASTEXITCODE -ge 8) {
    throw "复制完整 JRE 失败（robocopy exit=$LASTEXITCODE）"
}
# 移除 jmods 等仅开发期需要的内容以减小体积
Remove-Item -Recurse -Force (Join-Path $jreDir 'jmods') -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force (Join-Path $jreDir 'lib\src.zip') -ErrorAction SilentlyContinue
$fallbackSize = Get-DirSizeMb $jreDir

$fallbackNote = @"
[jlink 回退] 已改用完整 JRE
  原因: 裁剪 JRE 未能通过健康检查
  完整 JDK 体积: $fullJreSize MB
  回退后体积:   $fallbackSize MB
  风险: 未验证 jlink 模块完整性；安装包体积显著增大
"@
Write-Host $fallbackNote -ForegroundColor Yellow
$notePath = Join-Path $RepoRoot 'build\jre-fallback.txt'
[System.IO.File]::WriteAllText($notePath, $fallbackNote, (New-Object System.Text.UTF8Encoding($false)))

Write-Host 'build:jre 完成（回退模式）。' -ForegroundColor Yellow
exit 0
