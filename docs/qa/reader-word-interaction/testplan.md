# Reader Word Interaction Thin Slice — QA 测试计划

状态：**原 2026-09-24 薄片矩阵见下；2026-09-25 新增的独立仲裁样本与执行结果见文末和 `report.md`。原 RWI-11「故障注入未运行」是历史状态：本轮只独立复测词法第一切片，locator、sentence、occurrence 仍未接通。**

## 范围、来源与独立性

- 被测对象：普通 EPUB 正文真实点击 → raw surface 与位置/语境 → lookup attempt/面板 → 持久事件。仅核验本轮薄片，不验收词汇能力模型。
- 输入：`test-fixtures/reader-word-interaction/reader-word-interaction.epub`。源正文在同目录 `chapter.xhtml`；人工预期在 `oracle.json`；自制小词典在 `dictionary.json`。全部文本为本轮 QA 自写并以 CC0 1.0 提供；打包脚本按工程 Apache-2.0，详见同目录 `README.md`。
- **独立 oracle**：先从 XHTML 六个 `<p>` 的字面文字逐字符数出块内 `[start,end)`，再录入 `oracle.json`。生产 tokenizer、Reader locator、事件表和装饰层输出均不参与生成期望。`build_epub.py` 只校验人工录入值能截出原词，不生成期望。
- 用例用真实 EPUB 及真实屏幕点击。**本轮自动化按手写 oracle 的源文字块与字符区间，用 DOM `Range` 取字形屏幕矩形并据此生成触点坐标；没有归档施测截图。**因此不能把截图描述为本轮证据，也不能从被测系统的装饰 rect/id 反推施测坐标。复核 Room payload 的 surface、`OEBPS/chapter.xhtml`、块及区间/可等价定位的稳定文本锚点、可解析时的句子和事件。仅比较数据库中同一个错误 id 的“前后相等”不算独立验证。
- 若生产事件没有块内偏移，应把其 locator 还原到**唯一**源文本区间。`repeat` 同句的两个 `saw` 不能仅凭同一句子、surface 或 progression 判对；定位无法区分时应明确 `AMBIGUOUS/UNRESOLVED` 且不写错误 occurrence。若当前接口完全无法向 QA 暴露可还原位置，本项记为未验证并上报设计问题，不猜测通过。
- DEV 本轮交接目标字段为 `RawWordInteraction(surface, resourceHref, blockPath, blockTextOffset, contextBefore, contextAfter)`，`LOOKUP_OPENED` payload 对应保留 raw surface、href、块路径、块内偏移与 unresolved 状态。QA 比较 `blockPath` 实际指向的 `<p id=...>` 及 `blockTextOffset` 与上表手算区间；不把某种路径字符串格式本身当真值。`contextBefore/After` 必须分别能在源文中按原序找到；若跨块，必须保留词边界，不能拼造 `greenhouse`。
- 基线先决：本轮工作单的 Gradle/compile/JVM/lint/APK/最小启动达到可可靠执行相关测试后再运行 Reader 用例。记录真实运行窗口、构建产物时间戳、设备及原始结果；本计划不替代运行报告。

## 固定源文本的人工真值

偏移均为 **0 起点、块内 Unicode 字符位置、end 不含**。本 fixture 使用 ASCII，避免代码点与 UTF-16 单元差异。块间是硬边界，绝不把两块字形拼成一个 token。

| block ID | 原文 | 目标 `[start,end)` |
|---|---|---|
| `basic` | `Apple rests beside the river.` | `Apple [0,5)`；`the [19,22)`；`river [23,28)` |
| `morphology` | `She was running; then she went past a saw and chose the better path.` | `running [8,15)`；`went [26,30)`；`saw [38,41)`；`better [56,62)` |
| `repeat` | `The man saw the saw.` | `man [4,7)`；第一 `saw [8,11)`；第二 `saw [16,19)` |
| `unknown` | `A quartzlet glowed quietly.` | `quartzlet [2,11)` |
| `split-a` | `A green` | `green [2,7)` |
| `split-b` | `house stood nearby.` | `house [0,5)`；**没有** `greenhouse` |

`repeat` 的逐字核对：`The` 占 0–2、空格 3、`man` 占 4–6、空格 7、第一 `saw` 占 8–10、空格 11、`the` 占 12–14、空格 15、第二 `saw` 占 16–18、句号 19。两次点击的 surface 相同而位置不同。`split-a` 末尾的 `green` 与 `split-b` 开头的 `house` 分属两个 `<p>`；视觉贴近或 Readium 文本上下文拼接不能创造 `greenhouse`。

## 初始条件与取证方法

