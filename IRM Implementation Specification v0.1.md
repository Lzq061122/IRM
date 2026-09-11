# Immersive Reading Mentor — Implementation Specification v0.1

> 状态：待产品确认的开发基线（Draft for Approval）  
> 日期：2026-09-07  
> 范围：Android-first MVP；不包含业务代码  
> 原始需求：`Immersive Reading Mentor（IRM）产品规划 → 正式开发派单规格.md`

---

# A. Executive Summary

IRM 的 MVP 应被定义为“一个能从真实英文阅读行为中积累可解释词汇证据的本地优先 EPUB 阅读器”，而不是 AI 阅读器，也不是背词软件。

本规格作出五个关键修正：

1. **`UNSEEN` 改为 `UNOBSERVED`。** 系统未观察到证据，不等于用户不认识。词汇熟悉度由“分数 + 证据置信度 + 可选人工覆盖”共同表达，UI 状态只是投影。
2. **Encounter 不是“章节中出现”。** 只有目标词进入可视区域并满足最小可见时间，才生成一次可用于学习模型的 confirmed encounter；预处理时发现的出现只叫 occurrence。
3. **Discovery 不宣称用户学会了新词。** 默认文案使用“首次遇见目标词/Target word discovered”，轻量、限频、可关闭；展示本身记录为 intervention，不能冒充 lookup。
4. **MVP 不依赖 LLM。** 查词先用本地词典的简短候选义项；真正的语境义项选择、长难句辅助和 Mentor 延后。网络与 AI 失败不能破坏阅读主路径。
5. **技术栈推荐原生 Android/Kotlin + Jetpack Compose + Readium Kotlin Toolkit + Room。** EPUB 渲染、稳定位置、正文交互是最大技术风险。Readium Kotlin 对 Android 有成熟的 publication/navigator 能力；Flutter 虽利于跨平台，但其 EPUB 交互需要自建或桥接大量关键能力。跨平台可能性通过纯 Kotlin 领域接口、稳定事件协议和数据导出保留，不在 MVP 启动 KMP。

MVP 成功标准不是“功能很多”，而是以下闭环稳定成立：

```text
合法 EPUB 导入 → 连续阅读/恢复位置 → 目标词匹配
→ 可解释 encounter → 轻量 discovery → 点击查词
→ 事件落库 → 词汇画像更新 → 基础统计可核对
```

最大的 go/no-go 风险是：Readium 渲染内容中能否稳定实现目标词定位、点击和可视曝光，同时不破坏排版、翻页、链接与文本选择。必须先做 IRM-005 技术尖刺。

---

# B. Product Definition

## B1. Target User

首要用户：

- 中文母语、具备基本英语阅读能力，想开始或保持英文原版阅读的大学生及年轻成人；
- 能阅读通俗小说/非虚构内容，但会被局部词汇困难打断；
- 愿意查词，但不愿先接受长时间水平测试或切换到传统背词流程；
- 首版使用 Android 手机，导入无 DRM 的 reflowable EPUB。

首版不针对：零基础学习者、儿童、专业出版工作流、DRM 电子书消费者、以 PDF 论文精读为主的用户。

## B2. Core Problem

现有阅读器通常只回答“这个词是什么意思”，学习软件通常要求用户离开阅读去完成训练。IRM 要解决的是：在尽量不打断真实阅读的前提下，持续积累“用户对哪些词可能需要帮助”的证据，并据此控制帮助的时机与强度。

## B3. Value Proposition

- 用户无需初测即可开始读书；
- 查词、重复遇见和复习行为自然形成个人词汇画像；
- 帮助是轻量、可撤销、可关闭的，不接管阅读；
- 数据默认保存在本机，行为模型可解释；
- 研究者未来可基于结构化事件验证假设，而不需要重写阅读器。

## B4. Non-goals（MVP）

- 不做通用 EPUB 阅读器的完整兼容性竞赛；
- 不支持 DRM、PDF、TXT、网页抓取、云同步、多端同步；
- 不做聊天机器人、整章总结、自动翻译、书籍推荐；
- 不做完整词典产品、发音训练或传统 SRS 课程；
- 不声称通过被动行为准确测出用户“真实词汇量”；
- 不建立服务端数据平台或在线账号系统；
- 不对 fixed-layout EPUB 承诺词汇追踪能力。

## B5. Design Principles

1. 阅读主路径永远优先；任何学习反馈都可忽略、关闭或稍后处理。
2. 明确区分事实、推断与展示：occurrence 是文本事实，encounter 是行为近似，familiarity 是推断。
3. 缺失证据不当作负面证据；未查词仅在合格曝光后作为很弱的正面证据。
4. 默认本地优先、最少权限、最少上传。
5. 业务规则只通过用例/领域服务修改数据，UI 不直接写状态表。
6. 事件先落库、投影可重建；但不引入完整 Event Sourcing 基础设施。
7. 可运行 > 可测试 > 可观察 > 可扩展 > 理论完美。
8. 所有“智能”都要能回答：依据是什么、置信度多高、用户能否纠正。

---

# C. Requirements Review

| Area / Requirement | Decision | Review |
|---|---|---|
| EPUB 导入、章节、阅读、进度 | KEEP | MVP 主路径。限定无 DRM、reflowable EPUB 2/3；fixed-layout 可拒绝或只读、不做词汇功能。 |
| 字号、行距、明暗主题 | KEEP | 阅读器最低可用性，不是 polish。首版保留有限档位，避免自建复杂主题系统。 |
| 单词点击 | KEEP / SPIKE | 核心能力，也是最大工程风险。先验证 Readium WebView/JS bridge、稳定 locator 与排版影响。 |
| TXT/PDF/Web Article | DEFER | 会分裂解析、位置和交互模型；MVP 明确不支持。 |
| 词汇表导入 | MODIFY | MVP 先支持 UTF-8 CSV/TSV（必需列 `lemma`，可选释义/词性），内置考试词表不是先决条件。需预览、错误报告、版本与删除策略。 |
| tokenization/normalization/lemmatization | MODIFY | 做英语规则型管线和不规则词表；保留原 token。MWE、复杂短语、完整 POS 消歧延后。 |
| phrasal verbs / multi-word expressions | DEFER | 没有短语边界与语义消歧时误报高；数据模型预留 `entryType`，MVP 只匹配单 token lemma。 |
| 五段词汇状态 | MODIFY | 状态仅为 UI 投影。底层保存 nullable score、confidence、evidence counts 和 override；`UNSEEN` 改名 `UNOBSERVED`。 |
| Encounter/Lookup/Review | MODIFY | MVP 有 Encounter、Lookup、ReadingSession、DiscoveryShown；Review UI 延后，事件类型与接口预留。 |
| Word Discovery | MODIFY | 首次“confirmed encounter”触发候选；限频、批处理、可关闭。不要把它描述成“用户学会了新词”。默认不自动展示可能错误的语境义。 |
| Contextual Lookup：lemma、中文义、原句 | MODIFY | MVP 为本地词典候选义 + 当前句；不要承诺“最可能语境义”。若只能给多个义项，应清楚标记。 |
| 音标、发音、词性 | DEFER | P1。若词表自带 POS/音标可展示，但不作为 MVP 验收条件。 |
| LLM 语境解释 | DEFER | 延迟、费用、隐私和质量均会污染 MVP；接口预留，默认无网络。 |
| Progressive Assistance | DEFER | 分级框架合理，但难度判断与干预效果需要实验。MVP 只保留 `InterventionEngine` 和事件协议。 |
| 个人词汇库、原句、阅读后回顾 | MODIFY | 个人词汇库为 MUST；自动复习和 SRS 延后。仅保留最近一次/代表性原句，避免无限复制版权文本。 |
| Spaced repetition | DEFER | 在行为信号与阅读闭环未验证前会把产品拉回背词 App。 |
| Basic Analytics | KEEP | 只展示进度、有效阅读时间、目标词 encounter、discovery、lookup、状态分布。研究指标留查询能力，不堆 Dashboard。 |
| Mentor | DEFER | 保留接口与事件，不创建聊天入口。 |
| 无初始词汇测试（H1） | KEEP AS EXPERIMENT | 降低首次使用摩擦，合理；但冷启动期模型置信度低。允许用户可选“我认识/需要学习”纠正，不强制测试。 |
| Local-first | KEEP | 与隐私和离线阅读一致。遥测默认关闭；所有学习记录可清除。 |

明显需要删除或纠正的设计：

- 删除“未查询 = 认识”的任何直接规则；只能在合格曝光、重复出现、没有其他中断信号时形成封顶的弱证据。
- 删除“首次出现在已解析章节 = encounter”的定义；解析/预加载不能制造行为。
- 删除 MVP 的“当前语境下最可能词义”硬承诺；本地词典无法稳定保证，LLM 又不应成为主路径依赖。
- 删除 `sourceBook`、`sourceSentence` 直接塞入 `UserWordState` 的反范式设计；来源属于事件/例句表，状态是聚合。

---

# D. MVP Scope

## MUST

- Android 单用户、本地优先；支持系统文件选择器导入无 DRM reflowable EPUB；
- 书架、章节导航、连续阅读、位置恢复；字号、行距、浅色/深色；
- CSV/TSV 词表导入、校验、启用/停用、版本记录；
- 英文句子切分、tokenization、大小写/标点/possessive/contraction 基础规范化、规则型 lemma；
- 单 token 词项匹配与章节预计算；
- 目标词点击查词，显示 lemma、词典候选中文义、当前句；
- occurrence 与 confirmed encounter 分离；事件幂等、会话化落库；
- Discovery 限频、可关闭、可访问；
- familiarity v0 与 UNOBSERVED/ENCOUNTERED/LEARNING/FAMILIAR/MASTERED 投影；
- 词汇库与六项基础统计；
- 清除单书记录、清除全部学习记录、删除书/词表的明确语义；
- 固定 EPUB/NLP 测试语料、崩溃恢复、离线可用。

## SHOULD

- 导入内容 hash 去重；损坏/不支持 EPUB 的可理解错误；
- 用户对词手动标记“认识/学习中/清除人工判断”；
- 词表导入预览、失败行导出/展示；
- 代表性例句和最近一次查词来源；
- 数据库调试导出（仅开发版）和匿名研究事件导出（用户主动操作）；
- 低端设备性能基线与无障碍标签。

