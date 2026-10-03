# IRM Existing Implementation Salvage Audit v0.1

审计日期：2026-09-24。审计对象：`E:\IRM` 当前工作树，分支 `master`、起点提交 `2692a0e`。本轮只读源码与既有记录，未修改生产代码、registry 或既有测试；工作树在审计前已有大量未提交内容，尤其是 IRM-007 Reader 文件。本报告的 `[CODE]` 只表示读取时的工作树内容，不表示已提交或已验收。

**证据口径**：`[VERIFIED]` 是本轮实际执行或直接检查的事实；`[CODE]` 是源码明确展示、但本轮未运行的行为；`[DOC]` 是既有文档或历史报告的声称。历史测试数字单列为 `[DOC/历史产物]`，不能升级为本轮通过。负面结论如“未发现实现”限定于已搜索的 `app/src/main`、`core/*/src/main` 与装配入口。

## 0. Project Reconnaissance、初始系统图与审计路径

- `[VERIFIED]` Gradle 工程含 `:app`、`:core:domain`、`:core:text-processing`、`:test-fixtures` 四个模块，见 [`settings.gradle.kts`](../../settings.gradle.kts)。生产入口是 [`MainActivity`](../../app/src/main/java/com/irm/irm/MainActivity.kt):15；书架和词表页从 [`IrmApp`](../../app/src/main/java/com/irm/irm/ui/IrmApp.kt):55 装配。
- `[VERIFIED]` 测试源码分布于四模块 JVM 测试与 `app/src/androidTest`；当前工作树的 Reader 插桩测试同样未提交。产品基线是 [Charter v0.2](../../charter/IRM%20charter%20v0.2.md)、[研究问题](../research/Adaptive%20Vocabulary%20System%20Research%20Questions%20v0.1.md)、[Phase I Reader PRD](../product/IRM%20Phase%20I%20Reader%20PRD%20v0.1.md)；旧执行基线为 [Implementation Specification](../../IRM%20Implementation%20Specification%20v0.1.md)、ADR 与 [registry](../../workorders/registry.json)。
- 初始调用图（`[CODE]`）：`SAF → LibraryViewModel → PublicationRepositoryImpl → BookImporter → ReadiumPublicationInspector + 文件存储 + Room`；`书架打开 → ReaderActivity → ReadiumPublicationOpener → EpubNavigatorFragment`；`词表页面 → VocabularyListImporter → Room`。章节抽取 `ReadiumChapterResourceReader → DefaultChapterTextExtractor → XhtmlChapterExtractor` 和事件记录 `RoomEventRecorder → RoomEventLocalSource → Room` 是独立链路，尚未从 Reader 串入。
- 审计追踪了两条要求的链：`Document Import → Reader → Word Interaction → Lookup → Vocabulary State → Persistence` 与 `Ability / Goal → Vocabulary Decision → Prompt`；重点核对了实际构造点与消费者，而不以实体或接口存在代替运行能力。

## 1. Executive Summary

**结论：建议在现有工程上增量演进，但先收紧真实行为数据的接入契约。** 最大可复用资产是 EPUB 导入/书架、纯 Kotlin 文本处理、Room 的事件与词汇数据骨架，以及已隔离的 Readium 试验资产。最大结构性缺口是 Reader 到行为事件、模型、干预决策之间没有生产调用链；Charter v0.2 还要求任意未提示词主动查词，而既有 spike 主要验证目标词装饰点击，不能外推。见 [Charter §16–17](../../charter/IRM%20charter%20v0.2.md)、[PRD §2–4](../product/IRM%20Phase%20I%20Reader%20PRD%20v0.1.md)、[独立 005 审计](../qa/IRM-005/report.md)。