每个计数用例从干净的单独阅读会话或清空该 fixture 的本轮事件起算，并记 `bookId`、`sessionId`、事件基线计数。测试词表保持**空或未启用**，确保 `man`、`river`、`the`、`quartzlet` 为非目标。`dictionary.json` 是 QA 独立定义的期望键集合：`apple`、`run`、`saw` 有结果，`man`、`river`、`the`、`quartzlet` 无结果。当前生产切片使用自己的 `ReaderLookupFixture`，尚无注入 `dictionary.json` 的入口；设备测试仅对两边已明确同意的这些键校验结果，不声称生产实际加载了 QA JSON。若无法预置 VocabularyEntry，已有 entry 场景保持未覆盖，不用其他字段猜测其存在。

计划证据采集项：点击前截图与目标人工标注、屏幕坐标/设备方向/字号/行距、Reader 可见结果、raw interaction/lookup 回调（若可观测）、事件库新行及 `eventId`、`timestamp`、`bookId`、`sessionId`、`href`、surface、上下文、resolution 状态、entry/lemma/occurrence 字段、词典结果。截图与真实输入可证明字形目标，源文件真值证明文字位置，事件库证明落盘，三者适用时交叉核对。**本轮两轮自动化没有归档截图**，点击坐标由手写 oracle 对应的 DOM `Range` 屏幕矩形生成；报告不把截图列为本轮证据。错误或缺失时存原始日志，不把推测当结果。

计数口径：**一次成功打开 lookup 面板 = 一条 `LOOKUP_OPENED`**；同一打开过程重复回调不加条；关闭后再次主动打开应新增一条。一次未成功打开面板的 tap 仍需保留真实 raw 行为或明确失败诊断，但不能伪称 `LOOKUP_OPENED` 成功。具体去重键实现由 DEV 说明，QA 以用户动作和面板打开次数为独立基准。依据：Phase I Reader PRD v0.1 第 76–78、103–108 行；派单第 713–744、975–991 行。

## 用例矩阵

`P0` = 错误事实/事件丢失或伪造；`P1` = 必需交互或定位错误；`P2` = 失败状态/体验解释不清。以下均为**预期**，不是运行结果。

| ID / 严重级 | 输入与动作 | 人工预期 / 通过判据 | 判据出处 | 本轮状态 |
|---|---|---|---|---|
| RWI-01 / P1 | `basic` 点击段首 `Apple`；已有 entry 子场景待可控预置 | raw、区间、上下文、查词结果与事件正确；entry 不是交互前置 | oracle `first-word`；派单第 573–581、919–930 行；PRD 32–36、103–105 行 | **[未执行]** 本轮未点 Apple；已有 entry 仍未覆盖 |
| RWI-02 / P1 | `basic` 点击段末 `river` | raw `river`、`[23,28)`、上下文/href 正确；无结果仍记录 | oracle `non-target`；派单第 347–369、459–487、919–950 行 | **[未执行]** |
| RWI-02b / P1 | `repeat` 点击普通非目标词 `man` | raw `man`；`[4,7)`；本句上下文；无结果仍记录 | oracle `ordinary-man`；派单第 347–369、459–487、919–950 行 | **[VERIFIED]** 两轮均通过 |
| RWI-03 / P1 | `basic` 点击高频 `the` | raw `the`、`[19,22)`；不受停用词/目标词过滤 | oracle `common-word`；派单第 573–581、683–711 行；PRD 18、32–33 行 | **[未执行]** |
| RWI-04 / P0 | 点击 `running`、`went`、`saw`、`better` | 原词形、source offset、事件正确；不确定 lemma 不伪造 | oracle 四项；派单第 371–393、489–531、583–592 行；PRD 35、68 行 | **[VERIFIED]** 两轮均通过 |
| RWI-05 / P0 | `repeat` 依次点击两个 `saw` | 位置 `[8,11)`、`[16,19)` 分开；不伪造 occurrence | oracle `saw-verb`/`saw-noun`；派单第 594–608、933–943 行；ADR-0004 | **[VERIFIED]** 两个 offset 分别保留，occurrence 为 `UNRESOLVED`/null |
| RWI-06 / P0 | 点击 `quartzlet`，词典无结果 | raw `[2,11)`、href 与上下文保留；无结果仍写 lookup | oracle `no-result`；派单第 945–973 行；PRD 22、33、104 行 | **[VERIFIED]** 两轮均通过 |
| RWI-07 / P0 | 打开阅读器并打开目录但不点正文 | `LOOKUP_OPENED` 增量为 0 | 派单第 818–823、993–1003 行；iron-rules §一.1–1.2；PRD 76 行 | **[VERIFIED]** 本测试只覆盖打开目录路径，无正文点按时事件增量 0 |
| RWI-08 / P0 | 分别点 `green`、`house`，核对无跨块 `greenhouse` | 两个块分别定位；不产生跨块假词 | oracle `split-green`/`split-house`/`absentTokens`；ADR-0009；派单第 623–629、1019–1027 行 | **[VERIFIED]** 两个词各自事件正确且无 greenhouse；中间空白点按未测 |
| RWI-09 / P1 | 字号变化后重排；切横屏重新点击目标 | 新布局仍指向同一源位置 | oracle repeat 区间；派单第 610–621、1005–1017 行；PRD 30–31、103 行 | **[部分 VERIFIED]** 字号变化与旋转后点击同一 `saw` 成功；横屏测试临时给目标段加 120px 上边距避开 Compose 顶栏遮挡，故不能推广到自然布局下横屏点击可达性 |
| RWI-10 / P1 | 面板打开时再点、关闭后重新点 | 面板一次只写一条；关闭后重新打开再写一条 | PRD 78、105 行；派单第 975–991 行 | **[VERIFIED]** 两轮均符合 1 + 0 + 1 |
| RWI-11 / P0 | 注入 locator/句子映射失败与 tokenizer 失败 | 保留可采集的 raw 行为；失败字段显式为空/状态 | 派单第 371–393、533–565、631–643、824–834 行；PRD 22、34–35、108 行 | **[部分 VERIFIED / 整项 BLOCKED]** 2026-09-25 QA 已独立验证词法异常与 typed failure；locator/句子/occurrence 路径未接通 |
| RWI-12 / P1 | 无结果与低可信词形解释 | 无结果不抹去 lookup；歧义不伪造 lemma/sense | dictionary fixture、oracle；派单第 489–531、631–643、967–973 行；PRD 35、68 行 | **[部分 VERIFIED]** `quartzlet` 无结果与 `saw` raw/unresolved 已覆盖；词义解析没有实现，也未验商业词典 |

