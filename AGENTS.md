<!-- PROMPT META
Name: IRM Agent Collaboration & Authoring Policy
Version: 1.2
Author Role: IRM Project Governance Maintainer
Model: WorkBuddy
Created: 2026-09-12
Updated: 2026-09-16
Target: All IRM Agents
Scope: IRM
-->

<!-- CHANGE LOG (newest first, keep last 3)
v1.2 2026-09-16 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=§五共享知识层新增 `_shared/two-group-collaboration.md`（开发组/质检组并行规程）；§三补一句「 solo 派单也适用分区表」
v1.1 2026-09-13 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=新增第五节"共享知识层（先学后做）"，把红线/真机经验拆到 _shared/ 下，避免规则散落
v1.0 2026-09-12 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=首版：参考 E:\MBmod 治理体系建立，适配 IRM 派单制与 domain 纯度约束
-->

# IRM Agent 协作与写作规则

## 一、Prompt 资产题头（强制）

- 新建或实质性改写**长期 Prompt 资产**前，必须先写完整 `<!-- PROMPT META ... -->`，再写正文；不得写完正文后补。
- 题头字段仅限：`Name / Version / Author Role / Model / Created / Updated / Target`，必要时加 `Scope / Reviewer`。
- 实质性修改时：递增 `Version`、更新 `Updated` 与 `Model`、追加一行 CHANGE LOG；**不得改动 `Created`**。`Author Role` 表示设计职责，不因他人修改而改。
- 不属于 Prompt 资产的（代码、构建配置、普通说明文档、一次性指令）不加题头。

## 二、生命周期状态的唯一权威（强制）

- **题头不得包含 `Status` / `Supersedes` / `Replaced By`** 等生命周期字段，也不得用题头表述"当前是否生效"。
- 某派单或 Prompt 是否生效、可执行、已归档，**唯一以 `workorders/registry.json` 为准**。
- 判断优先级：**registry > 题头**。冲突时以 registry 为准并报告异常。
- 判断"还能不能用"的正确顺序：**先查 registry，再读正文**。

## 三、单写入方原则（强制，并行开发命脉）

- **同一份文件同时只允许一个写入方。** 并行 Agent 必须按模块/目录划分独占区，禁止两个 Agent 写同一文件。
- 修改前先读当前内容与 git 最后提交；若读取与写入之间文件已被他人改动，**放弃自己的改动并重新取最新版**，禁止覆盖。
- 共享文件（`settings.gradle.kts`、`build.gradle.kts`、`gradle/libs.versions.toml`、`registry.json`）**由编排层独占修改**，Agent 不得自行改动；需要变更须上报编排层。

## 四、提交留痕（强制）

- Git 无法区分执行方（本机无全局 `user.name`）。**含 Prompt 内容或派单交付的提交**必须在 commit body 末尾携带：
  `Editor-Role: <角色>` / `Editor-Model: <模型>` / `Editor-WorkOrder: IRM-0NN`
- **一个 commit = 一个语义单元**（一个派单或派单内一个可独立验证的闭环），不攒大山，也不碎成散片。
- **只提交已验证的**：编译零错误、单测全绿、lint 无新增 Error，三者缺一不进 commit。
- 提交信息用中文：`feat(IRM-0NN): <主语> <做了什么>` / `fix(IRM-0NN): ...`。

## 五、共享知识层（先学后做，开工必读）

规则不散落在会话里，统一放在 `_shared/`。**Agent 开工前按序读完**：

| 文件 | 内容 | 何时读 |
|---|---|---|
| `_shared/iron-rules.md` | 语义铁律、架构纯度、验收红线、数据许可红线 | **总是** |
| `_shared/two-group-collaboration.md` | **开发组/质检组并行规程**：职责边界、分区表、切片交接、缺陷回流、仲裁优先级 | **总是**（本组模型自 2026-09-16 起默认启用，solo 派单也按其中的分区表与交付物格式执行） |
| `_shared/device-guide.md` | 真机与插桩测试操作门禁（含会静默挂死的坑） | 派单涉及真机 |
| `_shared/reusable-knowledge.md` | 跨项目可迁移的通用方法论 | **总是** |
| `_shared/team-bootstrap.md` | 角色、独占区、回报格式、卡住自检测 | 新 Agent 或新并行波次 |
| `_shared/lessons-log.md` | 历史踩坑流水账 | 排障时 |

**沉淀义务**：完成派单后，新坑写 `lessons-log.md`，通用经验写 `reusable-knowledge.md`。
只踩坑不沉淀 = 任务没完成。

## 六、IRM 特有的硬红线（违反即返工）

1. **domain 纯度**：`core/domain` 与 `core/text-processing` 不得引用 `android.*` / `androidx.*` / `org.readium.*` / `com.irm.irm.*`。由 `DomainPurityTest` 自动拦截。
2. **语义铁律**：`TextOccurrence`（文本事实）≠ `ENCOUNTER_CONFIRMED`（行为近似）；`UNOBSERVED` 只能是 `score == null`，**绝不允许写成 score = 0**；`LocatorHash` 不含 progression。
3. **不可自欺验收**：IRM-005 未 GO 前，不得声称 IRM-014 及以后派单完成。真实数据 ≥ 声称。
4. **无证据不推测**：先跑统计/构建拿到真实数据，再下结论；不得凭印象汇报进度。