## COULD

- 滚动/分页模式二选一设置；
- 内置一份许可明确的小型示例词表和公版 EPUB；
- 查词历史筛选；
- Discovery 本次会话暂停；
- 本地音标/词性（如果词典数据自然提供）。

## WON'T（v0.1）

- LLM、云账户、同步、遥测默认上传；
- PDF/TXT/Web、DRM、fixed-layout 词汇追踪；
- MWE/phrasal verb 自动识别；
- 自动长难句干预、完整翻译、聊天 Mentor；
- SRS、打卡、排行榜；
- iOS/桌面版或 Kotlin Multiplatform 工程；
- 宣称科学测量词汇量或学习效果。

---

# E. Key Design Decisions

## E1. 三种不同的“出现”

```text
Occurrence: 文本处理发现某 lemma 位于某 chapter/locator（文本事实）
Exposure candidate: occurrence 进入可视区域（UI 观测）
Confirmed encounter: 满足可见性/停留/去重规则（行为近似）
```

MVP confirmed encounter 建议规则：目标词至少 50% 可见，连续可见 1.5 秒；或用户直接点击该词。相同 `book + canonicalLocator + lemma` 在同一 reading session 内只计一次；跨会话至少间隔 30 分钟才产生新的计分 encounter。阈值必须配置化并写入 `algorithm_version`。

这仍不能证明用户真的读到了词，因此事件中保存 `evidenceQuality`，研究分析不得把它当作 ground truth。

## E2. 稳定位置

- 书籍位置使用 Readium Locator（href + progression + text before/highlight/after）作为外部语义；
- 数据库另存 `locatorHash` 便于幂等；
- 不以屏幕页码作为稳定 ID，因为字号、设备和主题会改变分页；
- token ID 由 `bookContentHash + resourceHref + normalizedTextOffset + surface` 派生。若 DOM 注入无法保持 offset，技术尖刺必须给出替代映射并记录限制。

## E3. Discovery 策略

- eligible：目标词、首次 confirmed encounter、未被人工标记为 KNOWN、该词未展示过 Discovery；
- 同屏多次：按 lemma 去重；
- 一句多个：单条最多展示 1 个，其余进入批次计数；
- 10 秒最多 1 条、每会话最多 5 条；超过时展示一次“本段发现 4 个目标词”的非阻塞汇总；
- 快速翻页、可见不足、应用后台、导入预处理：只记录 occurrence，不展示；
- 用户可永久关闭、会话暂停、点击查看；
- 默认胶囊展示 `发现目标词 · peculiar`，不自动展示中文义。点击才进入 lookup；若产品坚持自动释义，必须记录 `DISCOVERY_MEANING_SHOWN`，且 learner model 不把它当作用户主动查询。

## E4. 状态与人工纠正

- 系统状态是推断，不是事实；
- 用户可设置 `KNOWN` 或 `LEARNING` override，优先于算法投影；
- override 不删除原事件，便于审计；
- 清除 override 后重新按事件重建；
- `MASTERED` 不是永久勋章，可因时间衰减回到 FAMILIAR；UI 应避免惩罚性文案。

## E5. 删除语义

- 删除书：默认删除书文件、章节/occurrence/进度；保留已聚合词汇证据会导致不可解释，因此 MVP 默认级联删除该书产生的事件并重建受影响词状态。界面必须明确提示。
- 删除词表：删除成员关系和预计算 match，不删除词典词项；历史事件保留但从当前目标词统计中排除。提供“同时清除此词表相关学习记录”的显式二次选项。
- 修改词表：创建新 revision；重新匹配受影响章节，不改写历史事件。

## E6. Dictionary 与 AI 边界

- `DictionaryService` 是接口；MVP 实现 `LocalDictionaryService`；
- lookup cache 的 key 为 `lemma + dictionaryVersion + locale`；
- 网络/LLM provider 未来只能作为可选增强，失败时回退本地；
- 发送到 LLM 的最小上下文默认为当前句，不发送整章、书名、事件历史或用户身份；
- 客户端发布版不内置供应商密钥。若未来接入，应通过自有后端发放短期凭证，或让用户自带密钥并使用 Keystore 保护。

---

# F. User Flow

## F1. Happy Path

1. 首次打开：展示一句价值说明与“本地保存”提示；不要求登录，不做强制词测。
2. 空书架：用户通过系统文件选择器选择 `.epub`。
3. 导入：复制到 app-specific storage，计算 SHA-256，校验容器、metadata、spine、布局与 DRM；显示进度。
4. 成功：书籍进入 READY；后台提取章节文本。若为 fixed-layout/DRM，说明不支持并不写入可阅读书架。
5. 词表：用户导入 CSV/TSV，先预览有效/重复/失败行，再确认。没有词表也允许普通阅读，但不产生目标词 Discovery。
6. 打开书：创建 ReadingSession，恢复最后 Readium Locator，载入当前资源；预处理缺失时异步处理。
7. 阅读：目标词 occurrence 被桥接层映射到稳定 token；符合曝光规则后记录 EncounterEvent。
8. Discovery：InterventionEngine 判断 eligible 与 cooldown；UI 显示短暂胶囊；记录 DiscoveryShownEvent。
9. Lookup：用户点击目标词；立即打开底部面板和原句，本地词典返回释义；记录一次幂等 LookupEvent。
10. 重复 encounter：按跨会话/间隔规则记录；learner model 更新 score/confidence，投影 UI 状态。
11. 退出/后台：保存 Locator，结束或暂停 ReadingSession；只计算前台且有阅读活动的 active time。
12. 词汇库/统计：Room 聚合查询返回当前目标词分布和可核对的计数。

## F2. 异常与恢复

- 文件损坏：导入状态 FAILED，展示原因与重试/移除；不得留下半本书。
- 重复导入：按 content hash 提示“已在书架”，可直接打开；不复制第二份。
- 解析慢：书籍显示 PROCESSING；允许解析完成前打开已可读章节，但词汇功能显示“正在准备”。
- 无词表：阅读正常，入口提示导入；不伪造 encounter。
- 词表错误：展示行号与原因；有效行可选择继续导入，原文件不修改。
- 离线：阅读、查本地词典、事件与统计全部可用。
- 进程被杀：最后节流保存的位置可能落后不超过 5 秒/一次可见位置变化；下次恢复最后成功事务。
- JS bridge 失败：禁用本章的词汇交互并记录本地诊断，不影响翻页；向用户显示一次轻提示。
- 数据库写失败：内存队列有限重试；不能静默更新 UI 成“已记录”。

---

# G. Domain Model

## G1. Aggregate Overview

```text
Book 1─* Chapter 1─* TextOccurrence
Book 1─1 ReadingPosition
Book 1─* ReadingSession

VocabularyList 1─* VocabularyListRevision 1─* VocabularyListMember *─1 VocabularyEntry
VocabularyEntry 1─0..1 UserWordState

ReadingSession 1─* LearningEvent
LearningEvent *─0..1 VocabularyEntry
LearningEvent *─0..1 TextOccurrence
```

## G2. Core Entities

### Book

- ID: UUID `bookId`
- Fields: `contentHash`, `title`, `authorsJson`, `language`, `sourceFileName`, `localUri`, `coverPath?`, `layoutType`, `drmStatus`, `importStatus`, `createdAt`, `updatedAt`, `lastOpenedAt?`
- Lifecycle: IMPORTING → VALIDATING → READY | FAILED → DELETING → DELETED
- Invariant: active rows have unique `contentHash`。

### Chapter

- ID: UUID `chapterId`
- FK: `bookId`
- Fields: `spineIndex`, `resourceHref`, `title?`, `mediaType`, `linear`, `textHash?`, `processingStatus`, `processorVersion?`, `tokenCount?`
- Lifecycle: PENDING → PROCESSING → READY | FAILED；源书变化时 STALE → PROCESSING。

### ReadingPosition

- ID/FK: `bookId`（一书一行）
- Fields: `locatorJson`, `locatorHash`, `resourceHref`, `progression?`, `totalProgression?`, `updatedAt`, `appVersion`
- Lifecycle: upsert；删书级联删除。

### VocabularyEntry

- ID: UUID `vocabularyEntryId`
- Fields: `lemma`, `normalizedLemma`, `language`, `entryType=SINGLE_WORD`, `defaultPos?`, `createdAt`
- Invariant: MVP 唯一键 `(language, normalizedLemma, entryType)`。

### VocabularyList / Revision / Member

- `VocabularyList`: `listId`, `name`, `sourceType`, `activeRevisionId`, `enabled`, timestamps。
- `VocabularyListRevision`: `revisionId`, `listId`, `revisionNumber`, `sourceHash`, `importedAt`, `validCount`, `rejectedCount`。
- `VocabularyListMember`: `(revisionId, vocabularyEntryId)`，另有 `displayWord`, `glossZh?`, `pos?`, `rank?`, `metadataJson?`。
- 修改不原地覆盖 revision；同 source hash 幂等。

### TextOccurrence

- ID: deterministic UUID/hash `occurrenceId`
- Fields: `bookId`, `chapterId`, `vocabularyEntryId?`, `surface`, `normalized`, `lemma`, `sentenceText`, `sentenceHash`, `resourceHref`, `textStart`, `textEnd`, `locatorJson`, `locatorHash`, `processorVersion`
- 含义：文本中的位置，不代表用户看过。
- 隐私：句子只存当前 occurrence 所在句，设置最大 500 字符；不进遥测默认出口。

### LearningEvent

- ID: UUID `eventId`
- Fields: `eventType`, `schemaVersion`, `occurredAt`, `recordedAt`, `sessionId?`, `bookId?`, `chapterId?`, `vocabularyEntryId?`, `occurrenceId?`, `dedupeKey`, `payloadJson`, `algorithmVersion?`
- 类型：`ENCOUNTER_CONFIRMED`, `LOOKUP_OPENED`, `DISCOVERY_SHOWN`, `USER_WORD_OVERRIDE`, `REVIEW_RESULT`（预留）、`ASSISTANCE_SHOWN`（预留）。
- Lifecycle: append-only；隐私删除时允许物理删除并重建投影。

### UserWordState