## 运行时需要补齐的可观察性

1. **RWI-11 故障注入**：源 EPUB 本身不能稳定制造内部故障。词法 seam 现已由 QA 用真实点击链注入并验证；locator、句子、occurrence 尚无接通的生产路径，仍标 `BLOCKED`，不能用词法正常路径冒充。
2. **普通词范围**：此 EPUB 只证明列出的普通词。派单的“任意普通词”还须在无 decoration、无目标词表条件下随机抽取至少一处**未列入 oracle 的正常正文词**做同样的人工源定位核验，避免实现只识别固定名单；未事先标注的抽样结果先由 QA 从源文手算并记录，再点屏幕。
3. **词义不作真值**：小词典只校验 lookup request、结果/无结果和事件，不能证明真实商业词典、自动语境义消歧或词汇掌握。
4. **事件边界**：`TextOccurrence` 是文本事实；点击/lookup 是用户行为。`ENCOUNTER_CONFIRMED`、`UserWordState` 不在本计划中作为 lookup 成功的替代指标；不得因翻页产生 lookup 或自动改 score。依据：iron-rules §一、派单第 533–565、783–804 行。
5. **报告标准**：每条记录 `[VERIFIED]` / `[FAILED]` / `[BLOCKED]`，附原始截图、日志与同一运行窗口的事件增量。未跑的保持“未执行”；接口只存在而未跑标 `[CODE]`。不得将历史 XML 或 spike 成绩当本轮结果。

## 2026-09-25 仲裁回流增补：独立样本与预期

新样本为 `test-fixtures/reader-word-interaction/arbitration/qa-arbitration.epub`，原文在同目录三个 XHTML，人工区间在 `oracle.json`。文本由 QA 自写并按 CC0 1.0 提供；原单章节 EPUB 与 oracle 未修改。下表是测试前确定的期望，执行证据见 `report.md`。

