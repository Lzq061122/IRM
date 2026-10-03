# IRM Work Order

## Build Baseline Recovery + Reader Word Interaction Thin Slice

你现在负责 IRM 新 Charter 下的下一阶段工程任务。

本轮目标非常明确：

> **先恢复一个可信的当前工程基线，然后完成“任意普通词点击 → 可靠识别原始点击对象与上下文 → 产生真实 lookup 行为”的最小生产薄片。**

本轮**不实现完整 User Vocabulary Model，不实现 Ability Prior，不实现 Adaptive Prompting，不实现 Reading Mentor。**

---

# 一、开始前必须阅读

按以下顺序阅读：

1. `IRM Charter v0.2`
2. `IRM Phase I Reader PRD v0.1`
3. `Adaptive Vocabulary System Research Questions v0.1`
4. `IRM Existing Implementation Salvage Audit v0.1`
5. `IRM Implementation Inventory v0.1`
6. 与以下工作相关的现有源码和历史报告：

   * IRM-005
   * IRM-007
   * IRM-009
   * IRM-013
   * IRM-015
   * Reader / Readium
   * EventRecorder
   * TextOccurrence
   * VocabularyEntry

不要仅根据文档设计。

必须检查当前工作树中的真实源码。

---

# 二、任务背景

当前审计已经确认：

## 已有可利用资产

包括但不限于：

* EPUB 导入与书架；
* Readium Reader 外壳；
* XHTML 文本抽取；
* sentence segmentation；
* tokenizer；
* conservative lemmatizer；
* `TextOccurrence` 数据契约；
* `LearningEvent` / `EventRecorder`；
* Room 数据骨架。

## 当前尚未形成的生产链

```text
Reader word tap
      ↓
稳定识别点击对象
      ↓
lookup
      ↓
LearningEvent
```

更不存在：

```text
LearningEvent
      ↓
UserWordState
      ↓
Intervention
```

因此，本轮只解决第一条链。

---

# 三、本轮必须严格遵守的范围

## In Scope

### Track A — Build Baseline Recovery

恢复当前工作树的：

* Gradle；
* compile；
* JVM tests；
* lint；
* APK build；
* 最小应用启动。

### Track B — Reader Word Interaction Thin Slice

建立：

```text
任意可见普通单词
      ↓
用户真实点击
      ↓
Raw Word Tap
      ↓
surface + location + context
      ↓
lookup attempt
      ↓
真实行为事件
```

重点是：

> **真实行为首先被可靠记录。**

---

## Out of Scope

本轮不要实现：

* 完整 Vocabulary Model；
* Bayesian / IRT / Knowledge Tracing；
* Ability Preset → prior 算法；
* 自动词汇掌握概率更新；
* 多级 Intervention Policy；
* CET-6 自动提示策略；
* AI / LLM；
* Reading Mentor；
* 完整 SRS；
* 大规模 Reader UI 改版；
* TXT / PDF / HTML 新格式支持；
* 完整词典商业数据接入。

---

# 四、第一阶段：Build Baseline Recovery

当前审计中：

```text
Gradle
→ Unable to establish loopback connection
```

发生在真正执行构建任务之前。

所以本轮第一阶段必须优先排除：

> **执行环境 / 构建环境问题。**

不要在构建基线恢复前开始解释 Reader 源码为什么“不工作”。

---

# 五、Build Baseline 验收条件

至少完成：

```text
[ ] Gradle 基础命令可以正常建立执行环境
[ ] 当前工作树 compile 成功
[ ] JVM tests 实际执行
[ ] lint 实际执行
[ ] assembleDebug 成功
[ ] APK 能安装或至少完成可启动产物构建
[ ] 最小 App / Reader 启动验证
```

必须记录：

```text
Git branch:
Commit:
Working tree state:
JDK:
Gradle:
Android Gradle Plugin:
Build command:
Test command:
Lint command:
APK command:
Result:
```

---

# 六、调试顺序

严格遵守：

## Stage 1 — 确认正在构建当前工作树

检查：

* 当前 Git branch；
* 当前 commit；
* 未提交文件；
* Gradle 实际读取的是哪个工程；
* JDK；
* Gradle wrapper；
* Android SDK；
* 输出目录。

如果有必要：

* 清理 Gradle daemon；
* 清理工程缓存；
* 重新构建；
* 检查输出时间戳。

---

## Stage 2 — 解决 loopback 环境问题

围绕：

```text
Unable to establish loopback connection
PipeImpl
UnixDomainSockets.connect
```

做最小问题定位。

如果不理解原因：

> 上网查官方资料、Gradle/JDK issue、可靠工程资料。

不要凭直觉改业务代码。

需要区分：

