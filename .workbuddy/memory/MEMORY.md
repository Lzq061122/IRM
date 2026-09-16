# IRM 项目长期记忆

## 项目定位
Android-first、本地优先的英文 EPUB 阅读器，从真实阅读行为积累**可解释**词汇证据。不是 AI 阅读器，不是背词软件。规格基线：`Immersive Reading Mentor（IRM）— Implementation Specification v0.1.md`。开发按 IRM-001～025 派单推进，Phase 0 = 001~005。

## 工程落点（唯一真源）
- **`E:\IRM`**（纯 ASCII 路径，已 git 化，唯一真源）。`E:\lzq的文件\IRM`（中文路径副本）与 `E:\IRM_ascii` **均已删除**；中文路径那份原本停在 09-10、缺 `text-processing` 与 `test-fixtures` 两个模块，**2026-09-14 经用户确认已进回收站**（删除前复核：零独有源码）。`E:\lzq的文件\` 下现存 `大学` / `学习cpp`。
- 治理四件套在真源根目录：`AGENTS.md` / `WORKFLOW.md` / `AGENT_CONTEXT.md` / `HANDOFF.md`；复盘台账 `_shared/lessons-log.md`。
- **派单状态唯一权威 = `workorders/registry.json`**，优先于任何文档题头与会话记忆（2026-09-12 建立）。

## 工程约定
- 技术栈：Kotlin + Compose + Readium Kotlin Toolkit + Room；minSdk 23 / target 35 / JDK 17 / Gradle 8.9；依赖只在 `gradle/libs.versions.toml` 锁版本。
- 模块四个：`:app`（Android）、`:core:domain`、`:core:text-processing`、`:test-fixtures`，后三个是纯 Kotlin JVM。domain **禁止**引用 android/androidx/readium/com.irm.irm，由 `DomainPurityTest` 强制。
- 依赖方向：UI → domain ports；data/reader-readium/text-processing → domain 抽象。LearnerModel 与 InterventionEngine 不互相调用。
- 时间统一 UTC epoch ms（`IrmInstant`），时钟注入（`Clock`），禁止在接口内部取当前时间。ID 用 value class，occurrence/token ID 由内容 hash + 位置 + 词形派生（确定性）。

## 语义铁律（不要违反）
- `TextOccurrence`（文本事实）≠ `ENCOUNTER_CONFIRMED`（行为近似）。预处理/预加载/快速翻页不产生 encounter。
- `UNOBSERVED` = `score == null && confidence == 0`，**绝不能**写成 score = 0；UI 文案只能说"未观察到"，不能说"不认识"。
- 稳定位置用 href + text context；`LocatorHash` 不含 progression（否则改字号会重复计分）。
- 未查词只是封顶的弱证据；lookup 表示"本次需要帮助"，不是"不会"。
- 任何算法/阈值变化都需要新版本号，不得静默改写历史事件的解释。

## 本机环境
- JDK 17 → `D:\dev\jdk17`（JAVA_HOME 已设）；Android SDK → `D:\dev\Android\Sdk`（ANDROID_HOME 已设，含 android-35 / build-tools 35.0.0 / platform-tools）；已装 Android Studio。
- 环境变量：PowerShell 5.1（不支持 `&&`）；构建时显式 `export JAVA_HOME='D:\dev\jdk17'`。**不要设 GRADLE_USER_HOME**，D 盘缓存目录会"拒绝访问"，用默认 `C:\Users\Administrator\.gradle`。
- 已实测：**中文工程路径会导致 Gradle 测试 worker 报 ClassNotFoundException**（classpath URL 编码），必须用纯 ASCII 路径构建。`gradle.properties` 里的 `android.overridePathCheck=true` 只是为了绕过 AGP 的路径拒绝，不解决该问题。
- 三个源：dl.google.com、plugins.gradle.org、repo1.maven.org 可达；developer.android.com 被拦。curl 下载大文件用 `--http1.1 -C -` 续传。
- **设备（2026-09-16 口径）**：**AVD `IrmApi35`（API 35 / x86_64 / google_apis）是当前主力验证通道** —— WHPX 可用、无 MIUI 拦截、插桩前置全免，`scripts/run-instrumented-tests.sh` 可直接复用（启动须 `run_in_background` 常驻，`nohup ... &` 会被回收连带杀掉）。真机小米平板5 `M2105K81AC`（elish / `2dc04571` / Android 13 / API 33 / arm64-v8a）**USB 在 Windows 物理层不枚举**（需换线/换 USB 口），只有点名必须真机的 IRM-025 非它不可。曾用小米手机 `6f587f13` 因线材接触不良弃用。

## 真机插桩测试铁律（MIUI 专属，违反必静默挂死）
- **不要直接跑 `./gradlew connectedDebugAndroidTest`。** UTP 运行前重装 APK → MIUI 重置 appops → `MIUIOP(10021)` 打回 `ignore` → 测试卡在 MIUI 的「启动应用 / 是否允许」弹窗上；UTP 的 `am_instrument_timeout` 是**一年**，不会自行失败。
- 正确路径：`bash scripts/run-instrumented-tests.sh`（编译→装 APK→设 appops→`am instrument`，绕开 UTP 安装）。或先跑 `scripts/device-prep.ps1`。
- **从 Git Bash 跑必须先** `export PATH="/usr/bin:/bin:$PATH"`（本机 bash 的 PATH 是坏的，缺 `dirname` 等 coreutils），并显式 export `JAVA_HOME` / `ANDROID_HOME` / `ANDROID_SERIAL`。
- 三条必备前置：① `appops set com.irm.irm.debug 10021 allow`（**每次重装 APK 后需重设**）；② 屏幕常亮 `svc power stayon true` + `input keyevent 224`，且三项动画缩放归 1.0（部分 MIUI 上 `animator_duration_scale` 为 `null`）；③ 给测试命令加超时（脚本默认 `TIMEOUT_SECS=900`），否则无人值守会静默挂死。跑完息屏：`svc power stayon false` + `input keyevent 223`。
- 诊断入口：卡住时先看 `dumpsys activity activities | grep topResumedActivity`（若是 `com.miui.securitycenter/...ConfirmStartActivity` 即为该坑）与 `appops get <pkg> | grep 10021`。

### 脚本层三个"让结果说谎"的坑（2026-09-14 已全部修掉）
- **POSIX 路径喂 Windows 原生 `adb.exe` → 静默不装**：只印 `Performing Streamed Install`，不报 Success 也不报错。必须 `cygpath -w` 转盘符路径，并检查输出含 `Success`。
- **不查 `gradlew` 退出码 → 编译失败时拿陈旧 APK 跑测试**，结论属于上一版代码。已改为非 0 直接终止 + 打印 APK mtime/size 留痕。
- **`INSTRUMENTATION_CODE: -1` 不是成功标志**（用例全挂也是 -1）。必须解析 `OK (N tests)` / `FAILURES!!!`；两者都不匹配时报"无法判定"，不许当通过。
- **设备离线先查物理层**：平板未插时 Windows PnP 里连 Android USB 设备都不会枚举（非驱动/授权问题）。

## 版本锁（catalog）
- AGP 8.7.3 / Kotlin 2.0.21 / Gradle 8.9 / Compose BOM 2024.12.01 / minSdk 23 / compileSdk+targetSdk 35 / buildTools 35.0.0。
- 图标用 `material-icons-extended`（core 只有 49 个图标，没有"书"类）。

## 进度台账（2026-09-16 核对 registry，HEAD `0358b3b`）
- **DONE 11**：001 / 002 / 003 / 004 / **005（CONDITIONAL GO）** / 006 / 009 / 010 / 011 / 012 / 015。
  **IN_PROGRESS 1**：**013**（派单书 `docs/qa/IRM-013/dev-workorder.md` 已落盘，三切片代码未产出 —— 当前最高杠杆）。
  **PENDING 1**：007（无阻塞，可与 013 并行）。**BLOCKED 12**：008 / 014 / 016 / 017 / 018 / 019 / 020 / 021 / 022 / 023 / 024 / 025。
- **关键路径**：013 → 014 → 016 → 017 → 019/020 → 021/022 → 023 → 024 → 025。
  两条外部阻塞：① 词典数据源许可未确认（018/019）；② 真机 USB 物理层不枚举（025 必须真机）。
- 门禁现状（2026-09-16 02:04 `--rerun` 全量重跑）：全模块 JVM **158 用例 / 28 类 / 0 失败**
  （debug 口径；含 release 变体 193 / 33）；设备插桩最新 **`OK (29 tests)` / 145.98s**（AVD）。
  ⚠️ 判"绿"看 `build/test-results/**/TEST-*.xml` 的 mtime 是否同窗口 —— Gradle 增量会拼出假绿（HANDOFF 坑 21）。
- IRM-001 真机验收：冷启动 832ms，MainActivity 正常，底部导航切换可用。IRM-003 真机验收：FK 拒绝孤儿行、book contentHash 唯一、event dedupeKey 唯一、事务整体回滚、book 删除级联（occurrence 删除保留 event）、list 删除级联不删共享 entry、10 个必需索引齐全。
- **IRM-005 真机矩阵（2026-09-14，两轮）**：A1 基线 N=64 **100.00%**（64/64，notProbed=0、noEvent=0）；A1 合成 N=32 **93.75%**（唯一失败类别 softHyphen 2/4，两轮方向一致 `s015->s018`/`s017->s018`）；跨块级越界控制组 **4/4 被误匹配**；A2 达标；A3/A4/A6 无破坏（A4 度量逐项相等）；**A5 无有效证据**（需重测）；A7 有时间数字、**内存增量未测**；A8 计数类指标 0 项不一致。完整结论在 `docs/spikes/IRM-005.md` 第 8 节。
- **IRM-005 暴露的两条硬约束（已挂到 IRM-013/014）**：① 词级命中消歧必须用事件 `point` + 词自身字符级 rect 求交，不得依赖装饰 rect 命中测试；② Readium 的 `Locator.Text` 会**跨块级 `<p>` 拼接文本**（`green`+`house` → `greenhouse`）→ 该问题已由 **ADR-0009 拍板**（块间留 +1 分隔符空隙，**块边界 = 硬词边界**），IRM-013 只需沿用，不要再重新讨论。
- 唯一实质性外部阻塞：**词典许可未确认**（IRM-018/019），连带锁死 020~024。
- **IRM-012 已完成**（`de59444` 实现 + `480bdb9` QA 第二波）：`data/vocabulary` + `feature/vocabulary_import`，
  真 Room 断言（幂等 / revision 不覆盖历史 / 事务回滚 / 删除级联保留共享 entry）+ AVD 上的 UI 端到端；
  仲裁 **A-001** 行号口径（`totalLines` 不含表头；`RejectedRow.lineNumber` 用物理行号）、
  **A-002** DEV 越界改了禁止区 `IrmDatabase.kt` 的 KDoc（降级不阻断，结构性改动一律退回）。
- IRM-010/011 有意偏离依赖顺序：纯 JVM NLP 内核自底向上先行，与 IRM-009 的集成推迟到 IRM-013。
- IRM-011 指标（独立 gold 语料 366 条、难例 44.3%）：precision 98.6% / recall 99.5%（门槛 97%/95%）；难例子集 precision 96.9%，根因无 POS 消歧，属规格 Non-Scope。
- **IRM-009 已收尾 DONE**：内核 `d656af9`（`core/text-processing/extraction`，纯 Kotlin 零 Readium）+ 适配器 `c9e566d`
  （`data/chapter` 三件套；`app` 的依赖由编排层在 `app/build.gradle.kts` 补齐）。抓到真缺陷：
  `resolveLink` 曾按 `spineIndex` 兜底 → 把"这一章读不到"伪装成 OK 并**读成另一章**（静默污染证据），
  已改为只认 href；**通则：身份匹配失败时不要拿"位置"兜底**。
  ⚠️ 旧记录"`verify.ps1` 不含 `:core:text-processing:test`"**已于 2026-09-15 修复**（现跑六个任务）；
  引用"某处有缺口"前必须打开现状文件核实，别引流水账。
- 旧副本清理**已完成**（2026-09-14）：删除前独立复核为**零独有源码**；留档在 `E:\IRM\.workbuddy\` ——
  `stale-copy-source-archive-2026-09-14.zip`（174 KB / 99 文件，长期保留）+
  `stale-copy-FULL-archive-2026-09-14.zip`（112 MB，含可再生的构建产物，可删）。
  **教训**：此前"零独有内容"其实是**只比源码树**得出的（旧副本另有 189.7 MB 构建产物）——
  说"无独有内容"必须写清比对范围。另：`SHFileOperationW` 一次调用返回 120 且没删干净
  （2287 文件只删 2286），**"删除成功"要以复查路径是否还在为准，不能信返回码**。
