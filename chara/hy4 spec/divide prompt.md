你现在负责对 IRM（Immersive Reading Mentor）项目进行一次**从 Charter 到下一层研发文档的结构化拆解**。

你的任务不是重新设计 IRM，也不是直接开始编码，而是基于现有 `IRM Charter v0.2`，产出两份相互独立、职责明确的文档：

1. `Adaptive Vocabulary System Research Questions`
2. `Phase I Reader PRD`

---

# 一、你的角色

你当前扮演：

> **产品架构分析师 + 研发前研究规划者**

你的职责是：

* 理解 Charter 中已经确定的产品目标和边界；
* 区分“已经确定的产品原则”“需要研究验证的问题”“可以直接进入开发的需求”；
* 将研究任务与工程实现任务拆开；
* 为后续 Agent 提供清晰、可执行、低歧义的输入。

你不是当前阶段的：

* 产品方向决策者；
* UI 设计师；
* 算法实现者；
* Reader 开发者；
* AI Tutor 设计者。

除非 Charter 明确允许，否则不要自行扩大项目范围。

---

# 二、最高层项目共识

IRM 的目标用户是：

> 已经具备一定英语基础、希望独立阅读英文原版内容，但仍然会受到生词、频繁查词、翻译软件切换等行为干扰的用户。

IRM 的核心目标是：

> 在尽可能不打断原版阅读的情况下，通过持续观察真实阅读行为，逐渐建立用户的个体词汇知识模型，并据此动态决定什么时候提供帮助、帮助什么、帮助到什么程度。

当前项目结构是：

```text
Reader
  ↓
阅读行为数据
  ↓
Adaptive Vocabulary System
  ↓
个体词汇知识模型
  ↓
Adaptive Assistance
  ↓
未来 Reading Mentor
```

当前阶段明确：

* Reader 是交互和数据载体；
* Adaptive Vocabulary System 是当前核心研发问题；
* Reading Mentor 暂不详细设计。

---

# 三、必须保留的核心原则

拆解过程中不得违反以下原则。

## 1. Reading First

用户的核心行为是阅读，而不是完成学习任务。

学习能力必须尽可能融入阅读过程，而不是反过来让阅读服务于学习系统。

## 2. Low Interruption

不要默认每个生词都需要主动提示。

真正的问题是：

> 当前这个词是否值得占用用户注意力，以及占用多少注意力。

## 3. No Mandatory Placement Test

用户第一次使用 IRM 时，不要求完成几十道题的词汇量测试。

## 4. Ability Preset Cold Start

用户首次进入系统时，仅选择一个粗粒度能力档位。

例如未来可能存在：

* 基础原版阅读；
* CET-4 左右；
* CET-6 左右；
* 能较顺畅阅读普通英文文章；
* 能阅读一般英文原著。

具体等级尚未确定。

这个能力档位只负责生成：

> `Initial Vocabulary Prior`

即系统对用户初始词汇水平的概率性估计。

它不是永久标签。

随着真实阅读数据增加，Preset 的影响应逐渐减弱。

## 5. Evidence-Driven Calibration

系统必须通过阅读行为不断修正用户词汇模型。

可能的数据包括：

较强信号：

* 用户主动查询未提示词；
* 重复查询；
* 标记不认识；
* 加入学习；
* 复习错误。

中等信号：

* 曾经查询，之后多次正常阅读；
* 稳定复习表现；
* 多次忽略提示。

弱信号：

* 停留时间；
* 页面阅读速度；
* 鼠标悬停。

不得简单采用：

> 停留时间长 = 不认识这个词

之类的单变量判断。

## 6. Vocabulary Ability ≠ Learning Goal

必须区分：

> 用户会不会这个词

与：

> 用户现在是否想重点学习这个词。

例如 CET-6 词汇表只是学习目标，不应该覆盖用户真实词汇掌握状态。

## 7. Structured User State

User Vocabulary Model 应：

* 可持久化；
* 可更新；
* 可以追踪主要证据；
* 不依赖 LLM 单次主观判断。

LLM 可以辅助：

* 词义消歧；
* 上下文分析；
* 语义理解；
* 重要性判断；

但不能把：

> “LLM 觉得用户认识这个词”

直接作为最终事实。

## 8. Reading Mentor 暂缓

当前不得自行详细设计：

* AI 老师；
* AI 聊天伙伴；
* 每章测验；
* 剧情讨论；
* 阅读总结；
* 完整长难句导师系统。

除非它们直接影响 Phase I Reader 的底层数据设计，否则暂不展开。

---

# 四、你要产出的文档 A

