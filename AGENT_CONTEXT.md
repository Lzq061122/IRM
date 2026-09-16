# IRM Agent Context（状态快照）

> 状态类信息以 `workorders/registry.json` 为唯一权威；本文件只提供"现在站在哪"的导航。
> 更新：2026-09-16 10:2x（对齐 registry `2026-09-16T02:05` + git HEAD `0358b3b`。
> 上一版停在 2026-09-14，写着"DONE 7 / AVD 不可用 / 跨块级待拍板"，**三处均已失效**，已改写）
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
| **AVD（当前主力验证通道）** | **`IrmApi35`**（Android 15 / API 35 / x86_64 / google_apis），`emulator-check accel` → **WHPX 可用**。已跑通 `OK (29 tests)`。创建与启动见 `HANDOFF.md` 第 3 节「AVD 第三条路」 |
| 真机（连不上） | 小米平板5 `M2105K81AC`（elish），序列号 `2dc04571`，Android 13 / API 33 / arm64-v8a。**USB 在 Windows 物理层不枚举**（PnP 里连 Android USB 设备都没有）→ 需换线/换 USB 口；只有 IRM-025 非它不可 |
| 真机（已弃用） | 小米手机 `24031PN0DC`，序列号 `6f587f13`，Android 16 / API 36。USB 线接触不良 |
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

- `:app` — Android 壳与业务（`data/*` 与 `feature/*` 包）
- `:core:domain` — 纯 Kotlin JVM：model / policy / ports（`DomainPurityTest` 守纯度）
- `:core:text-processing` — 纯 Kotlin JVM：extraction（IRM-009）/ segment + tokenize（IRM-010）/ lemma（IRM-011）
- `:test-fixtures` — 语料与 golden（IRM-004）

## 已完成

**DONE 11 项**：IRM-001 / 002 / 003 / 004 / **005（CONDITIONAL GO）** / 006 / 009 / 010 / 011 / 012 / 015。
**当前 DONE 11 / IN_PROGRESS 1（013）/ PENDING 1（007）/ BLOCKED 12。**

- **全模块 JVM 单测 158 用例 / 28 类 / 0 失败**（debug 口径；含 release 变体为 193 / 33）。
  实测时间 2026-09-16 02:04:20，`--rerun` 全量重跑。
  明细：`core:domain` 46 / `core:text-processing` 26 / `test-fixtures` 5 / `app(debug)` 81。
- **设备插桩门禁最新 `OK (29 tests)` / 145.98s**（AVD `emulator-5554`，= IRM-009 存量 20 + IRM-012 新增 9）。
  历史：13（IRM-005）→ 18（+IRM-006）→ 20（+IRM-009）→ 29（+IRM-012）。
- **9 份 ADR** 在 `docs/adr/`（ADR-0001 ～ 0009）。
- 对外汇报稿：`docs/reports/IRM-项目进度汇报-2026-09-14.md`（自包含，可直接转发给外部评审 AI，
  但**停在 09-14**，引用前需先对 registry）。

## IRM-005 已结案（go/no-go 咽喉已过）

2026-09-14 真机矩阵两轮跑完，判定 **CONDITIONAL GO**，采用方案 A（装饰点击法，**不 fork Readium**）。
完整结论见 `docs/spikes/IRM-005.md` 第 8 节；给 IRM-014 的 7 条硬约束见 8.5。

- 基线 A1 **64/64 = 100.00%**；合成高风险 **30/32 = 93.75%**（唯一失败类别 softHyphen 2/4）；
  跨块级越界控制组 **4/4 被误匹配**（Readium 的 `Locator.Text` 跨 `<p>` 拼文本）。
- 严格读法（合成表也须 ≥98%）应为 NO-GO；两种读法都写在派单书 8.4，**改判不需重跑**。
- 仍未取到证据：**A5**（链接不破坏，需先修标定）、**A7 内存增量**。均需设备。
- **跨块级词边界已由 ADR-0009 拍板**（块间留 +1 分隔符空隙，块边界 = 硬词边界）——
  IRM-013 只需沿用，**不要再重新讨论**。

## 设备测试（重要，读这段再动手）

### 真机（MIUI）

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

### AVD（当前实际在用的）

模拟器上**没有** MIUI 的 `MIUIOP(10021)` 拦截，`device-guide.md` 那一整套插桩前置
（appops / 屏幕常亮 / 动画缩放）**全部不需要**；既有 `scripts/run-instrumented-tests.sh` 可直接复用
（appops 那条会静默失败，无副作用）。

- 启动：`"D:/dev/Android/Sdk/emulator/emulator.exe" -avd IrmApi35 -no-audio -no-boot-anim -no-snapshot-save`
- ⚠️ **必须用 `run_in_background` 的常驻方式**，`nohup ... &` 会被连带杀掉（本机 Bash 工具在调用结束时回收子进程）。
- `config.ini` 三处必改（否则跑 Compose 插桩太慢）：`hw.ramSize=4096M`、`disk.dataPartition.size=4096M`、`hw.gpu.enabled=yes`。

完整根因与排除过程见 `_shared/lessons-log.md` 2026-09-13 条。

## 卡点（决定推进顺序）

1. **IRM-013 在途** —— 当前最高杠杆。派单书 `docs/qa/IRM-013/dev-workorder.md` 已落盘（三切片：S1 匹配内核 /
   S2 章节缓存 / S3 落库与端到端），**代码尚未产出**。013 一动即解锁 `014 → 016 → 017`。
2. **IRM-018 词典数据源许可未确认** —— 唯一实质性外部阻塞（需产品/法务拍板），
   未确认前只能用自制测试小词典；连带锁死 IRM-019 及下游 020/021/022/023/024。
3. **真机 USB 物理层不枚举** —— 只影响点名必须真机的 IRM-025 与 A5/A7 补测，**不再作为停工理由**。

## 立即可开工（依赖已满足）

| 派单 | 内容 | 建议 |
|---|---|---|
| **IRM-013** | Vocabulary Matching and Chapter Cache（`domain/vocabulary`、`core/text-processing/match`、`data/occurrence`） | **在途**，按派单书三切片推进 |
| **IRM-007** | Reader Shell, TOC and Preferences（`feature/reader`、`reader-readium/navigator`、`data/preferences`） | 无阻塞，可与 013 并行（独占区不重叠） |

## 待收口

- **IRM-015 的真 Room 缺口**：规格要求 concurrency 与 rollback，现有测试用 **Fake 存储**，
  只能证明编排语义、证明不了存储契约（`dedupe_key` 唯一索引 ABORT、事务回滚）。AVD 现已可用，可补 androidTest。
- **IRM-005 的 A5 / A7**：补测前先修 complex-markup 的标定流程（该轮残差 `meanCssPx=15.67`，其余三本 ≤0.65）。
- **`docs/reports/IRM-项目进度汇报-2026-09-14.md` 已过期**（停在 09-14，DONE 7），对外转发前需重出。
- ~~**测试布局**~~ → **2026-09-14 晚已收口**：尖刺单测已移入 `app/src/testDebug/`。
