# ADR 索引（IRM）

> 记录"为什么这么定"，只记决策与后果，不记录实现细节。
> 状态流转：Proposed → Accepted → Superseded。

| 编号 | 标题 | 状态 | 关联派单 |
|---|---|---|---|
| [ADR-0001](ADR-0001-technology-stack.md) | 技术栈：原生 Android/Kotlin + Compose + Readium + Room | Accepted | IRM-001 |
| [ADR-0002](ADR-0002-module-boundaries-and-domain-purity.md) | 模块边界与 domain 纯度 | Accepted | IRM-001 / IRM-002 |
| [ADR-0003](ADR-0003-occurrence-encounter-semantics.md) | occurrence / encounter / familiarity 语义边界 | Accepted | IRM-002 |
| [ADR-0004](ADR-0004-ids-and-time.md) | ID 与时间策略 | Accepted | IRM-002 |
| [ADR-0005](ADR-0005-versioning.md) | 版本策略（schema / algorithm / policy / processor / projection） | Accepted | IRM-002 |
| [ADR-0006](ADR-0006-contract-style.md) | 契约风格：typed results、无平台类型、注入时钟与 ID | Accepted | IRM-002 |
| [ADR-0007](ADR-0007-room-schema-and-deletion.md) | Room schema v1 与删除策略 | Accepted | IRM-003 |
| [ADR-0008](ADR-0008-import-atomicity-and-dedupe.md) | 导入原子性与去重 | Accepted | IRM-003 / IRM-006 |
| [ADR-0009](ADR-0009-block-level-word-boundary.md) | 词边界不得跨越块级元素（IRM-009 §3-B） | Accepted | IRM-009 |