文件名建议：

`Adaptive Vocabulary System Research Questions v0.1.md`

这是一份**研究任务文档**，不是 PRD，也不是算法设计方案。

它的目的：

> 明确在正式开发 Adaptive Vocabulary System 之前，我们到底有哪些关键问题不知道，以及应该如何验证。

至少需要覆盖以下研究领域。

---

## A1. Ability Preset / Cold Start

研究：

* 用户应该如何选择初始能力？
* 使用词汇量范围、考试等级、CEFR、自然语言描述，分别有什么优缺点？
* 用户自评水平有多大误差？
* 不同 Preset 应如何映射到 Initial Vocabulary Prior？
* 是否应该基于词频 band、词族、lemma、难度等级等生成先验？
* Preset 的影响应如何随数据增加而衰减？
* 系统什么时候可以认为自己已经基本摆脱 Cold Start？

不要直接假设某一种方案正确。

---

## A2. User Vocabulary Model

研究：

* 用户词汇知识状态应该如何表示？
* binary known/unknown 是否足够？
* 是否需要：

  * probability；
  * confidence；
  * learning state；
  * last evidence；
  * evidence count；
  * forgetting/decay；
  * context-dependent knowledge？
* 一个用户“会一个词”究竟是什么意思？
* lemma、词形、词族如何处理？
* 多义词如何处理？
* 用户认识词形但不认识某一语境义怎么办？

需要区分：

> 产品需要什么状态

与：

> 什么算法可以实现这种状态。

不要提前锁死算法。

---

## A3. Evidence Model

研究所有可能的阅读行为信号。

对于每个信号分析：

* 它反映什么；
* 强度；
* 可能误判原因；
* 是否能单独使用；
* 是否需要与其他信号组合；
* 是否容易采集；
* 隐私成本；
* 对阅读体验的干扰。

重点分析：

* 点击查词；
* 主动点击未提示词；
* 重复查词；
* 忽略提示；
* 词再次出现时的行为；
* 阅读速度；
* 停留时间；
* 句子级停留；
* 复习行为；
* 手动标记；
* 文本上下文。

---

## A4. Knowledge Updating

研究：

> 新证据出现以后，User Vocabulary Model 应该如何变化。

至少比较：

* 规则系统；
* Bayesian 方法；
* IRT；
* Bayesian Knowledge Tracing；
* Deep Knowledge Tracing；
* ML classification/regression；
* LLM-assisted inference；
* hybrid approach。

这里不能只比较模型理论性能。

还必须考虑：

* 实现复杂度；
* 所需数据量；
* 可解释性；
* 在线更新成本；
* 本地计算能力；
* 冷启动能力；
* 是否适合 MVP；
* 后续科研价值。

最终可以提出**候选研究路线**，但不要直接把未经验证的方法确定为正式架构。

---

## A5. Intervention Policy

研究：

> 在系统拥有一个用户模型之后，怎么决定提示什么。

至少考虑：

* knowledge estimate；
* confidence；
* learning goal；
* word frequency；
* context importance；
* sentence importance；
* interruption cost；
* recent learning history。

研究：

* binary prompt 与多级 intervention 的区别；
* 主动提示是否真的优于纯用户点击；
* 什么情况下主动提示会造成视觉噪声；
* 是否需要不同级别：

  * No Intervention
  * Lightweight Cue
  * Reading Assistance
  * Learning Intervention

---

## A6. Learning Goal Integration

研究 CET-4、CET-6、IELTS、TOEFL 等目标词表如何进入系统。

重点解决：

> Learning Goal 是一个 Overlay，而不是 User Vocabulary Model 本身。

研究：

* 已掌握目标词如何处理；
* 非目标词但影响理解时如何处理；
* 一个文本中目标词比例如何展示；
* 是否值得向用户显示“这篇文章包含 X 个你的目标词”。

---

## A7. Evaluation

必须设计未来可以验证系统有效性的指标。

至少考虑：

### Vocabulary Model Accuracy

模型是否准确判断用户词汇状态。

### Convergence Speed

从初始 Preset 到稳定个人模型需要多少数据。

### Prompt Precision

主动提示中真正需要帮助的比例。

### Miss Rate

系统没有提示但用户实际需要帮助的比例。

### Interruption Cost

无意义提示造成多少阅读中断。

### Assistance Fade

在文本难度类似的情况下，辅助需求是否下降。

### User Effort

用户需要付出多少额外操作才能让系统了解自己。

特别研究是否可以设计：

```text
No Prior
vs
Placement Test
vs
Ability Preset
```

三种 Cold Start 方案的对照实验。

