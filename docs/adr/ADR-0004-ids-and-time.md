# ADR-0004 ID 与时间策略

- 状态：Accepted（2026-09-07）
- 关联：规格 E2、G2、L，IRM-002

## 决策

### ID

- 聚合与事件 ID：UUID v4 **文本**（Room 存 TEXT），生成走各自的 `random()` 工厂。
- 每种 ID 是独立的 `value class`（`BookId` / `ChapterId` / `SessionId` / ...），
  避免把 `ChapterId` 传给需要 `BookId` 的参数——这是多 ID 场景最常见的错误。
- **确定性 ID**：`OccurrenceId` 与 `TokenId` 由
  `contentHash + resourceHref + textStart + (lemma | surface)` 派生 SHA-256。
  目的：重复处理同一章节不产生重复行，缓存可安全失效重建。
- 幂等键 `DedupeKey` 只能通过 `IrmDedupeKeys` 生成，禁止调用方自由拼接，
  保证"窄到能区分真实事件，宽到能挡住重试"。
- encounter 幂等键以 `sessionId + occurrenceId` 为核心：同一会话同一 occurrence 的重试稳定，
  不同 occurrence 或不同会话不会被 locator 文本上下文缺失/重复而合并。

### 时间

- 统一 UTC epoch milliseconds，用 `IrmInstant` value class 表达，展示时转本地时区。
- 时钟通过 `Clock` 注入，`IrmInstant` 不提供 `now()` 静态工厂，
  否则 familiarity/encounter 的"重放确定性"验收项无法证明。
- 会话时长另算：用单调时钟累计的毫秒数，不表示为 `IrmInstant`。
- 时钟回拨产生的负间隔一律按 0 处理（`IrmInstant.millisUntil`），并记诊断。

## 后果

- 数据库迁移友好：文本 ID 与 epoch ms 都是稳定格式。
- 测试可控：所有涉及时间的用例注入 fake clock（IRM-016/020）。