- ID/FK: `vocabularyEntryId`
- Fields: `score?`, `confidence`, `systemState`, `manualOverride?`, `encounterCount`, `lookupCount`, `qualifiedNoLookupCount`, `firstEncounterAt?`, `lastEncounterAt?`, `lastLookupAt?`, `lastEvidenceAt?`, `algorithmVersion`, `projectionVersion`, `updatedAt`
- `score=null` 且 `confidence=0` 表示未观察；不是 0 分。
- 这是可重建投影，不是事件真相。

### ReadingSession

- ID: UUID `sessionId`
- Fields: `bookId`, `startedAt`, `lastActiveAt`, `endedAt?`, `state`, `activeDurationMs`, `startLocatorJson`, `endLocatorJson?`, `endReason?`
- Lifecycle: STARTED → ACTIVE ↔ PAUSED → ENDED | ABANDONED_RECOVERED。

### DiscoveryDecision

- 不必单独持久化实体；以 `DISCOVERY_SHOWN/SUPPRESSED` 事件的 payload 保存 `policyVersion`, `reason`, `batchSize`。生产版可只保存 SHOWN；研究模式才保存 suppressed sampling，避免事件爆炸。

---

# H. Architecture

## H1. Module Boundary

```text
app / feature-* (Compose UI + ViewModels)
        ↓ calls use cases, observes Flow
domain (entities, repository ports, policies, learner model)
        ↓ interfaces only
data (Room repositories, file store, dictionary, preferences)
reader-readium (Readium adapter, locator, JS bridge)
text-processing (pure Kotlin pipeline)
```

建议初期使用单 Gradle app 加 package 边界，而不是一开始拆十几个 module。只有 `domain`、`text-processing`、`reader-readium` 在接口稳定或构建速度需要时再拆为独立 module。

## H2. Logical Components

- **Reader**：导入/open publication、chapter/spine、navigator、preferences、locator；不知道 familiarity。
- **TextProcessor**：纯函数式处理章节文本，输出 sentence/token/occurrence；不知道 UI/数据库。
- **VocabularyEngine**：词表版本、lemma membership、match；依赖 TextProcessor 输出。
- **EventStore**：事件校验、幂等 append、批量事务；不决定事件含义。
- **LearnerModel**：把 ordered events 投影为 UserWordState；不依赖 Compose/Readium。
- **InterventionEngine**：输入用户状态、当前上下文、session policy，输出 `Show/Batch/Suppress` decision；不直接显示 UI。
- **DictionaryService**：本地 lookup；未来 provider 可替换。
- **Persistence**：Room、文件和 DataStore；通过 repository ports 暴露。
- **Analytics**：只读聚合；不得反向修改事件或词状态。
- **Presentation**：Compose、ViewModel、Readium Fragment 宿主；只调用 use cases。

依赖规则：UI → domain ports；data/readium/text-processing → domain abstractions。`LearnerModel` 不调用 `InterventionEngine`，二者由用例编排，避免循环。Reader 的 JS bridge 只发 observation DTO，不写 Room。

## H3. Consistency Model

一次 confirmed encounter 在同一 Room transaction 内：

1. 幂等写 `LearningEvent`；
2. 更新 `UserWordState` 投影；
3. 返回 `ProjectionChange`；
4. 事务后调用 InterventionEngine；若展示成功再写 `DISCOVERY_SHOWN`。

事件是审计依据，投影用于快速 UI。MVP 不实现通用事件总线/Kafka/Event Sourcing 框架。

---

# I. Technical Stack Decision

## I1. Comparison

| Option | Strength | Critical weakness for IRM | Verdict |
|---|---|---|---|
| Flutter | 单代码库、UI 迭代快、未来多端直接 | EPUB 深度交互生态不稳定；要桥接原生 Readium 或自建 HTML renderer，token locator/selection/分页风险落在团队身上 | 不选 MVP |
| React Native | JS/TS 人才多，WebView 与 DOM 脚本自然 | EPUB 仍依赖 WebView/第三方 reader；原生桥接、生命周期和稳定 locator 同样复杂，依赖面更宽 | 不选 MVP |
| Android/Kotlin | Android 优先；Readium Kotlin 直接可用；Room/Compose/协程测试链完整 | iOS 需另做 UI/reader；Readium Fragment 与 Compose 需要互操作；仍需 JS bridge 尖刺 | **推荐** |
| Kotlin Multiplatform + 原生 UI | 可共享领域/NLP；保留各端 reader | 对单人 MVP 增加构建与抽象成本；Android 价值尚未验证 | P2 再评估 |

## I2. Final Recommendation

- Language/UI：Kotlin + Jetpack Compose；Reader 页面用 `AndroidView/FragmentContainerView` 承载 Readium `EpubNavigatorFragment`。
- EPUB：Readium Kotlin Toolkit 的 shared/streamer/navigator 模块，锁定一个已发布版本；升级单独派单，不跟业务混做。
- Persistence：Room + SQLite；小型用户设置用 DataStore。
- Concurrency：Kotlin Coroutines/Flow；章节处理在受控 dispatcher；长时间、需跨进程继续的导入/索引用 WorkManager。
- DI：优先构造函数注入；规模达到多个实现/测试装配痛点后再引入 Hilt，IRM-001 不强制。
- Serialization：kotlinx.serialization；时间统一 epoch milliseconds UTC，展示时转本地时区。
- Tests：JUnit、kotlinx-coroutines-test、Room instrumentation、Compose UI test、真实设备 smoke test。
- minSdk：以锁定的 Readium release 要求为下限，建议 23；compile/target 使用项目创建时当前稳定 SDK。

不在 MVP 启动 KMP。未来先把 `domain` 和 `text-processing` 保持 Android-free；当 Android 闭环验证后，再评估抽出 shared module。官方资料显示 Flutter 支持多平台，但平台特定能力仍需插件/原生集成；Readium Kotlin 直接提供 EPUB 2/3、Navigator、搜索/Decoration 和自定义 JavaScript interface，这更贴合本项目的核心风险。

---

# J. NLP Pipeline

## J1. MVP Pipeline

```text
EPUB Publication
→ 按 spine 提取 XHTML/文本与 resourceHref
→ 清理 script/style/noscript，保留段落边界与可回定位 offset
→ Sentence segmentation
→ Tokenization
→ Normalization
→ Lemmatization v0
→ Enabled vocabulary revisions membership match
→ TextOccurrence + chapter index cache
```

## J2. Local Processing Rules

全部在本地完成，不使用 LLM：

- Unicode NFC；保留原 surface；匹配用 `Locale.ROOT` lowercase；
- token 接受 Unicode English letters，内部 apostrophe/hyphen 按配置处理；
- 标点从边界剥离，但保存字符 offset；
- possessive：`student's → student`，复数 possessive `students' → student`；需避免把 `it's` 当作 `it` 的所有格；
- contractions：维护显式表，如 `can't → can + not`、`won't → will + not`、`I'm → I + be`。MVP 的点击面板仍以原 surface 为主；
- irregular verbs/nouns：版本化映射表，例如 `ran→run`, `went→go`, `children→child`；
- suffix rules：保守处理 `-s/-es/-ies/-ed/-ing`，只有候选 lemma 存在于启用词表或本地词典时才接受，减少 `sing→s` 一类误判；
- 大写：句首大写正常匹配；全大写缩写和非句首 Title Case 默认标记 `properNounCandidate`，无强词表命中则跳过；
- hyphenated：先尝试完整 surface 命中，再拆分；不自动生成 MWE；
- sentence：基于标点 + 缩写白名单的确定性 segmenter，保留最大长度与异常 fallback。

## J3. Versioning and Test Corpus

每个 occurrence 保存 `processorVersion`。算法变化不静默改写旧事件；只重建 chapter occurrence/match cache。固定语料必须覆盖：不规则动词、缩写、所有格、引号、破折号、章节标题、脚注、链接、斜体、跨 HTML 节点单词、Unicode apostrophe、专有名词、重复词和损坏 XHTML。

MVP 不做：统计 POS tagging、WordNet WSD、embedding、LLM lemma、短语识别。若规则误差超过验收阈值，再以接口替换，而不是先引入重量 NLP runtime。

---

# K. Learner Model v0

## K1. Representation

每个词保存：

```text
score: Double? in [0,1]       // 当前熟悉度估计；无证据时 null
confidence: Double in [0,1]   // 有多少独立、分散、质量合格的证据
manualOverride: KNOWN | LEARNING | null
```

模型是可解释启发式，不是词汇能力诊断。

## K2. Evidence Weights

使用 log-odds 累积，参数存放在 `FamiliarityPolicy(version)`：

| Evidence | Base delta | Notes |
|---|---:|---|
| 首次 confirmed encounter | 0.00 | 只建立 OBSERVED，不推断认识 |
| 直接点击并 lookup | -0.55 | 表示本次需要帮助，不等于完全不会 |
| Discovery 自动展示意义 | -0.05 | 若未来启用，仅表示被动帮助；MVP 默认不展示 |
| 合格的重复 exposure 且未 lookup | +0.10 | 从第 2 次开始；每词每日最多 2 次；不是单纯“不查词” |
| 跨天合格 exposure | 额外 +0.06 | 最多每日一次，鼓励分散证据 |
| 用户主动标记认识 | override | 不污染系统 score；UI 优先展示 KNOWN |
| Review correct（预留） | +0.45 × quality | MVP 无 Review UI |
| Review incorrect（预留） | -0.70 | 强负证据但不归零 |

“合格未 lookup”必须同时满足：confirmed encounter；词在屏至少 1.5 秒；不是快速翻页；该 occurrence 展示后 8 秒内未点击 lookup；会话未在 3 秒内离开/后台；不是 Discovery 自动给出意义；同词当日未超上限。它仍只是弱证据。

## K3. Formula

```text
if no scored evidence:
    score = null
    confidence = min(0.20, 0.08 * confirmedEncounterCount)
else:
    prior = 0.50
    decayedScore = prior + (previousScore - prior) * 2^(-daysSinceEvidence / 90)
    logit = ln(decayedScore / (1 - decayedScore))
    quality = visibilityQuality * spacingQuality * sourceDiversityFactor
    newScore = sigmoid(clamp(logit + baseDelta(event) * quality, -4, 4))
    confidence = 1 - (1 - previousConfidence) * (1 - evidenceConfidence(event) * quality)
```

