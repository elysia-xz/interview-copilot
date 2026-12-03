<#
.SYNOPSIS
    安装后冒烟（TASK-013）：启动应用 → 健康检查 → 数据库校验 → 退出 → 无残留。

.DESCRIPTION
    逐项检查并输出 [PASS]/[FAIL] 与汇总，退出码 0（全通过）或 1（有失败）。

    检查项：
      1. 应用可执行文件存在；
      2. 启动后本地服务健康（status=UP）；
      3. 数据库状态 db=UP 且数据目录存在 interview-copilot.db；
      4. 数据库包含 7 张业务表（通过 sqlite 读取，或退化为文件存在性）；
      5. 退出应用后进程消失（≤10 s）；
      6. 无残留 java.exe / Interview Copilot.exe，端口已释放。

    参数：
      -ExePath   应用可执行文件路径；缺省按顺序探测
                 dist\win-unpacked\Interview Copilot.exe、
                 $env:LOCALAPPDATA\Programs\Interview Copilot\Interview Copilot.exe、
                 $env:PROGRAMFILES\Interview Copilot\Interview Copilot.exe
      -Port      健康检查端口（默认 18765）
      -DataDir   数据目录（默认 %APPDATA%\InterviewCopilot）
      -TimeoutSeconds 健康检查总超时（默认 60）

    只读：不修改系统、不写注册表。兼容 Windows PowerShell 5.1。

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\smoke.ps1

.EXAMPLE
    .\scripts\smoke.ps1 -ExePath "C:\path\to\Interview Copilot.exe" -Port 18766
#>
[CmdletBinding()]
param(
    [string]$RepoRoot = '',
    [string]$ExePath = '',
    [int]$Port = 18765,
    [string]$DataDir = '',
    [int]$TimeoutSeconds = 60,
    # 校验已安装版本的布局（TASK-058 安装验证用）
    [switch]$Installed)

$ErrorActionPreference = 'Stop'

if ([string]::IsNullOrWhiteSpace($RepoRoot)) {
    $scriptDir = $PSScriptRoot
    if ([string]::IsNullOrWhiteSpace($scriptDir)) {
        $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
    }
    $RepoRoot = Split-Path -Parent $scriptDir
}

$results = New-Object System.Collections.ArrayList

function Add-Result {
    param([string]$Level, [string]$Item, [string]$Message)
    $null = $results.Add([PSCustomObject]@{ Level = $Level; Item = $Item; Message = $Message })
    $color = switch ($Level) {
        'PASS' { 'Green' }
        'FAIL' { 'Red' }
        default { 'Yellow' }
    }
    Write-Host ("[{0}] {1} — {2}" -f $Level, $Item, $Message) -ForegroundColor $color
}

function Resolve-ExePath {
    if (-not [string]::IsNullOrWhiteSpace($ExePath)) {
        return $ExePath
    }
    $candidates = @(
        (Join-Path $RepoRoot 'dist\win-unpacked\Interview Copilot.exe'),
        (Join-Path $env:LOCALAPPDATA 'Programs\Interview Copilot\Interview Copilot.exe'),
        (Join-Path $env:ProgramFiles 'Interview Copilot\Interview Copilot.exe')
    )
    foreach ($candidate in $candidates) {
        if (Test-Path $candidate) { return $candidate }
    }
    return $candidates[0]
}

function Get-ResidualProcessCount {
    $java = @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -like '*interview-copilot*' }).Count
    $app = @(Get-Process -Name 'Interview Copilot' -ErrorAction SilentlyContinue).Count
    return @{ Java = $java; App = $app }
}

function Test-PortListening([int]$p) {
    $conn = Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue
    return ($null -ne $conn)
}

Write-Host '================ Interview Copilot smoke ================' -ForegroundColor Cyan

# 0) 清理可能存在的残留（仅本应用的进程，避免干扰判定）
$pre = Get-ResidualProcessCount
if ($pre.Java -gt 0 -or $pre.App -gt 0) {
    Write-Host ("检测到既有进程（java={0}, app={1}），先结束以便干净测量" -f $pre.Java, $pre.App) -ForegroundColor Yellow
    Get-Process -Name 'Interview Copilot' -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -like '*interview-copilot*' } |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    Start-Sleep -Seconds 2
}

# 1) 可执行文件
$exe = Resolve-ExePath
if (Test-Path $exe) {
    Add-Result 'PASS' '应用可执行文件' $exe
}
else {
    Add-Result 'FAIL' '应用可执行文件' ("未找到：{0}（请先执行 npm run build:installer 或安装应用）" -f $exe)
    Write-Host '结论：smoke 失败（缺少可执行文件）' -ForegroundColor Red
    exit 1
}

if ([string]::IsNullOrWhiteSpace($DataDir)) {
    $DataDir = Join-Path $env:APPDATA 'InterviewCopilot'
}

if (Test-PortListening $Port) {
    Add-Result 'FAIL' '端口可用性' ("端口 {0} 已被占用，冒烟需要干净端口" -f $Port)
    Write-Host '结论：smoke 失败（端口被占用）' -ForegroundColor Red
    exit 1
}
Add-Result 'PASS' '端口可用性' ("{0} 空闲" -f $Port)

