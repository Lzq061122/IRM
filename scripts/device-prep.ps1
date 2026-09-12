# IRM 真机插桩测试 — 设备预置脚本
#
# 用途：在 MIUI（及其他国产 ROM）真机上跑 connectedDebugAndroidTest 之前，
#       先执行本脚本，否则测试会静默永久挂起。
#
# 用法（PowerShell 5.1，注意用分号分隔，不支持 &&）：
#   powershell -ExecutionPolicy Bypass -File E:\IRM\scripts\device-prep.ps1
#   powershell -ExecutionPolicy Bypass -File E:\IRM\scripts\device-prep.ps1 -Serial 2dc04571

param(
    [string]$Serial = "",
    [string]$Adb    = "D:\dev\Android\Sdk\platform-tools\adb.exe",
    [string]$AppId  = "com.irm.irm.debug"
)

$ErrorActionPreference = "Continue"

function Invoke-Adb {
    param([string[]]$AdbArgs)
    if ($Serial -ne "") {
        & $Adb -s $Serial @AdbArgs
    } else {
        & $Adb @AdbArgs
    }
}

Write-Host "=== IRM 真机测试设备预置 ===" -ForegroundColor Cyan

# 0) 确认设备在线
$devices = & $Adb devices
Write-Host "`n[0/5] 当前设备："
$devices | ForEach-Object { Write-Host "    $_" }

if (-not ($devices -match "\sdevice$")) {
    Write-Host "`n未发现在线设备。请检查 USB 连接（线材/接口），重插后重试。" -ForegroundColor Red
    exit 1
}

# 1) 唤醒屏幕并保持常亮
#    原因：屏幕休眠时 Compose/Activity 测试永远等不到 idle；
#    且 UTP 的 am_instrument_timeout 默认是一年，不会自行失败 → 静默挂死。
Write-Host "`n[1/5] 唤醒屏幕并保持常亮..."
Invoke-Adb @("shell", "input", "keyevent", "224") | Out-Null
Invoke-Adb @("shell", "wm", "dismiss-keyguard") | Out-Null
Invoke-Adb @("shell", "svc", "power", "stayon", "true") | Out-Null
$wake = Invoke-Adb @("shell", "dumpsys", "power")
$wakeState = ($wake | Select-String "mWakefulness=").ToString().Trim()
Write-Host "    $wakeState"

# 2) 归还动画缩放
#    原因：部分 MIUI 上 animator_duration_scale 为 null，Compose 测试的
#    idle 判定会失效。app 侧同时开启 testOptions { animationsDisabled = true }。
Write-Host "`n[2/5] 设置动画缩放为 1.0..."
foreach ($k in @("window_animation_scale", "transition_animation_scale", "animator_duration_scale")) {
    Invoke-Adb @("shell", "settings", "put", "global", $k, "1.0") | Out-Null
    $v = Invoke-Adb @("shell", "settings", "get", "global", $k)
    Write-Host "    $k = $v"
}

# 3) 关键项：放行 MIUI 后台弹出界面（MIUIOP 10021）
#    原因：该项默认 ignore 时，MIUI 会弹出一个需要人工点击的
#    "启动应用 / IRM 想要打开 com.irm.irm.debug.test，是否允许？" 对话框
#    （顶层 Activity = com.miui.securitycenter/...ConfirmStartActivity），
#    测试就卡在这个弹窗上等用户点击，永远不会自己继续。
#    若此前从未授权，还会看到 logcat：
#      ActivityStarterImpl: MIUILOG- Permission Denied Activity ... tuid : <test-uid>
#    !!! 重要：每次重新安装 APK 后 appops 会被重置，必须重新执行本步 !!!
Write-Host "`n[3/5] 放行 MIUI 后台弹出界面 (MIUIOP 10021)..."
Invoke-Adb @("shell", "appops", "set", $AppId, "10021", "allow") | Out-Null
Invoke-Adb @("shell", "appops", "set", "$AppId.test", "10021", "allow") 2>$null | Out-Null
$op = Invoke-Adb @("shell", "appops", "get", $AppId)
$opLine = ($op | Select-String "10021").ToString().Trim()
Write-Host "    $opLine"
if ($opLine -notmatch "allow") {
    Write-Host "    [警告] 10021 未生效，测试会卡在 MIUI 确认弹窗上。" -ForegroundColor Yellow
}

# 4) 确认 adb server 可用（UTP 依赖它发现设备）
Write-Host "`n[4/5] 启动 adb server..."
Invoke-Adb @("start-server") | Out-Null
Write-Host "    ok"

# 5) 给出后续命令
Write-Host "`n[5/5] 预置完成。执行测试：" -ForegroundColor Green
Write-Host "    cd E:\IRM"
Write-Host "    `$env:JAVA_HOME='D:\dev\jdk17'"
Write-Host "    `$env:ANDROID_HOME='D:\dev\Android\Sdk'"
$serialArg = if ($Serial -ne "") { "`$env:ANDROID_SERIAL='$Serial'" } else { "# (单设备可省略 ANDROID_SERIAL)" }
Write-Host "    $serialArg"
Write-Host "    .\gradlew connectedDebugAndroidTest --console=plain"
Write-Host "`n提示：务必给命令加超时或留意是否卡住；UTP 内部超时是一年。"
