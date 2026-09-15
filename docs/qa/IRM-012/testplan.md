# IRM-012 质检计划（QA 第一波）

> 产出角色：QA。依据：`IRM Implementation Specification v0.1.md` 第 1013–1038 行（IRM-012）、
> `core/domain` 冻结契约、`IRM-003` Room schema。
> **本文件的所有预期均为手算**，来源只有规格条款 / 冻结契约 / 索引约束，
> **不是**从实现对端执行结果倒推 —— 见 `iron-rules.md` §三.3
> 「评估语料不得来自被测实现自己的资源表」。
> 当前状态：**DEV 尚未交出可验证切片**，故本波只交付非编译产物
> （含 fixture 与 `expectations.json`）；第二波再落
> `app/src/{test,androidTest}/.../vocabulary/qa/**` 的测试代码。

## 1. 计数口径约定（所有预期以此为准）

| 项 | 裁定 | 理由 |
|---|---|---|
| `totalLines` | **不含表头的数据记录数**（含空行/非法行，含多行引号字段算 1 条记录） | `ImportPreview` 同时给 `totalLines/validCount/rejected`，三者须自洽；用户在预览页看到的"共几行"应指数据行 |
| `RejectedRow.lineNumber` | **物理行号，表头为第 1 行**；跨物理行的引号记录**取起始行**（仲裁 A-001，2026-09-16 修订） | 验收红线要求"行级错误**可见**"，可见 = 用户能照着数字在 Excel/编辑器里找到那一行——那里显示的是**物理行号**；逻辑记录序在含多行字段的文件里与编辑器行号错位，用户找不到。取起始行可避免指向字段中间 |
| BOM 与行号 | BOM 必须剥掉，**且不占用第一行内容**；BOM 不影响行号 | BOM 是字节序标记不是数据；若它被当成表头字符会让列名解析失败 |
| 空行 | 计入 `totalLines`，**不计入 valid，也不计入 rejected**（记为忽略行） | rejected 用于"用户需要改的错误"，空行不是错误；但也不应虚增 valid |
| lemma 合法性 | trim 后**非空、不含空白、不含分隔符**，长度 ≤ 64 | `Lemma` value object 要求非空；含空白/逗号的"词"无法被 IRM-010 分词命中 |
| 重复判定 | `Lemma.of()` 规范化后（NFC + `Locale.ROOT` 小写）相同即重复 | 与 `VocabularyEntry.normalizedLemma` 的唯一键口径必须一致，否则库层 ABORT |
| 列数异常 | 多于表头列数 → rejected；少于则缺失列按 null | 多列说明导出串味，静默截断会丢用户数据 |
| 未知列 | 表头出现未知列名 → 忽略该列（不 rejected），但列入 ignore_columns 说明 | 用户在自己的表里多加注释列很常见，拒绝整份太粗暴 |
## 2. 用例矩阵（每条都要能被确定性断言）

| ID | 输入 fixture | 人工预期（数字/行号） | 判据出处 | 级别 |
|---|---|---|---|---|
| QA-001 | `basic.csv` | totalLines=5, validCount=5, duplicateCount=0, rejected=[] | 规格 Scope「UTF-8 CSV 模板」 | P1 |
| QA-002 | `basic.csv` 再导入一次 | `ImportSummary.idempotent=true`，revision 数仍为 1，members 不翻倍 | 规格 Implementation Notes「源 hash 幂等」+ 索引 `(list_id, source_hash)` unique | **P0** |
| QA-003 | `dup.csv` | totalLines=5, validCount=3, duplicateCount=2，rejected=[] | 规格 Scope「重复合并」 | P1 |
| QA-004 | `dup.csv` 改一行后再导入 | 新 revisionNumber=2，**旧 revision 与其 members 仍完整可读** | 规格 Acceptance③「revision 不覆盖历史」+ E5 | **P0** |
| QA-005 | `quoted.csv` | 解析器不崩；4 条记录，"含逗号/换行/引号被转义后的字段"三种 lemma **均判非法 rejected**（**物理行 3/4/6**，物理行 4-5 为同一条记录、取起始行 4），validCount=1 | 规格 Risk「Excel 导出」+ §1 lemma 合法性 | P1 |
| QA-006 | `bad.csv` | totalLines=4；rejected = **物理行 2**（缺 lemma）、**物理行 4**（列数 5>4）；validCount=2 | 规格 Acceptance①「行级错误可见」 | **P0** |
| QA-007 | `sample.tsv` | 分隔符自动嗅探为 `\t`；validCount=3 | `VocabularyImportSource.detectedDelimiter` 可为 null | P1 |
| QA-008 | `bom.csv` | `hasBom=true`；首条 lemma 正确解析为 **`kernel`**（不是 `\uFEFFkernel`）<br>⚠️ 2026-09-16 修正笔误：原写 `abandon`（与 `basic.csv` 串了），与真实 fixture 及 `expectations.json` 的 `firstLemma=kernel` 冲突 | 规格 Risk「明确只支持 UTF-8 并检测 BOM」 | **P0** |
| QA-009 | `bad-utf8.bin` | `encodingOk=false`；按裁定 T-4 处理 | 同上 | **P0** |
| QA-010 | `crlf.csv` | `\r\n` 不污染最后一个字段（不得出现 `\r` 尾巴） | 同上项是 Windows 导出默认值 | P1 |
| QA-011 | 提交中途第 N 条违反约束 | 事务回滚：无 revision、无 members、`active_revision_id` **未变** | 规格 Tests「事务 rollback」 | **P0** |
| QA-012 | 删除词表（`KEEP_HISTORY`） | members/revisions 级联删除；**共享 entry 仍存在**；学习数据保留 | `LearningDataPolicy` + 外键 entry 无 CASCADE | **P0** |
| QA-013 | 删除词表（`DELETE_RELATED_LEARNING_DATA`） | 同上 + 相关学习数据被清，`DeleteListResult` 计数与实际一致 | 同上 | P1 |
| QA-014 | `setEnabled(false)` 后取快照 | 快照不含该词表的 revision（为 IRM-013 预留的最小口径） | `VocabularySnapshot.revisionIds` 定义 | P1 |
| QA-015 | 超上限大表（生成脚本产出 2 万+1 行） | 明确拒绝 + 可读原因，**不 OOM、不静默截断** | 规格 Tests「大表」；上限值见裁定 T-15 | P1 |
| QA-016 | fixture 完整性 | `:test-fixtures:test` 仍全绿（新增 fixture 未破坏既有 MANIFEST 校验） | IRM-004 语料治理 | P2 |