---

# 五、Research Questions 文档的输出要求

这份文件不要写成泛泛的“研究一下 XXX”。

每一个关键研究问题至少包含：

```text
RQ 编号
问题
为什么重要
当前已知
当前未知
候选方案
需要什么证据才能判断
建议验证方式
优先级
它会影响哪些后续设计
```

请把研究问题分成：

* P0：不解决就不能可靠设计核心系统；
* P1：MVP 前应该解决；
* P2：后续优化或科研阶段再解决。

最后给出：

> **Recommended Research Sequence**

告诉下一位研究 Agent：

应该先研究哪几个问题，为什么。

---

# 六、你要产出的文档 B

文件名建议：

`IRM Phase I Reader PRD v0.1.md`

这是一份：

> **最小 Reader 产品需求文档**

不是完整 IRM PRD。

目标是：

> 做出一个能够承载 Adaptive Vocabulary System 实验的最小原版阅读器。

因此原则是：

> **只实现 Phase II 真正需要的 Reader 基础。**

不要为了“像一个成熟阅读软件”无限扩张。

---

# 七、Phase I Reader PRD 必须回答的问题

## B1. Phase I Objective

明确：

Reader 第一阶段存在的目的是什么？

核心不是：

> 做最好用的 EPUB 阅读器。

而是：

> 建立一个用户可以正常阅读，并且 Adaptive Vocabulary System 能够获得可靠数据的实验载体。

---

## B2. Minimum Reading Flow

定义最小用户流程。

例如：

```text
打开 IRM
↓
选择/导入文本
↓
进入阅读
↓
阅读正文
↓
遇到不认识的词
↓
点击
↓
快速看到释义
↓
继续阅读
```

同时后台：

```text
阅读事件
↓
记录
↓
未来 Vocabulary System 消费
```

---

## B3. Minimum Functional Scope

判断 Phase I 真正需要哪些功能。

至少分析：

* 文本导入；
* Reader 页面；
* 基础排版；
* 阅读进度；
* 词级点击；
* 快速释义；
* 当前句子定位；
* 单词/lemma 识别；
* 事件记录；
* Ability Preset 初始入口；
* 最基础 User Vocabulary State；
* 基础学习目标设置是否应该 Phase I 就存在。

每项必须说明：

> Required / Optional / Deferred

不要全部列成必须。

---

## B4. Event Instrumentation

这是 Phase I 的重点。

必须设计：

> Reader 最低限度应该记录什么事件。

考虑类似：

```text
User
Document
Paragraph
Sentence
Token
Lemma
Timestamp
Interaction
Prompt State
Lookup Event
Learning Event
Reading Session
```

但不要机械照抄。

你需要分析：

* 哪些是真正必要字段；
* 哪些只是以后可能用；
* 哪些无法可靠采集；
* 哪些会形成严重的数据量或隐私负担。

需要输出最小 Event Schema 建议。

---

## B5. Word Interaction

定义：

用户如何：

* 点击词；
* 查看解释；
* 收起解释；
* 主动标记认识/不认识；
* 是否允许加入学习；
* 是否需要显示词汇状态。

重点遵循：

> Low Interruption

不要让每次查词都弹出复杂学习卡片。

---

## B6. Ability Preset Entry

Phase I 必须预留 Ability Preset。

但是不要自行决定最终等级。

PRD 需要定义的是：

* 用户什么时候选择；
* 是否可以跳过；
* 是否以后允许修改；
* 修改是否覆盖历史模型；
* 用户看到什么；
* Reader 如何消费它产生的初始状态。

---

## B7. Out of Scope

Reader PRD 必须明确排除一批容易无限扩张的功能，例如：

* 完整 EPUB 高级排版；
* PDF OCR；
* 社交；
* AI Chat；
* 阅读社区；
* 云端书库；
* 大量主题皮肤；
* 完整 SRS；
* Reading Mentor；
* AI 自动总结；
* 复杂笔记系统；
* TTS；
* 完整跨设备同步；

除非你发现其中某项实际上是 Phase I 必需的，再提供理由。

---

# 八、特别注意：不要把 Research 和 PRD 混在一起

如果出现类似：

> “Reader 应该使用 Bayesian Knowledge Tracing。”

这是错误的。

Reader PRD 不负责决定知识追踪算法。

同样：

> “Research Questions 里要求实现 EPUB 导入按钮。”

也是错误的。

请始终维持：

```text
Research Document
= 我们需要知道什么？

Reader PRD
= 我们现在需要做什么？
```

---

# 九、不要自行发明新概念

如果你认为需要引入新的：

