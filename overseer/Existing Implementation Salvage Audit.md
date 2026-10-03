你现在负责对现有 IRM（Immersive Reading Mentor）项目进行一次正式的：

# Existing Implementation Salvage Audit

## 现有实现复用审计

这不是代码重构任务，也不是开发任务。

你的首要目标是回答：

> **为了实现新版 `IRM Charter v0.2`，当前项目已经拥有了什么？哪些可以直接复用？哪些可以改造？哪些与新版方向冲突？哪些实现虽然存在但尚未被验证？**

---

# 一、任务背景

IRM 已经不是一个从零开始的项目。

此前已经进行过相当一部分：

* Reader；
* 阅读交互；
* 词汇相关能力；
* 数据处理；
* AI / NLP；
* 可能存在的导师或学习功能；

等研发。

与此同时，IRM 的产品方向最近发生了重新收敛。

新版 IRM 的核心已经明确为：

> **真实原版阅读 + 低打扰体验 + Ability Preset 冷启动 + User Vocabulary Model + 阅读行为隐式校准 + Adaptive Assistance。**

当前项目结构：

```text
Reader
  ↓
阅读行为数据
  ↓
Adaptive Vocabulary System
  ↓
User Vocabulary Model
  ↓
Adaptive Assistance
  ↓
Future Reading Mentor
```

其中：

* Reader 是交互与数据载体；
* Adaptive Vocabulary System 是当前核心；
* Reading Mentor 暂缓。

因此，这次不能直接按照新 Charter 从头设计。

必须先搞清楚：

> **旧项目到底已经做到什么程度。**

---

# 二、你必须先阅读的材料

开始源码审计前，优先阅读：

1. `IRM Charter v0.2`
2. `Adaptive Vocabulary System Research Questions v0.1`
3. `IRM Phase I Reader PRD v0.1`
4. `IRM Charter Decomposition Report.md`
5. 现有 IRM 项目内的 README、设计文档、Implementation Specification、Architecture、TODO、测试说明等相关材料
6. 完整源码结构

如果实际文件名或路径略有不同，请自行在工作区中定位。

---

# 三、最高原则

## 1. 不因为“已经写了”就默认正确

旧代码的存在：

> ≠ 新 Charter 仍然需要它
> ≠ 设计合理
> ≠ 实际可运行
> ≠ 应该继续保留

必须根据新版需求重新判断。

---

## 2. 也不要因为 Charter 更新就默认全部重写

如果已有模块已经：

* 满足新需求；
* 接口合理；
* 测试可靠；
* 修改成本低；

应优先复用。

不要为了架构看起来更“干净”而无意义重写。

---

## 3. 本轮禁止大规模修改代码

本轮任务是：

> **Audit**

不是：

> Refactor / Rewrite / Implementation

除非需要创建极小的临时验证代码、测试、日志或探针来确认事实，否则不要修改项目正式逻辑。

如确实为了验证必须修改：

* 说明原因；
* 保持修改最小；
* 不顺手修 Bug；
* 不进行架构重构；
* 不提交与验证无关的变化。

---

# 四、证据等级

所有重要结论必须标注证据等级。

统一使用：

### `[VERIFIED]`

已经通过：

* 实际运行；
* 自动化测试；
* 明确日志；
* 可重复实验；

确认。

---

### `[CODE]`

源码明确表明存在某项实现，但尚未运行验证。

例如：

> `[CODE] ReaderPositionRepository 存在阅读位置持久化逻辑，但本轮尚未运行确认恢复流程。`

---

### `[DOC]`

来自项目已有设计文档或说明，但未通过源码或运行验证。

---

### `[ASSUMED]`

根据命名、上下文或结构推断。

应尽量减少。

如果某项重要结论只能达到 `[ASSUMED]`，应继续检查，而不是把它写成事实。

---

# 五、先确认当前项目到底能不能跑

在深入分析模块设计之前，先建立项目基线。

检查：

* 当前构建方式；
* 项目入口；
* 依赖；
* 当前 branch / revision；
* 是否可以成功编译；
* 是否存在测试；
* 测试当前状态；
* 是否存在明显失效的构建步骤；
* README 与真实代码是否一致。

如果项目能够运行，尽量进行一次最小启动验证。

输出：

```text
Current Implementation Baseline

Build:
Tests:
Runtime:
Known blockers:
Evidence:
```

如果无法运行，不要因此停止源码审计。

明确说明：

> 哪些结论只能达到 CODE，而无法达到 VERIFIED。

---

# 六、建立 Existing System Map

不要一上来逐文件总结。