为避免初值 0/1，计算时 clamp 到 `[0.02, 0.98]`。模型更新输入必须携带 `policyVersion`，事件重放得到相同结果。

## K4. UI Projection

```text
manualOverride == KNOWN                 → FAMILIAR（带“你已标记认识”）
manualOverride == LEARNING              → LEARNING（带人工标记）
confirmedEncounterCount == 0            → UNOBSERVED
score == null OR confidence < 0.20       → ENCOUNTERED
score < 0.65                             → LEARNING
score < 0.85 OR confidence < 0.70        → FAMILIAR
otherwise, with guardrails               → MASTERED
```

MASTERED guardrails：至少 8 次合格 encounter、至少 3 个不同日期、跨度至少 14 天、最近 5 次中 lookup 不超过 1 次。任一条件不满足，最高为 FAMILIAR。阈值是产品参数，不散落在 UI。

## K5. Scientific Caution

- lookup 受用户性格、上下文猜测、阅读目标影响；不是知识标签；
- 未 lookup 可能是跳读、没注意、懒得查；
- score 只用于个性化排序与干预，不用于对用户宣称“掌握率”；
- 若做实验，需独立前/后测提供外部效标，并记录算法版本和实验条件。

---

# L. Database Schema

Room/SQLite 建议表（类型省略处按 UUID TEXT、时间 INTEGER UTC ms）：

```text
books(
  book_id PK, content_hash UNIQUE, title, authors_json, language,
  source_file_name, local_uri, cover_path NULL, layout_type, drm_status,
  import_status, import_error_code NULL, created_at, updated_at, last_opened_at NULL
)

chapters(
  chapter_id PK, book_id FK→books ON DELETE CASCADE,
  spine_index, resource_href, title NULL, media_type, linear,
  text_hash NULL, processing_status, processor_version NULL, token_count NULL,
  UNIQUE(book_id, resource_href)
)

reading_positions(
  book_id PK/FK→books ON DELETE CASCADE,
  locator_json, locator_hash, resource_href, progression NULL,
  total_progression NULL, updated_at, app_version
)

reading_sessions(
  session_id PK, book_id FK→books ON DELETE CASCADE,
  started_at, last_active_at, ended_at NULL, state, active_duration_ms,
  start_locator_json, end_locator_json NULL, end_reason NULL
)

vocabulary_entries(
  vocabulary_entry_id PK, lemma, normalized_lemma, language,
  entry_type, default_pos NULL, created_at,
  UNIQUE(language, normalized_lemma, entry_type)
)

vocabulary_lists(
  list_id PK, name, source_type, active_revision_id NULL,
  enabled, created_at, updated_at
)

vocabulary_list_revisions(
  revision_id PK, list_id FK→vocabulary_lists ON DELETE CASCADE,
  revision_number, source_hash, imported_at, valid_count, rejected_count,
  UNIQUE(list_id, revision_number), UNIQUE(list_id, source_hash)
)

vocabulary_list_members(
  revision_id FK→revisions ON DELETE CASCADE,
  vocabulary_entry_id FK→entries,
  display_word, gloss_zh NULL, pos NULL, rank NULL, metadata_json NULL,
  PRIMARY KEY(revision_id, vocabulary_entry_id)
)

text_occurrences(
  occurrence_id PK, book_id FK→books ON DELETE CASCADE,
  chapter_id FK→chapters ON DELETE CASCADE, vocabulary_entry_id FK→entries NULL,
  surface, normalized, lemma, sentence_text, sentence_hash,
  resource_href, text_start, text_end, locator_json, locator_hash,
  processor_version
)

learning_events(
  event_id PK, event_type, schema_version, occurred_at, recorded_at,
  session_id FK→reading_sessions ON DELETE CASCADE NULL,
  book_id FK→books ON DELETE CASCADE NULL,
  chapter_id FK→chapters ON DELETE CASCADE NULL,
  vocabulary_entry_id FK→entries NULL,
  occurrence_id FK→occurrences ON DELETE SET NULL NULL,
  dedupe_key UNIQUE, payload_json, algorithm_version NULL
)

user_word_states(
  vocabulary_entry_id PK/FK→entries,
  score NULL, confidence, system_state, manual_override NULL,
  encounter_count, lookup_count, qualified_no_lookup_count,
  first_encounter_at NULL, last_encounter_at NULL, last_lookup_at NULL,
  last_evidence_at NULL, algorithm_version, projection_version, updated_at
)

dictionary_entries(
  dictionary_entry_id PK, normalized_lemma, locale, pos NULL,
  senses_json, dictionary_version,
  UNIQUE(normalized_lemma, locale, dictionary_version)
)
```

必要索引：

- `chapters(book_id, spine_index)`；
- `text_occurrences(chapter_id, text_start)`、`text_occurrences(vocabulary_entry_id, book_id)`；
- `learning_events(vocabulary_entry_id, occurred_at)`、`learning_events(book_id, occurred_at)`、`learning_events(session_id, occurred_at)`、`learning_events(event_type, occurred_at)`；
- `vocabulary_list_members(vocabulary_entry_id)`；
- `user_word_states(system_state, updated_at)`；
- `dictionary_entries(normalized_lemma, locale)`。

`payload_json` 只装事件特有、低查询频率字段；用于筛选/关联的字段必须正规化。启用 foreign keys。每个 schema migration 有自动测试和真实旧库 fixture。

---

# M. Interface Contracts

以下为接口级规格，命名可在实现时按 Kotlin 惯例微调：

```kotlin
interface PublicationRepository {
    suspend fun import(uri: Uri): ImportResult
    suspend fun open(bookId: BookId): OpenPublicationResult
    suspend fun delete(bookId: BookId, deleteLearningData: Boolean = true)
    fun observeBooks(): Flow<List<BookSummary>>
}

interface ReaderGateway {
    fun observeLocator(): Flow<PublicationLocator>
    fun observeVisibleOccurrences(): Flow<VisibilityObservation>
    fun observeWordTaps(): Flow<WordTap>
    suspend fun goTo(locator: PublicationLocator): NavigationResult
    suspend fun applyPreferences(preferences: ReaderPreferences)
}

interface TextProcessor {
    fun processChapter(input: ChapterText, config: ProcessorConfig): ProcessedChapter
}

interface Lemmatizer {
    fun candidates(token: Token): List<LemmaCandidate>
}

interface VocabularyMatcher {
    fun match(tokens: List<Token>, activeVocabulary: VocabularySnapshot): List<VocabularyMatch>
}

interface VocabularyListRepository {
    suspend fun previewImport(uri: Uri): ImportPreview
    suspend fun commitImport(previewId: PreviewId, name: String): ImportSummary
    suspend fun setEnabled(listId: ListId, enabled: Boolean)
    suspend fun delete(listId: ListId, learningDataPolicy: LearningDataPolicy)
}

interface EventRecorder {
    suspend fun record(event: NewLearningEvent): RecordResult // Inserted | Duplicate
    suspend fun recordBatch(events: List<NewLearningEvent>): BatchRecordResult
}

interface LearnerModel {
    fun apply(previous: UserWordState?, event: LearningEvent, policy: FamiliarityPolicy): ProjectionResult
    fun rebuild(events: List<LearningEvent>, policy: FamiliarityPolicy): UserWordState
}

interface InterventionEngine {
    fun evaluate(context: InterventionContext, policy: InterventionPolicy): InterventionDecision
}

interface DictionaryService {
    suspend fun lookup(query: LookupQuery): DictionaryResult
}

interface AnalyticsRepository {
    fun observeDashboard(scope: AnalyticsScope): Flow<DashboardMetrics>
}

interface PrivacyRepository {
    suspend fun clearBookLearningData(bookId: BookId): ClearResult
    suspend fun clearAllLearningData(): ClearResult
    suspend fun exportResearchData(options: ExportOptions): ExportResult
}
```

契约要求：

- 所有写方法返回 typed result，不用 `Boolean` 吞错误；
- 时间、ID、policy 通过参数/依赖注入，保证测试确定性；
- `VisibilityObservation` 不等于 EncounterEvent；由 `ConfirmEncounterUseCase` 应用阈值；
- `DictionaryResult` 明确 `Found / NotFound / Unavailable / InvalidQuery`；
- `InterventionDecision` 明确 `Show`, `Batch`, `Suppress(reason)`；
- Room entity、Readium class、Compose state 不穿越 domain boundary。

---

# N. Edge Cases

| Case | Required behavior |
|---|---|
| 一页大量生词 | 逐词 occurrence；encounter 可记录但计分限额；Discovery 限频并汇总，不连续弹窗。 |
| 同词连续出现 | locator 不同可有 occurrence；同 session/短间隔 encounter 去重；lookup 按每次面板打开但防抖。 |
| 词形变化 | 保存 surface 与 lemma；保守候选只在词表/词典存在时接受；歧义保留 reason/confidence。 |
| 专有名词 | Title Case 非句首/全大写默认候选跳过，除非词表明确包含；句首大写不得漏配。 |
| 多义词 | MVP 展示本地候选义而非声称已消歧；记录用户选中的 sense（若 UI 有选择）。 |
| 短语 | MVP 不自动匹配；词表导入时标记 unsupported row 或存为 disabled MWE。 |
| 快速翻页 | 不达 dwell 不产生 confirmed encounter；会话 active time 不累计高速滑过后的后台时间。 |
| 重复打开章节 | occurrence cache 复用；encounter 根据 session/间隔生成，不因解析重复。 |
| 离线 | 除未来 AI 外全部功能可用；不展示网络错误干扰阅读。 |
| AI API 失败 | MVP 不调用；未来 provider 超时立即回退本地并记录非敏感错误码。 |
| EPUB 异常 | 原子导入；FAILED 可重试；错误分 container/package/spine/resource/DRM/layout。 |
| 删除书 | 明确提示默认会删除该书事件并重建画像；事务 + 文件删除补偿，避免 DB/文件孤儿。 |
| 删除词表 | 默认保留历史事件但排除当前目标统计；可选清相关记录；词典 entry 不误删。 |
| 修改词表 | 新 revision、增量重匹配；历史事件不改写。 |
| 重复导入同书 | SHA-256 去重，直接打开已有书；metadata 相同但内容 hash 不同视为不同 edition。 |
| 跨 HTML 节点单词 | corpus 必测；若无法可靠回定位则不 instrument，并记录 skipped reason。 |
| 脚注/目录/版权页 | 仅 spine 中 linear content 默认计 encounter；目录、隐藏节点、aria-hidden 不计。 |
| 文本选择与单击冲突 | 长按选择优先；链接/脚注优先于 word lookup；边缘翻页区与词点击分离。 |
| 字号/旋转改变分页 | locator 基于 href/text context 恢复，不存页码；布局后重新观察，不重复计分。 |
| 时钟变化 | 记录 wall clock + session monotonic duration；负间隔按 0 处理并诊断。 |

