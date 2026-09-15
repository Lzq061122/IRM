<!-- PROMPT META
Name: IRM Two-Group Collaboration Protocol (DEV / QA)
Version: 1.0
Author Role: IRM Project Governance Maintainer
Model: WorkBuddy
Created: 2026-09-16
Updated: 2026-09-16
Target: All IRM Agents (DEV group / QA group / orchestrator)
Scope: IRM
-->

<!-- CHANGE LOG (newest first, keep last 3)
v1.0 2026-09-16 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=首版：把「开发组 / 质检组并行」落到可执行的职责、分区、交接、交付物、缺陷回流与仲裁规则；明确两组是执行层分工，不改派单状态机（registry 仍是唯一权威）
-->

# IRM 两组并行协作规程（开发组 DEV / 质检组 QA）

> 目的：**缩短交付周期的同时保证质量可追溯**。
> 本文件是 AGENTS.md §三（单写入方）与 WORKFLOW.md（派单生命周期）的**执行层补充**，
> **不改状态机**：派单状态唯一权威仍是 `workorders/registry.json`。

---

## 一、角色职责与任务边界

| | 开发组 DEV | 质检组 QA |
|---|---|---|
| 核心职责 | 需求拆解、模块划分、方案设计、代码实现、**happy path 自测** | 契约走查、**独立测试**、缺陷定位与复现、回归验证 |
| 交付物 | ① 代码 ② 接口说明 ③ 自检报告 | ① 测试计划（含人工预期）② 测试报告 ③ 缺陷清单 |
| 可以写 | 生产源码（`app/src/main`、`core/*/src/main`）+ 自己模块的 happy-path 单测 | fixture 语料、期望数据集、策略/契约测试、**任何它独占的测试包** |
| **不可以写** | ❌ QA 独占区（含测试期望数据集）❌ 共享构建文件 ❌ registry | ❌ 任何生产源码（发现 bug 开缺陷，**不自己改实现**）❌ 共享构建文件 ❌ registry |

**两条不可协商的边界**（违反即返工）：

1. **QA 的预期必须独立于实现算出。** 禁止把实现的输出抄成期望值
   （IRM-011 的教训：拿自己的查表结果当 gold 是自证预言）。预期来源只能是：
   规格条款 / domain 冻结契约 / 手算 / 外部权威语料。
2. **DEV 不得改 QA 的期望去迁就实现。** 期望本身算错时走 §六仲裁，
   由编排层判定；判错的一方承担回归成本，并在 `arbitration.md` 留档。

---

## 二、模块切分与写入冲突规避

编排层在派单时给出**分区表**，两组按分区写，颗粒度到"包"而非"文件"：

| 区 | 归属 | 路径示例 |
|---|---|---|
| 生产源码 | DEV | `app/src/main/java/com/irm/irm/data/vocabulary/**`、`feature/vocabulary_import/**` |
| 语料与期望数据 | QA | `test-fixtures/vocabulary/**`（fixture + `expectations.json`） |
| 契约/策略测试 | QA | `app/src/test/java/com/irm/irm/data/vocabulary/qa/**`、`app/src/androidTest/.../vocabulary/qa/**` |
| 文档与台账 | QA | `docs/qa/<WO-ID>/{testplan,report,defects,arbitration}.md` |
| 构建文件 / registry | **编排层独占** | `*.gradle.kts`、`libs.versions.toml`、`registry.json` |

**分两波交付，绝不用半成品污染构建**：

- **DEV 未产出前**，QA 只交付**非编译产物**（测试计划、fixture、期望数据、契约 checklist）。
  禁止把"暂时编译不过的测试"塞进 `src/test`——那会让整条门禁变红，
  也会诱发"先 `@Ignore` 一下"这类自欺。**未跑过的测试不算数，`@Ignore` 的测试更不算数。**
- **DEV 交出一个可独立验证的切片后**，QA 立即把对应测试代码落到自己的测试包并跑通（见 §三）。

---

## 三、交接与同步机制（不等整体完成）

1. DEV 按**可独立验证的切片**推进（例：`解析器 → 导入编排 → Room 落库 → UI`），
   每完成一片在 `.workbuddy/handoff/<WO-ID>-dev-<slice>.md` 落一页交接说明
   （新 public API 清单 / 已知取舍 / 未做项 / 自检命令与结果）。
