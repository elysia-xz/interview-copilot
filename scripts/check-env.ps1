<#
.SYNOPSIS
    Interview Copilot 开发环境自检脚本（只读，不修改系统）。

.DESCRIPTION
    逐项检查 Windows 开发环境是否满足基线 §1 与 DEVELOPMENT.md 的要求，
    输出 [PASS]/[WARN]/[FAIL]/[INFO] 结果与汇总，并以退出码表达结论。

    设计约束：
      * 兼容 Windows PowerShell 5.1（不使用 pwsh 7 专有语法）；
      * 只读：不写文件、不装依赖、不改环境变量、不改执行策略；
      * 不打印任何密钥/令牌值（只报告存在性）。

.PARAMETER Json
    以 JSON 输出机器可读结果（供 verify.ps1 / CI 复用），人读报告输出到 stderr。

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\check-env.ps1

.EXAMPLE
    npm run check:env

.EXAMPLE
    .\scripts\check-env.ps1 -Json

.NOTES
    退出码：0 = 无 FAIL；1 = 存在 FAIL；2 = 脚本自身异常。
    若提示 "running scripts is disabled"，请勿修改系统策略，改用：
        powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\check-env.ps1
#>
[CmdletBinding()]
param(
    [switch]$Json
)

$ErrorActionPreference = 'Stop'

# ---------------------------------------------------------------------------
# 结果收集
# ---------------------------------------------------------------------------
$script:Results = New-Object System.Collections.ArrayList

function Add-Result {
    param(
        [Parameter(Mandatory = $true)][ValidateSet('PASS', 'WARN', 'FAIL', 'INFO')][string]$Level,
        [Parameter(Mandatory = $true)][string]$Item,
        [Parameter(Mandatory = $true)][string]$Message,
        [string]$Fix = ''
    )
    $null = $script:Results.Add([PSCustomObject]@{
            Level   = $Level
            Item    = $Item
            Message = $Message
            Fix     = $Fix
        })
}

function Write-Report {
    foreach ($r in $script:Results) {
        $line = '[{0}] {1} — {2}' -f $r.Level, $r.Item, $r.Message
        if ($r.Level -eq 'FAIL') {
            Write-Host $line -ForegroundColor Red
        }
        elseif ($r.Level -eq 'WARN') {
            Write-Host $line -ForegroundColor Yellow
        }
        elseif ($r.Level -eq 'PASS') {
            Write-Host $line -ForegroundColor Green
        }
        else {
            Write-Host $line -ForegroundColor Gray
        }
        if ($r.Fix -ne '') {
            Write-Host ('        修复建议：' + $r.Fix) -ForegroundColor DarkCyan
        }
    }
}

function Get-CountByLevel {
    param([string]$Level)
    return @($script:Results | Where-Object { $_.Level -eq $Level }).Count
}

# ---------------------------------------------------------------------------
# 工具函数
# ---------------------------------------------------------------------------
function Invoke-Safe {
    <# 执行一段检查逻辑，异常时记为 FAIL 而不是中断脚本 #>
    param(
        [Parameter(Mandatory = $true)][string]$Item,
        [Parameter(Mandatory = $true)][scriptblock]$Action
    )
    try {
        & $Action
    }
    catch {
        Add-Result -Level 'FAIL' -Item $Item -Message ('检查异常：' + $_.Exception.Message) -Fix '请确认该项工具已正确安装并在 PATH 中'
    }
}

function Test-CommandExists {
    param([Parameter(Mandatory = $true)][string]$Name)
    $cmd = Get-Command $Name -ErrorAction SilentlyContinue
    if ($null -eq $cmd) { return $null }
    return $cmd
}

function Get-NativeOutput {
    <#
        执行原生命令并合并 stdout+stderr。
        原因：PowerShell 5.1 在 $ErrorActionPreference='Stop' 下，原生命令写 stderr
        （如 java -version）会被包装成 NativeCommandError 抛出。
        通过 cmd /c 转发可安全捕获，且不改变脚本的 Stop 语义。
    #>
    param([Parameter(Mandatory = $true)][string]$CommandLine)
    $lines = & cmd.exe /c ($CommandLine + ' 2>&1')
    if ($null -eq $lines) { return '' }
    return (($lines | ForEach-Object { $_.ToString() }) -join ' ').Trim()
}