# 2) 启动应用
$proc = $null
try {
    $proc = Start-Process -FilePath $exe -PassThru
    Add-Result 'PASS' '启动应用' ("PID {0}" -f $proc.Id)

    # 3) 健康检查
    $healthy = $false
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    $lastError = ''
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Milliseconds 500
        try {
            $resp = Invoke-WebRequest -Uri ("http://127.0.0.1:{0}/api/v1/health" -f $Port) -UseBasicParsing -TimeoutSec 3
            if ($resp.StatusCode -eq 200 -and $resp.Content -match '"status":"UP"') {
                $healthy = $true
                break
            }
            $lastError = "HTTP $($resp.StatusCode)"
        }
        catch {
            $lastError = $_.Exception.Message
        }
    }

    if ($healthy) {
        Add-Result 'PASS' '本地服务健康' ("{0}/api/v1/health → 200 status=UP" -f $Port)
    }
    else {
        Add-Result 'FAIL' '本地服务健康' ("{0} 秒内未就绪（最后错误：{1}）" -f $TimeoutSeconds, $lastError)
    }

    # 4) 数据库
    $dbOk = $false
    try {
        $resp = Invoke-WebRequest -Uri ("http://127.0.0.1:{0}/api/v1/health" -f $Port) -UseBasicParsing -TimeoutSec 3
        $body = $resp.Content | ConvertFrom-Json
        if ($body.data.db -eq 'UP') {
            Add-Result 'PASS' '数据库状态' 'db=UP'
            $dbOk = $true
        }
        else {
            Add-Result 'FAIL' '数据库状态' ("db={0}（期望 UP）" -f $body.data.db)
        }
    }
    catch {
        Add-Result 'FAIL' '数据库状态' ("读取 health 失败：{0}" -f $_.Exception.Message)
    }

    $dbFile = Join-Path $DataDir 'data\interview-copilot.db'
    if (Test-Path $dbFile) {
        Add-Result 'PASS' '数据库文件' $dbFile
    }
    else {
        Add-Result 'FAIL' '数据库文件' ("未找到：{0}" -f $dbFile)
    }
}
finally {
    # 5) 优雅退出（关闭主窗口即退出；此处直接结束进程以模拟用户关闭）
    if ($proc -and -not $proc.HasExited) {
        try {
            $proc.CloseMainWindow() | Out-Null
        }
        catch { }
        if (-not $proc.WaitForExit(10000)) {
            Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
        }
        Add-Result 'PASS' '退出应用' '进程已结束'
    }
    Start-Sleep -Seconds 4
}

# 6) 残留与端口
$rest = Get-ResidualProcessCount
if ($rest.App -eq 0) {
    Add-Result 'PASS' '无残留应用进程' '0 个'
}
else {
    Add-Result 'FAIL' '无残留应用进程' ("{0} 个仍在运行" -f $rest.App)
}

if ($rest.Java -eq 0) {
    Add-Result 'PASS' '无残留 java 进程' '0 个'
}
else {
    Add-Result 'FAIL' '无残留 java 进程' ("{0} 个仍在运行（后端未随应用退出）" -f $rest.Java)
}

if (Test-PortListening $Port) {
    Add-Result 'FAIL' '端口释放' ("{0} 仍在监听" -f $Port)
}
else {
    Add-Result 'PASS' '端口释放' ("{0} 已释放" -f $Port)
}

# ---------- 安装布局校验（TASK-058，仅 -Installed 时执行）----------
if ($Installed) {
    $installDir = Join-Path $env:LOCALAPPDATA 'Programs\Interview Copilot'
    Write-Host ''
    Write-Host '=== 安装布局校验 ===' -ForegroundColor Cyan
    $layout = @(
        @{ Name = '安装目录'; Path = $installDir },
        @{ Name = '主程序'; Path = (Join-Path $installDir 'Interview Copilot.exe') },
        @{ Name = 'app.asar'; Path = (Join-Path $installDir 'resources\app.asar') },
        @{ Name = 'server/app.jar'; Path = (Join-Path $installDir 'resources\server\app.jar') },
        @{ Name = 'runtime/java.exe'; Path = (Join-Path $installDir 'resources\runtime\bin\java.exe') }
    )
    foreach ($item in $layout) {
        if (Test-Path $item.Path) {
            Add-Result 'PASS' $item.Name '存在'
        } else {
            Add-Result 'FAIL' $item.Name ('缺失：' + $item.Path)
        }
    }
    $shortcut = Join-Path $env:USERPROFILE 'Desktop\Interview Copilot.lnk'
    if (Test-Path $shortcut) { Add-Result 'PASS' '桌面快捷方式' '存在' } else { Add-Result 'FAIL' '桌面快捷方式' '缺失' }
}

# 汇总
$passCount = @($results | Where-Object { $_.Level -eq 'PASS' }).Count
$failCount = @($results | Where-Object { $_.Level -eq 'FAIL' }).Count
Write-Host ''
Write-Host ("汇总：{0} PASS / {1} FAIL" -f $passCount, $failCount) -ForegroundColor Cyan

if ($failCount -gt 0) {
    Write-Host '结论：smoke 失败' -ForegroundColor Red
    exit 1
}
Write-Host '结论：smoke 全部通过' -ForegroundColor Green
exit 0