---

# O. Performance Strategy

## O1. Budgets（中档 Android 真机，release build）

- 阅读翻页/滚动保持感知流畅；主线程单帧工作目标 < 8 ms，绝不做解析或 DB 批写；
- 已导入书打开至首屏可读：p50 < 800 ms，p95 < 2 s（不含首次大型书验证）；
- 点击词至底部面板骨架：< 100 ms；本地释义显示 p95 < 250 ms；
- JS bridge 点击到 Kotlin 收到：p95 < 80 ms；
- 当前章节预处理：普通 10k 词章节 p95 < 1 s 后台完成；
- position 丢失窗口 ≤ 5 秒或一次资源切换；
- 单次批量事件事务建议 ≤ 50 条或 ≤ 500 ms flush；
- 10 万 learning events 下 Dashboard 首屏聚合 p95 < 500 ms。

## O2. Tactics

- 导入时只同步完成安全校验与可打开性；章节按当前、下一章、其余顺序处理；
- chapter cache key：`bookContentHash + resourceHref + processorVersion + activeVocabularyRevisionSetHash`；
- 文本抽取/tokenization/match 使用 background dispatcher；UI 只接收紧凑 DTO；
- JS 只包裹/观察目标匹配 token，不给全文每个词加桥接开销；批量上报 visibility；
- position 更新 debounce 1–2 秒，onStop 强制 flush；
- 事件幂等键在客户端生成，Room transaction 批写；
- Analytics 用 SQL 聚合与必要索引；数据量证明需要前不建复杂 materialized view；
- WorkManager 仅用于需要跨进程继续的导入/全书索引，前台当前章用协程；
- 基准必须在真实 release build/真机，不用 emulator 数字作为验收。

---

# P. Privacy Strategy

| Zone | MVP policy |
|---|---|
| Local | EPUB 文件、词表、位置、句子片段、事件、模型、统计都在 app-specific storage/Room。系统文件选择器授予 scoped access，不请求广泛存储权限。 |
| Cloud | 无账号、无同步、无服务端数据库。 |
| LLM API | MVP 无。未来默认关闭；仅在用户动作后发送当前 sentence + selected token + locale，先展示数据说明。 |
| Telemetry | 默认关闭。崩溃报告也需显式 opt-in，并去除书名、句子、文件路径、lemma/event payload。 |
| API key | 不进源码、不明文 DataStore。未来生产密钥放后端；BYOK 使用 Android Keystore 保护。 |
| Export | 用户主动导出；默认去掉原句/书名，以随机 subject/book ID；研究导出显示字段清单。 |
| Delete | 提供删除书、清单书学习记录、清除全部学习记录；完成后重建投影并删除缓存。 |
| Retention | 本地事件默认保留直到用户删除；代表性原句长度/数量受限。研究模式另行同意。 |

隐私不是仅靠“本地”完成：本机备份、调试日志、崩溃 SDK、导出文件都可能泄露。发布前必须检查 Android backup 配置、日志脱敏、截图/最近任务预览策略和第三方 SDK 清单。

---

# Q. Testing Strategy

## Q1. Test Pyramid

- Unit：normalizer、tokenizer、lemmatizer、matcher、dedupe key、familiarity、Discovery policy、active-time accounting。
- NLP golden：固定输入 → sentence/token/lemma/offset/locator 输出；processorVersion 变更需显式更新 golden 并评审差异。
- Database：约束、cascade、transaction rollback、幂等、migration、10 万事件查询性能。
- Reader integration：真实 EPUB 导入、spine/TOC、位置恢复、主题/字号、旋转、后台恢复。
- Bridge：点击 surface/lemma/sentence/locator 正确；IntersectionObserver 批量、快速翻页不计；链接/选择不冲突。
- State transition：UNOBSERVED 语义、lookup 后不会归零、时间衰减、override、重放确定性、删除书后重建。
- Event logging：一次用户动作对应预期事件，重试不重复，schema/policy version 完整，payload 无禁传字段。
- UI：空态、导入错误、Discovery cooldown、lookup sheet、词汇筛选、统计、深浅主题、TalkBack 基础路径。
- Resilience：进程杀死、磁盘满、损坏 EPUB、bridge 超时、DB 事务失败、时钟跳变。

## Q2. Fixed Corpus

至少包含：

1. 小型合法 EPUB 2；
2. 小型合法 EPUB 3 reflowable；
3. fixed-layout（预期拒绝/降级）；
4. DRM/加密样本（预期拒绝，需合法构造测试 fixture）；
5. 缺 container/package/spine 的损坏样本；
6. 复杂 CSS、脚注、链接、图片、跨节点 inline markup；
7. 英文 NLP 文本 golden 与 200+ 人工标注 token/lemma；
8. 许可明确的公版/自制内容，仓库中记录来源和许可。

## Q3. Quality Gates

- PR/派单完成需 lint、unit、受影响 instrumentation tests 全绿；
- NLP golden precision：目标词匹配 precision ≥ 97%，recall ≥ 95%（在固定 corpus；MWE 不计）；
- bridge spike：支持的 EPUB corpus 上点击映射正确率 ≥ 98%，无明显排版破坏；
- familiarity 重放 100% deterministic；
- 所有删除操作有自动测试；
- release build 在至少一台低端/一台主流真机完成 smoke test。

---

# R. Open Questions / Design Decisions

| Question | Why it matters | Options | Recommendation | Need experiment? |
|---|---|---|---|---|
| encounter 应由什么触发？ | 决定模型证据质量 | 章节出现 / 上屏 / dwell / 点击 | 50% 可见 + 1.5s 或点击；保存质量 | 是，IRM-005/016 |
| Readium 能否稳定 word tap + locator？ | 是整个闭环的技术前提 | JS 注入 / selection / 自建 renderer | JS interface + 仅目标词 instrument；先 spike | **是，go/no-go** |
| Discovery 展示释义吗？ | 自动释义会打断并污染 lookup 信号 | 自动展示 / 仅词 / 用户设置 | MVP 仅词，点击查义 | 是，Demo 后可 A/B |
| Discovery 是首次全局还是首次每本书？ | 影响频率与价值感 | 全局 / 每书 / 每 edition | 全局首次为主要；事件保留每书首次供统计 | 小实验 |
| 初始 score 是多少？ | 0 会错误等同“不认识” | 0 / 0.5 / null | `null + confidence=0` | 否 |
| local dictionary 数据源/许可？ | 影响释义质量与发布合法性 | 自带小词典 / 开放词典 / 在线 API | 在开发前完成许可审查；允许词表自带 gloss fallback | 是，产品阻塞项 |
| 词表格式？ | 影响导入可靠性 | 任意文本 / CSV / JSON | MVP UTF-8 CSV/TSV；定义模板 | 否 |
| 阅读模式？ | 分页影响 locator，滚动影响曝光 | 分页 / 滚动 / 两者 | Demo 先分页或 Readium 默认；只保证一种模式的 bridge | IRM-005 |
| 未 lookup 的观察窗口多久？ | 太短会误判 | 立即 / 8s / 离开 occurrence | 8s 或有效离屏后结算；配置化 | 是 |
| 删除书是否保留学习证据？ | 可解释性与用户预期冲突 | 保留 / 删除 / 询问 | 默认删除该书证据并明确提示；可在 P1 提供保留 | 用户测试 |
| fixed-layout 如何处理？ | 词定位几乎不同 | 全支持 / 只读 / 拒绝 | MVP 导入时拒绝并解释 | 否 |
| 是否测 comprehension？ | 仅行为指标不能证明学习 | 无 / 问题 / 外部测试 | 产品 MVP 无；研究实验另设协议 | 是，研究阶段 |
| 是否加入人工“认识”？ | 冷启动与误判需要纠正 | 无 / binary / 多级 | KNOW/LEARNING 两种 override | 可用性测试 |
| Dashboard 叫“掌握”吗？ | 可能过度承诺 | 掌握 / 熟悉度估计 | 标注“系统估计”，研究材料更严格 | 用户测试 |

---

# S. Risk Register

| Risk | Probability | Impact | Mitigation / Trigger |
|---|---:|---:|---|
| Readium DOM 注入破坏排版或无法稳定 locator | High | Critical | IRM-005 先行；限定 reflowable corpus；失败则改为长按 selection 或缩减 encounter，不自欺验收。 |
| “可见”被误当“读到” | High | High | evidenceQuality、弱权重、重复/跨天门槛；研究用独立测验。 |
| Discovery 干扰沉浸 | Medium | High | 10s/5-per-session 限频、汇总、可关闭；记录 dismiss/disable。 |
| 词形还原误匹配 | Medium | High | 保守规则、词表约束候选、golden precision gate、保存 surface/reason。 |
| 本地词典中文义质量/许可不合格 | Medium | Critical | 先完成数据许可决策；词表 gloss fallback；无合法数据不打包发布。 |
| Readium 版本升级破坏接口 | Medium | High | 锁版本、adapter 隔离、升级独立任务、corpus regression。 |
| 事件量/DB 写入导致卡顿 | Medium | Medium | 只记录 confirmed events、批写、索引、10 万事件基准。 |
| 过早加入 AI 扩 scope | High | High | WON'T 明示；AI 只在 MVP DoD 后另立 proposal。 |
| 单人项目架构过重 | Medium | Medium | 初期 package 边界、构造注入；不建服务端/KMP/通用总线。 |
| 删除/修改词表使模型不可解释 | Medium | High | revision、事件不改写、明确删除 policy、rebuild tests。 |
| EPUB 版权文本进入日志/导出 | Medium | High | 本地、句子限长、日志脱敏、导出默认去文本。 |
| 比赛 Demo 在特定 EPUB 上失败 | Medium | High | 锁定许可样书、首次启动预处理、离线演练、诊断页面。 |