function Read-JsonFileUtf8 {
    <# 以 UTF-8 读取 JSON 文件（避免 PS 5.1 默认 ANSI 解析导致中文乱码） #>
    param([Parameter(Mandatory = $true)][string]$Path)
    $raw = [System.IO.File]::ReadAllText($Path, [System.Text.Encoding]::UTF8)
    return ($raw | ConvertFrom-Json)
}

function Compare-VersionAtLeast {
    <# 判断 $Actual 是否 >= $Minimum（语义化版本，比较前三段） #>
    param([string]$Actual, [string]$Minimum)
    try {
        $a = [version](($Actual -replace '[^0-9.]', '').Trim('.'))
        $m = [version]$Minimum
        return ($a -ge $m)
    }
    catch {
        return $false
    }
}

$projectRoot = Split-Path -Parent $PSScriptRoot

# ---------------------------------------------------------------------------
# 1. Windows 系统版本
# ---------------------------------------------------------------------------
Invoke-Safe -Item 'Windows 版本' -Action {
    $os = Get-CimInstance -ClassName Win32_OperatingSystem
    $caption = $os.Caption
    $build = [int](($os.Version -split '\.')[2])
    $arch = $os.OSArchitecture
    if ($arch -ne '64 位' -and $arch -ne '64-bit') {
        Add-Result -Level 'FAIL' -Item 'Windows 版本' -Message ('需要 64 位系统，当前：' + $arch) -Fix '请使用 64 位 Windows 10 21H2+ 或 Windows 11'
    }
    elseif ($build -ge 22000) {
        Add-Result -Level 'PASS' -Item 'Windows 版本' -Message ('{0}（Build {1}，{2}）' -f $caption, $build, $arch)
    }
    elseif ($build -ge 19044) {
        Add-Result -Level 'WARN' -Item 'Windows 版本' -Message ('{0}（Build {1}）— 目标平台含 Win10 21H2+，本项目实测环境为 Win11' -f $caption, $build) -Fix '建议在 Windows 11 上开发与验收（基线 §1）'
    }
    else {
        Add-Result -Level 'FAIL' -Item 'Windows 版本' -Message ('{0}（Build {1}）低于 Windows 10 21H2' -f $caption, $build) -Fix '请升级到 Windows 10 21H2+ 或 Windows 11'
    }
}

# ---------------------------------------------------------------------------
# 2. PowerShell 版本与执行策略
# ---------------------------------------------------------------------------
Invoke-Safe -Item 'PowerShell' -Action {
    $psv = $PSVersionTable.PSVersion
    Add-Result -Level 'PASS' -Item 'PowerShell' -Message ('{0}（{1}）' -f $psv.ToString(), $PSVersionTable.PSEdition)
}

Invoke-Safe -Item '执行策略' -Action {
    $policy = Get-ExecutionPolicy -Scope CurrentUser
    if ($policy -eq 'Restricted' -or $policy -eq 'Undefined') {
        Add-Result -Level 'WARN' -Item '执行策略' -Message ('CurrentUser = ' + $policy + '（npm.ps1 无法直接执行）') -Fix '无需改系统策略：使用 npm.cmd 调用，或 powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\check-env.ps1'
    }
    else {
        Add-Result -Level 'PASS' -Item '执行策略' -Message ('CurrentUser = ' + $policy)
    }
}