* JDK 问题；
* 系统网络栈；
* IPv4 / IPv6；
* firewall；
* security software；
* Gradle daemon；
* Android Studio；
* 环境变量；
* 临时目录 / IPC；
* Windows 本机限制。

只修改与构建环境问题直接相关的部分。

---

## Stage 3 — 当前工作树验证

恢复以后重新执行：

* tests；
* lint；
* assemble；
* 最小启动。

历史 XML / registry 不能代替这一步。

---

# 七、Build Recovery 输出

生成：

```text
/docs/qa/
IRM Current Build Baseline v0.1.md
```

内容：

1. 原始失败现象；
2. 根因；
3. 修复方式；
4. 修改内容；
5. 当前构建状态；
6. 当前测试状态；
7. 当前 Reader 启动状态；
8. 尚未验证内容。

如果 loopback 问题仍未解决：

不要伪造成功。

记录：

```text
BLOCKED
```

以及已经排除和未排除的假设。

---

# 八、第二阶段：Reader Word Interaction Thin Slice

只有 Build Baseline 至少达到可以可靠执行相关测试之后，才进入此阶段。

本阶段目标不是：

> “做一个完整查词功能。”

而是：

> **证明用户能够点击正文中一个普通、未预先装饰的词，并且系统能够可靠知道用户点击了什么。**

---

# 九、核心用例

最小成功流程：

```text
打开 EPUB
↓
进入正文
↓
点击一个普通英文单词
↓
系统捕获真实点击
↓
得到 raw surface form
↓
关联当前书 / chapter / locator
↓
尽可能定位 sentence / occurrence
↓
执行 lookup attempt
↓
产生一次真实行为记录
```

重点：

> 被点击的词不要求事先属于 CET / vocabulary list / target list。

---

# 十、禁止 Target-Only Interaction

旧 IRM-005 主要验证目标词 decoration。

新版必须明确：

> **用户能主动点击任何普通正文词。**

因此以下规则禁止继续成为生产假设：

```text
只有 target word 才可交互
```

或：

```text
只有已经存在 VocabularyEntry 的词才可查
```

Learning Goal 不能限制用户主动求助。

---

# 十一、设计原则：Raw Evidence First

这是本轮最重要的领域规则。

用户点击一个词是：

> **真实发生的用户行为。**

而：

* lemma；
* VocabularyEntry；
* POS；
* word sense；
* occurrence identity；

属于系统对这个行为的解释。

因此必须保证：

> **解释失败时，真实行为仍然可以记录。**

---

# 十二、建议引入 Raw Word Interaction Contract

可以设计一个最小中间对象。

名称可以调整，但语义必须保留。

例如：

```text
RawWordInteraction
```

至少考虑：

```text
surfaceForm
bookId
chapterId?
locator
sentenceText?
textOffset?
occurrenceId?
resolvedVocabularyEntryId?
resolutionConfidence?
timestamp
interactionType
```

注意：

### 必须明确区分

```text
FACT
```

与：

```text
DERIVED
```

例如：

### FACT

* 用户点了什么 surface；
* 哪本书；
* 什么时候；
* 当前 locator；
* 当前上下文文本。

### DERIVED

* lemma；
* VocabularyEntry；
* POS；
* sense；
* occurrence mapping。

不要把 DERIVED 字段伪装成确定事实。

---

# 十三、VocabularyEntry 不得成为行为记录的硬前置

特别检查现有：

```text
LOOKUP_OPENED
```

及：

```text
LearningEvent
```

是否要求必须存在 `entryId`。

如果当前契约导致：

```text
无法解析 lemma
→ 无法创建 VocabularyEntry
→ 无法记录 lookup
```

那么这个契约不符合新版需求。

需要设计最小兼容调整。

---

# 十四、不要为了记录 Event 强行制造 VocabularyEntry

例如用户点击：

```text
saw
```

系统暂时无法可靠判断：

```text
see 的过去式
```

还是：

```text
锯子
```

此时禁止：

```text
随便选一个 lemma
↓
创建 VocabularyEntry
↓
假装解析成功
```

正确行为应该是：

```text
记录 raw interaction
↓
保留 surface/context
↓
lexical resolution 标记 unresolved / ambiguous
```

后续才能安全处理。

---

# 十五、Occurrence 的处理

`TextOccurrence` 是：

> 文本事实。

不是：

> 用户行为。

本轮需要测试：

```text
Reader visible text
      ↓
tap
      ↓
occurrence mapping
```

但如果 mapping 失败：

> 不得伪造 occurrence。

定义明确失败语义：

```text
RESOLVED
AMBIGUOUS
UNRESOLVED
```

或等价状态。

---

# 十六、重点测试场景

至少覆盖：

## Basic

