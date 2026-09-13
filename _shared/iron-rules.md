<!-- PROMPT META
Name: IRM Iron Rules
Version: 1.0
Author Role: IRM Project Governance Maintainer
Model: WorkBuddy
Created: 2026-09-13
Updated: 2026-09-13
Target: All IRM Agents
Scope: IRM / Hard Constraints
-->

<!-- CHANGE LOG (newest first, keep last 3)
v1.0 2026-09-13 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=首版：把散落在 AGENTS/WORKFLOW/规格里的硬红线收敛为单一清单，供所有 Agent 开工前必读
-->

# IRM 硬红线清单（开工前必读）

> 本文件是 IRM 的不可协商约束。**任何 Agent 在动手前必须读完**。
> 违反任一条即返工，不接受"先做再改"的辩解。
> 与 `AGENTS.md`（协作规则）、`WORKFLOW.md`（流程）互补：本文件只讲**什么是绝对不行的**。

---

## 一、语义铁律（产品可信度的根基）

IRM 的全部价值在于**证据可解释**。下面四条一旦破，产品就变成"看起来聪明的黑箱"，不如不做。

### 1.1 `TextOccurrence` ≠ `ENCOUNTER_CONFIRMED`

- `TextOccurrence` 是**文本事实**：这个词在书里出现过，位置在哪，与阅读行为无关。
- `ENCOUNTER_CONFIRMED` 是**行为近似**：推断用户大概看到了这个词。
- 二者不得混用、不得互相替代、不得用前者冒充后者。

### 1.2 不产生 encounter 的情形（白名单之外一律不算）

预处理、预加载、快速翻页、后台索引、spike 测量本身 —— **都不产生 encounter**。
只有满足规格定义的行为条件（如"50% 可见 + 1.5s"或"点击"）才计。

> IRM-005 特别注意：spike 期间的测量行为**不得污染**后续真实的 encounter 证据。

### 1.3 `UNOBSERVED` 只能是 `score == null`

- 正确：`score == null && confidence == 0`
- **绝不允许**写成 `score = 0` —— 那是"不认识"的断言，与"没观察到"是两回事。
- UI 文案只能说"未观察到"，**不能说"不认识"**。

### 1.4 稳定位置与证据弱解释

- 稳定位置用 **href + text context**；`LocatorHash` **不含 progression**（否则改字号会重复计分）。
- 未查词只是**封顶的弱证据**；`lookup` 表示"本次需要帮助"，**不是"不会"**。
- 任何算法/阈值变化都必须**带新版本号**，不得静默改写历史事件的解释。

---

## 二、架构纯度红线

- `core/domain` 与 `core/text-processing` **不得**引用 `android.*` / `androidx.*` / `org.readium.*` / `com.irm.irm.*`。
- 由 `DomainPurityTest` 自动拦截，CI 门禁。
- 依赖方向单向：UI → domain ports；data / reader-readium / text-processing → domain 抽象。
- **LearnerModel 与 InterventionEngine 不得互相调用。**

---

## 三、验收红线（不可自欺）

1. **真实数据 ≥ 声称。** 没跑过的测试不得说"通过"；没验证的平台不得说"支持"。
2. **IRM-005 未 GO 之前，IRM-014 及以后派单不得声称完成。** 这是 go/no-go 闸门，不是形式。
3. **评估语料不得来自被测实现自己的资源表。**（IRM-011 教训：拿自己的查表结果当 gold 是自证预言。）
4. **语料必须包含反例与难例**；只放"必然正确"的样本，指标没有判别力。
5. **子 Agent 报"全绿"时，编排层必须独立核验统计口径**，不能只看 `BUILD SUCCESSFUL`。

---

## 四、真机门禁红线

- **IRM-001 验收、IRM-005 go/no-go、IRM-025 性能验收必须真机**，模拟器不算数。
- MIUI 设备上跑插桩测试的强制前置，见 `_shared/device-guide.md`。
  **跳过前置 = 必然静默挂死**（UTP 超时为一年，不会自行失败）。

---

## 五、数据许可红线

- **IRM-018 词典数据源许可是阻塞项**，未确认授权前只能用自制测试小词典。
- 语料与 golden 数据集必须标注来源与许可（IRM-004 已全部自制 CC0）。
