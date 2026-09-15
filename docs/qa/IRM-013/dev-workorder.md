<!-- PROMPT META
Name: IRM-013 DEV Work Order — Vocabulary Matching and Chapter Cache
Version: 1.0
Author Role: IRM Project Governance Maintainer
Model: WorkBuddy
Created: 2026-09-16
Updated: 2026-09-16
Target: DEV group (text-agent)
Scope: IRM-013
-->

<!-- CHANGE LOG (newest first, keep last 3)
v1.0 2026-09-16 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=首版：规格 §IRM-013 + 已冻结 domain 契约清单 + 分区表 + 三个可独立验证切片 + 验收红线
-->

# IRM-013 派单书 — Vocabulary Matching and Chapter Cache

> 状态唯一权威是 `workorders/registry.json`，**不是本文件**。
> 协作规程见 `_shared/two-group-collaboration.md`；铁律见 `_shared/iron-rules.md`。

---

## 1. 规格原文（`IRM Implementation Specification v0.1.md` §1055–1067）

- **Goal:** 将 lemma token 与当前启用词表 revision 匹配并生成 occurrence。
- **Background:** 匹配必须可重建、可缓存、与历史事件分离。
- **Dependencies:** IRM-009～012（**已全部 DONE**）。
- **Scope:** VocabularySnapshot、match、deterministic occurrence ID、sentence/locator、cache key、revision 变更失效。
- **Non-Scope:** encounter、UI 高亮、短语。
- **Implementation Notes:** 同 lemma 可属于多个词表，但 occurrence 只存一份，成员关系查询决定统计范围。
- **Files / Modules Affected:** `domain/vocabulary`, `core/text-processing/match`, `data/occurrence`。
- **Acceptance Criteria:** 重跑 ID 稳定；启停/换 revision 后结果正确；无 duplicate occurrence。
- **Tests:** golden、cache invalidation、跨列表重叠。
- **Definition of Done:** 当前/下一章预处理可调用。
- **Risk:** active revision set hash 设计错误导致 stale cache。

---

## 2. 现状：domain 契约**已就位**，不要重复造轮子

以下类型**已存在且已冻结**，DEV 必须复用，**不得另起一套、不得改签名**：

| 类型 | 位置 | 说明 |
|---|---|---|
| `VocabularySnapshot` | `core/domain/.../model/Vocabulary.kt` | 含 `revisionIds` / `revisionSetHash` / `entriesByLemma: Map<Lemma, VocabularyEntryId>`，有 `entryIdFor(lemma)` |
| `VocabularyMatch` | `core/domain/.../model/TextProcessing.kt` | `tokenIndex` / `vocabularyEntryId` / `lemma` / `matchedBy` |
| `ProcessedChapter` | 同上 | `sentences` / `tokens` / `processorVersion` / `diagnostics` |
| `Token` | 同上 | `index` / `surface` / `normalized` / `sentenceIndex` / `textStart` / `textEnd` / `flags` |
| `TextOccurrence` | `core/domain/.../model/Occurrence.kt` | `create(...)` 已实现，**确定性 ID 与 sentenceHash 已内建** |
| `VocabularyListRepository` | `core/domain/.../ports/VocabularyListRepository.kt` | 取 snapshot 的端口 |

**关键推论（减少设计分歧）**：`VocabularyEntry` 的唯一键是 `(language, normalizedLemma, entryType)`，
IRM-012 导入时**跨词表共享同一个 entry**（删除 list 不删共享 entry）。
因此「同 lemma 属于多个词表」在 entry 层面天然收敛为**一个 entryId**，
`entriesByLemma` 的 `Map<Lemma, VocabularyEntryId>` 才成立。
→ **occurrence 只存一份**由 entry 共享保证，**不要再建 occurrence↔list 关联表**。
统计范围（"这个词属于哪几个启用的词表"）由 `members` 表按 revision 查，不是本派单的事。

---

## 3. 分区表（单写入方原则，违反即返工）

| 区 | 归属 | 路径 |
|---|---|---|
| 匹配内核（纯 Kotlin） | **DEV** | `core/text-processing/src/main/kotlin/com/irm/textprocessing/match/**` |
| 落库与缓存 | **DEV** | `app/src/main/java/com/irm/irm/data/occurrence/**` |
| DEV 自测（happy path） | **DEV** | `core/text-processing/src/test/.../match/**`、`app/src/test/.../data/occurrence/**` |
| 语料与期望数据 | **QA 独占** | `test-fixtures/**` |
| QA 契约/策略测试 | **QA 独占** | `app/src/test/.../qa/**`、`app/src/androidTest/.../qa/**` |
| 构建文件 / registry | **编排层独占** | `*.gradle.kts`、`libs.versions.toml`、`registry.json` |

