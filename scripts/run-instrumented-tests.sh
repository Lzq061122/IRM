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
# 单次 instrument 的墙钟上限（秒）。默认 900：
#   UTP 的 am_instrument_timeout 是**一年**，不加超时会静默挂死；
#   但 300 对 IRM-005 的 A1~A8 矩阵（4 本语料逐词点击）又太紧，会被误判成失败。
TIMEOUT_SECS="${TIMEOUT_SECS:-900}"

# adb.exe 是 **Windows 原生程序**：必须喂 Windows 路径。
# 实测（2026-09-14）：在 Git Bash 下 `adb install /e/IRM/xxx.apk` 会打印
#   "Performing Streamed Install"
# 然后**静默什么都不做**（不报 Success 也不报错）—— 测试 APK 根本没装，
# 后续 am instrument necessarily 失败。必须转成 E:\IRM\xxx.apk。
# 注意 `timeout` 是外部程序，**不能执行 shell 函数**，所以调 adb 一律用 "$ADB" 实体路径。
WINPATH() {
    if command -v cygpath >/dev/null 2>&1; then
        cygpath -w "$1"
    else
        printf '%s' "$1" | sed -e 's|^/\([a-zA-Z]\)/|\1:/|' -e 's|/|\\|g'
    fi
}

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
GRADLE_RC=$?
# 必须查编译退出码：否则编译失败时旧的 APK 还在，脚本会**装上一个陈旧 APK 并跑测试**，
# 得出的结论属于上一版代码 —— 比不跑更危险。
if [ "$GRADLE_RC" != "0" ]; then
    echo "编译失败（gradlew exit=$GRADLE_RC），终止：不拿陈旧 APK 冒充本轮结果。" >&2
    exit 1
fi
APP_APK="$APP_DIR/app/build/outputs/apk/debug/app-debug.apk"
TEST_APK="$APP_DIR/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
[ -f "$APP_APK" ] || { echo "缺少 $APP_APK" >&2; exit 1; }
[ -f "$TEST_APK" ] || { echo "缺少 $TEST_APK" >&2; exit 1; }
echo "    app-debug.apk            $(stat -c '%y  %s bytes' "$APP_APK")"
echo "    app-debug-androidTest.apk $(stat -c '%y  %s bytes' "$TEST_APK")"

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
APP_APK_WIN="$(WINPATH "$APP_APK")"
TEST_APK_WIN="$(WINPATH "$TEST_APK")"
echo "    app  = $APP_APK_WIN"
echo "    test = $TEST_APK_WIN"
INSTALL_APP="$(adb install -r -t "$APP_APK_WIN" 2>&1 | tail -1)"
INSTALL_TEST="$(adb install -r -t "$TEST_APK_WIN" 2>&1 | tail -1)"
echo "    install app  -> $INSTALL_APP"
echo "    install test -> $INSTALL_TEST"
case "$INSTALL_APP$INSTALL_TEST" in
    *Success*) ;;
    *) echo "APK 安装失败，终止（不装成功就设 appops 是白费）" >&2; exit 1 ;;
esac
adb shell appops set "$APP_ID" 10021 allow >/dev/null 2>&1
adb shell appops set "$TEST_APP_ID" 10021 allow >/dev/null 2>&1
echo "    10021 = $(adb shell appops get "$APP_ID" 2>/dev/null | grep 10021 | tr -d '\r')"

# 5) 执行测试
echo
echo "[5/5] 执行全部插桩测试（超时 ${TIMEOUT_SECS}s）..."
adb shell am force-stop "$APP_ID" >/dev/null 2>&1
if [ -n "$SERIAL" ]; then
    OUTPUT="$(timeout "$TIMEOUT_SECS" "$ADB" -s "$SERIAL" shell am instrument -w -r "$TEST_APP_ID/$RUNNER" 2>&1)"
else
    OUTPUT="$(timeout "$TIMEOUT_SECS" "$ADB" shell am instrument -w -r "$TEST_APP_ID/$RUNNER" 2>&1)"
fi
RC=$?
echo "$OUTPUT" | tail -40
echo "    ---- 摘要 ----"
echo "    $(echo "$OUTPUT" | grep -E '^OK \(|^Tests run:' | tail -2 | tr '\n' ' ')"

# ⚠️ 判成功**不能**看 "INSTRUMENTATION_CODE: -1"：
#   只要 instrumentation 正常跑完（哪怕用例全 FAIL）它就是 -1。
#   2026-09-14 首轮真机矩阵的 5 个 FAILURES 就是这样被旧版脚本报成"通过"的。
#   必须看 am instrument 自己的结论行：成功是 "OK (N tests)"，失败是 "FAILURES!!!"。
if [ "$RC" = "124" ]; then
    echo "结果: 超时（>${TIMEOUT_SECS}s）—— 判定失败，不是通过" >&2
    exit 1
fi
if echo "$OUTPUT" | grep -q "FAILURES!!!\|INSTRUMENTATION_FAILED\|INSTRUMENTATION_ABORTED"; then
    echo "结果: 失败（$(echo "$OUTPUT" | grep -E '^Tests run:' | tail -1 | tr -d '\r')）" >&2
    exit 1
fi
if echo "$OUTPUT" | grep -qE "^OK \("; then
    echo "结果: 通过 $(echo "$OUTPUT" | grep -E '^OK \(' | tail -1 | tr -d '\r')"
    exit 0
fi
echo "结果: 无法判定 —— 输出里既没有 'OK (' 也没有 'FAILURES!!!'，可能中途被杀。不许当通过。" >&2
exit 1