## 3. 影响 EXPECTATIONS 的裁定（DEV 可异议 → 走仲裁）

| ID | 裁定点 | QA 的判定（DEV 可异议→走仲裁） | 理由 |
|---|---|---|---|
| T-3 | 表头缺 `lemma` 列 | **整份拒绝**（`validCount=0`，一条文件级原因），不逐行 rejected | 缺必填列说明选错文件/模板，逐行报几千条错是噪音 |
| T-4 | 非法 UTF-8 的处理 | **整份拒绝**：`encodingOk=false`、`validCount=0`、给出一条文件级原因；**不逐行 salvage** | 逐行 salvage 会让用户以为导入成功实则丢词（静默丢数据比失败危险） |
| T-7 | 字段 trim | 对**所有字段** trim 外层空白（含 lemma / gloss_zh / pos） | Excel 导出常带尾随空格；对用户来说 `"abandon "` 与 `"abandon"` 是同一个词 |
| T-9 | 缺失可选列 | `gloss_zh/pos/rank` 缺失一律 null，**不许用空串冒充** | 空串让 UI 与导出分不清"没填"和"填了空" |
| T-13 | `rank` 非整数 | rejected 并说明原因（不静默置 0） | 静默置 0 = 把用户没排序的词排到最前，会改变 Discovery 的顺序解释 |
| T-15 | 大表上限 | 〔**Open · 待规格拍板**〕建议 **20000 行**；超限明确拒绝并给出可读原因（实现与测试已按此值跑通，但**规格无明文**，故不视为已定） | 防止预览把整表读进内存造成 OOM；数值本身待规格确认，先用保守值。**拍板前不得把它当契约引用**（`two-group-collaboration.md` §六：规格缺口径时不改期望迁就实现，记 Open 并保持） |
| T-17 | 同一 lemma 属于多个词表 | **共享同一个 entry**；删除 A 词表不得让 B 词表的成员悬空 | `VocabularySnapshot` 注释："同一 lemma 可属于多个词表，occurrence 只存一份" |

## 4. fixture 索引

见 `test-fixtures/vocabulary/README.md` 与 `expectations.json`（每个 fixture 的手算期望与推算过程）。
**`expectations.json` 属于 QA 独占区，DEV 不得修改；若与实现不符，开缺陷单走仲裁。**

## 5. status / 待办

- [x] 第一波：测试计划 + fixture + 期望 + 裁定（本文件）
- [ ] 第二波（DEV 交 S1 后）：解析器相关用例落 `app/src/test/.../vocabulary/qa/**`
- [ ] 第二波（DEV 交 S3 后）：Room 契约测试落 `app/src/androidTest/.../vocabulary/qa/**`（**真 Room**，不用 Fake——Fake 证明不了唯一索引 ABORT 与事务回滚，见 `lessons-log.md` 2026-09-15 IRM-015 条）
- [ ] 第三波：全量回归 + `report.md` + `defects.md`
