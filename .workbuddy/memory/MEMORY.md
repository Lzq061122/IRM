# IRM 项目长期记忆（精简版 v5，2026-09-20）

> 权威：派单状态 = `workorders/registry.json`（**当前滞后，见下**）。
> 细节源：`.workbuddy/memory/2026-09-17.md`、`2026-09-19.md`、`_shared/lessons-log.md`（坑一~十六）、
> `docs/spikes/IRM-005-v01-report.md`、`docs/qa/IRM-00*/`。
> **设备侧与插桩侧规则已沉淀为两个本机 skill**（见「设备/插桩」），本文件不重复其内容。

## 定位
Android-first、本地优先的英文 EPUB 阅读器，从真实阅读行为积累**可解释**词汇证据（非 AI 阅读器/背词软件）。
规格 `IRM Implementation Specification v0.1.md`；派单 001~025；唯一真源 `E:\IRM`（纯 ASCII，git 化）。
治理 `AGENTS.md` / `WORKFLOW.md` / `_shared/`（开工必读）。

## 进度快照（2026-09-20）
- **DONE 11**：001~004、**005(CONDITIONAL GO)**、006、009~012、015。
- **IRM-007 实质完成但 registry 未同步**：`feature/reader`(709 行) + `reader/readium/navigator`(46 行)
  + androidTest 6 类(568 行) + 4 个 main 文件改动，**全部未 commit**（HEAD 停在 `2692a0e`，09-17 01:18）。
  真机（09-17，OK 9 tests ×3）与 AVD（09-19）双验收通过，吞触摸缺陷已修复。
- **IRM-013 IN_PROGRESS 已 4 天、零代码落盘**：`core/text-processing/match`、`data/occurrence` 均不存在，
  仅有派单书 `docs/qa/IRM-013/dev-workorder.md`。
- **BLOCKED 12**：008/014/016~025。关键路径 `013→014→016→017→020→022→023→024→025`。
- 外部阻塞：① 词典许可（锁 018/019）；② 真机（仅 025）。
- **待上报编排层**：③ `VocabularyImportUiTest.happyPath_templateToDelete` 在 AVD 既有失败（原版 APK 已复现，
  非 007 引入）；④ `scripts/device-prep.ps1` 末尾 `[5/5]` 与铁律冲突；⑤ registry 滞后（007/013/005 §11 项数）；
  ⑥ 007 成果未 commit（载体息须带 `Editor-Role: feature-agent` / `Editor-Model: WorkBuddy` / `Editor-WorkOrder: IRM-007`）。

## 工程约定
Kotlin + Compose + Readium **3.0.0（勿升级）** + Room；minSdk23 / target35 / JDK17 / Gradle8.9；
版本只在 `gradle/libs.versions.toml`。模块 `:app`(Android)、`:core:domain`、`:core:text-processing`、
`:test-fixtures`（后三者纯 JVM，任务名是 `test`）。
purity：domain/tp 禁引 `android.*`/`androidx.*`/`org.readium.*`/`com.irm.irm.*`（`DomainPurityTest` 拦截）；
依赖方向 UI→domain ports。时间 UTC epoch ms（`IrmInstant`+时钟注入）；ID 用 value class。
**共享构建文件 + `registry.json` 编排层独占**；**单写入方原则**（同一文件同时只允许一个写入方）。

## 语义铁律（违反即污染数据）
`TextOccurrence`（文本事实）≠ `ENCOUNTER_CONFIRMED`（行为近似），预加载/快翻页不产生 encounter；
`UNOBSERVED` = `score == null`，**绝不写 0**；`LocatorHash` **不含 progression**；算法/阈值变更须升版本号；
**取数同源**——"没测到"记 `null`。

## 设备 / 插桩 / 防假绿
- 两个本机 skill 已覆盖，**遇设备或插桩任务先加载**：
  `android-webview-touch-diagnosis`（触摸归属、方向断言、CDP、AB 减证）、
  `android-instrumented-test-windows`（MIUI 门禁、脚本判定可信、AVD 开关、版本可信度自查）。
- 环境：JDK17 `D:\dev\jdk17`（构建须 `export JAVA_HOME`）；SDK `D:\dev\Android\Sdk`；**不要设 GRADLE_USER_HOME**。
  真机小米平板5 `2dc04571`(API33/MIUI)；AVD `IrmApi35`/`emulator-5554`(API35)。
  ⚠️ `run_in_background` ≠ 常驻，AVD 约 30 分钟被回收 → **需设备的那轮直前再起**。
  ⚠️ 用设备前必须告知用户"保持在线、不要拔线/息屏"，每轮首尾各通报一次。PowerShell 工具 stdout 全丢 → 用 Bash。
- **门禁任务必须串行**：并行 gradle 互踩 `build/intermediates` → 双双 BUILD FAILED 且报文件冲突（不是测试失败），
  极易误读成回归。
- 防假绿：逐子目录校验 `build/test-results/**/TEST-*.xml` 的 mtime 同窗口（别用聚合 `gradlew test`）；
  lint 必须 `--rerun-tasks`；**新测试写完做变异检验**（改错期望须 FAIL 并吐真数据）。