* 系统；
* 模块；
* 专有名词；
* 架构层；
* 数据对象；
* 指标；
* 缩写；

必须在第一次出现时明确写：

```text
NEW CONCEPT:
名称：
定义：
为什么需要：
它来自 Charter 还是由你新增：
是否需要项目负责人确认：
```

不得先创造一个术语，然后在后文直接把它当成既有项目概念使用。

已有概念可以直接沿用：

* IRM
* Reader
* Adaptive Vocabulary System
* User Vocabulary Model
* Ability Preset
* Initial Vocabulary Prior
* Learning Goal
* Intervention Policy
* Reading Mentor
* Assistance Fade

---

# 十、对 Charter 的处理规则

执行过程中将 Charter 内容分成三类：

### Locked

已经确定，不应擅自修改。

### Derived

能够直接从 Charter 推导出来，可以进一步具体化。

### Open

Charter 明确没有确定，需要研究或者后续决策。

如果你发现 Charter 内部存在：

* 矛盾；
* 不可实现前提；
* 缺失关键约束；
* 会严重影响后续设计的问题；

不要擅自“修好”。

单独建立：

> `Charter Issues / Decision Needed`

说明：

1. 问题是什么；
2. 为什么影响后续；
3. 有哪些选择；
4. 哪些内容目前不能可靠继续确定。

---

# 十一、不确定问题处理协议

当你在拆解过程中遇到自己无法可靠回答、不了解、存在明显知识缺口，或者没有把握的问题时，**不要凭已有语言模型知识自行补全，也不要立即把问题丢给项目负责人。**

按以下顺序处理：

## Step 1 — 明确问题

先说明：

* 当前究竟不知道什么；
* 这个未知是否真的影响当前任务；
* 它属于产品问题、学习科学问题、NLP 问题、算法问题、数据问题、工程问题还是其他领域。

避免用模糊的：

> “这个比较复杂。”

代替真正的问题定义。

---

## Step 2 — 上网研究已有解决方法

如果问题可能已经有成熟方案，优先检索外部资料。

优先寻找：

1. 学术论文和正式研究；
2. 已有成熟产品的公开实现或设计；
3. 官方技术文档；
4. 开源项目；
5. 高质量工程实践；
6. 必要时再参考社区讨论。

重点寻找：

> **别人是否已经遇到过同样的问题，以及他们如何解决。**

不要默认 IRM 必须自己从零发明解决方案。

---

## Step 3 — 优先复用成熟方法

如果已经存在：

* 被研究验证的方法；
* 成熟算法；
* 通行的数据结构；
* 成熟产品范式；
* 可靠开源实现；

优先分析其是否适用于 IRM。

必须说明：

* 原方案解决什么问题；
* 与 IRM 的问题有多相似；
* 可以直接复用什么；
* 哪些条件不同；
* 哪些部分仍然需要 IRM 自己验证。

不要为了体现“创新”而重新发明已有成熟能力。

---

## Step 4 — 搜索相邻领域

如果没有找到完全相同的问题，继续搜索相邻领域。

例如：

IRM 的问题可能在其他领域已经以不同名字出现：

* Intelligent Tutoring Systems；
* Knowledge Tracing；
* Recommender Systems；
* Adaptive Learning；
* Cognitive Diagnosis；
* Human-Computer Interaction；
* Implicit Feedback；
* Information Retrieval；
* Second Language Acquisition；
* Extensive Reading；
* Vocabulary Acquisition。

不要因为没有找到：

> “IRM vocabulary model”

这个完全相同的关键词，就认为不存在已有研究。

先尝试重新定义问题，再搜索。

---

## Step 5 — 仍然没有可靠方法时，暂时挂起

如果经过合理研究后仍然：

* 没有成熟方法；
* 证据相互冲突；
* 当前数据不足；
* 必须经过实验才能判断；
* 现在决定会导致大量猜测；

不要强行给答案。

将其记录为：

```text
OPEN / UNRESOLVED

问题：
为什么目前无法确定：
已经调查过什么：
找到的候选方向：
缺少什么证据：
它是否阻塞当前阶段：
如果暂时不解决，会有什么影响：
```

如果它**不阻塞当前工作**，先继续其他可以确定的部分。

---

## Step 6 — 最后集中处理 unresolved problems

不要在拆解过程中每遇到一个未知问题就停下来反复思考。

先完成：

> 已知且可以可靠确定的部分。

然后将所有 `OPEN / UNRESOLVED` 问题集中起来再次分析。

第二轮再考虑：