2. **编排层收到切片交接即唤醒 QA**，QA 不必等整个派单完工。
3. QA 对每个切片产出：走查结论 + 该切片的测试 + 缺陷清单（若开缺陷，DEV 修复后 QA 复测关单）。
4. 同步禁令：**两组不得同时等待对方**。DEV 继续下一片，QA 测上一片。

---

## 四、交付物格式

### DEV 交付
- **接口说明**：每个 public 类型/函数一句话职责 + 前置条件 + 后置条件 + **错误行为**（抛什么 / 返回什么 typed result）。
  放在模块内 `API.md` 或 KDoc 里，二选一但全模块统一。
- **自检报告**（写进回报，不要口头）：
  跑了哪几条命令、哪个 variant、**逐类 `TEST-*.xml` 汇总 + mtime 窗口**、`OK (N tests)` 原文行、lint Exit code。

### QA 交付
- **测试计划** `docs/qa/<WO-ID>/testplan.md`：用例 ID / 输入（fixture 路径）/ **人工预期** / **判据出处**（规格行号或 ADR 编号）/ 严重级。
- **测试报告** `docs/qa/<WO-ID>/report.md`：覆盖矩阵、逐类 XML 汇总 + **同一运行窗口的 mtime**、设备门禁的 `OK (N tests)` 原文、**未覆盖项明确列出**。
- **缺陷清单** `docs/qa/<WO-ID>/defects.md`：每行 = `QA-001 | P0~P3 | 模块 | 复现步骤 | 证据（文件:行号 / 日志行）| 期望 vs 实际 | 状态`。

---

## 五、缺陷回流与修复确认流程

| 级别 | 定义 | 关单要求 |
|---|---|---|
| **P0** | 违反语义铁律 / 数据正确性（静默错数据、抹掉历史事件） | 必须修 + 必须有回归用例；**未关不许转 DONE** |
| **P1** | 功能错误、与规格/冻结契约不符 | 同上 |
| **P2** | 健壮性 / 错误处理不可解释 | 修或明确降级并记 `knownAccepted` |
| **P3** | 文案、体验、命名 | 可延后，但必须留档 |

流程：**QA 开缺陷 → 编排层判是否回流 → DEV 修复（commit body 带 `Fixes: QA-00x` + 该派单的 Editor-* 三行）→ QA 复测 → QA 关单**。
只有 QA 能关自己开的缺陷；DEV 不得自行关闭，编排层不得替 QA 关。

---

## 六、结论冲突的仲裁规则

**判据优先级（从高到低）**：

1. `IRM Implementation Specification v0.1.md` **原文条款**
2. `docs/adr/` 的 ADR（冻结决策）
3. `core/domain/**` 的**已冻结契约**（端口签名、value object 约束）
4. `workorders/registry.json` 的 note（含已知取舍与 `knownAccepted`）
5. 会话记忆 / 交接文档叙事（**最弱，最易腐烂**）

**三步裁决**：

1. 双方各自给出**出处**：文件路径 + 行号（不许只说"规格里写了"）。
2. 编排层按上表裁决，结论写进 `docs/qa/<WO-ID>/arbitration.md`（争议点 / 双方论据 / 裁决依据 / 后续动作）。
3. **规格本身缺口径**时（例：IRM-006 的 `corrupt-mimetype-not-first` 实测未被拒绝），
   **一律不改期望去迁就实现**，改记为 `待规格拍板` 并保持 Open，同时在 registry note 留痕。

**仲裁纪律**：DEV 与 QA 都**不能自封裁判**；任一方对裁决有异议，在 `arbitration.md` 留反对意见后继续执行。

---

## 七、与既有制度的关系

- 本规程**不改**派单状态机、不改 AGENTS.md §三的共享文件清单、不改 §四的提交留痕三行要求。
- 两组产出的每个 commit 仍须满足 AGENTS.md §四：一个 commit = 一个语义单元、
  只提交已验证的（编译零错误 / 单测全绿 / lint 无新增 Error，三缺一不进 commit）。
- 转 DONE 仍须按 WORKFLOW.md §一**级联扫描下游**。
