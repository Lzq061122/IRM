# IRM Agent Context（状态快照）

> 状态类信息以 `workorders/registry.json` 为唯一权威；本文件只提供"现在站在哪"的导航。
> 更新：2026-09-14 12:05（对齐 registry。上一版停在"IRM-005 进行中 / 45 个单测 / 8 个插桩"，已过期）
>
> **新接手请先读 `HANDOFF.md`**，本文件是它的状态补充。

## 工程落点

**唯一真源：`E:\IRM`**（纯 ASCII 路径）。历史上有过 `E:\lzq的文件\IRM`（中文路径，**已于 2026-09-14 删除进回收站**）与 `E:\IRM_ascii`（已删）。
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
.\gradlew.bat :core:domain:test :core:text-processing:test :test-fixtures:test :app:testDebugUnitTest lintDebug assembleDebug
```

> ⚠️ **不要用聚合任务 `gradlew test` / `check`** —— 会在 `:app:compileReleaseUnitTestKotlin` 编译失败
> （IRM-005 的单测引用了 debug source set 的类型）。见 `HANDOFF.md` 第 4 节坑 17。

## 模块结构

- `:app` — Android 壳与业务（data / feature 包）
- `:core:domain` — 纯 Kotlin JVM：model / policy / ports（`DomainPurityTest` 守纯度）
- `:core:text-processing` — 纯 Kotlin JVM：断句 / 分词 / 归一化 / 词形还原（IRM-010/011 已 DONE）
- `:test-fixtures` — 语料与 golden（IRM-004 已 DONE）

## 已完成

- **IRM-001 / 002 / 003 / 004 / 005（CONDITIONAL GO）/ 010 / 011 共 7 项 DONE。**
- **全工程 80 个 JVM 单测（16 个测试类，0 失败）**：`core:domain` 42 / `app` 24 / `core:text-processing` 9 / `test-fixtures` 5。
- **13 个真机插桩测试全绿**（`OK (13 tests)`；145.319s / 144.784s 两轮可复现）。
- **7 份 ADR** 在 `docs/adr/`（ADR-0001 ～ 0007）。
- 对外汇报稿：`docs/reports/IRM-项目进度汇报-2026-09-14.md`（自包含，可直接转发给外部评审 AI）。

## IRM-005 已结案（go/no-go 咽喉已过）

2026-09-14 真机矩阵两轮跑完，判定 **CONDITIONAL GO**，采用方案 A（装饰点击法，**不 fork Readium**）。
完整结论见 `docs/spikes/IRM-005.md` 第 8 节；给 IRM-014 的 7 条硬约束见 8.5。

- 基线 A1 **64/64 = 100.00%**；合成高风险 **30/32 = 93.75%**（唯一失败类别 softHyphen 2/4）；
  跨块级越界控制组 **4/4 被误匹配**（Readium 的 `Locator.Text` 跨 `<p>` 拼文本）。
- 严格读法（合成表也须 ≥98%）应为 NO-GO；两种读法都写在派单书 8.4，**改判不需重跑**。
- 仍未取到证据：**A5**（链接不破坏，需先修标定）、**A7 内存增量**。均需设备。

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

1. **IRM-018 词典数据源许可未确认** —— 唯一实质性外部阻塞（需产品/法务拍板），未确认前只能用自制测试小词典。
2. **跨块级词边界待规格层面拍板**（归属 IRM-009）—— 不拍板，IRM-013 的词匹配会把读者没看过的"词"计入证据。
3. **IRM-006 是 Phase 1 入口** —— IRM-007 / 008 / 009 都等它。

## 立即可开工（依赖已满足，均不需要设备）

| 派单 | 内容 | 建议 |
|---|---|---|
| **IRM-006** | Atomic EPUB Import and Bookshelf（`feature/library`、`data/publication`、`reader-readium/import`） | **优先**，Phase 1 入口 |
| **IRM-015** | Idempotent Learning Event Recorder（`domain/events`、`data/events`） | 纯 Kotlin + Room，与 IRM-006 无文件重叠，可**并行** |

## 待收口

- **测试布局**：IRM-005 的两个 JVM 单测在 `app/src/test/` 却引用 `app/src/debug/` 的尖刺类型
  → 裸 `gradlew test` 编译失败。建议随 IRM-006 一起把 spike 单测沉到 `app/src/testDebug/`。
  **不影响任何交付物**，但会让"门禁跑到哪"含糊。详见 `_shared/lessons-log.md` 2026-09-14 条。
- **对外汇报稿**：`docs/reports/IRM-项目进度汇报-2026-09-14.md` 与本次文档同步**同批未提交**，
  下次提交时一并带上（`HANDOFF.md` 第 7 节已记录）。
