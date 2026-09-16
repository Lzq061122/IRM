<!-- PROMPT META
Name: IRM Development Workflow
Version: 1.3
Author Role: IRM Project Governance Maintainer
Model: WorkBuddy
Created: 2026-09-12
Updated: 2026-09-16
Target: All IRM Agents
Scope: IRM
-->

<!-- CHANGE LOG (newest first, keep last 3)
v1.3 2026-09-16 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=§二 第 4 步的"既有 45 个不回归"改为实测口径（全量 JVM 158 用例 / 28 类）并补「mtime 判据」与「引用门禁覆盖范围前先读脚本」；§六 红线 3 由"IRM-005 未 GO 前不得声称完成"改为"CONDITIONAL GO 的残留证据必须带进下游验收"；§三 分区表补 docs/qa 与 feature 落点
v1.2 2026-09-15 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=§一 新增「转 DONE 必须级联更新下游」强制条款与反向前置核对要求；起因：IRM-006/015 转 DONE 时未级联，IRM-007/009/012 滞留为僵尸 BLOCKED
v1.1 2026-09-13 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=新增"第 0 步 先学后做"（共享知识层必读清单）、IRM-005 专用独占区、卡住自检测要求
v1.0 2026-09-12 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=首版：派单生命周期、执行标准五步、并行分区表、持续改进机制
-->

# IRM 开发工作流

> 参考 `E:\MBmod\CAI\TEAM_DISCIPLINE.md` 的纪律内核，适配 IRM 的派单制与 domain 纯度约束。
> 与 `AGENTS.md`（规则）、`AGENT_CONTEXT.md`（状态）、`HANDOFF.md`（交接）互补。
> **纪律是强约束：任何改动仍须先探针核实、编译零错误、单测全绿、提交留痕。**

---

## 一、派单制（Work Order Driven）

IRM-001～025 共 25 个派单。**`workorders/registry.json` 是派单状态的唯一权威**，任何 Agent 不得凭记忆或文档判断进度。

派单状态流转：

```
PENDING ──依赖满足──> ASSIGNED ──> IN_PROGRESS ──> VERIFY ──验收过──> DONE
   │                                                  │
   └──依赖/许可/设备阻塞──> BLOCKED <──验收失败────────┘
```

- **ASSIGNED/IN_PROGRESS 前必须核对依赖**：依赖未 DONE 的派单不得开工（registry 的 `dependsOn` 字段为准）。
- 阻塞必须写清原因（缺真机 / 缺许可 / 依赖未完），不得静默跳过。
- **转 DONE 必须级联更新下游（2026-09-15 起强制）**：任何派单状态改为 `DONE` 时，必须在**同一次改动内**扫描所有 `dependsOn` 包含它的派单，把因此满足依赖的条目一并由 `BLOCKED` 流转为 `PENDING`，并移除已失效的 `blockingReason`。**不得只改自己那一条。**
  - 依据：2026-09-15 实例——IRM-006 / IRM-015 转 `DONE` 时未级联，导致 IRM-007 / IRM-009 / IRM-012 滞留为「僵尸 BLOCKED」（依赖已全部 `DONE`、`blockingReason` 文本已失效），并连带锁死下游 IRM-013 → IRM-014 / IRM-016 整条链。
  - 该条同时适用于 `DONE` 之外会改变依赖可满足性的流转（如 `SUPERSEDED`）。
- **开工前反向前置核对（2026-09-15 起强制）**：读 registry 判断能否开工前，先确认目标条目的 `blockingReason` **是否仍然成立**。若其 `dependsOn` 已全部 `DONE` 而状态仍为 `BLOCKED`，则该条为**状态滞留**：
  - **不得**据此视为"可开工"而直接动手；
  - **不得**自行修改 registry 状态（registry 属编排层独占）；
  - 按执行标准五步上报，由编排层级联流转后再开工。
  - 反之，`blockingReason` 为设备 / 许可 / 外部裁决等非依赖类阻塞的（如 IRM-018 受阻于词典数据源许可），**不属状态滞留**，不得误判为僵尸条目。

## 二、执行标准五步（每个派单必走）

| 步 | 动作 | 通过标准 |
|---|---|---|
| 0 先学后做 | 读 `_shared/iron-rules.md` → `_shared/device-guide.md`（涉真机必读）→ `_shared/reusable-knowledge.md` → `registry.json` | 启动汇报里能说清读了什么、怎么应用 |
| 1 探针 | 读 registry 取最新状态、读依赖派单产出、核对现有代码真实签名 | 不靠记忆，不靠推测 |
| 2 实现 | 只改本派单独占区内的文件 | 未越界改共享文件 |
| 3 编译 | `./gradlew :core:domain:test testDebugUnitTest lintDebug assembleDebug` | **零错误、零新增 lint Error** |
| 4 测试 | 补本派单要求的测试（golden / 状态机 / fake clock） | 新测试全绿；**既有全量 JVM 用例不回归（2026-09-16 实测口径：158 用例 / 28 类 / 0 失败）** |
| 5 提交 | commit body 带 `Editor-Role/Model/WorkOrder` | 已验证才提交 |

