# IRM Implementation Inventory v0.1

日期：2026-09-24。范围：`E:\IRM` 当前工作树（`master` / `2692a0e` 起点，含审计前未提交文件）。`[CODE]` 表示静态源码可见；`[DOC]` 表示历史报告/registry；当前工作树的构建和测试在 Gradle 本地 loopback 错误处停止，以下**没有**本轮运行通过声明。生命周期只以 [`workorders/registry.json`](../../workorders/registry.json) 为准。复用分类沿用 [主审计](IRM%20Existing%20Implementation%20Salvage%20Audit%20v0.1.md) 的 `REUSE / ADAPT / REPLACE / DEFER / DEAD`。

| Module / path | Responsibility and key interfaces | Consumers / storage | Evidence and test coverage | Current status / reuse |
|---|---|---|---|---|
| 应用入口 `app/.../MainActivity.kt`, `ui/IrmApp.kt`, `di/AppContainer.kt` | 构造 publication/词表仓库，书架打开转 ReaderActivity；五个一级入口 | UI、ViewModel；容器只装配导入、词表、Reader opener | `[CODE]` [MainActivity](../../app/src/main/java/com/irm/irm/MainActivity.kt):15、[Container](../../app/src/main/java/com/irm/irm/di/AppContainer.kt):37；`AppSmokeTest` 为历史设备测试 | 入口骨架 **ADAPT**；部分未提交，事件/字典/模型未接线 |
| 书架 `app/.../feature/library/**` | 文件选择、导入/删除/打开，`LibraryViewModel` 消费 `PublicationRepository` | `IrmApp`；Room books/chapters 及本地文件 | `[CODE]` [IrmApp](../../app/src/main/java/com/irm/irm/ui/IrmApp.kt):105、[ViewModel](../../app/src/main/java/com/irm/irm/feature/library/LibraryViewModel.kt):40；`BookImporterTest`、`BookImportMatrixTest` 源码存在 | 既有功能 **REUSE**；本轮未运行 |
| EPUB 导入 `app/.../data/publication/**`, `reader/readium/importer/**` | `BookImporter` 按流复制/哈希、校验、晋升、事务落库与失败补偿；`PublicationRepositoryImpl` 对外 | 书架；`books`/`chapters`，EPUB 文件 | `[CODE]` [BookImporter](../../app/src/main/java/com/irm/irm/data/publication/BookImporter.kt):34、[Readium inspector](../../app/src/main/java/com/irm/irm/reader/readium/importer/ReadiumPublicationInspector.kt):38；JVM 和设备导入测试源码 | **REUSE** 重排 EPUB；TXT/HTML/PDF 导入未见实现 |
| Reader `app/.../feature/reader/**`, `reader/readium/navigator/**` | `ReaderActivity` 承载 navigator、目录/前后章；`ReaderViewModel` 持有 Publication 和内存 locator | 书架打开；尚未调用 ReadingDao/事件/词典 | `[CODE]` [Activity](../../app/src/main/java/com/irm/irm/feature/reader/ReaderActivity.kt):37、[ViewModel](../../app/src/main/java/com/irm/irm/feature/reader/ReaderViewModel.kt):29；Reader 插桩测试源码未提交且本轮未跑 | registry 007 `PENDING`；**ADAPT** |
| IRM-005 词交互 spike `app/src/debug/**`, `spikes/readium-word-interaction/**` | 装饰点击、可见性/正确目标实验；debug-only | 测试/未来 reader bridge 设计；不写生产学习事件 | `[DOC]` [V01 报告](../spikes/IRM-005-v01-report.md) 记录 AVD 与真机差异；[独立审计](../qa/IRM-005/report.md) 记录 oracle/门禁局限 | 005 `DONE / CONDITIONAL GO`；实验方法 **ADAPT**，不直接移入生产 |
| 章节抽取 `app/.../data/chapter/**` | `ChapterResourceReader` 读 Readium 字节；`DefaultChapterTextExtractor` 输出 `ChapterText`/诊断 | 后续文本处理；尚不写 `chapters.processing_status` | `[CODE]` [Extractor](../../app/src/main/java/com/irm/irm/data/chapter/DefaultChapterTextExtractor.kt):25；`ChapterTextExtractorTest`、语料/设备抽取测试源码 | 009 `DONE`；核心 **REUSE**，缓存/消费 **ADAPT** |
| 纯文本内核 `core/text-processing/src/main/**` | XHTML 块抽取、稳定 anchor、句子切分、tokenizer、保守 lemmatizer；`TextProcessor`/`Lemmatizer` 端口 | 章节预处理及未来 matcher；无 Android/Readium 依赖 | `[CODE]` [DefaultTextProcessor](../../core/text-processing/src/main/kotlin/com/irm/textprocessing/DefaultTextProcessor.kt):28、[Lemmatizer](../../core/text-processing/src/main/kotlin/com/irm/textprocessing/lemma/ConservativeLemmatizer.kt):33；golden、纯度及语料测试源码 | 009/010/011 `DONE`；**REUSE**；无 POS tagging/WSD/可靠短语消歧 |
| 词表导入 `app/.../data/vocabulary/**`, `feature/vocabulary_import/**` | CSV 解析、预览、提交、启停、revision；`VocabularyListRepository` | 词表 UI；Room entry/list/revision/member | `[CODE]` [Importer](../../app/src/main/java/com/irm/irm/data/vocabulary/VocabularyListImporter.kt):54、[UI ViewModel](../../app/src/main/java/com/irm/irm/feature/vocabulary_import/VocabularyImportViewModel.kt):27；JVM/Room/UI 测试源码 | 012 `DONE`；Learning Goal 基础 **ADAPT**，不是能力判断 |
| Occurrence / matcher `core/domain/.../model/Occurrence.kt`, `ports/TextProcessingPorts.kt`, Room occurrence 表 | 文本事实身份、匹配端口；还无生产 matcher/cache 编排 | 未来 Reader 和提示；`text_occurrences` 尚无证实的实际生产写入 | `[CODE]` [Matcher port](../../core/domain/src/main/kotlin/com/irm/domain/ports/TextProcessingPorts.kt):27、[DAO](../../app/src/main/java/com/irm/irm/data/local/db/IrmDaos.kt):208；013 派单书定义三切片 | 013 `IN_PROGRESS`；**ADAPT**，不能将 occurrence 当 encounter |
| 学习事件 `core/domain/.../events/**`, `app/.../data/events/**` | `LearningEventFactory`、`EventRecorder`、Room 事务/dedupe；输入必须由真实调用方提供 | `learning_events`；生产 Reader 当前无调用方 | `[CODE]` [Recorder](../../app/src/main/java/com/irm/irm/data/events/RoomEventRecorder.kt):20、[local source](../../app/src/main/java/com/irm/irm/data/events/RoomEventLocalSource.kt):26；`RoomEventRecorderTest` 源码 | 015 `DONE`；存储 **ADAPT** 以承接新 lookup 字段与行为 |
| 用户词状态 `core/domain/.../model/UserWordState.kt`, `ports/LearnerModel.kt`, Room state 表 | score/confidence/计数/时间/版本/人工覆盖；投影端口 | 尚无生产投影、读取或 UI；`user_word_states` | `[CODE]` [State](../../core/domain/src/main/kotlin/com/irm/domain/model/UserWordState.kt):24、[DAO](../../app/src/main/java/com/irm/irm/data/local/db/IrmDaos.kt):251；domain 不变量测试源码 | 020 `BLOCKED`；语义/表 **ADAPT**，算法与真实更新未实现 |
| 策略/提示 `core/domain/.../model/Intervention.kt`, `policy/**`, `ports/InterventionEngine.kt` | 决策输入、参数与纯函数端口 | 生产树无引擎和 Reader 消费者 | `[CODE]` [Context](../../core/domain/src/main/kotlin/com/irm/domain/model/Intervention.kt):10、[port](../../core/domain/src/main/kotlin/com/irm/domain/ports/InterventionEngine.kt):13；policy 默认值测试源码 | 017 `BLOCKED`；契约 **ADAPT**；主动提示算法待研究 |
| 词典 `core/domain/.../model/Dictionary.kt`, `ports/DictionaryService.kt`, Room dictionary 表 | 词义对象与查询端口、可存 senses 的表 | 无生产 service、数据导入或 lookup UI | `[CODE]` [port](../../core/domain/src/main/kotlin/com/irm/domain/ports/DictionaryService.kt):13、[DAO](../../app/src/main/java/com/irm/irm/data/local/db/IrmDaos.kt):257 | 018 许可 `BLOCKED`；边界 **ADAPT**，发布数据待授权 |
| 分析/隐私 `core/domain/.../ports/AnalyticsRepository.kt`, `PrivacyRepository.kt` | 未来统计/导出契约 | 无生产实现与 UI | `[CODE]` [Analytics](../../core/domain/src/main/kotlin/com/irm/domain/ports/AnalyticsRepository.kt):10、[Privacy](../../core/domain/src/main/kotlin/com/irm/domain/ports/PrivacyRepository.kt):14 | 022/023 `BLOCKED`；**DEFER** 至核心闭环后 |
| AI / Tutor | 生产源码未发现客户端、prompt runner、tutor 业务 | 无 | `[CODE]` 限定在生产源码清单与调用搜索；Charter Phase III 要求暂缓 | **DEFER**；没有足够证据判 `DEAD` |