# ---------------------------------------------------------------------------
# 3. Node.js
# ---------------------------------------------------------------------------
Invoke-Safe -Item 'Node.js' -Action {
    $cmd = Test-CommandExists -Name 'node'
    if ($null -eq $cmd) {
        Add-Result -Level 'FAIL' -Item 'Node.js' -Message '未找到 node（PATH 中不可用）' -Fix '安装 Node.js 24.18.0（见 .nvmrc）：https://nodejs.org/'
        return
    }
    $ver = (& node -v 2>$null)
    $ver = ($ver -replace '^v', '').Trim()
    if (Compare-VersionAtLeast -Actual $ver -Minimum '24.18.0' -and $ver -like '24.*') {
        Add-Result -Level 'PASS' -Item 'Node.js' -Message ('v' + $ver)
    }
    elseif (Compare-VersionAtLeast -Actual $ver -Minimum '22.12.0') {
        Add-Result -Level 'WARN' -Item 'Node.js' -Message ('v' + $ver + ' 可用但不匹配 .nvmrc(24.18.0)') -Fix '建议切换到 Node 24.18.0：nvm use 24.18.0'
    }
    else {
        Add-Result -Level 'FAIL' -Item 'Node.js' -Message ('v' + $ver + ' 低于 Vite 8 要求的 22.12.0') -Fix '安装 Node.js 24.18.0（见 .nvmrc）'
    }
}

# ---------------------------------------------------------------------------
# 4. npm
# ---------------------------------------------------------------------------
Invoke-Safe -Item 'npm' -Action {
    $cmd = Test-CommandExists -Name 'npm.cmd'
    if ($null -eq $cmd) {
        Add-Result -Level 'FAIL' -Item 'npm' -Message '未找到 npm.cmd' -Fix '随 Node.js 一起安装 npm（需 ≥11.0.0）'
        return
    }
    $ver = (& npm.cmd -v 2>$null)
    $ver = ($ver | Select-Object -First 1).Trim()
    if (Compare-VersionAtLeast -Actual $ver -Minimum '11.0.0') {
        Add-Result -Level 'PASS' -Item 'npm' -Message ('v' + $ver)
    }
    else {
        Add-Result -Level 'FAIL' -Item 'npm' -Message ('v' + $ver + ' 低于 11.0.0') -Fix 'npm install -g npm@latest（或升级 Node.js）'
    }
}

# ---------------------------------------------------------------------------
# 5. Java / javac / JAVA_HOME
# ---------------------------------------------------------------------------
Invoke-Safe -Item 'JAVA_HOME' -Action {
    $jh = $env:JAVA_HOME
    if ([string]::IsNullOrWhiteSpace($jh)) {
        Add-Result -Level 'FAIL' -Item 'JAVA_HOME' -Message '未设置' -Fix '将 JAVA_HOME 指向 JDK 21 安装目录（如 C:\Program Files\Eclipse Adoptium\jdk-21.x）'
        return
    }
    if (-not (Test-Path $jh)) {
        Add-Result -Level 'FAIL' -Item 'JAVA_HOME' -Message ($jh + ' 路径不存在') -Fix '修正 JAVA_HOME 为真实 JDK 21 目录'
        return
    }
    if (Test-Path (Join-Path $jh 'bin\javac.exe')) {
        Add-Result -Level 'PASS' -Item 'JAVA_HOME' -Message $jh
    }
    else {
        Add-Result -Level 'FAIL' -Item 'JAVA_HOME' -Message ($jh + ' 不是 JDK（缺少 bin\javac.exe）') -Fix 'JAVA_HOME 必须指向 JDK 而非 JRE'
    }
}

Invoke-Safe -Item 'Java 版本' -Action {
    $cmd = Test-CommandExists -Name 'java'
    if ($null -eq $cmd) {
        Add-Result -Level 'FAIL' -Item 'Java 版本' -Message '未找到 java' -Fix '安装 JDK 21（Temurin）并加入 PATH'
        return
    }
    $out = Get-NativeOutput -CommandLine 'java -version'
    if ($out -match '"(\d+)[.\d]*"') {
        $major = [int]$Matches[1]
        if ($major -eq 21) {
            Add-Result -Level 'PASS' -Item 'Java 版本' -Message ($out.Trim())
        }
        else {
            Add-Result -Level 'FAIL' -Item 'Java 版本' -Message ('主版本 ' + $major + '，需要 21') -Fix '安装 Temurin JDK 21 并调整 PATH/JAVA_HOME'
        }
    }
    else {
        Add-Result -Level 'FAIL' -Item 'Java 版本' -Message ('无法解析版本：' + $out) -Fix '确认 java -version 可执行'
    }
}

