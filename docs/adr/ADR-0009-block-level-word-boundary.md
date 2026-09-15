# ADR-0009 词边界不得跨越块级元素

- 状态：Accepted（2026-09-15）
- 关联：规格 IRM-009 §3-B、IRM-005（A1 跨块级 4/4 误匹配、softHyphen 2/4）
- 相关：`core/text-processing/src/main/kotlin/com/irm/textprocessing/extraction/*`、`app/.../data/chapter`（待编排层接入依赖）

## 背景

IRM-009 的验收前提是"NLP offset 必须与点击/locator 对得上"。但 IRM-005 实测暴露了
Readium `Locator.Text` 的一个根本问题：**它会跨块级 `<p>` 拼接文本**。具体证据：

- A1 跨块级越界控制组：**4/4 被误匹配**——`green`（上一段末）与 `house`（下一段首）被
  Readium 拼成 `greenhouse`，当作一个"被读过的词"计入证据。
- A1 合成语料 softHyphen 类别：2/4 失败（`s015->s018` / `s017->s018` 方向一致），
  根因是软连字符的跨节点拼接与词边界判定。

这违反语义铁律（iron-rules §一.1）：`TextOccurrence`（文本事实）是读者**真实看到**的字形；
把读者没看过的"跨块拼接词"计入证据 = 用假事实喂给算法，是可比性灾难。

因此本 ADR 必须就"词边界是否允许跨块级元素"给出规格层面的拍板。

## 决策

### 1. 词边界**绝不**允许跨块级元素

一个词永远完整落在单一 `TextBlock` 内。跨 `<p>` / `<h*>` / `<li>` / `<blockquote>` /
`<td>` 等块级边界的字符序列**不是**一个词，不得作为 occurrence / token 的证据来源。

这是 IRM-009 的硬约束，下游断句、分词、点击高亮、anchor 定位全部遵守。

### 2. 用"块间分隔符"把约束变成结构性保证

相邻 `TextBlock` 在章节纯文本中以**至少一个分隔符（空格）**隔开：

- 第 i 块的 `startOffset = 第(i-1)块 end + 1`（那个 `+1` 就是块间空隙）；
- 下游 `DefaultTextProcessor`（IRM-010）把块按 `startOffset` 落位到以空格初始化的缓冲，
  块间空隙天然是空格 → 对分词器而言，块边界是**硬词边界**。

于是跨块拼接在物理上不可能发生：分词器永远不会拿到跨越两个块的连续字符。
（详见 `XhtmlChapterExtractor.emitBlocks` 的 `ctx.running = start + own.length + 1`。）

### 3. anchor 按块索引建模，跨块返回 null

`ChapterAnchor = (resourceHref, blockIndex, inBlockOffset, length, blockKind)`，
`ChapterText.anchorAt(absOffset)` 只在本块 `[start, start+len)` 内命中，落在块间空隙返回
`null`；`resolveAnchor` 必须回到同一块的同一字符，否则返回 `null`。两条方法共同提供
"锚点不跨块"的可验证保证。最终落到 Readium Locator（CFI / progression）属于 reader 适配层
（IRM-013/014），此处**不**声称已实现（iron-rules §三.1 验收红线）。

### 4. §3-A 纯度拆分：纯提取器只吃 XHTML 字符串

规格说"优先复用 Readium content extraction"，但 `core/text-processing` 被 iron-rules §二
禁止引用 `org.readium.*`，且 Readium 不在其 classpath 上。解决办法是**分层**：

- Readium 读取（从 `Publication` 取字节 → `String`）留在 `app` 的 reader/data 专属区；
- 纯 `core/text-processing/extraction` 以 `XhtmlInput.xhtml: String` 为入参，
  **不持有任何 Readium / Android 类型**，因此零 build 改动即可通过 domain 纯度门禁。

这样既"复用 Readium 提供的 XHTML 内容"，又不违反纯度红线。

## 后果

- 优点：彻底封堵 IRM-005 的 4/4 跨块假词；约束是结构性的（块间空格 + 块索引 anchor），
  不靠运行时"猜"，可被 JVM 单测断言；纯提取器零 Readium 依赖，可独立回归。
- 代价：
  1. 块级边界上确实被 Readium 拼接的合法长词（极少见）会被正确拆成"两个词"——
     这是**有意**的取舍：宁可漏配，不可把假词计入证据（与 IRM-011 同一哲学）。
  2. `app` 模块当前**未**依赖 `:core:text-processing`，因此 `data/chapter` 适配器
     （在 app 内、须读 Readium `Publication`）需要编排层在 `app/build.gradle.kts` 增加
     `implementation(project(":core:text-processing"))` 后才能编译——该 build 文件属
     编排层独占（AGENTS.md §三），由本派单上报，不自行改动。
- 验收：IRM-009 的 extraction golden / broken-XHTML fallback / 幂等测试覆盖上述保证；
  跨块不误匹配由 `XhtmlChapterExtractor` 的块间 `+1` 空隙与 `ChapterAnchor` 共同保证。