## Room v1 数据实体索引

以下是 `[CODE]` schema 能表达的内容，不表示表已有真实用户记录。证据为 [`IrmEntities.kt`](../../app/src/main/java/com/irm/irm/data/local/db/IrmEntities.kt):14、[`IrmDatabase.kt`](../../app/src/main/java/com/irm/irm/data/local/db/IrmDatabase.kt):9 和 [`IrmDaos.kt`](../../app/src/main/java/com/irm/irm/data/local/db/IrmDaos.kt):14。数据库 version 为 1、导出 schema；`IrmDatabaseFactory` 仅 `Room.databaseBuilder(...).build()`，未见破坏性迁移回退。

| Entity / primary key | Relationship and persistence meaning | Migration relevance |
|---|---|---|
| `books` / `book_id` | `content_hash` 唯一；本地路径、元数据、导入状态 | 复用文档身份，需核对未来内容版本口径 |
| `chapters` / `chapter_id` | FK → book；spine/href、处理状态、文本 hash、token 数 | 013 缓存可增量使用；当前抽取器不写处理列 |
| `reading_positions` / `book_id` | FK → book；locator JSON/hash、href、进度与更新时间 | 字段已备，Reader 尚不读写；locator hash 不应含 progression |
| `reading_sessions` / `session_id` | FK → book；起止/活跃时间、累计时长、起止 locator | 字段已备，会话生命周期用例尚缺 |
| `vocabulary_entries` / `vocabulary_entry_id` | `(language, normalized_lemma, entry_type)` 唯一，共享词项 | 任意未列词 lookup 的 entry 建立/词形失败语义待定 |
| `vocabulary_lists` / `list_id` | 名称、启停、active revision | 可表达 Learning Goal 来源，不表达会不会 |
| `vocabulary_list_revisions` / `revision_id` | FK → list；source hash、修订号与导入计数 | 留住目标词表历史 |
| `vocabulary_list_members` / `(revision_id, vocabulary_entry_id)` | FK → revision/entry；展示词、释义、POS/rank | 目标成员不是知识证据；`gloss_zh` 不等于授权词典 |
| `text_occurrences` / `occurrence_id` | FK → book/chapter/可空 entry；文本偏移、句子、locator/version | 文本事实与行为分离；生产匹配/缓存仍需落地 |
| `learning_events` / `event_id` | 可空 FK → session/book/chapter/entry/occurrence；dedupe 唯一、payload JSON、schema/算法版本 | 复用 append-only 骨架；lookup 所需关联/提示字段需审视 |
| `user_word_states` / `vocabulary_entry_id` | FK → entry；可空 score、confidence、计数、时间、版本 | 可做可重建投影；当前无生产 updater/read UI |
| `dictionary_entries` / `dictionary_entry_id` | lemma/locale/version 唯一，senses JSON | 表可留；发布数据许可、服务与覆盖待解决 |

### 调用链边界速查

- **Document Import → Reader**：书架经 `PublicationRepository` 获得 book，再启动 Reader；Reader 用同一本地 EPUB 文件重新打开 Readium。当前 Reader 代码未提交且本轮未运行。
- **Reader → Word Interaction → Lookup**：生产链在 Reader 处中断；debug spike 只提供候选实现和历史实验。
- **Lookup → Vocabulary State → Persistence**：Recorder 和表存在，事件生产者与投影实现/消费缺失。`UserWordState` 是数据契约，不是运行中的模型。
- **Ability / Goal → Decision → Prompt**：词表导入可表达 Goal 数据；Ability Preset 未实现，InterventionEngine 只有端口；无生产 prompt 决策/展示。