不建议重建数据库或重写导入/文本内核：现有 schema 已有 `learning_events`、`user_word_states`、`text_occurrences` 等表，词表与熟悉度有分离结构。也不能把这些表的存在称为“自适应已实现”：生产 UI 只装配 publication 与词表仓库；`LearnerModel`、`InterventionEngine`、`DictionaryService` 目前是端口，没有对应生产实现及调用方。参见 [AppContainer](../../app/src/main/java/com/irm/irm/di/AppContainer.kt):37、[IrmDatabase](../../app/src/main/java/com/irm/irm/data/local/db/IrmDatabase.kt):11。

## 2. Current Implementation Baseline

| 项目 | 本轮结果 | 证据限制 |
|---|---|---|
| Git | `[VERIFIED]` `master` / `2692a0e`；审计前工作树已脏，Reader 主文件与多项测试未跟踪 | 这是混合快照，不是某一已提交版本 |
| 构建 | `[VERIFIED]` 尝试四模块测试、`lintDebug`、`assembleDebug`；Gradle 在执行任务前报 `java.io.IOException: Unable to establish loopback connection` | `--no-daemon` 和单独 `help --stacktrace` 同样失败；堆栈到 JDK `PipeImpl` / `UnixDomainSockets.connect`，本轮无编译、lint 结论 |
| 历史 JVM 产物 | `[VERIFIED]` 直接读取 2026-09-19 的 XML：app 113、domain 46、text 26、fixtures 5，合计 **190**，失败 0、跳过 0 | 是旧产物；Reader 未提交源码可能晚于产物。不能说当前工作树 190 项通过 |
| 历史设备证据 | `[DOC]` registry 记 IRM-005 `DONE / CONDITIONAL GO`；[V01 报告](../spikes/IRM-005-v01-report.md)记 AVD 96/96、真机横屏 84/96、竖屏 94/96，并明确跨块假词 4/4 误中 | 不是本轮重跑；真机数据不支持“任意词交互已通过” |
| 本轮运行 | 未安装/启动当前 APK；未执行设备插桩 | 因当前构建无法完成，Reader 工作树仅为 `[CODE]` |

README 的 2026-09-16 状态表是历史快照。生命周期以 [registry](../../workorders/registry.json) 为准：读取时 IRM-007 `PENDING`、013 `IN_PROGRESS`、018 `BLOCKED`，005 `DONE` 且 verdict 为 `CONDITIONAL GO`。因此 Reader 工作树代码不能覆盖 registry 的状态，也不能把后续派单写成完成。

## 3. Existing System Map

```text
MainActivity / IrmApp
├─ LibraryViewModel → PublicationRepositoryImpl → BookImporter
│  ├─ SAF input → 本地 EPUB 文件
│  ├─ ReadiumPublicationInspector → 元数据 / spine
│  └─ RoomBookLocalSource → books / chapters
├─ VocabularyImportViewModel → VocabularyListImporter → RoomVocabularyLocalSource
│  └─ vocabulary_entries / lists / revisions / members
└─ ReaderActivity (未提交) → ReaderViewModel → ReadiumPublicationOpener
   └─ EpubNavigatorFragment → 内存中的 locator / TOC

独立能力：Readium 章节资源 → XhtmlChapterExtractor → DefaultTextProcessor / Lemmatizer
独立能力：NewLearningEvent → RoomEventRecorder → learning_events
尚未接通：Reader word tap → lookup / event；event → UserWordState；state → intervention
```

`[CODE]` 章节抽取当前返回 `ChapterText` 而不写章节处理列，见 [`DefaultChapterTextExtractor`](../../app/src/main/java/com/irm/irm/data/chapter/DefaultChapterTextExtractor.kt):15；Readium 交互 spike 位于 `app/src/debug` 与 `spikes`，不在发布链路。`[CODE]` `ReaderGateway` 虽定义可见词和词点击流，却没有生产实现，见 [端口](../../core/domain/src/main/kotlin/com/irm/domain/ports/ReaderGateway.kt):16 和 [AppContainer](../../app/src/main/java/com/irm/irm/di/AppContainer.kt):37。