先建立当前系统结构图。

识别至少：

* 应用入口；
* Reader；
* 文本导入；
* 文档解析；
* tokenizer；
* sentence segmentation；
* lemma / vocabulary processing；
* dictionary / translation；
* user vocabulary；
* learning goal；
* storage；
* database；
* event / telemetry；
* AI / LLM integration；
* Tutor；
* UI state management；
* background services；
* tests。

输出一份：

> `Existing System Map`

重点是模块之间的真实调用关系，而不是目录名。

如果目录名和真实职责不一致，以真实行为为准。

---

# 七、重点审计 A：Reader 基础能力

检查现有 Reader 是否已经拥有：

* TXT / EPUB / HTML / PDF 等导入能力；
* 文本解析；
* 页面或滚动阅读；
* 字体 / 排版；
* 阅读进度；
* session；
* paragraph / sentence 定位；
* token-level interaction；
* 点击单词；
* popup；
* 快速释义；
* 重新进入后恢复阅读位置。

对于每项说明：

```text
Feature:
Current implementation:
Evidence:
Dependencies:
Known limitations:
Relevant to Charter v0.2:
```

特别注意：

> 不要为了 Phase I PRD 已经要求某项功能，就自动认为旧实现可以直接使用。

检查它的数据和接口是否真的支持后续 Adaptive Vocabulary System。

---

# 八、重点审计 B：Vocabulary / NLP

这是本次最重要的部分之一。

重点搜索并分析：

* tokenizer；
* lemmatization；
* POS tagging；
* phrase / multi-word expression；
* dictionary；
* contextual meaning；
* word frequency；
* word difficulty；
* CET-4 / CET-6 等词表；
* vocabulary state；
* known / unknown；
* vocabulary repository；
* vocabulary service；
* vocabulary history；
* learning state；
* text difficulty；
* text vocabulary analysis。

对于每项不能只看类名。

必须回答：

> **它实际存储什么？**
>
> **它什么时候更新？**
>
> **谁负责更新？**
>
> **谁消费这些数据？**

特别检查：

现有 User Vocabulary 设计是否只是：

```text
Known / Unknown
```

还是已经支持：

* confidence；
* score；
* evidence；
* timestamp；
* learning history；
* state transition；
* context。

---

# 九、重点审计 C：Event / Evidence 数据层

新版 IRM 很依赖：

> 阅读行为 → User Vocabulary Model

因此必须确认旧代码有没有真正记录用户行为。

搜索：

* click event；
* lookup event；
* word interaction；
* reading session；
* timestamp；
* prompt state；
* word exposure；
* vocabulary update；
* mark known；
* mark unknown；
* review result；
* reading duration；
* sentence context。

对于每种已有事件，记录：

```text
Event:
Trigger:
Stored fields:
Persistence:
Consumer:
Can support future Evidence Model?
Missing information:
```

---

## 特别检查

不要把：

> “UI 有点击回调”

当成：

> “系统已经具备行为数据采集”。

例如：

```text
onWordClick()
    -> showDictionary()
```

如果没有：

```text
persist WordLookupEvent(...)
```

那么只能说明：

> 交互实现存在。

不能说明：

> Evidence Model 基础已经存在。

---

# 十、重点审计 D：Ability / Difficulty / User Level

搜索旧项目里有没有：

* proficiency；
* level；
* difficulty；
* vocabulary size；
* CEFR；
* CET；
* placement；
* user ability；
* profile；
* preset；

等能力。

判断：

1. 是否已有类似 Ability Preset；
2. 如果有，它只是 UI 设置，还是实际影响词汇提示；
3. 是否被写死成用户永久等级；
4. 是否存在文本难度与用户等级匹配逻辑；
5. 是否能够演化成新版：

   * Ability Preset
   * Initial Vocabulary Prior

不要强行把旧概念映射成新概念。

只有语义真的兼容时才标记可复用。

---

# 十一、重点审计 E：Learning Goal / 目标词汇

检查是否已经存在：

* CET-4；
* CET-6；
* IELTS；
* TOEFL；
* custom vocabulary list；
* target word；
* highlight list。

重点判断：

> 旧实现是否把“目标词汇”与“用户不会的词”混在了一起。

新版要求：

```text
Vocabulary Ability
≠
Learning Goal
```

如果旧实现把 CET-6 单词直接视为“需要学习”，必须标记这一语义冲突。

---

# 十二、重点审计 F：提示系统

检查旧项目如何决定：

> 哪些词被提示。

可能存在：

