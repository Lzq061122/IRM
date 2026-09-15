# IRM 一键验证脚本（Windows PowerShell 5.1）
# 用法： .\scripts\verify.ps1
# 说明：PowerShell 5.1 不支持 && ，这里逐条执行并在失败时立即退出。

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# Codex 等 Windows 桌面沙箱可能让 JDK 的 NIO Selector 无法在默认 TEMP 下
# 创建内部 AF_UNIX socket，表现为 "Unable to establish loopback connection"。
# 使用短临时路径可规避 Windows socket path / AppContainer 限制；仅在本脚本
# 进程及子进程内生效，并在结束时恢复原值。
$taskTempDir = Join-Path $env:SystemDrive "jtmp"
$taskPreviousTemp = $env:TEMP
$taskPreviousTmp = $env:TMP
New-Item -ItemType Directory -Path $taskTempDir -Force | Out-Null

function Invoke-Step($name, $command) {
    Write-Host "==> $name" -ForegroundColor Cyan
    & cmd /c "$command"
    if ($LASTEXITCODE -ne 0) {
        Write-Host "FAILED: $name (exit=$LASTEXITCODE)" -ForegroundColor Red
        exit $LASTEXITCODE
    }
}

if (-not $env:JAVA_HOME) {
    Write-Host "WARN: JAVA_HOME 未设置；请确保已安装 JDK 17。" -ForegroundColor Yellow
}

try {
    $env:TEMP = $taskTempDir
    $env:TMP = $taskTempDir

    # 覆盖所有 JVM 模块。2026-09-15 前这里只有 :core:domain:test 与 :app，
    # :core:text-processing（26 例）与 :test-fixtures（5 例）长期在门禁之外
    # ——"verify.ps1 全绿" ≠ "全工程绿"。
    Invoke-Step "domain unit tests (IRM-002)" "gradlew.bat :core:domain:test"
    Invoke-Step "text-processing unit tests (IRM-009/010/011)" "gradlew.bat :core:text-processing:test"
    Invoke-Step "test-fixtures integrity (IRM-004)" "gradlew.bat :test-fixtures:test"
    # 只跑 debug 变体：release 变体看不到 src/debug 的尖刺类型（坑 17）。
    Invoke-Step "app unit tests" "gradlew.bat :app:testDebugUnitTest"
    Invoke-Step "lint" "gradlew.bat lintDebug"
    Invoke-Step "assemble debug" "gradlew.bat assembleDebug"

    Write-Host "ALL GREEN" -ForegroundColor Green
}
finally {
    if ($null -eq $taskPreviousTemp) { Remove-Item Env:TEMP -ErrorAction SilentlyContinue }
    else { $env:TEMP = $taskPreviousTemp }

    if ($null -eq $taskPreviousTmp) { Remove-Item Env:TMP -ErrorAction SilentlyContinue }
    else { $env:TMP = $taskPreviousTmp }
}