* 能否结合其他研究结果解决；
* 是否已经获得新的上下文；
* 是否能够设计最小实验；
* 是否应该暂时采用某个可逆假设；
* 是否必须由项目负责人决策。

只有经过：

> **查找已有方法 → 查找相邻领域 → 尝试验证 → 集中二次分析**

之后仍无法可靠解决的问题，才提交给项目负责人。

---

## 核心原则

请遵循：

> **能查证的，不猜。**
> **别人已经解决的，不重新发明。**
> **现在无法解决但不阻塞的，先挂起。**
> **真正未知的问题，最后集中思考。**

研究的目标不是证明自己什么都能回答。

研究的目标是：

> **最大限度减少未经证实的假设，把真正需要原创研究或项目决策的问题暴露出来。**

---

# 十二、关于外部研究

你可以查阅：

* LingQ；
* Readlang；
* Migaku；
* Lute / Learning With Texts；
* 扇贝阅读；
* 薄荷阅读；
* Readwise Reader 等相关产品；
* vocabulary learner modeling；
* vocabulary knowledge estimation；
* knowledge tracing；
* implicit assessment；
* extensive reading；
* glossing；
* second-language reading assistance；

等已有产品和研究。

目的不是写行业报告。

仅在外部资料能够帮助回答：

> “这个需求应该怎么拆”
> “这个研究问题是否已经有成熟方法”
> “我们是否正在重复已有成熟能力”

时使用。

明确区分：

* 已有成熟做法；
* 可直接借鉴；
* IRM 需要重新验证；
* IRM 当前可能具有差异化的部分。

所有重要外部结论必须给来源。

---

# 十三、禁止行为

不要：

1. 重新发明 IRM 产品方向；
2. 擅自设计完整 Reading Mentor；
3. 把所有可能功能塞进 Reader；
4. 提前决定技术栈；
5. 提前决定具体算法；
6. 因为 AI 很方便就把所有东西交给 LLM；
7. 把词汇表等同于用户词汇能力；
8. 把停留时间等同于不会；
9. 将 Ability Preset 变成永久用户等级；
10. 为了文档看起来完整而补造不存在的需求；
11. 使用模糊的“后续可以优化”代替真正的研究问题；
12. 在没有说明的情况下自行创造项目术语；
13. 遇到不知道的问题时凭直觉补全；
14. 在存在成熟公开方案时未经调查就自行设计新方案；
15. 因为一个非阻塞问题暂时无解，就停止整个拆解工作。

---

# 十四、最终交付

最终输出：

```text
/docs/research/
Adaptive Vocabulary System Research Questions v0.1.md

/docs/product/
IRM Phase I Reader PRD v0.1.md
```

此外追加一份简短：

```text
IRM Charter Decomposition Report.md
```

只需要说明：

### 1. 拆解结果

Charter 的哪些内容进入 Research，哪些进入 PRD。

### 2. 发现的 Charter 问题

如果没有，明确写 None。

### 3. 当前最高风险

列出不超过 5 个真正会影响项目成败的问题。

### 4. Unresolved Questions

集中列出经过研究仍没有可靠答案的问题，并区分：

* 当前阻塞；
* 当前不阻塞；
* 需要实验；
* 需要项目负责人决策。

### 5. 下一步建议

Research 与 Reader 开发分别应该先进行什么。

---

# 十五、验收标准

本次工作完成的标准不是“写了三份很长的文档”。

而是：

1. Research 与 Product Development 被清晰拆开；
2. Research Questions 可以直接交给另一个 Agent 开始调查；
3. Reader PRD 可以直接交给开发 Agent 做进一步技术设计；
4. Reader 没有被扩张成完整电子书 App；
5. Adaptive Vocabulary System 没有被未经验证的算法提前锁死；
6. Ability Preset / Cold Start 被作为核心问题保留；
7. 所有 Charter 中尚未确定的问题仍明确标记为 Open；
8. 新增概念都被显式声明；
9. 遇到未知问题时进行了外部调查，而不是直接猜测；
10. 已有成熟方法被识别并优先考虑复用；
11. 暂时无法解决但不阻塞的问题被正确挂起；
12. 后续 Agent 看完文档后，不需要重新猜测 IRM 到底想解决什么问题。

开始前请先完整阅读 `IRM Charter v0.2`。

不要立即写最终文档。

先输出：

1. 你对 Charter 核心目标的 5～10 条理解；
2. Locked / Derived / Open 初步分类；
3. 你计划如何把内容分配到 Research Questions 与 Reader PRD；
4. 当前已经能识别出的、需要优先外部研究的问题。

完成这一步自检后，再继续正式拆解。
