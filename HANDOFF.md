# IRM 交接（HANDOFF）

> 接手顺序：**先读本文件 → 再查 `workorders/registry.json` → 再读 `AGENT_CONTEXT.md` → 最后读规格。**
> 更新：2026-09-12

## 30 秒上手

IRM 是一个"从真实英文阅读行为中积累可解释词汇证据的本地优先 EPUB 阅读器"（Android）。
规格基线：`IRM Implementation Specification v0.1.md`（工程内副本；权威副本在 `E:\Obsidian Note\Ade\`）。
派单制推进，IRM-001～025；**当前 001/002/003 已完成**，其余多数卡在 IRM-005（真机 go/no-go）与 IRM-018（词典许可）。

## 必读纪律

- `AGENTS.md` — 写作规则、单写入方、提交留痕、四条硬红线
- `WORKFLOW.md` — 派单生命周期、执行标准五步、并行分区表、持续改进
- `docs/adr/` — 6 份架构决策（技术栈 / domain 纯度 / 语义边界 / ID 与时间 / 版本策略 / 契约风格）

## 最容易踩的坑（都是实测过的）

1. **中文工程路径** → Gradle 测试 worker classpath 被 URL 编码 → `ClassNotFoundException`。工程必须是纯 ASCII 路径（`E:\IRM`）。
2. **`GRADLE_USER_HOME` 指向 D 盘** → 新文件写入"拒绝访问"。用默认 `C:\Users\Administrator\.gradle`。
3. **`projects.core.domain` 类型安全访问器不可用**（Gradle 8.9 未默认开启）→ 用 `project(":core:domain")`。
4. **AGP 默认要 build-tools 34.0.0** → catalog 已锁 `buildTools = "35.0.0"`，不要删。
5. **material-icons-core 只有 49 个图标**（无"书"类）→ 已引入 `material-icons-extended`。
6. **并行 Agent 改共享构建文件必冲突** → `settings.gradle.kts` / `build.gradle.kts` / `libs.versions.toml` / `registry.json` 由编排层独占。

## 语义铁律（违反会污染数据且不可修复）

- `TextOccurrence`（文本事实）≠ `ENCOUNTER_CONFIRMED`（行为近似）。预处理/预加载/快速翻页不产生 encounter。
- `UNOBSERVED` = `score == null && confidence == 0`，**绝不能写成 score = 0**。UI 文案只能说"未观察到"。
- `LocatorHash` 不含 progression（否则改字号会重复计分）。
- 任何算法/阈值变更都要新版本号，不得静默改写历史事件的解释。

## 当前未决

- 真机未连接 → IRM-005 / androidTest 全部挂起。
- 词典数据源许可未确认 → IRM-018 阻塞。