Invoke-Safe -Item 'javac' -Action {
    $cmd = Test-CommandExists -Name 'javac'
    if ($null -eq $cmd) {
        Add-Result -Level 'FAIL' -Item 'javac' -Message '未找到 javac（可能只有 JRE）' -Fix '安装完整 JDK 21（包含 javac）'
        return
    }
    $out = Get-NativeOutput -CommandLine 'javac -version'
    Add-Result -Level 'PASS' -Item 'javac' -Message $out
}

# ---------------------------------------------------------------------------
# 6. Git
# ---------------------------------------------------------------------------
Invoke-Safe -Item 'Git' -Action {
    $cmd = Test-CommandExists -Name 'git'
    if ($null -eq $cmd) {
        Add-Result -Level 'FAIL' -Item 'Git' -Message '未找到 git' -Fix '安装 Git for Windows：https://git-scm.com/download/win'
        return
    }
    $out = (& git --version 2>$null)
    if ($out -match '(\d+\.\d+(\.\d+)?)') {
        $ver = $Matches[1]
        if (Compare-VersionAtLeast -Actual $ver -Minimum '2.5.0') {
            Add-Result -Level 'PASS' -Item 'Git' -Message $out.Trim()
        }
        else {
            Add-Result -Level 'WARN' -Item 'Git' -Message ($out.Trim() + ' 版本偏低') -Fix '升级 Git 到 2.5x+'
        }
    }
    else {
        Add-Result -Level 'WARN' -Item 'Git' -Message ('无法解析：' + $out)
    }
}

# ---------------------------------------------------------------------------
# 7. Maven / Maven Wrapper
# ---------------------------------------------------------------------------
Invoke-Safe -Item 'Maven Wrapper' -Action {
    $wrapper = Join-Path $projectRoot 'apps\server\mvnw.cmd'
    if (Test-Path $wrapper) {
        Add-Result -Level 'PASS' -Item 'Maven Wrapper' -Message 'apps\server\mvnw.cmd 存在'
    }
    else {
        $mvn = Test-CommandExists -Name 'mvn.cmd'
        if ($null -ne $mvn) {
            Add-Result -Level 'WARN' -Item 'Maven Wrapper' -Message 'mvnw.cmd 尚未生成（TASK-005 交付），但系统 Maven 可用' -Fix '可临时用系统 mvn；TASK-005 会补齐 Wrapper'
        }
        else {
            Add-Result -Level 'WARN' -Item 'Maven Wrapper' -Message 'mvnw.cmd 与系统 Maven 均不可用' -Fix '等待 TASK-005 生成 Wrapper，或安装 Maven 3.10.x'
        }
    }
}

# ---------------------------------------------------------------------------
# 8. 磁盘空间
# ---------------------------------------------------------------------------
Invoke-Safe -Item '磁盘空间' -Action {
    $sysDrive = ($env:SystemDrive)
    if ([string]::IsNullOrWhiteSpace($sysDrive)) { $sysDrive = 'C:' }
    $drive = Get-PSDrive -Name ($sysDrive.TrimEnd(':')) -ErrorAction SilentlyContinue
    if ($null -eq $drive) {
        Add-Result -Level 'WARN' -Item '磁盘空间' -Message '无法读取系统盘剩余空间'
        return
    }
    $freeGb = [math]::Round($drive.Free / 1GB, 1)
    if ($freeGb -ge 5) {
        Add-Result -Level 'PASS' -Item '磁盘空间' -Message ('{0} 剩余 {1} GB' -f $sysDrive, $freeGb)
    }
    else {
        Add-Result -Level 'FAIL' -Item '磁盘空间' -Message ('{0} 剩余仅 {1} GB（需 ≥5 GB）' -f $sysDrive, $freeGb) -Fix '清理磁盘或迁移构建产物目录'
    }
}