## 4. Capability Inventory

| 能力 | 实际存储 / 更新者 / 消费者 | 当前判断与限制 |
|---|---|---|
| Reader 导入 | `[CODE]` SAF 字节经 `BookImporter` 存文件与 `books/chapters`；书架消费。按内容 SHA-256 去重、失败补偿；仅重排 EPUB，DRM/fixed layout 拒绝。见 [BookImporter](../../app/src/main/java/com/irm/irm/data/publication/BookImporter.kt):34 | **ADAPT**。导入骨架可留；TXT/HTML/PDF 单独导入未见实现。历史设备测试存在，本轮未重跑 |
| Reader 正文/导航 | `[CODE]` 未提交 `ReaderActivity` 打开 Readium，显示 TOC、前后章；`ReaderViewModel` 在内存保留 `lastLocator`，由当前 locator 更新，消费者是 Activity/顶部栏。见 [Activity](../../app/src/main/java/com/irm/irm/feature/reader/ReaderActivity.kt):37、[ViewModel](../../app/src/main/java/com/irm/irm/feature/reader/ReaderViewModel.kt):96 | **ADAPT**。旋转恢复为代码意图；退出重进、进程死亡位置持久化未实现。`EpubPreferences()` 固定默认值，字号/行距设置未接入 |
| 词级交互/弹窗/释义 | `[CODE]` debug spike 有目标词装饰回调；发布 Reader 无 word tap、popup、词典服务连接或 lookup 事件 | **ADAPT / 新增接线**。任意未提示词是 PRD 必需且当前未证；不得用目标词 spike 冒充 |
| 文本抽取/句子/token | `[CODE]` `DefaultChapterTextExtractor` 返回章节纯文本与诊断；`DefaultTextProcessor` 生成句子和 token；`ConservativeLemmatizer` 返回候选与置信度，供未来匹配。见 [抽取](../../app/src/main/java/com/irm/irm/data/chapter/DefaultChapterTextExtractor.kt):25、[处理器](../../core/text-processing/src/main/kotlin/com/irm/textprocessing/DefaultTextProcessor.kt):28 | **REUSE** 内核、**ADAPT** 生产消费/缓存。无 POS tagging、WSD、可靠短语识别；不能把 lemma 候选当确定词义 |
| 词表 / Learning Goal 基础 | `[CODE]` CSV 预览、提交、启停、revision 和成员写 Room；`VocabularyImportViewModel` 负责触发，列表页消费。见 [Importer](../../app/src/main/java/com/irm/irm/data/vocabulary/VocabularyListImporter.kt):39、[UI](../../app/src/main/java/com/irm/irm/feature/vocabulary_import/VocabularyImportViewModel.kt):44 | **ADAPT**。这是目标词数据与选择机制，不是用户知识。未见 CET/CEFR 内置权威表、目标分析或与提示策略的运行连接 |
| TextOccurrence / matching | `[CODE]` domain 有稳定 occurrence 类型、Room 有表；`VocabularyMatcher` 只有端口；013 为 `IN_PROGRESS`。见 [OccurrenceDao](../../app/src/main/java/com/irm/irm/data/local/db/IrmDaos.kt):208、[Matcher](../../core/domain/src/main/kotlin/com/irm/domain/ports/TextProcessingPorts.kt):27 | **ADAPT**。不能把 schema 视为章节实际已入库，更不能把文本出现当 encounter |
| Event / Evidence | `[CODE]` `RoomEventRecorder` 支持事件创建、事务落库与 dedupe；由调用方提交 `NewLearningEvent` 时更新 `learning_events`。当前生产 AppContainer/Reader 未构造或调用它。见 [Recorder](../../app/src/main/java/com/irm/irm/data/events/RoomEventRecorder.kt):20、[装配](../../app/src/main/java/com/irm/irm/di/AppContainer.kt):37 | **ADAPT**。有数据层，缺真实行为生产者；预处理、翻页不能因此产生 encounter |
| User Vocabulary State | `[CODE]` domain 有 `score`、`confidence`、证据计数、时间、人工覆盖和版本；Room 有 `user_word_states`。`UNOBSERVED` 强制 `score == null`。只有 DAO upsert/count，未见生产投影和读取 UI。见 [状态](../../core/domain/src/main/kotlin/com/irm/domain/model/UserWordState.kt):24、[DAO](../../app/src/main/java/com/irm/irm/data/local/db/IrmDaos.kt):251 | **ADAPT**。已超出 Known/Unknown 的结构准备，但尚非动态知识模型；规则准确度未验证 |
| Ability / difficulty | `[CODE]` 未见可跳过 Preset 的 UI、原始选择历史、prior、衰减；未见文档难度计算与用户匹配 | **新增能力**。不能把词表 rank 或 CET 词表当能力估计 |
| Intervention / prompting | `[CODE]` domain 有 `InterventionContext`、policy、`InterventionEngine` 端口和事件载荷；无生产引擎或 UI 调用。见 [Context](../../core/domain/src/main/kotlin/com/irm/domain/model/Intervention.kt):10、[端口](../../core/domain/src/main/kotlin/com/irm/domain/ports/InterventionEngine.kt):13 | **ADAPT** 契约，策略待研究；多级提示与 fading 尚未实现 |
| Dictionary / AI / Tutor | `[CODE]` Room 有 `dictionary_entries`，domain 有 `DictionaryService` 端口；生产树未见 provider、LLM client、tutor 逻辑。见 [DAO](../../app/src/main/java/com/irm/irm/data/local/db/IrmDaos.kt):257 | 词典边界 **ADAPT**，合法数据与查询服务未解决；Tutor **DEFER**。不存在可判为 DEAD 的成熟 AI 实现 |