- 基线 `58f2523`：JVM **190 用例/0 失败**（app113+domain46+tp26+fixtures5）；
  lint 41→(09-17)30→(09-19)23 issues，均 0 Error。**release 未复跑，不得引用**。

## 阅读器分页机制（Readium 3.0.0，IRM-007 实测）
`R2ViewPager`（`app:id/resourcePager`）分页，页切换 = `setCurrentItem`，**不是**页内横向滚动；
`htmlColumnCount` 是**一个 ViewPager 页内部**的多栏排版。横屏 css 1138×668/col=2/`docWidth` 12515；
竖屏逻辑 711×1095/col=1/`docWidth` 7822（DPR 2.25，物理 1600×2560）。
`scrollX` 是有效观测量；**`docWidth == winWidth` ⇒ 本章不足一页**，"滑不动"是**正确行为**。

## ★ IRM-007 吞触摸（已闭环修复，代码未提交）
**元凶 = `ModalNavigationDrawer`**（其 scrim 在 closed 态仍铺满且参与命中）；**不是** `Box(Modifier.fillMaxSize())`
（9-17 旧判断已推翻）—— **裸 `Box` 不消费触摸**，Compose 只有声明 `pointerInput`/`clickable` 的节点才参与命中。
AB 减证：去 drawer 保留 Box → WebView `tm` **+12/+14/+11**；恢复 → **+0/+0**。
修复 = `ReaderScreen.kt` 改「`TocOverlay` 按需叠加」+ `BackHandler`，备份 `.workbuddy/backup/reader-2026-09-19/`。
验收：`tm` +14/+13（修复前恒 0）、抽屉四项交互通过、JVM 190/0、插桩 reader OK(10)、lint 23/0 Error、变异检验 FAIL 吐"实测 1 个"。
⚠️ **真机未复验**（09-19 真机不在线；007 不在"必须真机"清单 001/005/025 内）。
**"文字被截断"是同源第二症状**：顶/底栏 `align` 覆盖压住正文 + 右栏不可达 ⇒ **遮挡+不可达，不是内容丢失**。

## ⚠️ 语料真相（做翻页/跨页验证前必查）
`test-fixtures/epub/*` 最大单章仅 150 词，`epub3-reflowable.epub` chapter1 只有 64 词（`docWidth==winWidth`）
→ **现有语料对"翻页/滑动/跨页"无判定力**。须自造长章节 EPUB 放 `.workbuddy/run-logs/`
（**不进 test-fixtures / assets / git**），`adb push` 后走 SAF 导入。
`docs/handoff/2026-09-17-IRM-007-S1-真机验证交接.md` §4 步骤与语料不匹配，照做会得假结论。

## IRM-005（CONDITIONAL GO）给下游硬约束 —— 013/014 沿用，不重议
① 词级命中消歧**必须**用事件 `point` + 词自身**字符级 rect 逐个求交**，**不得依赖装饰 rect**；
② **块边界 = 硬词边界**（ADR-0009）。**消歧不得建立在 union-bbox 模型上**（有反例）。
**真因口径**：**行宽导致的断行位置**决定跨行，`column-count` 只是代理量（不得写成"双列导致失败"）。
三条件不可混读：AVD 竖屏 96/96、真机横屏 84/96、真机竖屏 94/96。未解决：跨块假词 4/4 误中（唯一设备无关稳定缺陷）、
装饰跨行 bbox 膨胀致错目标（恒 2/32）。缺口：A5 无有效证据、A7 内存未测、V02/V03 未做。
**§11 共 7 项待裁决，一项未动**（registry 写"六项"已滞后）。

## IRM-013 红线（最高优先约束）
IRM-009 Stable Anchor 在一级审计 → 结论前**不得固化** occurrence identity / Stable Anchor 语义 /
anchor persistence contract / occurrence DB schema / JS bridge 侧 anchor 语义。**只可做 S1 纯匹配内核**
（不落库、不定 anchor 语义、不改 schema）。DEV 禁改 `IrmEntities.kt`/`IrmDatabase.kt`/`app/schemas/**`。

## 其它要点（细节见 `docs/` 与日志）
- 001 冷启动 832ms；003 FK/唯一约束/事务回滚/级联/10 索引齐全。
- **009 真缺陷**：`resolveLink` 按 `spineIndex` 兜底 → 把"读不到"伪装成 OK 并读成另一章
  ⇒ **通则：身份匹配失败不要拿"位置"兜底。**
- 011 lemma precision 98.6%/recall 99.5%（门槛 97/95），难例子集 96.9% 差 0.1pp（无 POS 消歧，Non-Scope）。
- 012 仲裁 A-001（`totalLines` 不含表头；`RejectedRow.lineNumber` 用物理行号）/ A-002（越界改 KDoc，留痕不阻断）。
- fault injection：注入点须用**页面自报坐标**；**fixture 比产品更容易骗过你**；阈值须落在信号与噪声之间；
  注入轮结论不得当产品证据。