---

# T. Development Phases

原建议顺序需要调整。Event contracts、测试语料和 Reader 交互 spike 必须前置；否则做完阅读器与 NLP 后才发现无法可靠观察 token。

## Phase 0 — Feasibility & Foundation

IRM-001～005：工程骨架、领域语义、数据库基线、固定语料、Readium 交互 go/no-go spike。

**Exit:** 支持样本 EPUB 能被打开；可获取稳定 locator；至少能证明 word tap 与可视 observation 的方案可行且不明显破坏排版。

## Phase 1 — Reading Vertical Slice

IRM-006～008：原子导入/书架、Reader UI/导航/设置、进度与 session。

**Exit:** 无词汇功能也已是一条稳定的离线阅读路径。

## Phase 2 — Text & Vocabulary Foundation

IRM-009～013：章节抽取、NLP、lemma、词表版本化导入、匹配/cache。

**Exit:** 固定 corpus 可产出可回定位的 occurrence，质量达门槛。

## Phase 3 — Behavioral Loop

IRM-014～017：生产 bridge、事件、encounter、Discovery。

**Exit:** occurrence → encounter → intervention 的闭环可演示并审计。

## Phase 4 — Lookup & Learner Model

IRM-018～021：本地词典、lookup、familiarity、词汇库。

**Exit:** 点击查词能形成事件并稳定更新可解释词汇画像。

## Phase 5 — Analytics, Privacy & Demo Hardening

IRM-022～025：统计、隐私/删除/导出、故障恢复、性能/无障碍/Demo 验收。

**Exit:** 满足 MVP DoD，才允许讨论 AI/PDF/SRS。

---

# U. Work Orders

> 因当前开发目录为空，以下 `Files / Modules Affected` 均为建议结构，不代表已有文件。

## IRM-001 — Android Project Bootstrap & Quality Gate

- **Goal:** 建立可构建、可测试、可重复运行的 Android/Kotlin 工程。
- **Background:** 所有后续派单需要统一版本、构建与质量入口。
- **Dependencies:** 无。
- **Scope:** Compose app；Kotlin/Gradle version catalog；debug/release；lint；unit/instrumentation test；基础 CI 或本地一键验证；README 环境说明。
- **Non-Scope:** 业务 UI、Hilt、云服务、多 module 大拆分。
- **Implementation Notes:** minSdk 与选定 Readium release 对齐；依赖锁版本；先使用 package boundaries。
- **Files / Modules Affected:** `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/`, `README.md`。
- **Acceptance Criteria:** clean checkout 可完成 debug build、unit test、lint；空壳 app 真机启动；无密钥入库。
- **Tests:** 示例 unit + Compose smoke test。
- **Definition of Done:** 命令、SDK、JDK、设备要求写清；CI/本地验证全绿。
- **Risk:** 追求模板完美导致过多依赖。

## IRM-002 — Domain Vocabulary and Architecture Contracts

- **Goal:** 固化 occurrence/encounter/score/confidence 等核心语义与边界。
- **Background:** 名词混乱会在 UI、DB、研究分析中产生不可修复歧义。
- **Dependencies:** IRM-001。
- **Scope:** ID/value objects、event types、typed results、repository/service interfaces、architecture decision records（ADR）。
- **Non-Scope:** Room entity、Readium implementation、算法细节实现。
- **Implementation Notes:** domain 不引用 Android/Compose/Room/Readium；`UNOBSERVED` 不编码成 score=0。
- **Files / Modules Affected:** `domain/model`, `domain/ports`, `docs/adr`。
- **Acceptance Criteria:** 核心接口与本规格一致；依赖检查证明 domain 可 JVM 单测。
- **Tests:** value object validation、serialization round-trip。
- **Definition of Done:** ADR 记录术语、时间/ID/版本策略；代码评审无 UI 数据类型泄漏。
- **Risk:** 过早抽象；只定义当前 2 个实现需要的接口。

## IRM-003 — Room Schema v1 and Migration Harness

- **Goal:** 建立本地数据基线和可验证 migration 流程。
- **Background:** 事件、删除与投影都依赖一致的关系约束。
- **Dependencies:** IRM-002。
- **Scope:** 本规格表、DAO 最小接口、foreign keys/indexes、transaction helper、schema export、migration test harness。
- **Non-Scope:** 全部 repository 业务实现、统计 UI。
- **Implementation Notes:** UUID TEXT；UTC ms；JSON 仅用于低查询字段；开发版提供 DB inspector。
- **Files / Modules Affected:** `data/local/db`, `schemas/`。
- **Acceptance Criteria:** schema 创建成功；cascade/unique/dedupe 行为符合规格；migration fixture 可运行。
- **Tests:** in-memory DAO、rollback、FK、index/schema snapshot。
- **Definition of Done:** schema v1 导出入库；无 destructive migration fallback。
- **Risk:** 过宽 cascade 误删；逐关系测试。

## IRM-004 — Fixed EPUB and NLP Test Corpus

- **Goal:** 建立合法、可再分发、覆盖风险点的固定测试资产。
- **Background:** Reader/NLP/bridge 没有共同 corpus 就无法判断回归。
- **Dependencies:** IRM-001。
- **Scope:** 自制 EPUB2/3、fixed-layout、损坏样本、复杂 inline markup；NLP golden；许可清单。
- **Non-Scope:** 大型真实商业书、性能代码。
- **Implementation Notes:** fixture 小而可读；每个样本声明预期行为和 hash。
- **Files / Modules Affected:** `test-fixtures/epub`, `test-fixtures/nlp`, `NOTICE_TEST_DATA.md`。
- **Acceptance Criteria:** 每类边缘情况至少一个 fixture；无版权不明内容。
- **Tests:** fixture integrity/hash test。
- **Definition of Done:** corpus 文档可让后续派单直接引用。
- **Risk:** fixture 与真实 EPUB 差距；后期补充匿名失败样本。

## IRM-005 — Readium Word Interaction Feasibility Spike

- **Goal:** 在业务开发前证明或否定稳定 word tap、visible observation 和 locator 映射。
- **Background:** 这是 IRM 的 go/no-go 技术风险。
- **Dependencies:** IRM-001、IRM-004。
- **Scope:** 锁定 Readium 版本；打开样本书；注入 JS interface；仅 instrument 指定测试词；返回 surface、句子、resource href、offset/locator；验证翻页、滚动、字号、旋转、链接、选择；写 spike report。
- **Non-Scope:** 正式架构、词表、数据库、漂亮 UI。
- **Implementation Notes:** 比较 JS wrapping、selection、Readium decoration/locator；不得 fork Readium 作为首选。
- **Files / Modules Affected:** `spikes/readium-word-interaction`, `docs/spikes/IRM-005.md`。
- **Acceptance Criteria:** corpus 上 tap 映射 ≥98%；可见事件可批量上报；位置在重排后可恢复；无明显排版/链接破坏；或明确 FAIL 与降级方案。
- **Tests:** 真机矩阵与录屏/结果表；重复运行结果一致。
- **Definition of Done:** 输出 GO/CONDITIONAL GO/NO-GO，列出限制、性能和生产设计。
- **Risk:** WebView/EPUB 差异大；若 NO-GO，暂停 IRM-014 以后派单并重审产品。

## IRM-006 — Atomic EPUB Import and Bookshelf

- **Goal:** 用户可安全导入、查看、去重和删除支持的 EPUB。
- **Background:** 导入必须避免半成品和不可解释重复书。
- **Dependencies:** IRM-003、IRM-005 GO。
- **Scope:** SAF picker、app storage copy、hash、Readium validation、metadata/cover、status UI、dedupe、delete compensation。
- **Non-Scope:** DRM、下载、云书架、词汇处理。
- **Implementation Notes:** fixed-layout/DRM 按决定拒绝；临时文件成功后原子晋升。
- **Files / Modules Affected:** `feature/library`, `data/publication`, `reader-readium/import`。
- **Acceptance Criteria:** 合法书 READY；重复导入不复制；损坏书给具体错误；删除无孤儿文件/行。
- **Tests:** corpus import matrix、磁盘/中断失败、dedupe/cascade。
- **Definition of Done:** 真机从文件选择到打开入口完整。
- **Risk:** URI 权限与大文件内存；全程流式 hash/copy。

## IRM-007 — Reader Shell, TOC and Preferences

- **Goal:** 提供可持续阅读的首版界面。
- **Background:** 阅读体验是产品价值，不是词汇功能容器。
- **Dependencies:** IRM-006。
- **Scope:** Readium navigator 宿主、TOC、上一/下一资源、系统栏、字号/行距/主题、加载/错误态。
- **Non-Scope:** word tap、Discovery、analytics。
- **Implementation Notes:** Compose 与 Fragment 生命周期隔离；preferences 用 DataStore。
- **Files / Modules Affected:** `feature/reader`, `reader-readium/navigator`, `data/preferences`。
- **Acceptance Criteria:** 样本 EPUB 可连续阅读；设置即时生效并重启保留；旋转/后台不崩溃。
- **Tests:** Reader instrumentation、Compose state、真机 smoke。
- **Definition of Done:** 空白/加载/错误/阅读四态齐全。
- **Risk:** Compose/Fragment 重建重复实例。

## IRM-008 — Reading Position and Session Tracking

- **Goal:** 稳定恢复位置并记录可信 active reading time。
- **Background:** 进度和 analytics 需要 session，而非简单 Activity 时长。
- **Dependencies:** IRM-003、IRM-007。
- **Scope:** locator debounce/upsert、onStop flush、session ACTIVE/PAUSED/ENDED、idle threshold、异常恢复。
- **Non-Scope:** per-word encounter、云同步。
- **Implementation Notes:** duration 用 monotonic clock，事件时间用 UTC wall clock。
- **Files / Modules Affected:** `domain/reading`, `feature/reader`, `data/session`。
- **Acceptance Criteria:** 强杀后恢复误差≤5秒/一次资源变更；后台时间不累计；同一时刻最多一个 active session。
- **Tests:** fake clock 状态机、process recreation instrumentation。
- **Definition of Done:** session/position 可由 DB 核对。
- **Risk:** 生命周期回调重复和时钟跳变。

## IRM-009 — Chapter Text Extraction and Stable Anchors