* 普通单词；
* 首词；
* 末词；
* 高频词；
* 非目标词；
* 已有 VocabularyEntry 的词；
* 没有 VocabularyEntry 的词。

## Morphology

* `running`
* `went`
* `saw`
* `better`

检查：

> surface 与 lemma 不得混淆。

## Repetition

例如：

```text
The man saw the saw.
```

点击第一个和第二个 `saw`。

必须能够区分：

> 点击发生的位置。

即使暂时无法判断词义，也不能记录成错误 occurrence。

## Layout

测试：

* 行首；
* 行末；
* 换行；
* 字号变化；
* 行距变化；
* 横屏；
* 竖屏；
* reflow 后。

## Block Boundary

重点复测旧 IRM-005：

> 跨块假词问题。

不能因为相邻文本片段视觉上接近，就产生不存在的 token。

## Ambiguous / Failure

故意构造：

* locator 不稳定；
* sentence mapping 失败；
* tokenizer 失败；
* lemma confidence 低；
* 词典无结果。

必须确认：

> 系统返回失败状态，而不是制造错误事实。

---

# 十七、独立 Oracle

不要用被测系统自己的解析结果证明自己正确。

例如：

```text
系统说点击的是 occurrence 17
↓
测试读取系统数据库
↓
数据库也写 occurrence 17
↓
PASS
```

这不是有效验证。

需要尽量建立独立 oracle，例如：

* 测试 EPUB 中人工预先标注位置；
* fixture；
* 固定文本；
* 独立字符串 / offset 校验；
* 明确期望 occurrence。

特别是：

* 重复词；
* 跨块；
* reflow；

必须使用独立期望值。

---

# 十八、Lookup Thin Slice

本轮 lookup 不需要完整商业词典。

如果正式词典仍受 IRM-018 授权阻塞，可以使用：

> **自制、小规模、合法的测试词典 fixture。**

例如：

```text
apple
saw
run
bank
```

只用于验证：

```text
tap
→ lookup request
→ result / no-result
→ event
```

不要因为商业词典未解决而阻塞整个薄片。

---

# 十九、Lookup Event Contract

本轮需要正式检查并收紧 lookup event。

至少回答：

### 哪些字段应该是必需事实？

例如：

* timestamp；
* interaction type；
* book/session；
* raw surface；
* locator。

### 哪些可以为空？

例如：

* chapter；
* occurrence；
* entry；
* lemma。

### 哪些属于 payload？

### 哪些应该成为结构化字段？

### lookup 打开一次和重复打开怎么算？

### 用户：

```text
打开
关闭
再打开
```

是一次 lookup 还是两次？

需要定义明确 dedupe 语义。

---

# 二十、Session / Position 最小接线

如果 lookup evidence 要关联阅读上下文，本轮可以接入最小：

* reading session；
* reading position。

但只实现支撑 evidence 所需部分。

不要顺便扩张成完整阅读统计系统。

最小目标：

```text
lookup
```

至少能够知道：

> 用户在哪一本书、哪个阅读会话、什么大致位置发生了此次行为。

---

# 二十一、本轮不更新 UserWordState

非常重要：

即使 lookup event 已经成功落库，本轮也不要继续实现：

```text
lookup
→ UserWordState score -= 0.2
```

这属于下一阶段：

> Minimal Evidence Projection

原因是：

本轮首先要验证：

> 输入证据本身可信。

如果 Evidence 都不可靠，后面的 Vocabulary Model 全部没有意义。

---

# 二十二、事件正确性的核心不变量

至少建立以下不变量：

### Invariant 1

一次真实用户点击：

> 最多产生对应设计允许数量的真实 lookup event。

不得重复写入假事件。

### Invariant 2

没有用户行为：

> 不得因为预处理、翻页、页面渲染自动制造 lookup。

### Invariant 3

Vocabulary resolution 失败：

> 不得导致用户行为丢失。

### Invariant 4

Vocabulary resolution 失败：

> 不得制造伪造的 lemma / entry / occurrence。

### Invariant 5

Learning Goal membership：

> 不得决定某词能否被用户点击。

### Invariant 6

同形重复词：

> 不得因为 surface 一样就默认 occurrence 一样。

---

# 二十三、代码修改原则

只修改本任务需要的代码。

不要：

* 格式化整个工程；
* 重命名大量类型；
* 重构 unrelated repository；
* 改 Tutor；
* 改算法；
* 补所有 TODO；
* 顺手解决所有 Reader UX。

如果现有设计必须修改才能完成任务：

说明：

```text
Current contract:
Problem:
Minimum required change:
Why:
```

---

# 二十四、如果发现设计问题

如果过程中发现：

* 当前 Event schema 无法表达 raw lookup；
* VocabularyEntry 强依赖导致错误；
* ReaderGateway 契约不足；
* TextOccurrence 身份不稳定；