事件细分：`LearningEventType` 定义 encounter、lookup、discovery、override、review、assistance；`LearningEvent` 存 id/type/schema、时间、可空 session/book/chapter/entry/occurrence、dedupe、payload、算法版本，见 [Events](../../core/domain/src/main/kotlin/com/irm/domain/model/Events.kt):121。`LOOKUP_OPENED` 契约目前只强制 entryId，并未强制会话、书、位置；payload 只有 trigger、词典版本/命中，见 [Events](../../core/domain/src/main/kotlin/com/irm/domain/model/Events.kt):39。因此它尚不足以直接满足 PRD 的所有 lookup 关联字段（原词形、提示三态、本地用户等）。`ReadingPositionEntity` 和 `ReadingSessionEntity` 存在，但当前 Reader 仅内存更新 locator，未调用 `readingDao`。见 [实体](../../app/src/main/java/com/irm/irm/data/local/db/IrmEntities.kt):72、[ViewModel](../../app/src/main/java/com/irm/irm/feature/reader/ReaderViewModel.kt):96。

### Reader 功能逐项核对

下表的依赖指现有实现运行所需或下一步接线所需，不表示功能已验收。主要证据为 [导入](../../app/src/main/java/com/irm/irm/data/publication/BookImporter.kt)、[Reader Activity](../../app/src/main/java/com/irm/irm/feature/reader/ReaderActivity.kt)、[Reader ViewModel](../../app/src/main/java/com/irm/irm/feature/reader/ReaderViewModel.kt)、[章节抽取](../../app/src/main/java/com/irm/irm/data/chapter/DefaultChapterTextExtractor.kt)。

