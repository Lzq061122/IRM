# IRM Agent Context（状态快照）

> 状态类信息以 `workorders/registry.json` 为唯一权威；本文件只提供"现在站在哪"的导航。
> 更新：2026-09-14
>
> **新接手请先读 `HANDOFF.md`**，本文件是它的状态补充。

## 工程落点

**唯一真源：`E:\IRM`**（纯 ASCII 路径）。历史上有过 `E:\lzq的文件\IRM`（中文路径，已弃）与 `E:\IRM_ascii`（已删）。
中文路径会导致 Gradle 测试 worker 的 classpath 被 URL 编码 → 全部 `ClassNotFoundException`，已实测确认，**不要搬回中文路径**。

## 环境（已就绪）

| 项 | 值 |
|---|---|
| JDK | `D:\dev\jdk17`（Microsoft OpenJDK 17.0.20.1） |
| Android SDK | `D:\dev\Android\Sdk`（android-35 / build-tools 35.0.0 / platform-tools 37.0.1） |
| Gradle | 8.9（wrapper） |
| Gradle 缓存 | 默认 `C:\Users\Administrator\.gradle`；**不要设 GRADLE_USER_HOME** |
| Gradle 构建缓存 | **已关闭**（`org.gradle.caching=false`）。C 盘默认目录也会间歇性"拒绝访问"（写 `build-cache-1\*.part`），**不要重新打开**。详见 `_shared/lessons-log.md` 2026-09-14 条 |
| **真机（当前可用）** | **小米平板5 `M2105K81AC`（elish），序列号 `2dc04571`，Android 13 / API 33 / arm64-v8a**。连接稳定。 |
| 真机（曾用） | 小米手机 `24031PN0DC`，序列号 `6f587f13`，Android 16 / API 36。USB 线接触不良，已弃用。 |
| AVD | 不可用——`Sdk\emulator` 1.1G 已装，但 `Sdk\system-images\...` 是空壳（仅 `.installer`，1.0K） |
| cmdline-tools | 已复制一份到 `D:\dev\Android\Sdk\cmdline-tools\latest`（原 `D:\dev\Android\cmdline-tools` 保留）；avdmanager 会从 toolsdir 的父目录推 SDK 根，放错位置会导致"inconsistent location" |

构建前需导出（PowerShell 5.1，不支持 `&&`）：
```powershell
$env:JAVA_HOME = "D:\dev\jdk17"
$env:ANDROID_HOME = "D:\dev\Android\Sdk"
.\gradlew.bat :core:domain:test testDebugUnitTest lintDebug assembleDebug
```

## 模块结构

- `:app` — Android 壳与业务（data / feature 包）
- `:core:domain` — 纯 Kotlin JVM：model / policy / ports（`DomainPurityTest` 守纯度）
- `:core:text-processing` — 纯 Kotlin JVM：文本处理（IRM-010/011 已 DONE）
- `:test-fixtures` — 语料与 golden（IRM-004 已 DONE）

## 已完成

- IRM-001 / 002 / 003 / 004 / 010 / 011 全部 DONE。
- 45 个 JVM 单测 + **8 个真机插桩测试**全绿。6 份 ADR 在 `docs/adr/`。

## 进行中：IRM-005（go/no-go 咽喉）

- **已接入 Readium 3.0.0 并编译通过**：`./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest`
  → BUILD SUCCESSFUL；单测 **24 个 0 失败**（较此前 +13 个尖刺统计口径测试）。
- 已产出：真值表（N=64）、高风险合成语料（36 条）、尖刺代码（`app/src/debug/**` 的 spike 包）、
  验收矩阵（`app/src/androidTest/**/Irm005AcceptanceTest.kt`）。
- **未完成：A1~A8 验收数字一个都没有**，根因是**设备离线**；R4 那一轮的 reader-agent 还被 429 限流打断（代码已落盘并复核通过）。
- 判据与执行步骤见 `docs/spikes/IRM-005.md` 与 `HANDOFF.md` 第 3 节。

## 真机测试（重要，读这段再动手）

**不要直接跑 `./gradlew connectedDebugAndroidTest`。** AGP 的 UTP 每次运行前会重装 APK，
而 MIUI 在 APK 重装时会重置 `appops`，把 `MIUIOP(10021)`（后台弹出界面）打回 `ignore`，
于是测试卡在 MIUI 的「启动应用 / 是否允许」确认弹窗上；且 UTP 内部 `am_instrument_timeout`
为**一年**，不会自行失败，表现为**静默挂死**。

正确做法：
```powershell
powershell -ExecutionPolicy Bypass -File E:\IRM\scripts\device-prep.ps1
```
或直接：
```bash
bash scripts/run-instrumented-tests.sh
```
（该脚本 = 编译 → 装 APK → 设 appops → `am instrument`，完全绕开 UTP 安装环节。）

完整根因与排除过程见 `_shared/lessons-log.md` 2026-09-13 条。

## 卡点（决定推进顺序）

1. **IRM-005 是 go/no-go 关口**，设备已就绪、阻塞已解除；未 GO 前 IRM-014 及以后不得声称完成。
2. **IRM-018 词典许可是阻塞项**，未确认前只能用自制测试小词典。

## 立即可开工（依赖已满足）

- **IRM-005** — 代码已就绪，**只等设备上线跑 A1~A8**（唯一动作：`bash scripts/run-instrumented-tests.sh`）
- **IRM-015** 幂等事件记录器（依赖 IRM-002/003 已 DONE）
- **IRM-018** 词典仓库（受制于数据源授权，需用户确认）

## 待清理

- `E:\lzq的文件\IRM` 废弃旧副本**仍物理存在**（已核查无独有内容，`.workbuddy/` 已留档到
  `E:\IRM\.workbuddy\stale-copy-archive-2026-09-14.zip`）。因被 WorkBuddy 当工作区根目录占用，
  删不掉；**把工作区切到 `E:\IRM` 后即可删除**。
