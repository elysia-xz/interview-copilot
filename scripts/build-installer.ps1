<#
.SYNOPSIS
    构建 Windows 安装包（TASK-012）：jar → 裁剪 JRE → 前端产物 → NSIS 安装包。

.DESCRIPTION
    串行执行：
      1. scripts/build-server.ps1
      2. scripts/build-jre.ps1
      3. npm run build -w @interview-copilot/desktop（electron-vite 三端）
      4. electron-builder --win nsis
    并校验产物命名为 InterviewCopilot-<version>-x64-setup.exe。

    注意：不配置代码签名（ADR-011），安装时 Windows SmartScreen 会提示未知发布者。
    兼容 Windows PowerShell 5.1。

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-installer.ps1
#>
[CmdletBinding()]
param(
    [switch]$SkipServer,
    [switch]$SkipJre,
    # 干净构建：先清理 build/ dist/ out/ target/，用于验证"从零可复现"（TASK-057）
    [switch]$Clean
)

$ErrorActionPreference = 'Stop'
$TotalWatch = [System.Diagnostics.Stopwatch]::StartNew()

# 兼容 PS 5.1：$PSScriptRoot 在 param 默认值中可能为空，这里显式解析仓库根目录
if ([string]::IsNullOrWhiteSpace($RepoRoot)) {
    $scriptDir = $PSScriptRoot
    if ([string]::IsNullOrWhiteSpace($scriptDir)) {
        $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
    }
    $RepoRoot = Split-Path -Parent $scriptDir
}

function Invoke-Step([string]$name, [scriptblock]$action) {
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    Write-Host ("=== {0} ===" -f $name) -ForegroundColor Cyan
    & $action
    if ($LASTEXITCODE -ne 0 -and $null -ne $LASTEXITCODE) {
        throw "$name 失败（exit=$LASTEXITCODE）"
    }
    $sw.Stop()
    Write-Host ("[PASS] {0}（{1:N1}s）" -f $name, $sw.Elapsed.TotalSeconds) -ForegroundColor Green
}

# 版本号三处一致性校验（UT-BUILD-001）
$rootPkg = Get-Content (Join-Path $RepoRoot 'package.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$desktopPkg = Get-Content (Join-Path $RepoRoot 'apps\desktop\package.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$serverPom = [System.IO.File]::ReadAllText((Join-Path $RepoRoot 'apps\server\pom.xml'), [System.Text.Encoding]::UTF8)
# 注意：pom.xml 第一个 <version> 是 parent（Spring Boot）的版本，必须取项目自身的 version
$pomXml = [xml]$serverPom
$pomVersion = $pomXml.project.version

if ($rootPkg.version -ne $desktopPkg.version -or $rootPkg.version -ne $pomVersion) {
    throw ("版本号不一致：root={0}, desktop={1}, server={2}" -f $rootPkg.version, $desktopPkg.version, $pomVersion)
}
$version = $rootPkg.version
Write-Host ("版本号一致：{0}" -f $version) -ForegroundColor Green

# 版本一致性独立脚本化（同时被 verify 使用），避免两处规则漂移
& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'check-version-consistency.ps1')
if ($LASTEXITCODE -ne 0) {
    throw '版本一致性校验失败（见上方输出）'
}

function Remove-BuildArtifacts {
    $targets = @(
        (Join-Path $RepoRoot 'build'),
        (Join-Path $RepoRoot 'dist'),
        (Join-Path $RepoRoot 'out'),
        (Join-Path $RepoRoot 'apps\desktop\out'),
        (Join-Path $RepoRoot 'apps\server\target')
    )
    foreach ($target in $targets) {
        if (-not (Test-Path $target)) { continue }
        # 只删除仓库内的已知构建目录，路径来自上面的固定列表
        Write-Host ("[clean] 删除 {0}" -f $target) -ForegroundColor DarkYellow
        Remove-Item -LiteralPath $target -Recurse -Force -ErrorAction SilentlyContinue
    }
}

if ($Clean) {
    Write-Host '=== 干净构建：清理既有产物 ===' -ForegroundColor Cyan
    Remove-BuildArtifacts
}