| Feature | Current implementation / evidence | Dependencies | Limitation and Charter relevance |
|---|---|---|---|
| TXT / EPUB / HTML / PDF 导入 | `[CODE]` 仅 EPUB 导入管线，检查后存本地 `.epub` | SAF、Readium、Room | 其他格式未见独立导入；Charter Phase I 不要求扩大格式 |
| 文本解析 | `[CODE]` Readium 元数据/spine + XHTML 章节抽取 | EPUB、XHTML 资源 | 抽取输出未并入 Reader 会话或 occurrence 缓存；词级证据还不能消费 |
| 页面/滚动阅读 | `[CODE]` 未提交 Readium navigator 与前后章按钮 | `EpubNavigatorFragment` | 页面展示未本轮运行；滚动模式切换未见生产设置 |
| 字体/排版 | `[CODE]` navigator 用默认 `EpubPreferences()`；domain 有 `ReaderPreferences` | Readium 偏好应用接口 | 字号、行距及持久偏好未接线；重排位置需验证 |
| 阅读进度/重入 | `[CODE]` `lastLocator` 随 current locator 在内存更新 | Reader ViewModel；未来 ReadingDao | 可意图支持配置变更，退出/进程死亡后不持久恢复；Phase I Required 未满足 |
| session | `[CODE]` domain/Room 有实体与 DAO | Reader 生命周期 | Reader 无 start/end/active duration 写入；不能据此推断已阅读词 |
| paragraph/sentence 定位 | `[CODE]` 抽取内核有块 offset、句子 span，`TextOccurrence` 有句子文本/hash | 章节抽取、稳定映射 | 未见生产点击到句子的关联；失败时不能捏造语境 |
| token-level interaction / 点击词 | `[DOC]` debug spike 的目标词装饰点击；发布 Reader 未接 | 014 bridge、独立目标 oracle | 未提示词/非目标词主动点击是新 PRD 核心缺口 |
| popup / 快速释义 | `[CODE]` domain 词典端口与 Room 表，发布 Reader 无面板 | 授权词典与 service | IRM-018 许可阻塞；无结果与错误降级未实现 |

### NLP、Goal 与 AI 边界

`[CODE]` tokenizer/断句/保守 lemma 是实际算法；lemma 资源表辅助词形还原，不是用户词频/难度库。没有生产 POS tagger、WSD、短语识别、文本难度评分、CET-4/6 内置数据或目标词分布分析。`VocabularyListMember.rank` 是导入字段，不能推断已有通用词频或能力分级。AI 方面未发现生产 model client、prompt 模板、缓存或 Tutor；`DictionaryService` 对未来 provider 的注释只是接口意图。Infrastructure / Vocabulary-support / Tutor-only 三类当前都没有可复用的生产 AI 代码，故不建议为本轮闭环引入。

## 5. Reuse Matrix

