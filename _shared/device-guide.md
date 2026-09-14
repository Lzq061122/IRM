<!-- PROMPT META
Name: IRM Device & Instrumented Test Guide
Version: 1.1
Author Role: IRM Project Governance Maintainer
Model: WorkBuddy
Created: 2026-09-13
Updated: 2026-09-14
Target: All IRM Agents
Scope: IRM / 真机测试
-->

<!-- CHANGE LOG (newest first, keep last 3)
v1.1 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=补"从 Git Bash 跑的三条硬前置"（PATH/JAVA_HOME/ANDROID_SERIAL）、timeout 改 900、脚本自身的三项自检
v1.0 2026-09-13 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=首版：固化 2026-09-13 排查结论——MIUI MIUIOP(10021) 与 UTP 重装冲突导致静默挂死
-->

# IRM 真机与插桩测试指南

> **所有需要在真机上跑插桩测试的 Agent，动手前必须读完本文件。**
> 完整排查过程见 `_shared/lessons-log.md` 2026-09-13 条。

---

## 一、当前设备

| 项 | 值 |
|---|---|
| 型号 | 小米平板5 `M2105K81AC`（elish） |
| 序列号 | `2dc04571` |
| 系统 | Android 13 / API 33 / arm64-v8a |
| 连接 | 稳定（8/8 采样全 `device`） |
| 已弃用 | 小米手机 `6f587f13`（API 36）——USB 线接触不良，device/offline 抖动 |

工程真源：`E:\IRM`。构建前需 `JAVA_HOME='D:\dev\jdk17'`、`ANDROID_HOME='D:\dev\Android\Sdk'`。

---

## 二、头号禁令：不要直接跑 `connectedDebugAndroidTest`

`./gradlew connectedDebugAndroidTest` 在本环境**必然静默挂死**（实测 3 次，均 >7 分钟无输出）。

**原因链**：
1. AGP 的 UTP 在每次运行前都会**重装 APK**（`package install-commit`）。
2. MIUI 在 APK 重装时会**重置 appops**，把 `MIUIOP(10021)`（后台弹出界面）打回 `ignore`。
3. 于是 MIUI 弹出需人工点击的对话框：
   > 启动应用 — IRM 想要打开 `com.irm.irm.debug.test`，是否允许？【拒绝】【允许】
4. 测试卡在该弹窗上。而 UTP 的 `am_instrument_timeout` 是**一年**，不会自行失败。

**正确路径**（已封装，直接用）：

```bash
bash scripts/run-instrumented-tests.sh
```

该脚本 = 编译 → 装 APK → 设 appops → `adb shell am instrument`，**完全绕开 UTP 安装环节**。
只做设备预置：`powershell -ExecutionPolicy Bypass -File E:\IRM\scripts\device-prep.ps1`

### 从 Git Bash 跑时的三条硬前置（2026-09-14 实测补）

```bash
export PATH="/usr/bin:/bin:$PATH"     # 本机 bash 的 PATH 是坏的，不补缺 dirname/coreutils
export JAVA_HOME='D:\dev\jdk17'
export ANDROID_HOME='D:\dev\Android\Sdk'
export ANDROID_SERIAL=2dc04571
bash /e/IRM/scripts/run-instrumented-tests.sh
```

- **不要**用 `powershell -File scripts\device-prep.ps1` 代替脚本本身：它只设权限、**不装 APK**，
  而 appops 会被安装动作重置（顺序必须是"先装后设"）。脚本内部已按正确顺序做。
- `am instrument` 的墙钟上限默认 **900s**（`TIMEOUT_SECS=…` 可覆盖）。IRM-005 矩阵实测 145s，
  加前序存量用例会贴边，别用 300。
- 脚本**自身**会检查：构建退出码 / `adb install` 是否真的 Success / 结论行是 `OK (` 还是 `FAILURES!!!`。
  若它报"无法判定"，那是**真的没判定出来**，不许当通过（详见 `reusable-knowledge.md` 4.3）。

---

## 三、三条强制前置（缺一必挂）

| # | 前置 | 命令 | 缺了会怎样 |
|---|---|---|---|
| 1 | 放行 MIUI 后台弹出界面 | `adb shell appops set com.irm.irm.debug 10021 allow` | 卡在确认弹窗；logcat 出现 `MIUILOG- Permission Denied Activity ... tuid` |
| 2 | 屏幕常亮 + 唤醒 | `adb shell svc power stayon true`<br>`adb shell input keyevent 224` | Compose/Activity 测试永远等不到 idle |
| 3 | 动画缩放归位 | 三项 `settings put global <k> 1.0` | 部分 MIUI 上 `animator_duration_scale` 为 `null`，idle 判定失效 |

> **顺序很重要**：先装 APK，再设 appops。反过来会被安装动作冲掉。
> **每次重装 APK 后必须重设 10021。**

另外：**给测试命令加超时**。UTP 超时是一年，无人值守时会静默挂死到天荒地老。

---

## 四、卡住了怎么诊断（按此顺序）

```bash
# 1) 顶层 Activity 是不是 MIUI 确认弹窗？
adb shell dumpsys activity activities | grep topResumedActivity
#    若 = com.miui.securitycenter/...ConfirmStartActivity → 命中本坑

# 2) 权限在不在？
adb shell appops get com.irm.irm.debug | grep 10021
#    若是 ignore → 重设 allow

# 3) 屏幕醒着吗？
adb shell dumpsys power | grep mWakefulness
#    若是 Asleep → keyevent 224 + svc power stayon true
```

无 root 时抓不到线程栈，改用**日志插桩二分法**（见 lessons-log 2026-09-13）：
先跑一个纯 JVM 断言的测试（不涉及 Activity）—— 若它秒过，说明 Instrumentation 通道正常，问题在 Activity 启动层，与 Compose/Espresso 无关。

---

## 五、验收证据的合格标准

- 结论必须带**可复现的数字**：`OK (N tests)` / `Time: X s` / 设备型号 / API 级别。
- **两次连续运行结果一致**才算通过（防偶发）。
- 只写"测试通过"没有数字，视为未验证。