- **Goal:** 从 EPUB spine 生成可回到渲染内容的干净文本与 anchor。
- **Background:** NLP offset 必须与点击/locator 对得上。
- **Dependencies:** IRM-004、IRM-005、IRM-006。
- **Scope:** XHTML extraction、段落/节点映射、隐藏内容过滤、sentence source text、hash/version/cache。
- **Non-Scope:** tokenization、词表匹配。
- **Implementation Notes:** 优先复用 Readium content extraction；对跨节点文本定义降级。
- **Files / Modules Affected:** `text-processing/extraction`, `data/chapter`。
- **Acceptance Criteria:** corpus 文本与人工预期一致；anchor 可在 reader 中定位；重复处理幂等。
- **Tests:** extraction golden、损坏 XHTML fallback。
- **Definition of Done:** Chapter processing 状态和诊断可见。
- **Risk:** 渲染 DOM 与抽取 DOM 不一致。

## IRM-010 — Sentence Segmentation, Tokenization and Normalization

- **Goal:** 产生带稳定 offset 的确定性 sentence/token 流。
- **Background:** 所有 NLP 与点击依赖它。
- **Dependencies:** IRM-009。
- **Scope:** Unicode、标点、apostrophe、hyphen、contraction、offset、异常长句 fallback。
- **Non-Scope:** lemma、POS、MWE。
- **Implementation Notes:** pure Kotlin；配置与 processorVersion 明确。
- **Files / Modules Affected:** `text-processing/segment`, `text-processing/tokenize`。
- **Acceptance Criteria:** golden 全通过；surface 拼回源文本；offset 不越界。
- **Tests:** table/property tests、Unicode fuzz small set。
- **Definition of Done:** 处理错误返回 typed diagnostic，不崩 reader。
- **Risk:** Unicode apostrophe/跨节点边界。

## IRM-011 — Conservative English Lemmatizer v0

- **Goal:** 为启用词表提供高 precision 的单词 lemma 候选。
- **Background:** 过度 stemming 会制造虚假 target word。
- **Dependencies:** IRM-010。
- **Scope:** irregular map、possessive、保守 suffix rules、candidate reason/confidence、版本化。
- **Non-Scope:** POS tagger、WSD、MWE、LLM。
- **Implementation Notes:** 候选需经词表/词典存在性验证；保留 surface。
- **Files / Modules Affected:** `text-processing/lemma`, `assets/irregular_en.json`。
- **Acceptance Criteria:** 固定 corpus precision≥97%、recall≥95%；错误案例可解释。
- **Tests:** 200+ 标注 golden、回归集。
- **Definition of Done:** algorithm/version changelog 完整。
- **Risk:** 无 POS 时歧义；宁可漏配，不可大量误配。

## IRM-012 — Versioned Vocabulary List Import

- **Goal:** 用户可预览并导入可靠、可版本化的目标词表。
- **Background:** 任意格式直接写库会污染匹配与删除语义。
- **Dependencies:** IRM-003、IRM-011。
- **Scope:** UTF-8 CSV/TSV 模板、列映射、preview、重复合并、invalid rows、revision、enable/disable/delete。
- **Non-Scope:** 在线词表市场、Excel、MWE 生效。
- **Implementation Notes:** required `lemma`；可选 `gloss_zh,pos,rank`；源 hash 幂等。
- **Files / Modules Affected:** `feature/vocabulary_import`, `data/vocabulary`。
- **Acceptance Criteria:** 行级错误可见；重复导入幂等；revision 不覆盖历史。
- **Tests:** 编码/空行/重复/大表/事务 rollback。
- **Definition of Done:** 提供示例模板和帮助文案。
- **Risk:** 用户 Excel 导出编码；明确只支持 UTF-8 并检测 BOM。

## IRM-013 — Vocabulary Matching and Chapter Cache

- **Goal:** 将 lemma token 与当前启用词表 revision 匹配并生成 occurrence。
- **Background:** 匹配必须可重建、可缓存、与历史事件分离。
- **Dependencies:** IRM-009～012。
- **Scope:** VocabularySnapshot、match、deterministic occurrence ID、sentence/locator、cache key、revision 变更失效。
- **Non-Scope:** encounter、UI 高亮、短语。
- **Implementation Notes:** 同 lemma 可属于多个词表，但 occurrence 只存一份，成员关系查询决定统计范围。
- **Files / Modules Affected:** `domain/vocabulary`, `text-processing/match`, `data/occurrence`。
- **Acceptance Criteria:** 重跑 ID 稳定；启停/换 revision 后结果正确；无 duplicate occurrence。
- **Tests:** golden、cache invalidation、跨列表重叠。
- **Definition of Done:** 当前/下一章预处理可调用。
- **Risk:** active revision set hash 设计错误导致 stale cache。

## IRM-014 — Production Reader Word Bridge

- **Goal:** 把已匹配 target occurrence 安全地连接到 reader 的 tap/visibility stream。
- **Background:** spike 代码不可直接成为生产边界。
- **Dependencies:** IRM-005 GO、IRM-013。
- **Scope:** adapter、JS payload validation、target-only instrumentation、batch visibility、tap precedence、bridge health/fallback。
- **Non-Scope:** 事件落库、Discovery UI。
- **Implementation Notes:** WebView 输入视为不可信；限制 payload 大小；按 resource lifecycle 注入/清理。
- **Files / Modules Affected:** `reader-readium/bridge`, `feature/reader`。
- **Acceptance Criteria:** corpus tap≥98%；快速翻页/旋转无重复风暴；bridge 失败不影响阅读。
- **Tests:** JS unit（如适用）、instrumentation、payload validation。
- **Definition of Done:** 仅输出 domain observation DTO。
- **Risk:** XSS/恶意 EPUB 调桥；接口只暴露窄白名单方法。

## IRM-015 — Idempotent Learning Event Recorder

- **Goal:** 统一、事务化记录学习事件并更新投影入口。
- **Background:** UI 直接改词状态会破坏可解释性。
- **Dependencies:** IRM-002、IRM-003。
- **Scope:** event factory、schema validation、dedupe key、batch/transaction、typed failures、开发诊断查询。
- **Non-Scope:** encounter 决策、analytics UI、远端 telemetry。
- **Implementation Notes:** append-only except privacy deletion；payload allowlist。
- **Files / Modules Affected:** `domain/events`, `data/events`。
- **Acceptance Criteria:** 重试返回 Duplicate；部分失败不产生半投影；版本字段齐全。
- **Tests:** concurrency、rollback、dedupe、payload privacy。
- **Definition of Done:** 所有后续行为只通过 EventRecorder。
- **Risk:** dedupe 太宽吞掉真实事件。

## IRM-016 — Confirmed Encounter Use Case

- **Goal:** 从 visibility observation 生成保守、可解释 encounter。
- **Background:** 可见不等于阅读，需要阈值与质量。
- **Dependencies:** IRM-008、IRM-014、IRM-015。
- **Scope:** 50%/1.5s、tap shortcut、session/30min 去重、quality、快速翻页/后台取消、pending no-lookup window。
- **Non-Scope:** familiarity 计分、Discovery UI。
- **Implementation Notes:** 参数集中在 policy；fake clock；批量写。
- **Files / Modules Affected:** `domain/encounter`, `feature/reader/observation`。
- **Acceptance Criteria:** 预处理不产 event；快速翻页不计；合格曝光恰好一次；跨会话规则正确。
- **Tests:** fake clock 状态机、rotation/background、stress batch。
- **Definition of Done:** 事件可追溯到 occurrence/session/policy version。
- **Risk:** observer 精度受 WebView viewport 影响。

## IRM-017 — Discovery Policy and Non-blocking UI

- **Goal:** 首次 encounter 提供可控正反馈，不打断阅读。
- **Background:** 高频弹出会直接违背产品定位。
- **Dependencies:** IRM-015、IRM-016。
- **Scope:** eligibility、全局首次、10s/5-session cooldown、batch、关闭/暂停、胶囊 UI、shown event。
- **Non-Scope:** 自动中文义、复杂动画、成就系统。
- **Implementation Notes:** Reduce Motion/TalkBack；动画≤1.2s，可继续翻页。
- **Files / Modules Affected:** `domain/intervention`, `feature/discovery`, `data/preferences`。
- **Acceptance Criteria:** 同词/同屏/大量词规则符合规格；永久关闭立即生效；展示不会阻塞 reader gesture。
- **Tests:** policy unit、Compose timing/accessibility、真机压力页。
- **Definition of Done:** 每次 shown 有 decision reason/version。
- **Risk:** UI overlay 抢触摸事件。

## IRM-018 — Licensed Local Dictionary Repository

- **Goal:** 提供合法、离线、低延迟的 lemma→中文候选义服务。
- **Background:** 没有数据许可就不能发布，词义质量也不能假设。
- **Dependencies:** IRM-003、产品确认数据源许可。
- **Scope:** 数据许可记录、导入/build-time packaging、DictionaryService、版本/cache、NotFound。
- **Non-Scope:** LLM、在线 API、完整词典 UI、语境 WSD。
- **Implementation Notes:** 词表自带 gloss 可作 fallback；数据文件不应膨胀到不可接受。
- **Files / Modules Affected:** `data/dictionary`, `assets/dictionary`, `THIRD_PARTY_NOTICES`。
- **Acceptance Criteria:** 目标 demo 词覆盖率达约定值；p95<250ms；离线；许可可审计。
- **Tests:** lookup golden、版本/cache、缺词。
- **Definition of Done:** 发布包包含必要 attribution。
- **Risk:** **许可是阻塞项**；未确认前只能用自制测试小词典。

## IRM-019 — Contextual Lookup Sheet and Lookup Event

- **Goal:** 点击目标词立即获得 lemma、候选义和当前句，并形成事件。
- **Background:** lookup 是阅读帮助和最强 MVP 行为信号。
- **Dependencies:** IRM-014、IRM-015、IRM-018。
- **Scope:** bottom sheet skeleton、surface/lemma、原句、候选义、loading/not found、tap debounce、LookupEvent。
- **Non-Scope:** “最可能语境义”承诺、发音、AI 解释、整句翻译。
- **Implementation Notes:** 面板先于词典结果出现；重复点击同一次打开幂等。
- **Files / Modules Affected:** `feature/lookup`, `domain/lookup`。
- **Acceptance Criteria:** tap<100ms 出面板；原句/locator 正确；离线；每次有效打开恰好一事件。
- **Tests:** UI、bridge integration、dictionary failure、event logging。
- **Definition of Done:** 不暴露多余章节文本到日志。
- **Risk:** sentence boundary 与显示 DOM 不一致。

