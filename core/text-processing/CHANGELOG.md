# CHANGELOG — core:text-processing

算法/阈值的任何破坏性变更都必须在此登记，编排层据此判断是否需要重建 occurrence 缓存（ADR-0005）。

## [1.0.0] — 文本处理内核首发（IRM-010 / IRM-011）

- **文本处理器版本**：`irm-text-1.0.0`（见 `IrmTextVersions.TEXT_PROCESSOR_VERSION`）
- **词形还原算法版本**：`lemma-en-v0`（对应 domain 契约 `IrmVersions.LEMMATIZER_V0`）

### IRM-010 断句 / 分词 / 归一化
- 确定性断句（`SentenceSegmenter`）：
  - 缩写（Mr./Dr./etc.）不误断；荣誉称谓（Mr./Dr./St. 等）后无论大小写均不断开。
  - 首字母缩略词内部不切断：`U.S.A.` / `e.g.` 中间点不当作边界，仅句末点视后续是否大写/数字/文末决定。
  - 十进制 `3.14` 不误断；省略号 `...` 与 Unicode `…` 处理；句末闭合引号/括号并入当前句。
- 确定性分词（`Tokenizer`）：Unicode 字母/数字成词干；内部撇号（直/弯）、连字符（受 `keepHyphenatedAsOne` 控制）作连接符；词首/尾标点作分隔符。
- 归一化：NFC + `Locale.ROOT` 小写 + 弯撇转直撇；`surface` 永远保留原文（可拼回源文本切片）。
- 形态标记：`SENTENCE_START` / `TITLE_CASE` / `ALL_CAPS` / `PROPER_NOUN_CANDIDATE` / `CONTAINS_INTERNAL_APOSTROPHE` / `CONTAINS_HYPHEN` / `DIGITS`。
- 超长句（> `SentenceText.MAX_LENGTH`=500）不崩溃：截断为 `SentenceText` 并追加 `ProcessingDiagnostic(code="SENTENCE_TRUNCATED")`，token 偏移仍指向原文。

### IRM-011 保守英文词形还原 v0（`ConservativeLemmatizer`）
- 哲学：宁可漏配，不可大量误配；无 POS 消歧、无 WSD、无 LLM。
- 候选附带 `LemmaReason` 与 confidence（0..1），保留 surface。
- 优先级：缩写映射 → 所有格剥离 → 不规则表（`irregular_en.json`）→ 保守后缀规则（经 `base_en.txt` 存在性验证，含双写尾辅音还原）→ 原形 `EXACT`。
- 陷阱词 `INVARIANT` 集合（king/ring/bear/wear/forest 等以 -er/-est/-s 结尾却是原形）在规则前短路返回原形，避免误伤。

### 验证
- 标注集 `src/test/resources/lemma_corpus.json`：1393 条（含强变化动词、不规则复数、拉丁词尾、比较级/最高级、所有格、缩写、复合词、Unicode 重音词等）。
- `LemmaCorpusPrecisionRecallTest` 真实统计并断言：`precision = 1.0`，`recall = 1.0`（>= 0.97 / 0.95）。
- `TextProcessorTest`：golden 断句/分词、surface 拼回源文本、offset 不越界、Unicode、超长句 fallback 全通过。
