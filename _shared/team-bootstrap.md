<!-- PROMPT META
Name: IRM Multi-Agent Team Bootstrap Protocol
Version: 1.0
Author Role: IRM Project Governance Maintainer
Model: WorkBuddy
Created: 2026-09-13
Updated: 2026-09-13
Target: All IRM Agents
Scope: IRM
-->

<!-- CHANGE LOG (newest first, keep last 3)
v1.0 2026-09-13 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=首版：参考 E:\MBmod\_shared\team-bootstrap-prompt.md，按 IRM 派单制 + 真机门禁改造，新增"卡住自检测"与"证据格式"
-->

# IRM 多智能体团队启动协议

> 新 Agent 加入、或编排层开启新一轮并行波次时，**先读本文件再动手**。
> 本文只规定"怎么协作"，不规定"具体做什么" —— 做什么看 `workorders/registry.json`。

---

## 一、角色与独占区

| 角色 | 职责 | 独占区 |
|---|---|---|
| `orchestrator` | 派单、验收、协调冲突、写 registry | `workorders/registry.json`、根 `build.gradle.kts`、`settings.gradle.kts`、`gradle/libs.versions.toml`、所有 `_shared/*.md` |
| `reader-agent` | Readium 集成与阅读器 | `app/src/debug/.../spike/**`、`spikes/**`、后续 `reader-readium/**` |
| `text-agent` | 纯 Kotlin NLP 内核 | `core/text-processing/**` |
| `data-agent` | Room / 数据边界 | `app/.../data/**` |
| `domain-agent` | 领域用例与策略 | `core/domain/**`（契约变更须上报编排层） |
| `corpus-agent` | 测试语料与 golden | `test-fixtures/**` |
| `feature-agent` | UI 功能 | `app/.../feature/**` |
| `learner-agent` | 熟悉度模型 | `app/.../domain/learner`、`app/.../data/projection` |
| `cross-agent` | 横切（错误层、诊断） | 按派单临时划区 |

**冲突处理**：需要改他人独占区 → 停下、上报编排层，**禁止自行改**。

## 二、启动必读（先学后做）

按序读完，缺一不可：

1. `_shared/iron-rules.md` —— 硬红线，违反了整轮返工。
2. `_shared/device-guide.md` —— **只要派单涉及真机就必须读**，里面有会让测试静默挂死的坑。
3. `_shared/reusable-knowledge.md` —— 前人的通用经验。
4. `workorders/registry.json` —— 取本派单**最新状态与依赖**（不靠记忆、不靠会话上下文）。
5. 本派单依赖产出（例如 IRM-005 要读 IRM-004 的 `test-fixtures/README.md` 与 `MANIFEST.json`）。

**启动汇报**（开工前发给编排层，≤10 行）：
读了哪些 / 准备改哪些文件 / 验证方式 / 预期卡点。

## 三、执行五步与证据格式

走 `WORKFLOW.md` 的五步：探针 → 实现 → 编译 → 测试 → 提交。

**回报必须带证据**，格式固定：

```
【做了】<一句话>
【证据】<命令 + 关键输出行，如 OK (8 tests) / Time: 46.173 / BUILD SUCCESSFUL>
【未解决】<没有就写"无">
【需编排层决策】<没有就写"无">
```

只写"已完成""测试通过"而没有具体数字与命令输出 = **未验证**，编排层应打回。

## 四、卡住自检测（无人值守时必须）

编排层可能不在场。**Agent 自己必须发现卡住，不能干等**：

1. **任何可能阻塞的命令一律显式加超时**（`timeout 300 ...`）。
   反例教训：AGP UTP 的 `am_instrument_timeout` 默认一年，静默挂死 7 分钟无人知晓。
2. 命令超时 → **先按 `device-guide.md` 的诊断顺序查环境**（线缆 / 亮屏 / 系统拦截 / 动画缩放），再查自己的代码。
3. 连续两次同一现象 → 停下来做**日志插桩二分**（纯逻辑 → 引入框架 → 引入 UI），定位到层再修。
4. 自己解决不了 → 在报告里写清"现象 + 已排除项 + 怀疑点"，标 `【需编排层决策】`，**不要反复重试同一条命令**。

## 五、真机门禁（IRM 特有）

- 涉及真机的派单（IRM-001 验收 / IRM-005 go-no-go / IRM-025 性能）**必须真机，模拟器不算**。
- **禁止**直接跑 `connectedDebugAndroidTest`；走 `scripts/run-instrumented-tests.sh`。
- 测试结束**把设备息屏**（`svc power stayon false` + `input keyevent 223`）。

## 六、交付收尾

- 派单完成后：更新 registry（**由编排层写**）、把新坑写进 `_shared/lessons-log.md`、通用经验写进 `_shared/reusable-knowledge.md`。
- 提交 commit body 必须带 `Editor-Role` / `Editor-Model` / `Editor-WorkOrder`。