## IRM-020 — Familiarity Model v0 and Projection Rebuild

- **Goal:** 以版本化、确定性的启发式模型更新词汇状态。
- **Background:** score 是推断，必须可解释/重放/替换。
- **Dependencies:** IRM-015、IRM-016、IRM-019。
- **Scope:** 本规格公式、quality、no-lookup settlement、decay、guardrails、manual override、incremental apply、rebuild。
- **Non-Scope:** ML、能力测试、Review UI。
- **Implementation Notes:** `score=null`；阈值集中；投影与事件同事务。
- **Files / Modules Affected:** `domain/learner`, `data/projection`。
- **Acceptance Criteria:** 事件重放等于增量结果；一次 lookup 不归零；单次未查不升级；时间可回退状态。
- **Tests:** table/property/fake clock、version regression、delete/rebuild。
- **Definition of Done:** debug explanation 能列出最近证据与状态原因。
- **Risk:** 参数看似科学；UI 标为估计并记录版本。

## IRM-021 — Vocabulary Profile and Manual Correction

- **Goal:** 用户可查看、筛选并纠正个人词汇画像。
- **Background:** 无初测和模型误差需要用户控制。
- **Dependencies:** IRM-012、IRM-020。
- **Scope:** 状态分组、搜索、词详情、counts/recent evidence、KNOWN/LEARNING override、清除 override。
- **Non-Scope:** flashcards、SRS、批量考试。
- **Implementation Notes:** UNOBSERVED 只指当前启用词表且无 encounter；状态显示置信度/说明而非伪精确百分比。
- **Files / Modules Affected:** `feature/vocabulary_profile`。
- **Acceptance Criteria:** 列表与 DB 投影一致；override 立即生效且可撤销；大词表滚动流畅。
- **Tests:** projection query、Compose list、override event/rebuild。
- **Definition of Done:** 文案不把 UNOBSERVED 叫“不认识”。
- **Risk:** 几万 UNOBSERVED 行查询；分页/索引。

## IRM-022 — Basic Reading Analytics

- **Goal:** 展示少而可信、可从事件核对的 MVP 指标。
- **Background:** Dashboard 不应成为装饰性数字集合。
- **Dependencies:** IRM-008、IRM-015、IRM-020。
- **Scope:** 进度、active time、unique target encountered、Discovery shown、lookup count、状态分布；全局/单书范围。
- **Non-Scope:** 阅读速度准确模型、难度分、研究 Dashboard、排行榜。
- **Implementation Notes:** 指标定义在代码/文档同名；目标词范围使用当前 active revisions。
- **Files / Modules Affected:** `domain/analytics`, `data/analytics`, `feature/analytics`。
- **Acceptance Criteria:** fixture 数据手算一致；无数据空态；10万 events p95<500ms。
- **Tests:** SQL aggregates、范围/删除/revision、UI。
- **Definition of Done:** 每个指标有定义与局限说明。
- **Risk:** revision 变化造成历史数字跳变；UI 说明“按当前词表”。

## IRM-023 — Privacy Controls, Deletion and Research Export

- **Goal:** 用户能理解并控制阅读/学习数据。
- **Background:** 行为与原句属于敏感画像数据。
- **Dependencies:** IRM-003、IRM-015、IRM-020、IRM-022。
- **Scope:** 隐私说明、清单书/全部记录、删除书确认、投影重建、匿名 JSON/CSV export（主动）、日志脱敏/backup review。
- **Non-Scope:** 云同意管理、自动 telemetry。
- **Implementation Notes:** destructive flow 明确影响；先事务标记/删除，再清文件/缓存；导出默认无原句。
- **Files / Modules Affected:** `feature/settings_privacy`, `domain/privacy`, `data/export`, manifest/backup config。
- **Acceptance Criteria:** 删除后查询/文件/缓存/统计一致；导出字段符合选择；无书名句子进普通日志。
- **Tests:** deletion integration、rebuild、export snapshot、process interruption。
- **Definition of Done:** 隐私自查清单签字完成。
- **Risk:** 级联删除不可恢复；确认页显示精确数量。

## IRM-024 — Offline, Failure Recovery and Diagnostics

- **Goal:** 核心阅读闭环在无网和局部组件失败时可恢复。
- **Background:** 比赛 Demo 和真实阅读都不能因辅助模块失败而卡死。
- **Dependencies:** IRM-006～023。
- **Scope:** typed error mapping、retry、processing resume、bridge fallback、DB/file reconciliation、开发诊断页、用户友好错误。
- **Non-Scope:** 远程监控平台、自动上传日志。
- **Implementation Notes:** diagnostics 只在 debug 或用户主动导出；不含原文。
- **Files / Modules Affected:** cross-feature error layer, `feature/diagnostics`。
- **Acceptance Criteria:** 飞行模式完整可用；强杀导入/处理可恢复；bridge 失败仍能阅读。
- **Tests:** fault injection、disk full/kill/network off smoke。
- **Definition of Done:** 已知错误码与恢复动作表完成。
- **Risk:** “捕获所有异常”掩盖 bug；未知错误保留 crash visibility（脱敏）。

## IRM-025 — Performance, Accessibility and Demo Release Gate

- **Goal:** 以真实设备验证 MVP 可演示、可阅读、可交付。
- **Background:** 单元功能完成不等于产品闭环完成。
- **Dependencies:** IRM-001～024。
- **Scope:** baseline/profile、热点优化、TalkBack/字号/对比度、reduce motion、release signing instructions、许可页、端到端脚本、Demo 样书/词表。
- **Non-Scope:** 新功能、AI、全量设备实验室。
- **Implementation Notes:** 先测后优化；保留原始 benchmark 结果。
- **Files / Modules Affected:** `benchmark/`, `docs/demo`, accessibility resources, release config。
- **Acceptance Criteria:** O 节预算达标或例外获记录批准；MVP DoD 全通过；15分钟离线 Demo 零阻断。
- **Tests:** 两档真机 E2E、rotation/background、large event DB、TalkBack smoke。
- **Definition of Done:** 生成可安装 release artifact、变更说明、已知限制。
- **Risk:** 临近比赛才发现性能/许可问题；从 Phase 0 保持基线。

---

# V. MVP Definition of Done

只有以下全部满足，才能称为 MVP-1 完成：

- 新用户不登录、不测词即可导入许可样书并开始阅读；
- 支持的 EPUB 可稳定导航、调整阅读设置并在进程重启后恢复位置；
- 用户能导入/启用一个合法 CSV/TSV 词表，错误行可理解；
- 固定 corpus 的 token/lemma/match 达到质量门槛并可回定位；
- occurrence、visibility、confirmed encounter 语义和事件可从数据库核对；
- Discovery 遵守限频/批处理/关闭，不阻塞翻页；
- 点击词能在离线状态快速展示 lemma、合法来源候选义和当前句，并恰好记录 lookup；
- familiarity v0 可解释、可重放、带版本；UNOBSERVED 绝不等于 UNKNOWN；
- 词汇画像与六项基础统计正确，用户可人工纠正；
- 删除书/词表/学习记录后文件、事件、投影和统计一致；
- EPUB 原文/书名不进入普通日志、遥测默认关闭、无硬编码 API key；
- unit/NLP/DB/reader/state/event/UI 关键测试通过；
- 两档 Android 真机的性能和 15 分钟离线 Demo 通过；
- 已知限制明确写出：仅无 DRM reflowable EPUB、仅英文单 token 词汇、非科学词汇量测量、无 AI。

---

# Recommended First Development Batch

第一批只派发 **IRM-001、IRM-002、IRM-004、IRM-005**；IRM-003 在 IRM-002 的字段与删除语义评审通过后紧接开始。

选择理由：

1. IRM-001 给所有后续工作提供唯一、可复现的工程入口；
2. IRM-002 先锁定“文本出现/行为 encounter/模型推断”的语义，防止数据结构从第一天就错误；
3. IRM-004 让 EPUB 与 NLP 的成功标准有固定对象，而不是靠随手找书验证；
4. IRM-005 直接验证最大风险。若 reader 中无法稳定做 word tap、visibility 和 locator，继续实现词表、算法、动画只会制造沉没成本；
5. 第一批不实现 Discovery、AI、Dashboard 或完整数据库业务，符合“先验证闭环最脆弱处”的原则。

第一批评审门：IRM-005 为 GO/CONDITIONAL GO，且给出 production bridge 约束后，批准 Phase 1；若 NO-GO，产品需要在“长按选择查词”“只记录 lookup、不做被动 encounter”“更换 renderer/平台”之间重新决策。

---

# Reference Basis

- [Readium Kotlin Toolkit](https://github.com/readium/kotlin-toolkit)：EPUB 2/3、Navigator、搜索/Decoration 等能力与版本要求。
- [Readium Navigator guide](https://github.com/readium/kotlin-toolkit/blob/develop/docs/guides/navigator/navigator.md)：Navigator/Locator/Fragment 集成方式。
- [Readium changelog](https://github.com/readium/kotlin-toolkit/blob/develop/CHANGELOG.md)：自定义 JavaScript interface、当前输入监听与迁移风险。
- [EPUB 3.3](https://www.w3.org/TR/epub-33/) 与 [EPUB Reading Systems 3.3](https://www.w3.org/TR/epub-rs-33/)：格式和 reading system 基线。
- [Android recommended app architecture](https://developer.android.com/topic/architecture)：UI/data/domain 分层与单向数据流参考。
- [Room persistence](https://developer.android.com/training/data-storage/room)：SQLite abstraction、编译期 SQL 校验与 Flow。
- [Android background work](https://developer.android.com/develop/background-work)：前台协程与持久 WorkManager 的职责边界。
- [Android security checklist](https://developer.android.com/privacy-and-security/security-tips)：密钥、日志与纵深防护建议。
- [Flutter platform integration](https://docs.flutter.dev/platform-integration)：跨平台能力及平台特定集成边界。
- [React Native architecture](https://reactnative.dev/architecture/overview)：React Native 架构参考。

