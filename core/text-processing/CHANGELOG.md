# CHANGELOG — core:text-processing

算法/阈值的任何破坏性变更都必须在此登记，编排层据此判断是否需要重建 occurrence 缓存（ADR-0005）。

## [1.1.0] — 章节文本抽取与稳定锚点（IRM-009）

- **文本处理器版本**：`irm-text-1.0.0` → `irm-text-1.1.0`（见 `IrmTextVersions.TEXT_PROCESSOR_VERSION`）
- **新增模块**：`core/text-processing/extraction`（纯 Kotlin，零 Readium / Android 依赖）

### IRM-009 章节 XHTML 抽取
- `XhtmlInput`：以 XHTML `String` 为入参（Readium 取字节在 `app` reader/data 层完成），不持有任何 Readium/Android 类型（iron-rules §二 / ADR-0002）。
- `XhtmlChapterExtractor.extract`：
  - JDK DOM 解析（零新依赖，Android 运行时可用）；外部 DTD/实体加载关闭，避免网络访问与实体注入。
  - 块级元素（`p/h*/li/blockquote/aside/nav/...`）各自成 `TextBlock`，块间以 **+1 分隔符空隙**隔开（下游按 `startOffset` 落位时空格填充）→ 块边界对分词器是**硬词边界**，封堵跨块假词（ADR-0009 §2）。
  - 隐藏节点（`hidden` / `aria-hidden` / `display:none` / `visibility:hidden`）整棵跳过。
  - HTML 专有命名实体（`&nbsp;`/`&copy;`/`&shy;`/重音字符等）在解析前转字符；XML 原生五个不碰。
  - `<br>` 视作词边界空格，避免 `a<br>b` 误并。
  - 解析失败走 `BrokenXhtmlFallback`（去标签降级，单段落块，`DEGRADED` + 诊断）。
- `ChapterAnchor`：按 `(resourceHref, blockIndex, inBlockOffset)` 建模，**绝不跨块**；`ChapterText.anchorAt` / `resolveAnchor` 提供偏移↔锚点确定性映射与"不跨块"可验证保证（ADR-0009 §3）。

### 验证
- `ExtractionGoldenTest`：golden 抽取（多块/标题/列表/隐藏/实体/`<br>`）与人工预期一致；块间 `+1` 空隙断言；跨块字符不构成单一词。
- `BrokenXhtmlFallbackTest`：畸形 XHTML 走降级路径、产出可用纯文本、附诊断。
- `ChapterAnchorTest`：偏移↔锚点往返一致、`resolveAnchor` 仅回同一块、跨块返回 null。
- `ExtractionIdempotencyTest`：同输入同输出（块结构/偏移确定性）。
- `TextProcessingPurityTest`：扫描 `core/text-processing/src/main/kotlin` 导入，无 `android.*`/`androidx.*`/`org.readium.*`/`com.irm.irm.*`（镜像 `DomainPurityTest`）。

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
