<#
.SYNOPSIS
    版本号一致性校验（TASK-057）。

.DESCRIPTION
    断言以下三处版本一致，并额外校验 electron-builder 的 artifactName 模板可解析：
      - 根 package.json          version
      - apps/desktop/package.json version
      - apps/server/pom.xml       project/version

    为什么单独成脚本：版本不一致会导致"安装包名 / jar 版本 / 关于页版本"三者冲突，
    这类问题在打包阶段才暴露、排查成本高，因此放进 verify 作为前置门禁。

    退出码：0 一致；1 不一致或读取失败。
    兼容 Windows PowerShell 5.1（本文件以 UTF-8 with BOM 保存）。
#>
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'

function Resolve-RepoRoot {
    $scriptDir = $PSScriptRoot
    if ([string]::IsNullOrWhiteSpace($scriptDir)) {
        $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
    }
    return (Split-Path -Parent $scriptDir)
}

$repoRoot = Resolve-RepoRoot
$failures = New-Object System.Collections.ArrayList

function Read-JsonVersion([string]$path, [string]$label) {
    if (-not (Test-Path $path)) {
        [void]$failures.Add("$label 不存在：$path")
        return $null
    }
    try {
        # 用 .NET 读取并解析，避免 ConvertFrom-Json 在非 UTF8 控制台下把中文备注读坏
        $text = [System.IO.File]::ReadAllText($path, [System.Text.Encoding]::UTF8)
        $json = $text | ConvertFrom-Json
        return $json.version
    } catch {
        [void]$failures.Add("$label 解析失败：$($_.Exception.Message)")
        return $null
    }
}

$rootVersion = Read-JsonVersion (Join-Path $repoRoot 'package.json') '根 package.json'
$desktopVersion = Read-JsonVersion (Join-Path $repoRoot 'apps\desktop\package.json') 'apps/desktop/package.json'

$pomPath = Join-Path $repoRoot 'apps\server\pom.xml'
$pomVersion = $null
if (-not (Test-Path $pomPath)) {
    [void]$failures.Add("apps/server/pom.xml 不存在：$pomPath")
} else {
    try {
        $pomText = [System.IO.File]::ReadAllText($pomPath, [System.Text.Encoding]::UTF8)
        $pom = [xml]$pomText
        # 注意：pom 里第一个 <version> 往往是 parent（Spring Boot），必须取 project/version
        $pomVersion = $pom.project.version
    } catch {
        [void]$failures.Add("pom.xml 解析失败：$($_.Exception.Message)")
    }
}

Write-Host '=== 版本一致性校验 ===' -ForegroundColor Cyan
Write-Host ("root package.json      : {0}" -f $rootVersion)
Write-Host ("apps/desktop/package   : {0}" -f $desktopVersion)
Write-Host ("apps/server/pom.xml    : {0}" -f $pomVersion)

$versions = @($rootVersion, $desktopVersion, $pomVersion) | Where-Object { -not [string]::IsNullOrWhiteSpace($_) }
$distinct = $versions | Select-Object -Unique
if ($distinct.Count -gt 1) {
    [void]$failures.Add(("三处版本不一致：{0}" -f (($versions) -join ' / ')))
}

# electron-builder 的 artifactName 必须能由版本推导出预期文件名
$builderConfig = Join-Path $repoRoot 'apps\desktop\electron-builder.yml'
$expectedArtifact = $null
if (Test-Path $builderConfig) {
    $configText = [System.IO.File]::ReadAllText($builderConfig, [System.Text.Encoding]::UTF8)
    $match = [regex]::Match($configText, 'artifactName:\s*(\S+)')
    if ($match.Success) {
        $template = $match.Groups[1].Value
        if ($rootVersion) {
            $expectedArtifact = $template.Replace('${version}', $rootVersion).Replace('${arch}', 'x64').Replace('${ext}', 'exe')
            Write-Host ("artifactName 解析结果   : {0}" -f $expectedArtifact)
        }
    } else {
        [void]$failures.Add('electron-builder.yml 缺少 artifactName（无法保证产物命名稳定）')
    }
} else {
    [void]$failures.Add("缺少 apps/desktop/electron-builder.yml：$builderConfig")
}

if ($failures.Count -gt 0) {
    Write-Host ''
    Write-Host '[FAIL] 版本一致性校验未通过：' -ForegroundColor Red
    foreach ($failure in $failures) {
        Write-Host ("  - {0}" -f $failure) -ForegroundColor Red
    }
    Write-Host ''
    Write-Host '修复提示：请让根 package.json、apps/desktop/package.json 与 apps/server/pom.xml 的 version 保持一致。' -ForegroundColor Yellow
    exit 1
}

Write-Host ("[PASS] 版本一致：{0}" -f $rootVersion) -ForegroundColor Green
if ($expectedArtifact) {
    Write-Host ("[PASS] 预期安装包名：{0}" -f $expectedArtifact) -ForegroundColor Green
}
exit 0