| Component | Existing Behavior / Evidence | New Requirement | Status | Reason / Recommended Action |
|---|---|---|---|---|
| EPUB 导入、书架、文件存储 | `[CODE]` [BookImporter](../../app/src/main/java/com/irm/irm/data/publication/BookImporter.kt):34 | 自选原文、失败可见 | **REUSE** | 保留重排 EPUB 路线；补当前工作树构建与最小设备回归 |
| Room v1 核心表和迁移纪律 | `[CODE]` [Entities](../../app/src/main/java/com/irm/irm/data/local/db/IrmEntities.kt):14 | 可追溯事件和词状态 | **ADAPT** | 在现表上增量加 Preset 与缺失关联；迁移须显式版本化，不重建整库 |
| XHTML/句子/token/保守 lemma | `[CODE]` [处理内核](../../core/text-processing/src/main/kotlin/com/irm/textprocessing/DefaultTextProcessor.kt):28 | 词形与句子定位 | **REUSE** | 保留纯 Kotlin 核；词义和多义仍需独立处理 |
| 词表导入/修订 | `[CODE]` [Importer](../../app/src/main/java/com/irm/irm/data/vocabulary/VocabularyListImporter.kt):132 | Learning Goal Overlay | **ADAPT** | 作为目标数据源，显式与知识状态分离，加入受控消费者 |
| 目标词 Readium spike | `[DOC]` [005 V01](../spikes/IRM-005-v01-report.md) | 任意词点击、稳定身份 | **ADAPT** | 复用定位实验与独立 oracle；先修已知跨块/重排风险，再定生产桥契约 |
| 当前 Reader 外壳 | `[CODE]` [ReaderActivity](../../app/src/main/java/com/irm/irm/feature/reader/ReaderActivity.kt):37，未提交 | 可持续阅读、位置与词交互 | **ADAPT** | 先完成 007 验证；补偏好、持久位置、词点击，不把未提交视为交付 |
| EventRecorder | `[CODE]` [RoomEventRecorder](../../app/src/main/java/com/irm/irm/data/events/RoomEventRecorder.kt):20 | 行为证据 append-only | **ADAPT** | 保留落库和幂等基础；补真实接线、lookup 字段契约与同一次/重复动作判据 |
| `UserWordState` / LearnerModel 端口 | `[CODE]` [状态](../../core/domain/src/main/kotlin/com/irm/domain/model/UserWordState.kt):24、[端口](../../core/domain/src/main/kotlin/com/irm/domain/ports/LearnerModel.kt):17 | 连续、可推翻、可重放估计 | **ADAPT** | 保留语义不变量；实现可版本化的最小投影，研究后调整算法 |
| 固定目标词导向的发现策略 | `[CODE]` [Context](../../core/domain/src/main/kotlin/com/irm/domain/model/Intervention.kt):10 | 对未知词也可主动求助，低打扰、多级帮助 | **REPLACE** 其“目标词才可交互”的假设 | 目标词可保留为 Goal 信号；禁止用词表成员资格限制主动查词 |
| Tutor / LLM | 生产树无实现 | Phase III | **DEFER** | 不为本次闭环引入模型或 Tutor；暂无充分证据标 `DEAD` |

## 6. Charter Gap Analysis 与 Phase I Reader Gap

| PRD/Charter 必要行为 | 当前工作树 | 差距 |
|---|---|---|
| 导入、书架、重开书 | `[CODE]` 已有 EPUB 导入与 Reader 打开路径 | 本轮构建/启动未验证；只支持重排 EPUB |
| 正文、TOC、基本翻页 | `[CODE]` 未提交 Reader 外壳有 Readium navigator、TOC、前后章 | registry 007 仍 PENDING；需完成并核验手势、异常、旋转 |
| 字号、行距、退出重进位置 | `[CODE]` `EpubPreferences()` 默认值、内存 `lastLocator` | 偏好 UI/应用及持久 `ReadingPosition` 写读未见实现 |
| 点击任意未提示词、当前句定位 | 仅 debug 目标词 spike；domain 有 `WordTap` 类型 | 生产 tap bridge、失败/歧义状态、任意词独立 oracle 缺失；`WordTap` 要求 occurrence 或 lemma，若二者均不可靠需明确失败语义 |
| 即时面板与短释义/无结果 | domain/Room 留有词典结构 | 生产查询服务、面板、授权数据源缺失；IRM-018 许可仍 BLOCKED |
| 会话、lookup、提示状态、事件可追溯 | 表与 Recorder 存在 | Reader 未装配；当前 lookup 契约无必填提示状态/用户/原词形等，需决定扩展方式 |
| 可跳过且可修改的 Ability Preset | 未见生产实现 | 需记录原始选择及时间，不能先硬写逐词掌握 |
| 模型更新与提示变化 | 状态/策略端口存在 | 无生产实现/编排；需独立真值验证才可宣称自适应收益 |

旧规格及派单与新 Charter 的差异已有 [Decomposition Report D1–D5](../../IRM%20Charter%20Decomposition%20Report.md)。尤其 D1 的 Preset 阶段归属、D2 的任意词交互范围，需要编排层在技术设计前裁决；审计本身不修改 registry。

## 7. Vocabulary Model Migration Analysis