# 网络受限环境下使用镜像下载 Electron / NSIS / winCodeSign（只改下载源，不改版本与校验）
if ([string]::IsNullOrWhiteSpace($env:ELECTRON_MIRROR)) {
    $env:ELECTRON_MIRROR = 'https://npmmirror.com/mirrors/electron/'
}
if ([string]::IsNullOrWhiteSpace($env:ELECTRON_BUILDER_BINARIES_MIRROR)) {
    $env:ELECTRON_BUILDER_BINARIES_MIRROR = 'https://npmmirror.com/mirrors/electron-builder-binaries/'
}
Write-Host ("ELECTRON_MIRROR = {0}" -f $env:ELECTRON_MIRROR) -ForegroundColor DarkGray
Write-Host ("EB_BINARIES_MIRROR = {0}" -f $env:ELECTRON_BUILDER_BINARIES_MIRROR) -ForegroundColor DarkGray

if (-not $SkipServer) {
    Invoke-Step 'build:server' { & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'build-server.ps1') -RepoRoot $RepoRoot }
}
if (-not $SkipJre) {
    Invoke-Step 'build:jre' { & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'build-jre.ps1') -RepoRoot $RepoRoot }
}

Invoke-Step 'electron-vite build' {
    Push-Location $RepoRoot
    try { & cmd.exe /c 'npm.cmd run build -w @interview-copilot/desktop 2>&1' } finally { Pop-Location }
}

Invoke-Step 'electron-builder (nsis)' {
    Push-Location (Join-Path $RepoRoot 'apps\desktop')
    try { & cmd.exe /c 'npx.cmd electron-builder --win nsis --config electron-builder.yml 2>&1' } finally { Pop-Location }
}

# 产物体积记录（与 TASK-054 体积预算联动：这里只记录，不阻塞）
$jarPath = Join-Path $RepoRoot 'build\server\app.jar'
$jreDir = Join-Path $RepoRoot 'build\jre'
if (Test-Path $jarPath) {
    Write-Host ("jar 体积: {0} MB" -f [math]::Round((Get-Item $jarPath).Length / 1MB, 2))
}
if (Test-Path $jreDir) {
    $jreBytes = (Get-ChildItem $jreDir -Recurse -File | Measure-Object -Property Length -Sum).Sum
    Write-Host ("JRE 体积: {0} MB" -f [math]::Round($jreBytes / 1MB, 1))
}

$artifact = Join-Path $RepoRoot ("dist\InterviewCopilot-{0}-x64-setup.exe" -f $version)
if (-not (Test-Path $artifact)) {
    $found = Get-ChildItem (Join-Path $RepoRoot 'dist') -Filter '*.exe' -ErrorAction SilentlyContinue
    if (-not $found) {
        throw "未找到安装包：$artifact"
    }
    throw ("安装包命名不符合预期。实际产物：{0}" -f (($found | ForEach-Object { $_.Name }) -join ', '))
}

$sizeMb = [math]::Round((Get-Item $artifact).Length / 1MB, 1)
$hash = (Get-FileHash -Algorithm SHA256 -Path $artifact).Hash

# 生成校验文件（发布时随包提供）
$sumFile = Join-Path (Join-Path $RepoRoot 'dist') 'SHA256SUMS.txt'
$sumLine = "{0}  {1}" -f $hash.ToLower(), (Split-Path $artifact -Leaf)
[System.IO.File]::WriteAllText($sumFile, $sumLine + "`n", (New-Object System.Text.UTF8Encoding($false)))

# 产物内容检查（TASK-057）：不发布 sourcemap 与任何环境/密钥文件
$suspicious = @()
$outDir = Join-Path $RepoRoot 'apps\desktop\out'
if (Test-Path $outDir) {
    $suspicious += Get-ChildItem $outDir -Recurse -File -Include *.map,*.env,.env -ErrorAction SilentlyContinue
}
if ($suspicious.Count -gt 0) {
    throw ("产物中发现不应发布的文件：{0}" -f (($suspicious | ForEach-Object { $_.Name }) -join ', '))
}

Write-Host ''
Write-Host '================ 打包完成 ================' -ForegroundColor Green
Write-Host ("安装包: {0} ({1} MB)" -f $artifact, $sizeMb)
Write-Host ("SHA256: {0}" -f $hash)
Write-Host ("校验文件: {0}" -f $sumFile)
Write-Host '注意：安装包未签名（ADR-011），首次运行会被 SmartScreen 拦截，属预期行为。' -ForegroundColor Yellow
$TotalWatch.Stop()
Write-Host ("总耗时: {0:N1}s" -f $TotalWatch.Elapsed.TotalSeconds)
exit 0