# ---------------------------------------------------------------------------
# 9. 网络可达性（失败为 WARN，允许离线开发）
# ---------------------------------------------------------------------------
function Test-Endpoint {
    param([string]$Url, [string]$Name)
    try {
        $req = [System.Net.HttpWebRequest]::Create($Url)
        $req.Method = 'HEAD'
        $req.Timeout = 5000
        $req.ReadWriteTimeout = 5000
        $req.UserAgent = 'InterviewCopilot-CheckEnv/0.1'
        $resp = $req.GetResponse()
        $code = [int]$resp.StatusCode
        $resp.Close()
        if ($code -ge 200 -and $code -lt 500) {
            Add-Result -Level 'PASS' -Item $Name -Message ('可达（HTTP ' + $code + '）')
        }
        else {
            Add-Result -Level 'WARN' -Item $Name -Message ('异常状态码 ' + $code) -Fix '检查代理/网络；离线开发可忽略'
        }
    }
    catch {
        Add-Result -Level 'WARN' -Item $Name -Message ('不可达（' + $_.Exception.Message + '）') -Fix '检查代理/网络；离线开发可忽略，但无法安装依赖'
    }
}

Invoke-Safe -Item '网络' -Action {
    Test-Endpoint -Url 'https://registry.npmjs.org/' -Name 'registry.npmjs.org'
    Test-Endpoint -Url 'https://repo.maven.apache.org/maven2/' -Name 'repo.maven.apache.org'
}

# ---------------------------------------------------------------------------
# 10. 可选工具：pnpm / VS Build Tools
# ---------------------------------------------------------------------------
Invoke-Safe -Item 'pnpm' -Action {
    $cmd = Test-CommandExists -Name 'pnpm'
    if ($null -eq $cmd) {
        Add-Result -Level 'INFO' -Item 'pnpm' -Message '未安装（预期，本项目使用 npm workspaces，ADR-001）'
    }
    else {
        Add-Result -Level 'INFO' -Item 'pnpm' -Message '已安装（本项目不使用，请勿用它安装依赖）'
    }
}

Invoke-Safe -Item 'VS Build Tools' -Action {
    $cl = Test-CommandExists -Name 'cl'
    if ($null -eq $cl) {
        Add-Result -Level 'WARN' -Item 'VS Build Tools' -Message '未安装（预期；本项目禁止引入需本地编译的 Node 原生模块）' -Fix '无需安装；如遇 node-gyp 报错说明引入了违规依赖，请移除'
    }
    else {
        Add-Result -Level 'INFO' -Item 'VS Build Tools' -Message '已安装（非必需）'
    }
}

# ---------------------------------------------------------------------------
# 11. 项目结构
# ---------------------------------------------------------------------------
Invoke-Safe -Item '项目目录' -Action {
    if (Test-Path (Join-Path $projectRoot 'package.json')) {
        Add-Result -Level 'PASS' -Item '项目目录' -Message $projectRoot
    }
    else {
        Add-Result -Level 'FAIL' -Item '项目目录' -Message ($projectRoot + ' 缺少 package.json') -Fix '请在仓库根目录执行本脚本'
    }
}

Invoke-Safe -Item 'npm workspaces' -Action {
    $pkgPath = Join-Path $projectRoot 'package.json'
    if (-not (Test-Path $pkgPath)) {
        Add-Result -Level 'FAIL' -Item 'npm workspaces' -Message 'root package.json 不存在' -Fix '执行 TASK-003 创建根工作区'
        return
    }
    $pkg = Read-JsonFileUtf8 -Path $pkgPath
    $ws = @($pkg.workspaces)
    if ($ws.Count -ge 2 -and $ws -contains 'apps/*' -and $ws -contains 'packages/*') {
        Add-Result -Level 'PASS' -Item 'npm workspaces' -Message ('[' + ($ws -join ', ') + ']')
    }
    else {
        Add-Result -Level 'FAIL' -Item 'npm workspaces' -Message ('workspaces 配置异常：' + ($ws -join ', ')) -Fix '应为 ["apps/*","packages/*"]（基线 §3、ADR-001）'
    }
}