不要私下绕过去。

建立：

```text
DESIGN ISSUE
```

说明：

```text
Issue:
Evidence:
Why it blocks correctness:
Minimal options:
Recommended option:
Compatibility impact:
```

如果能够做可逆且明显必要的最小修改，可以实施。

如果会导致大范围架构改变：

> 先停止该部分实现，标记需要架构裁决。

其他不受影响部分继续。

---

# 二十五、验收测试

至少需要形成以下端到端测试。

## Test 1 — Basic Non-Target Tap

普通、未提示、未加入任何词表的词。

```text
tap
→ raw surface correct
→ context correct
→ lookup attempt
→ event persisted
```

---

## Test 2 — Repeated Same Surface

```text
The man saw the saw.
```

点击两个 `saw`。

不能错误合并 occurrence。

---

## Test 3 — Unknown VocabularyEntry

点击数据库中不存在的词。

仍然记录行为。

---

## Test 4 — Ambiguous Lemma

无法可靠确定 lemma。

记录：

```text
surface + context + unresolved
```

不能伪造。

---

## Test 5 — Lookup No Result

词典 fixture 无释义。

UI 可以显示无结果，但 event 仍然成立。

---

## Test 6 — Duplicate Interaction

明确验证：

```text
连续快速点击
```

和：

```text
关闭后重新打开
```

按照定义的 dedupe 规则产生正确事件数量。

---

## Test 7 — No Phantom Lookup

只翻页、滚动、打开章节，不点击单词。

必须：

```text
lookup event count = 0
```

---

## Test 8 — Layout / Reflow

改变：

* 字号；
* 方向；
* reflow。

重新点击目标词。

不能因为旧位置映射产生错误目标。

---

## Test 9 — Cross-Block Negative

专门验证旧 IRM-005 已知风险。

不存在的跨块组合：

> 必须不能被记录成真实词。

---

# 二十六、交付物

输出：

```text
/docs/qa/
IRM Current Build Baseline v0.1.md
```

以及：

```text
/docs/design/
IRM Reader Word Interaction Thin Slice v0.1.md
```

以及：

```text
/docs/qa/
IRM Word Interaction Validation Report v0.1.md
```

---

# 二十七、Reader Word Interaction Thin Slice 文档至少包含

## 1. Existing Path

修改前真实调用链。

## 2. New Minimal Path

修改后：

```text
Reader
→ Raw Interaction
→ Context Resolution
→ Lookup
→ Event
```

## 3. Fact vs Derived Fields

明确表格。

## 4. Failure Semantics

RESOLVED / AMBIGUOUS / UNRESOLVED 等状态。

## 5. Event Contract

lookup event 的最小语义。

## 6. Schema Changes

如果有：

* Room migration；
* event schema；
* payload；
* 新 entity；

逐项解释。

## 7. Compatibility

对：

* IRM-005；
* IRM-013；
* IRM-015；
* 未来 Vocabulary Model；

有什么影响。

---

# 二十八、Validation Report 必须区分

使用：

### `[VERIFIED]`

本轮真实执行通过。

### `[CODE]`

代码存在但当前无法运行确认。

### `[FAILED]`

执行失败。

### `[BLOCKED]`

因明确外部条件无法完成。

不要用：

> “理论上支持”

替代验证。

---

# 二十九、完成判据

只有满足以下条件，才能宣布本工作单完成：

```text
[ ] 当前工程 Build Baseline 已明确
[ ] Reader 当前版本能够实际执行相关测试
[ ] 普通非目标词可以点击
[ ] raw surface 可可靠获得
[ ] 点击位置可以关联到足够的阅读上下文
[ ] occurrence 不可靠时会明确失败
[ ] lemma 不可靠时不会伪造
[ ] VocabularyEntry 不存在时行为仍可记录
[ ] lookup event 真正从 Reader 生产
[ ] 无点击不会制造 lookup
[ ] 重复词、跨块、reflow 有独立 oracle 测试
[ ] 未实现 UserWordState 自动更新
```

---

# 三十、最终汇报格式

结束时只用以下结构总结：

## Result

PASS / CONDITIONAL PASS / BLOCKED

## Build Baseline

当前真实构建、测试、启动状态。

## Thin Slice

已经跑通的实际链路。

## Code Changes

只列本轮真正修改的模块。

## Validation

通过 / 失败的测试及证据。

## Remaining Risks

不超过 5 个。

## Next Recommended Work Order

只推荐**紧接当前结果的下一张派单**。

如果本轮成功，下一阶段原则上应进入：

> `Minimal Evidence Projection: LearningEvent → UserWordState`

而不是直接进入完整 Adaptive Vocabulary Algorithm。