**已有基础**：稳定 `VocabularyEntry` 与 list/revision/member、保守 lemma 候选、可追溯事件实体/Recorder、含 score/confidence/计数/版本的 `UserWordState`、Room 状态表。现有词表写入在导入提交时由 `VocabularyListImporter` 更新，页面消费的是列表/预览；用户词状态表目前没有生产更新者和消费界面。见 [Vocabulary](../../core/domain/src/main/kotlin/com/irm/domain/model/Vocabulary.kt):7、[Importer](../../app/src/main/java/com/irm/irm/data/vocabulary/VocabularyListImporter.kt):132、[UserWordStateDao](../../app/src/main/java/com/irm/irm/data/local/db/IrmDaos.kt):251。

**缺少**：Ability Preset 原始选择与 prior、任意词身份/语境的生产映射、真实 lookup 事件、状态重放与增量更新、状态读取、提示引擎和反馈至 Reader 的展示。现有 `LearningEvent` 的 entryId 依赖词表实体；任意未列词主动查词时，如何创建/关联稳定 entry、在 lemma 不确定时保留 surface，必须先定契约。只匹配现有目标词表会把 Charter 要求的未提示词求助排除在样本外。

**最小迁移边界**：保留 Room v1 与域值对象；扩展/适配 Reader tap → stable target/surface/context → lookup → EventRecorder；提供最小 session/position 写读；实现能从事件重建的基础状态投影；把可跳过 Preset 作为独立的原始选择记录，再研究 prior 映射；最后让 Reader 消费版本化干预决策。不要为 Charter 概念再造平行事件库，也不要把 `UNOBSERVED` 写成 0。删除词表的现有逻辑可按策略删除相关事件，但状态重建尚未接入，见 [VocabularyListImporter](../../app/src/main/java/com/irm/irm/data/vocabulary/VocabularyListImporter.kt):254；接入投影前应把删除后重建/失效列为明确契约。

## 8. Vertical Slice Readiness

| Step | Existing Support | Gap | Evidence |
|---|---|---|---|
| 选择 Ability Preset | 无生产入口 | 可跳过、修改和原始历史 | [PRD §6](../product/IRM%20Phase%20I%20Reader%20PRD%20v0.1.md)；生产 UI 搜索 |
| 导入英文文本 | EPUB 导入与书架 `[CODE]` | 当前构建与设备回归 | [BookImporter](../../app/src/main/java/com/irm/irm/data/publication/BookImporter.kt):34 |
| 开始阅读 | 未提交 Reader `[CODE]` | 007 完成、会话和持久位置 | [ReaderActivity](../../app/src/main/java/com/irm/irm/feature/reader/ReaderActivity.kt):37 |
| 点击某词 | debug 目标词 spike `[DOC]` | 任意未提示词、正确 occurrence、错误降级 | [005 V01](../spikes/IRM-005-v01-report.md)、[ReaderGateway](../../core/domain/src/main/kotlin/com/irm/domain/ports/ReaderGateway.kt):16 |
| 记录 lookup evidence | `EventRecorder` `[CODE]` | UI→事件接线、字段/重复动作规则 | [Events](../../core/domain/src/main/kotlin/com/irm/domain/model/Events.kt):39、[Recorder](../../app/src/main/java/com/irm/irm/data/events/RoomEventRecorder.kt):20 |
| 更新 User Vocabulary State | 状态类型和表 `[CODE]` | 最小投影实现、重建与读取 | [状态](../../core/domain/src/main/kotlin/com/irm/domain/model/UserWordState.kt):24 |
| 再次出现时提示变化 | context/policy/端口 `[CODE]` | occurrence cache、策略实现、Reader 展示 | [Matcher](../../core/domain/src/main/kotlin/com/irm/domain/ports/TextProcessingPorts.kt):27、[Engine](../../core/domain/src/main/kotlin/com/irm/domain/ports/InterventionEngine.kt):13 |

**判定：当前不能支持该端到端闭环。** 最小新增组件是：Preset 记录、生产词点击桥与身份/语境校验、快速释义或明确无结果、lookup 接线、可重放投影、决策与 Reader 展示，以及位置/会话的持久关联。先验证“点击 → 两次真实 lookup 且无假事件”的薄片，再引入状态变化；不先锁定完整自适应算法。