Invoke-Safe -Item '关键配置文件' -Action {
    $required = @('.gitignore', '.editorconfig', '.nvmrc', 'README.md', 'CONTRIBUTING.md', 'eslint.config.mjs', '.prettierrc', 'docs\_design-baseline.md')
    $missing = @()
    foreach ($f in $required) {
        if (-not (Test-Path (Join-Path $projectRoot $f))) { $missing += $f }
    }
    if ($missing.Count -eq 0) {
        Add-Result -Level 'PASS' -Item '关键配置文件' -Message ('齐全（' + $required.Count + ' 项）')
    }
    else {
        Add-Result -Level 'FAIL' -Item '关键配置文件' -Message ('缺失：' + ($missing -join ', ')) -Fix '补齐缺失文件（见 docs/DEVELOPMENT.md）'
    }
}

Invoke-Safe -Item '依赖安装状态' -Action {
    $nm = Join-Path $projectRoot 'node_modules'
    $lock = Join-Path $projectRoot 'package-lock.json'
    if ((Test-Path $nm) -and (Test-Path $lock)) {
        Add-Result -Level 'PASS' -Item '依赖安装状态' -Message 'node_modules 与 package-lock.json 均存在'
    }
    elseif (Test-Path $lock) {
        Add-Result -Level 'WARN' -Item '依赖安装状态' -Message '尚未安装依赖' -Fix '执行 npm.cmd install'
    }
    else {
        Add-Result -Level 'WARN' -Item '依赖安装状态' -Message '缺少 package-lock.json' -Fix '执行 npm.cmd install 生成锁文件'
    }
}

Invoke-Safe -Item 'Git 仓库' -Action {
    if (Test-Path (Join-Path $projectRoot '.git')) {
        Add-Result -Level 'PASS' -Item 'Git 仓库' -Message '已初始化'
    }
    else {
        Add-Result -Level 'WARN' -Item 'Git 仓库' -Message '未初始化 Git' -Fix '执行 git init -b main（TASK-001）'
    }
}

# ---------------------------------------------------------------------------
# 汇总
# ---------------------------------------------------------------------------
$passCount = Get-CountByLevel -Level 'PASS'
$warnCount = Get-CountByLevel -Level 'WARN'
$failCount = Get-CountByLevel -Level 'FAIL'
$infoCount = Get-CountByLevel -Level 'INFO'
$summary = '{0} PASS / {1} WARN / {2} FAIL / {3} INFO' -f $passCount, $warnCount, $failCount, $infoCount

if ($Json) {
    $payload = [PSCustomObject]@{
        generatedAt = (Get-Date).ToString('o')
        projectRoot = $projectRoot
        pass        = $passCount
        warn        = $warnCount
        fail        = $failCount
        info        = $infoCount
        ok          = ($failCount -eq 0)
        results     = $script:Results
    }
    $payload | ConvertTo-Json -Depth 5
    # stdout 必须保持纯 JSON；人读信息走 stderr
    [Console]::Error.WriteLine('环境自检汇总：' + $summary)
}
else {
    Write-Host ''
    Write-Host '================ Interview Copilot 环境自检 ================' -ForegroundColor Cyan
    Write-Host ('项目目录：' + $projectRoot)
    Write-Host '------------------------------------------------------------' -ForegroundColor DarkGray
    Write-Report
    Write-Host '------------------------------------------------------------' -ForegroundColor DarkGray
    Write-Host ('汇总：' + $summary) -ForegroundColor Cyan
    if ($failCount -gt 0) {
        Write-Host '结论：存在 FAIL，请按上方修复建议处理后重试。' -ForegroundColor Red
    }
    else {
        Write-Host '结论：环境满足开发要求（WARN 项请自行确认是否可接受）。' -ForegroundColor Green
    }
}

if ($failCount -gt 0) { exit 1 }
exit 0