一键验证：`scripts/verify.ps1`（Windows PowerShell 5.1，不支持 `&&`）。

> ⚠️ **判"绿"的判据**（踩过，见 `HANDOFF.md` 坑 21/22）：
> **不是 `BUILD SUCCESSFUL`，也不是退出码，而是 `build/test-results/**/TEST-*.xml` 的 mtime
> 是否落在同一次运行窗口内** —— Gradle 增量会把多个历史时刻的结果拼成一份"全绿"结论；
> 全量重跑用 `--rerun`（不要 `rm -rf`，会触发安全闸）。
> `verify.ps1` 现覆盖六个任务（domain / text-processing / test-fixtures / app debug / lint / assemble，
> 2026-09-15 起补齐了后两个 JVM 模块）；引用"门禁覆盖范围"前请**先读脚本本身**，别引用备忘里的旧缺口。

**卡住自检测（无人值守时必须）**：任何可能阻塞的命令显式加超时；超时后先查环境再查代码；
连续两次同现象就改用日志插桩二分定位。详见 `_shared/team-bootstrap.md` 第四节。
不要反复重试同一条命令。

## 三、多智能体并行分区（防冲突命脉）

并行前提是**独占区不重叠**。当前模块与归属：

| 模块/目录 | 归属 | 可并行派单 |
|---|---|---|
| `core/domain/model`、`core/domain/policy`、`core/domain/ports` | 编排层独占 | 契约变更须上报 |
| `core/text-processing/**`（extraction / segment / tokenize / lemma / **match**） | 文本处理 Agent 独占 | IRM-009/010/011/**013-S1/S2** |
| `app/.../data/**`（publication / chapter / vocabulary / **occurrence** / events / local） | 数据层 Agent 独占 | IRM-003/006/009/012/015/**013-S3** |
| `app/.../feature/**`（library / vocabulary_import / reader / discovery / …） | 各派单按功能目录分，同一文件单写入方 | IRM-006/012/**007**/014 |
| `app/.../domain/learner`、`app/.../data/projection` | Learner Agent 独占 | IRM-020 |
| `test-fixtures/**` | 语料 Agent 独占 | IRM-004 |
| `app/src/debug/**`（尖刺代码，不进 release） | Reader Agent 独占 | IRM-005 |
| `app/src/androidTest/**` | 各派单按测试类分文件，同一文件单写入方 | IRM-005 验收矩阵 |
| `spikes/**`、`docs/spikes/**` | Reader Agent 独占 | IRM-005 |
| `docs/qa/**`（派单书 / 测试计划 / 仲裁记录，按派单号分目录） | 编排层与 QA 组分文件写入 | 各派单 |
| `_shared/**`（铁律 / 设备门禁 / 并行规程 / 复盘） | 编排层独占 | Agent 只读 |
| `settings.gradle.kts` / `build.gradle.kts` / `libs.versions.toml` | **编排层独占** | Agent 不得改 |
| `workorders/registry.json` | **编排层独占** | Agent 不得改 |

**冲突处理**：Agent 发现需改他人独占区 → 停下、上报编排层，由编排层协调或串行化，禁止自行改。

## 四、验收门槛（Definition of Done）

每个派单的 DoD 以规格 U 节该派单的 `Acceptance Criteria` + `Definition of Done` 为准，另加通用门槛：

- 编译零错误、lint 零新增 Error；
- 新增测试全绿且既有测试不回归；
- 涉及语义的改动必须同步更新 `docs/adr/` 或规格对齐说明；
- 提交留痕（Editor-* trailer 齐全）。

## 五、持续改进（Retro 机制）

- 每完成一个 Phase 或每轮并行波次，编排层在 `_shared/lessons-log.md` 追加一条复盘：
  *踩了什么坑 / 根因 / 下轮怎么避免*。
- 复用性知识沉淀到 `_shared/reusable-knowledge.md`。
- 工作流本身（本文件）的修订走 `AGENTS.md` 的题头与 CHANGE LOG 规则，版本递增。
- **不得为了统一格式批量重写历史文件**（MBmod 教训：触碰时迁移即可）。

## 六、IRM 当前纪律红线（重申）

1. domain / text-processing 纯度由 `DomainPurityTest` 拦截（引用 android/androidx/readium 即失败）。
2. `UNOBSERVED` 只能是 `score == null`，绝不允许 `score = 0`。
3. **IRM-005 是 `CONDITIONAL GO`（已转 DONE），不是 `GO`** —— 其残留证据（**A5 无有效证据 / A7 缺内存增量**）
   与给 IRM-014 的 **7 条硬约束**（派单书 8.5）**必须带进 IRM-014 及以后的实现与验收**；
   不得因为派单已 DONE 就当成"全部达标"。改判不需重跑，数字都在 `docs/spikes/IRM-005.md` 8.4。
4. IRM-018 词典数据源**许可是阻塞项**，未确认前只能用自制测试小词典。
5. 真机门禁：IRM-001 验收、IRM-005 go/no-go、IRM-025 性能验收**必须真机**，模拟器不算数。
