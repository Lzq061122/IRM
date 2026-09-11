# ADR-0007 Room schema v1 与删除策略

- 状态：Accepted（2026-09-08）
- 关联：规格 L 节、IRM-003

## 决策

- Room 数据库版本从 `1` 起步，所有 ID 存 SQLite `TEXT`，所有时间存 UTC epoch milliseconds `INTEGER`。
- 书籍拥有的 chapter、position、session、occurrence 与带书籍关联的 event 使用 `ON DELETE CASCADE`；revision 删除时级联 member。
- occurrence 被删除时，历史 event 保留并将 `occurrence_id` 置空（`ON DELETE SET NULL`）。词条及其历史关联不采用宽泛级联，避免删除词表或词条时静默抹去学习记录。
- JSON 只保留 locator、authors、sense、metadata 与 event payload 等低查询字段；关系和筛选字段单列并按规格建索引。
- 每个未来版本必须提供迁移与旧库 fixture 测试；不允许 destructive migration fallback。

## 后果

删除书籍会移除该书派生数据；删除文本 occurrence 不会破坏既有学习事件的审计价值。