* 所有生词高亮；
* 根据频率；
* 根据词表；
* 根据难度；
* 用户自己点击；
* AI 判断；
* 固定阈值。

重点分析：

1. Prompt Decision 在哪里；
2. Vocabulary 判断和 UI 是否耦合；
3. 是否支持多个提示等级；
4. 是否能演化为新版 Intervention Policy；
5. 是否存在大量视觉噪声风险。

---

# 十三、重点审计 G：AI / LLM / Tutor

Reading Mentor 当前暂缓，但旧项目中的 AI 基础设施可能仍然有价值。

检查：

* LLM client；
* local model；
* API abstraction；
* prompt templates；
* structured output；
* context management；
* sentence explanation；
* contextual vocabulary；
* caching；
* retry；
* local inference；
* tutor logic。

将 AI 相关实现区分成：

### Infrastructure

可能复用：

* model client；
* structured output；
* cache；
* prompt runner。

### Vocabulary-support Capability

可能用于 Phase II：

* context meaning；
* word sense；
* phrase detection；
* sentence importance。

### Tutor-only Feature

当前应冻结。

---

# 十四、重点审计 H：存储和数据模型

建立现有数据实体清单。

重点检查：

* User；
* Document；
* ReadingProgress；
* ReadingSession；
* Word；
* Lemma；
* VocabularyEntry；
* VocabularyState；
* Lookup；
* LearningRecord；
* Goal；
* Event。

说明：

* primary key；
* relationship；
* persistence；
* migration；
* schema assumptions。

重点寻找：

> 新 User Vocabulary Model 是否可以在现有 schema 上增量扩展。

不要因为字段不同就直接建议重建数据库。

---

# 十五、建立 Reuse Matrix

对所有与新版 IRM 有关的重要模块，必须分类。

只允许使用以下状态：

## `REUSE`

符合新 Charter，可以基本直接保留。

---

## `ADAPT`

基础实现有价值，但需要修改才能满足新设计。

---

## `REPLACE`

当前设计与新版目标存在根本冲突，继续改造成本或风险高于替换。

---

## `DEFER`

代码可能有价值，但不是当前 Phase I / Phase II 所需。

冻结，不删除。

---

## `DEAD`

已经明显失效、重复、无调用、与现方向无关，并且几乎不存在未来价值。

谨慎使用。

没有充分证据不要随便标 DEAD。

---

Reuse Matrix 至少包含：

| Component | Existing Behavior | Evidence | New Requirement | Status | Reason | Recommended Action |
| --------- | ----------------- | -------- | --------------- | ------ | ------ | ------------------ |

---

# 十六、特别分析：旧实现到新 Vocabulary Model 的迁移

单独回答：

> **当前项目距离新版 User Vocabulary Model 到底有多远？**

至少分析：

### 当前拥有

例如：

* word table；
* known/unknown；
* word lookup；
* vocabulary list；
* frequency；
* learning history。

### 当前缺少

例如：

* confidence；
* evidence；
* prior；
* event history；
* adaptive update；
* intervention decision。

### 最小迁移路径

尝试回答：

> 如果尽可能复用旧代码，实现第一个 Vocabulary Loop Vertical Slice，最少要修改哪些模块？

不要开始实现。

只设计迁移边界。

---

# 十七、Vertical Slice Readiness

最终必须判断当前代码能否支持这个最小闭环：

```text
用户选择 Ability Preset
        ↓
导入英文文本
        ↓
开始阅读
        ↓
用户点击某词
        ↓
记录 lookup evidence
        ↓
User Vocabulary State 更新
        ↓
该词再次出现
        ↓
系统根据新状态产生不同提示行为
```

逐步检查：

| Step | Existing Support | Gap | Evidence |
| ---- | ---------------- | --- | -------- |

最后回答：

> 当前距离这个闭环还缺哪些最小组件？

---

# 十八、不要把旧文档当现实

此前 Implementation Specification、README、设计文档等可以提供线索。

但：

```text
Document says it exists
```

不能自动升级为：

```text
Implementation exists
```

同样：

```text
Class exists
```

不能升级为：

```text
Runtime behavior works
```

始终保持：

```text
DOC
CODE
VERIFIED
```

三者区别。

---

# 十九、不确定问题处理协议

遇到不理解的现有代码、算法、框架或设计时：

### Step 1

先追踪源码和调用链。

### Step 2

如果涉及外部库、算法、框架、论文或陌生设计模式，上网研究官方资料、源码或可靠技术资料。

### Step 3

如果已有成熟方案，判断旧实现是否符合这些方案。

### Step 4

仍然无法判断时标：

