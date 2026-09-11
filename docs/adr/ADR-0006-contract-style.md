# ADR-0006 契约风格

- 状态：Accepted（2026-09-07）
- 关联：规格 M 节，IRM-002

## 决策

1. **写方法一律返回 typed result**，不用 `Boolean`、`Int` 或异常吞错误。
   例如 `RecordResult.Inserted / Duplicate / Rejected(reason)`、
   `ImportResult.Imported / Duplicate / Rejected(code, message)`。
2. **端口不含平台类型**：`Uri` 用 `ImportSource` / `VocabularyImportSource` 替代（ADR-0002）。
3. **时间、ID、policy 通过参数传入**，不在接口内部偷偷 `System.currentTimeMillis()`
   或 `UUID.randomUUID()`，保证测试确定性。
4. **`VisibilityObservation` 不是事件**：它只是观测，是否计 encounter 由用例决定。
5. **`DictionaryResult` 必须区分** `Found / NotFound / Unavailable / InvalidQuery`——
   UI 不能把"词典没装"显示成"查不到这个词"。
6. **`InterventionDecision` 只有三种**：`Show / Batch / Suppress(reason)`。
7. **事件 payload 用 sealed 结构而不是自由 JSON**，
   让隐私检查（哪些字段可能出去）可以静态枚举。
8. **事件类型与 payload 必须匹配**：`LearningEvent` 与 `NewLearningEvent` 在构造及反序列化时校验
   类型、payload 和必需关联 ID；encounter 要求 session/book/chapter/vocabulary/occurrence 全部存在。

## 后果

- 调用方必须处理失败分支，代码略长但不会出现"静默更新成已记录"。
- 端口签名比规格 M 略长（多出 `Clock`、policy 参数），这是确定性的成本。
