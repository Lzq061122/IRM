# ADR-0003 occurrence / encounter / familiarity 语义边界

- 状态：Accepted（2026-09-07）
- 关联：规格 E1/E2/E4、G2、K，IRM-002

## 背景

把"文本中出现"当成"用户遇见"，再把"没查词"当成"认识"，
会让整个学习模型建立在一个不成立的假设上。名词混乱一旦进入数据库，
在 UI、统计和研究分析里都无法修复。

## 决策

### 1. 三种"出现"必须分开

| 概念 | 含义 | 何时产生 |
|---|---|---|
| `TextOccurrence` | 文本事实：某 lemma 位于某 chapter/locator | 预处理即可产生，用户没打开书也存在 |
| `VisibilityObservation` | UI 观测：occurrence 进入可视区域 | 阅读时由 bridge 上报 |
| `LearningEvent(ENCOUNTER_CONFIRMED)` | 行为近似：满足可见性/停留/去重规则 | 由 `ConfirmEncounterUseCase` 判定（IRM-016） |

预处理、预加载、快速翻页**都不能**制造 encounter。

### 2. UNOBSERVED 不是 UNKNOWN

`UserWordState.score == null && confidence == 0` 表示"系统没观察到证据"。
**绝不允许**编码成 `score = 0`（那等于断言用户不认识）。
代码里用 `require` 强制：UNOBSERVED 状态不得携带 score、置信度、计数或证据时间；存在 encounter/lookup 证据时必须离开 UNOBSERVED。ENCOUNTERED 可以暂时没有 score。

### 3. 稳定位置不用页码

文本位置以 occurrence 的确定性 `OccurrenceId` 为身份；
`progression` 只用于 UI 展示。locator hash 仍不得包含 progression，
否则同一个词在改字号/旋转/换主题后会被当成新位置重复计分。

### 4. familiarity 是推断，不是事实

- 未查词只在"合格曝光 + 重复出现 + 无中断信号"时形成**封顶的弱证据**；
- lookup 表示"本次需要帮助"，不等于完全不会；
- 用户人工 override 优先于算法投影，但不删除事件，清除后可重建；
- MASTERED 带护栏，可因时间衰减回落，UI 不使用惩罚性文案。

## 后果

- 研究分析必须读 `evidenceQuality`，不得把 encounter 当 ground truth。
- 统计 UI 里出现 UNOBSERVED 时，文案只能是"未观察到"，不能是"不认识"。