| ID / 严重级 | 输入和动作 | 手算预期 / 正控 | 出处 |
|---|---|---|---|
| RWI-A01 / P1 | 在 `Don't rush.` 的 `Don` 与 `t` 各点一次，分别独立启动阅读器 | 两次都得到 `Don't [0,5)`，raw 不得拆词；每次恰好一条 lookup | 仲裁「含撇号词」；`oracle.json` 的 `straight-*` |
| RWI-A02 / P1 | 在 `She can’t wait.` 的 `can` 与 `t` 各点一次 | 两次都得到 `can’t [4,9)`，每次恰好一条 lookup | 同上；`curly-*` |
| RWI-A03 / P1 | 在 `The river’s edge is near.` 的 `river` 与 `s` 各点一次 | 两次都得到 `river’s [4,11)`，每次恰好一条 lookup | 同上；`possessive-*` |
| RWI-A04 / P0 | 点击第一章底栏下一章 | `currentHref` 从 `OEBPS/apostrophes.xhtml` 到 `OEBPS/long.xhtml`；lookup 增量 0 | 仲裁「切章动作必须生效」 |
| RWI-A05 / P0 | 长章节 80 段，横向真实触屏划动 | 正文确有溢出；页内 locator progression 或源文首段 DOM 横向几何发生明确变化；lookup 增量 0 | 仲裁「页内翻页动作必须生效」 |
| RWI-A06 / P0 | 长章节纵向真实触屏划动 | 页内 locator progression 或源文首段 DOM 纵向几何发生明确变化，才允许核验 lookup 增量 0；若分页模式无法纵向滚动，记未覆盖 | 仲裁「滚动动作必须生效」 |
| RWI-A07 / P0 | 普通词 `rush [6,10)` 的真实点击；分别注入正常包装器、抛异常 fake、typed `LEXICAL` fake | 正常路径每次解析调用恰好 1 次；两种故障路径各保留 1 条 raw lookup、schema v3、受控 `LEXICAL` 码；entry/occurrence/lemma 不伪造，异常消息不落 payload | 仲裁「第一切片独立走查」及「回流后复核」 |
| RWI-A08 / P1 | 解析器级输入 `mp3`，并以空 flags 手工 Token 作反例 | tokenizer 产出 `DIGITS`，生产解析器 `Unresolved`，空 flags 候选非空；这是设备测试中的直接解析器断言，不计设备点击覆盖或 JVM 单测 | 仲裁「running→run 不具判别力」 |
| RWI-A09 / P1 | 固定 v2 形态 JSON，不含新失败阶段字段，经 `LearningEventPayload.serializer()` 解码 | `rawSurface` 保留，失败阶段 `null`；历史旧库 payload 需另有可溯源样本才可称历史兼容实证 | 仲裁「旧 payload 解码」 |

RWI-11 的 locator、sentence、occurrence 生产路径及相应失败注入仍为 `[BLOCKED]`。本样本也不证明真机行为：本轮设备为 Android 35 模拟器。

## 2026-09-25 修复版 QA 回归状态

在同一 `oracle.json` 六个触点上，QA-001 已由 QA 两轮独立复测关闭：每轮单独六例原文 `OK (6 tests)`；完整 QA 包每轮 21 例仅纵向滚动正控 1 例失败，原八例全部回归通过。RWI-A01/A02/A03 现为 `[VERIFIED]`。RWI-A04 切章、RWI-A05 同章横向翻页、RWI-A07 词法失败第一切片与 RWI-A08 解析器判别维持 `[VERIFIED]`；RWI-A06 纵向滚动仍 `[BLOCKED/未覆盖]`，RWI-11 整项仍 `[BLOCKED]`。修复版 APK hash、原始行和 Room payload 见 `report.md`、`defects.md`。

## 2026-09-25 RWI-11 第二切片 QA 独立判别计划

本组使用 QA 自写、CC0 1.0 的 `test-fixtures/reader-word-interaction/position-mapping.xhtml`。DOM 路径由标签及同类前兄弟手算；偏移按原始 DOM `textContent` 的 UTF-16 单元手算，不能拿生产抽取结果反推期望。

| ID / 级别 | 独立输入与手算预期 | 判据 | 执行方式 |
|---|---|---|---|
| RWI-P01 / P0 | `<h1>Heading.</h1>` 后的首个 `<p>Alpha waits.</p>`：`p[1]` 的 `Alpha` 偏移 0 对应抽取块 1；嵌套 `div[1]/p[1]` 的 `One` 偏移 0 对应块 2 | JS `pathOf()` 同类前兄弟计数；抽取器按所有块级元素发射，路径与混排块序须一致 | QA JVM 两个反例 |
| RWI-P02 / P0 | 原 DOM `One        two.` 中 `two` 起点 11；抽取后 `One two.`，原合法点击不能被误判为 LOCATOR 失败 | `RawWordInteraction` 的偏移来自原 DOM；抽取器折叠空白；稳定位置不得静默错配 | QA JVM 混排及单块隔离反例 |
| RWI-P03 / P1 | `Go!Next` 切分为 `[0,3)` 与 `[3,7)`；offset 3 属后句 | 句子 span 的 end 是排他端 | QA JVM 半开区间反例 |
| RWI-P04 / P1 | href 资源已请求却取不到章节文本：记录 LOCATOR 失败，不把已尝试失败说成无失败 | 仲裁“确已尝试而失败时原因码非空”；DEV 把 href 取不到列为真实失败环节 | QA JVM 缺资源反例，待编排层确认契约冲突 |
| RWI-P05 / P0 | 真实屏幕点击 `rush`，分别注入正常、LOCATOR、SENTENCE、异常及词法先失败；每次恰好 1 条 raw；阶段码受控，异常文本/派生 ID 不落库；词法失败不调用位置解析 | 仲裁 RWI-11 故障注入与 raw 保留 | QA 独占 androidTest，需两轮设备原文 |

默认生产 Reader 是否注入位置解析器单独走查；fake 入口绿灯不能代替真实默认生产路径。纵向滚动、旧版真实 v2 payload、occurrence 维持各自原门禁。
