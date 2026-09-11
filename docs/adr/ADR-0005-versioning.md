# ADR-0005 版本策略

- 状态：Accepted（2026-09-07）
- 关联：规格 G2、J3、K3，IRM-002

## 决策

| 版本 | 载体 | 变更规则 |
|---|---|---|
| `SchemaVersion` | `LearningEvent.schemaVersion`（当前 = 1） | 事件/导出结构破坏性变更 +1 |
| `AlgorithmVersion` | `UserWordState.algorithmVersion`、`LearningEvent.algorithmVersion` | 算法本体变化，形如 `familiarity-v0` |
| `PolicyVersion` | 各 Policy 数据类 + Discovery 事件 payload | 阈值参数集变化，形如 `encounter-2026.09.v1` |
| `ProcessorVersion` | `Chapter.processorVersion`、`TextOccurrence.processorVersion` | 文本处理逻辑变化 |
| `ProjectionVersion` | `UserWordState.projectionVersion` | 投影代码变化，据此判断是否需要 rebuild |

## 规则

1. **算法/阈值变化不得静默改写历史事件的解释。**
   新版本只影响新事件；需要重算时走显式 rebuild，并保留 rebuild 前后的可比对结果。
2. `ProcessorVersion` 变化 → 只重建 chapter occurrence/match 缓存，历史事件保留。
3. NLP golden 输出随 `ProcessorVersion` 变化更新，差异必须经评审（规格 Q1）。
4. 阈值必须是参数（`*Policy` 数据类），不是散落在代码里的字面量；
   参数值被 `PolicyDefaultsTest` 钉死，改动需要显式评审。

## 后果

- 研究导出可以携带版本信息，不同版本的数据可区分。
- 代价：每次调参都要考虑是否需要新版本；这是刻意的摩擦。
