#!/usr/bin/env bash
# IRM 真机插桩测试 — 走 am instrument 直连路径
#
# 为什么不用 ./gradlew connectedDebugAndroidTest：
#   AGP 的 UTP 在每次运行前都会重装 APK（package install-commit），
#   而 MIUI 会在 APK 重装时重置 appops，把 MIUIOP(10021)（后台弹出界面）
#   打回 ignore —— 于是刚设好的权限立刻失效，测试卡在 MIUI 的
#   "启动应用 / 是否允许" 确认弹窗上，且 UTP 内部超时为一年，不会自行失败。
#   （2026-09-13 实测复现 3 次，耗时均 >7 分钟无输出。）
#
#   本脚本改为：预置权限 → 直接 am instrument，完全绕开 UTP 的安装环节。
#   前提：APK 已由 ./gradlew assembleDebug + assembleDebugAndroidTest 产出。
#
# 用法（Git Bash / WSL）：
#   bash scripts/run-instrumented-tests.sh
#
# 用法（PowerShell 5.1，注意分号不是 &&）：
#   见 scripts/run-instrumented-tests.ps1

set -u

ADB="${ADB:-D:/dev/Android/Sdk/platform-tools/adb.exe}"
SERIAL="${ANDROID_SERIAL:-}"
APP_DIR="$(cd "$(dirname "$0")/.." && pwd)"
APP_ID="com.irm.irm.debug"
TEST_APP_ID="com.irm.irm.debug.test"
RUNNER="androidx.test.runner.AndroidJUnitRunner"

adb() {
    if [ -n "$SERIAL" ]; then
        "$ADB" -s "$SERIAL" "$@"
    else
        "$ADB" "$@"
    fi
}

echo "=== IRM 真机插桩测试 ==="
echo "工程目录: $APP_DIR"

# 1) 设备检查
echo
echo "[1/5] 检查设备..."
adb start-server >/dev/null 2>&1
DEVICES="$(adb devices | tail -n +2 | grep -v '^$')"
echo "$DEVICES"
if ! echo "$DEVICES" | grep -q "device$"; then
    echo "未发现在线设备。检查 USB 线材/接口后重试。" >&2
    exit 1
fi

# 2) 编译（若未产出 APK 或源码有改动）
echo
echo "[2/5] 编译 debug APK 与测试 APK..."
export JAVA_HOME="${JAVA_HOME:-D:\dev\jdk17}"
export ANDROID_HOME="${ANDROID_HOME:-D:\dev\Android\Sdk}"
cd "$APP_DIR"
./gradlew assembleDebug assembleDebugAndroidTest --console=plain -q
APP_APK="$APP_DIR/app/build/outputs/apk/debug/app-debug.apk"
TEST_APK="$APP_DIR/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
[ -f "$APP_APK" ] || { echo "缺少 $APP_APK" >&2; exit 1; }
[ -f "$TEST_APK" ] || { echo "缺少 $TEST_APK" >&2; exit 1; }

# 3) 屏幕常亮（否则 Compose/Activity 测试永远等不到 idle）
echo
echo "[3/5] 唤醒屏幕并保持常亮..."
adb shell input keyevent 224 >/dev/null 2>&1
adb shell wm dismiss-keyguard >/dev/null 2>&1
adb shell svc power stayon true >/dev/null 2>&1
adb shell settings put global animator_duration_scale 1.0 >/dev/null 2>&1
adb shell settings put global window_animation_scale 1.0 >/dev/null 2>&1
adb shell settings put global transition_animation_scale 1.0 >/dev/null 2>&1

# 4) 安装 + 放行 MIUI 后台弹出界面
#    顺序很重要：先装 APK，再设 appops —— 反过来会被安装动作冲掉。
echo
echo "[4/5] 安装 APK 并放行 MIUI 后台弹出界面 (MIUIOP 10021)..."
adb install -r -t "$APP_APK" | tail -1
adb install -r -t "$TEST_APK" | tail -1
adb shell appops set "$APP_ID" 10021 allow >/dev/null 2>&1
adb shell appops set "$TEST_APP_ID" 10021 allow >/dev/null 2>&1
echo "    10021 = $(adb shell appops get "$APP_ID" 2>/dev/null | grep 10021 | tr -d '\r')"

# 5) 执行测试
echo
echo "[5/5] 执行全部插桩测试..."
adb shell am force-stop "$APP_ID" >/dev/null 2>&1
OUTPUT="$(timeout 300 adb shell am instrument -w -r "$TEST_APP_ID/$RUNNER" 2>&1)"
echo "$OUTPUT" | tail -20

if echo "$OUTPUT" | grep -q "INSTRUMENTATION_CODE: -1"; then
    echo
    echo "结果: 通过" >&2
    exit 0
else
    echo
    echo "结果: 失败或超时" >&2
    exit 1
fi