```text
OPEN / UNRESOLVED
```

不要脑补。

### Step 5

如果问题不阻塞审计，继续处理其他部分。

最后集中处理 unresolved 项。

---

# 二十、禁止行为

本次禁止：

1. 直接重写项目；
2. 大规模重构；
3. 顺手优化代码风格；
4. 因为某模块“看起来旧”就删除；
5. 因为 Charter 新增概念就复制一套平行实现；
6. 因为类名相似就认为语义相同；
7. 只读 README 不读源码；
8. 只读源码不检查实际运行状态；
9. 把未运行验证写成“已实现”；
10. 把已有实现默认视为正确设计；
11. 为了保留旧代码而扭曲新版 Charter；
12. 为了追求新架构而放弃可以正常复用的稳定代码；
13. 提前设计完整 Reading Mentor；
14. 提前锁死 Adaptive Vocabulary 算法；
15. 修改与本次审计无关的代码。

---

# 二十一、最终产物

输出：

```text
/docs/audit/
IRM Existing Implementation Salvage Audit v0.1.md
```

文档至少包含：

## 1. Executive Summary

用简洁语言说明：

* 当前项目成熟度；
* 最大可复用资产；
* 最大结构性问题；
* 是否建议在原项目基础上继续演进。

不要用一个笼统百分比概括项目完成度。

---

## 2. Current Implementation Baseline

构建、测试、运行状态。

---

## 3. Existing System Map

当前真实架构。

---

## 4. Capability Inventory

Reader / NLP / Vocabulary / Event / Data / AI 等能力清单。

---

## 5. Reuse Matrix

REUSE / ADAPT / REPLACE / DEFER / DEAD。

---

## 6. Charter Gap Analysis

新版 Charter 需要，但旧实现不存在或不满足的部分。

---

## 7. Vocabulary Model Migration Analysis

旧词汇系统如何迁移到新版设计。

---

## 8. Phase I Reader Gap

对照：

`IRM Phase I Reader PRD v0.1`

说明已经具备什么、还缺什么。

---

## 9. Vertical Slice Readiness

对最小 Vocabulary Loop 逐步分析。

---

## 10. Technical Debt Relevant to Current Goal

只列与新版 IRM 直接相关的技术债。

不要顺手审计全项目代码质量。

---

## 11. Unresolved Questions

包含：

* 问题；
* 已调查内容；
* 为什么无法确认；
* 是否阻塞；
* 下一步验证方式。

---

## 12. Recommended Next Step

最后必须明确给出：

### 可以立即复用的模块

### 应优先改造的模块

### 应冻结的模块

### 应替换的模块

### 在进入 Technical Design 前仍需解决的问题

---

# 二十二、附加产物：Implementation Inventory

额外生成：

```text
/docs/audit/
IRM Implementation Inventory v0.1.md
```

以模块为单位记录：

```text
Module:
Path:
Responsibility:
Key interfaces:
Consumers:
Evidence level:
Test coverage:
Current status:
Reuse classification:
Notes:
```

这份文件后续将作为项目重新规划时的源码索引。

---

# 二十三、验收标准

本轮完成的标准不是：

> “读完了很多代码。”

而是下一位架构 Agent 看完报告后，可以明确知道：

1. IRM 现在真实拥有些什么；
2. 哪些功能只是文档里存在；
3. 哪些代码实际已经可运行；
4. 新版 Reader 哪些无需重写；
5. Vocabulary System 哪些基础已经存在；
6. 哪些数据结构必须调整；
7. 哪些旧功能应该冻结；
8. 第一个 Vocabulary Loop Vertical Slice 还缺什么；
9. 后续 Technical Design 应建立在什么现有代码上。

---

# 二十四、开始方式

不要一开始就输出最终报告。

先完成以下步骤：

### Step 1 — Project Reconnaissance

输出：

* 项目目录结构；
* 主要模块；
* 入口；
* 测试结构；
* 关键文档；
* 初步构建状态。

### Step 2 — Initial System Map

给出你目前理解的实际系统架构。

### Step 3 — Audit Plan

说明接下来准备重点追踪哪些调用链和数据流。

尤其优先追踪：

```text
Document Import
→ Reader
→ Word Interaction
→ Lookup
→ Vocabulary State
→ Persistence
```

以及：

```text
User Ability / Learning Goal
→ Vocabulary Decision
→ Prompt / Highlight
```

完成上述自检后，再进入完整源码审计。

如果发现现有代码与文档明显矛盾：

> **以可验证的运行事实 > 源码事实 > 文档描述**

作为证据优先级。