**DEV 绝对禁止**：改 `IrmEntities.kt` / `IrmDatabase.kt` / `app/schemas/**`
（上一轮 IRM-012 已抓到一次越界，见 `docs/qa/IRM-012/arbitration.md` §A-002）。
如需新的 DAO 查询方法，**允许独占新增** `IrmDaos.kt` 中的方法；如需新表/新列，
**停下来上报编排层**，不要自己加 migration。

---

## 4. 三个可独立验证的切片（每片完成即落交接页）

按序推进，每片完成在 `.workbuddy/handoff/IRM-013-dev-<slice>.md` 落交接说明
（新 public API 清单 / 已知取舍 / 未做项 / 自检命令与原文结果）。

### 切片 S1 — 匹配内核（纯 Kotlin，零 Android/Readium 依赖）

`core/text-processing/match`：

- 输入：`ProcessedChapter`（已有 tokens/sentences）+ `VocabularySnapshot` + `ChapterText`（取 bookId/chapterId/resourceHref）+ `ContentHash` + locator 解析函数。
- 输出：`List<TextOccurrence>`（用 `TextOccurrence.create`，**不要自己 new**）。
- 规则：
  1. 逐个 `Token` 取 `lemma`，查 `snapshot.entryIdFor(lemma)`；命中即产生一条。
  2. **无 duplicate**：同一次匹配内若 `OccurrenceId` 重复（同 href + 同 textStart + 同 lemma），
     只保留第一条并记 `ProcessingDiagnostic`（不得静默丢弃，也不得抛异常）。
  3. `sentenceText` 取该 token 的 `sentenceIndex` 对应 `ProcessedSentence`。
  4. `vocabularyEntryId` 允许为 `null`（未命中词表也要能产生 occurrence 吗？——
     **不产生**。occurrence 是"目标词出现"的事实，未命中即不落库，见 §6 待确认项 D1）。
- 纯度：`core/text-processing` 由 `DomainPurityTest` 守住，**不得引入** `android.*` / `androidx.*` / `org.readium.*` / `com.irm.irm.*`。

### 切片 S2 — 章节缓存（cache key 与失效）

- **cache key = `contentHash + resourceHref + revisionSetHash + processorVersion`**（规格 O2）。
- 四者任一变化即视为不同缓存条目；**特别是 `revisionSetHash`**——
  启用/停用词表、导入新 revision 都必须让它变化，否则会读 stale cache（规格 Risk 点名）。
- 落点：`data/occurrence`，缓存条目记 `processedAt` 与该四元组。
- 要求：能回答"这一章在这一 revision set 下是否已处理过"，并支持按 `revisionSetHash` 批量失效。

### 切片 S3 — 落库与端到端

- `data/occurrence`：`RoomOccurrenceLocalSource`（或同类），批量写入 occurrence，
  **同一章节重跑必须幂等**（重跑后条数不变、ID 不变）。
- 提供"当前章 / 下一章预处理"的可调用入口（DoD）。

---

## 5. 验收红线（不过不许转 DONE）

1. **重跑 ID 稳定**：同一 `(chapter, revisionSetHash, processorVersion)` 连续跑两次，
   occurrence 集合**逐条 ID 相等**、条数相等。
2. **无 duplicate**：一次匹配内无重复 `OccurrenceId`；落库后按 `occurrenceId` 查唯一。
3. **revision 变更失效**：切换 revision set 后 `revisionSetHash` 变化，
   旧缓存**不得**被当作命中。
4. **跨列表重叠**：同一 lemma 同时属于 A、B 两个启用词表 → 只产生 **1 条** occurrence。
5. **纯度**：`DomainPurityTest` 通过；`:core:text-processing:test` 全绿。

---

## 6. 待确认项（不要自己拍板，上报编排层）

- **D1**：未命中词表的 token 是否也落 occurrence？
  规格 `Goal` 写的是"与当前启用词表 revision 匹配并生成 occurrence"，倾向**只落命中的**，
  但 `TextOccurrence.vocabularyEntryId` 是**可空**的，领域模型留了口子。
  **本派单按"只落命中的"实现**（Non-Scope 里也没有"全量 token 落库"），若 DEV 有反证请上报。
- **D2**：大表上限（IRM-012 遗留，建议值 20000）未经规格确认，与本派单无耦合，勿顺手处理。

---

## 7. 自检报告要求（写进回报，不要口头）

跑了哪几条命令、哪个 variant、**逐类 `TEST-*.xml` 汇总 + mtime 窗口**、
`OK (N tests)` 原文行、lint Exit code。
未跑的部分**明确列出**，不许含糊带过（`two-group-collaboration.md` §四）。