## 9. Technical Debt Relevant to Current Goal

1. `[CODE]` `NewLearningEvent` 的 lookup 合同只必填 entryId；Charter/PRD 的提示状态、用户、surface 与可靠位置无法由当前字段强制追溯，需设计增量 schema/载荷与迁移，而非伪填空值。
2. `[CODE]` 生产 `ReaderActivity` 未使用 `ReaderGateway`、`EventRecorder`、`ReadingDao`；schema/端口与 UI 并行存在，有“看起来齐全”的误判风险。
3. `[DOC]` 005 V01 真机正确 occurrence 低于 AVD，跨块假词控制失败；生产桥接前必须为歧义/不可测提供拒绝结果和独立验收。
4. `[CODE]` 词表删除可删事件，投影重建仍为空缺；一旦接入熟悉度，不重建会留下与事件不一致的画像。
5. `[CODE]` Reader 外壳未提交且本轮构建无法执行；当前使用价值需后续在同一工作树重建、测试、设备确认。

## 10. Unresolved Questions

| 问题 | 已调查 / 不足 | 阻塞范围 | 下一步验证 |
|---|---|---|---|
| 当前工作树是否可编译/启动 | 本轮 Gradle 连 daemon 前失败；旧 XML 仅历史产物 | 当前实现验收 | 修复本机 loopback/JDK 管道环境后，从干净运行窗口重跑构建、JVM 测试、lint、APK，再做启动冒烟 |
| 未提示词能否稳定点选 | 005 主要是目标词装饰；真机有错目标/跨块问题 | 完整 Phase I 词级交互、Phase II 行为样本 | 独立正文 oracle + 多排版/重复词/跨块负例，固定分母设备试验 |
| Preset 的档位和 prior 映射 | Charter 明确不锁；现有生产代码无入口 | 冷启动设计；原始选择采集可先做 | RQ-01/02/12；编排层裁决 D1 的派单归属 |
| lookup 事件的“单次”和关联字段 | Recorder 去重存在，Reader 调用与提示状态缺失 | 可信证据接入 | 定义单次面板打开与再次打开的 dedupe key、失败语义、字段迁移，并做端到端用例 |
| 发布词典的授权和覆盖 | 018 在 registry `BLOCKED` | 发布释义 | 确认数据许可与覆盖；实验只用自制授权小词典 |
| 规则画像和提示是否改善阅读 | 只有端口/策略参数，缺用户独立标签 | 自适应成效声明 | RQ-03/05/07/11 的独立标签与对照，不拿自身 lookup 当真值 |

## 11. Recommended Next Step

1. **立即复用**：EPUB 导入/书架、Room 核心表及显式迁移、纯 Kotlin 抽取/token/lemma、事件落库器。现有测试和文档可作回归线索，但须重跑当前工作树。
2. **优先改造**：先修复构建环境并验证未提交 Reader；接着完成位置/会话与任意未提示词点击的可观察薄片，并按 PRD 收紧 lookup 事件。把目标词 spike 当技术候选，不当生产验收。
3. **冻结**：Tutor/LLM、完整模型算法、多级主动提示 UI；保留研究空间和版本化边界。
4. **替换的假设**：任何“只有目标词可点/目标词就是不会的词/未点击就是会”的隐含规则。词表只表达 Learning Goal；真实能力来自可解释证据。
5. **Technical Design 前先裁决**：D1 Preset 入口与现有派单如何合并；D2 任意词交互技术范围；lookup 字段与任意词 entry/lemma 失败语义；IRM-005 未解决的设备差异与 018 许可。算法阈值不需要现在拍死。

本审计的模块级源码索引见 [IRM Implementation Inventory v0.1](IRM%20Implementation%20Inventory%20v0.1.md)。
