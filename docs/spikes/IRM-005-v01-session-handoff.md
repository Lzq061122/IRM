<!-- PROMPT META
Name: IRM-005 V01 Spike Session Handoff（会话级交接）
Version: 1.4
Author Role: IRM-005 V01 Spike Executor
Model: WorkBuddy
Created: 2026-09-16
Updated: 2026-09-17
Target: Incoming Agent (next session)
Scope: IRM-005 V01 尖刺工具链（非派单状态）
-->

<!-- CHANGE LOG (newest first, keep last 3)
v1.4 2026-09-17 | role=Project Governance Maintainer (Orchestrator) | model=WorkBuddy | editor=orchestrator | note=§7.1-1 补真机几何复测（2dc04571 横屏 col=2 / 竖屏 col=1 两轮）：修正真因口径为「行宽→断行位置，column-count 只是代理量」，登记 predictedWinner 只是保守上界的反例（s016/s024），§7.2 增至 7 项
v1.3 2026-09-17 | role=Incoming Agent (geometry channel) | model=WorkBuddy | editor=incoming-agent | note=§7.1-1 补上几何证据（Irm005Geometry + 设备探针，报告 §9.3）：缺陷真因收敛为「装饰跨行 ⇒ bounding box 膨胀 ⇒ 覆盖邻居中心」，并登记两条限制
v1.2 2026-09-16 | role=Incoming Agent (handoff verifier) | model=WorkBuddy | editor=incoming-agent | note=§0/§5.4/§8 同步落库状态：005 尖刺树以 d4ade87（26 文件 / +8629）提交，门禁 178 用例 + lint 0 Error + assembleDebug 通过
v1.1 2026-09-16 | role=Incoming Agent (handoff verifier) | model=WorkBuddy | editor=incoming-agent | note=§5 失准修正：原称「三个文件是本轮全部改动」，实测脏文件为 10 个已跟踪修改 + 16 项未跟踪；改为完整清单 + 按原子单元提交粒度，并补 registry IRM-005.note 陈旧提示
v1.0 2026-09-16 | role=IRM-005 V01 Spike Executor | model=WorkBuddy | editor=spike-executor | note=首版：AVD 轮次结束后的会话级交接（判据改造 + fault injection + 178 用例门禁），含三个 untracked 源文件清单与未提交状态
-->

# IRM-005 V01 尖刺工具链 — 会话级交接

> **本文件的性质（先看清，别搞混）**
>
> 这是**会话级**交接：只覆盖 **IRM-005 V01 尖刺工具链**这一段工作，
> 用于把上下文从「即将超限的会话」递给「下一个接手同一段代码的会话」。
>
> **它不是项目交接件。** 项目级交接是根目录的 `HANDOFF.md`（由**编排层**维护，与 `registry.json` 同步），
> 本文件**不改动、不替代、不覆盖** `HANDOFF.md`。
>
> **派单状态（IRM-005 是否通过、013 能否开工）唯一权威仍是 `workorders/registry.json`**，
> 本文件不承载任何生命周期状态。

---

## 0. 代码状态与 30 秒结论

| 项 | 值 |
|---|---|
| 工作区 | `E:\IRM`（纯 ASCII，唯一真源） |
| git HEAD（以 `git log -1` 为准，本行不追新） | 记录时刻 `d4ade87` |
| 本段工作是否已提交 | **已提交**（`d4ade87`，26 文件 / +8629，见 §5.4） |
| 最近一次全量门禁 | 2026-09-16 **14:38**，`--rerun-tasks`，**178 用例 / 0 失败 / 0 错误** |
| 最近一次设备门禁 | 2026-09-16 **14:33** AVD，`am instrument … Irm005V01Test` → **`OK (5 tests)` / 208.127s** |
| 本轮是否改了产品代码 | **完全没有**（`app/src/main`、`core/**` 一行未动） |

**一句话**：为了让下一轮 005 报告**说实话**，本轮改了两处判定口径
（标定退化单列、跨排版分列），并加了 fault injection 证明新分支真会被触发。
**产品侧两个真实问题一个都没解决** —— 改的只是"报告还会不会骗人"。

---

## 1. 本轮到底做了什么（按依赖顺序）

### 1.1 标定残差进入判定：新增 `CALIBRATION_SUSPECT`

**动机（来自真机 §9.1 的实测误读）**：真机复跑时 `complex-markup` 全组 10 条被判 `TAP_DRIFT`，
人工比对 logcat 才分清真因是**标定采了一次坏样**（`offset=(-31.0,44.5)`，其余书全为 `(1.0,61.4)`）。
"工具坏了"被写成了"reader 漂移了"。

**做法（刻意保守，避免循环论证）**：只判**标定采样本身**是否自洽，与观测结果无关。

- `scale` 偏离 `dpr` 超 **1%**
- 或任一 `offset` 低于 **`OFFSET_SUSPECT_THRESHOLD = -8.0`**

命中即判 `CALIBRATION_SUSPECT`：**既不算通过也不算失败**，
且 `Bucket.explicitFailures` **显式排除**它（工具问题不得写成产品缺陷）。

| 位置 | 改动 |
|---|---|
| `Irm005OracleTally.Verdict` | 新增 `CALIBRATION_SUSPECT` |
| `Irm005OracleTally.CalibrationEvidence` | 新增数据结构 + `of()` 自洽性检查 + `short()` |
| `Irm005OracleTally.Observation` | 新增 `calibration` / `columnCount` 字段 |
| `Irm005OracleTally.classify()` | 判据 (a) 坐标失配**分流**：标定可疑 → `CALIBRATION_SUSPECT`；健康 → `TAP_DRIFT` |
| `Irm005OracleTally.Bucket` | 新增 `calibrationSuspect` / `perColumnCount` / `invalidatedByCalibration` |
| `Irm005OracleTally` 外层 companion | 新增常量 `OFFSET_SUSPECT_THRESHOLD = -8.0` |
| `Irm005V01Test.calibrate()` | 标定证据**结构化回传**（原先只有一行字符串，只能人肉比对） |

### 1.2 跨排版（`column-count`）成为常驻维度

**动机**：同一份 APK，`column-count=1` 时失败在 `s023/s025→s026`，`=2` 时在 `s015/s017→s018`，
**数量恒为 2/32**。合并成一个 `accFixed` 后，两个"各错 2 条"互相稀释成"看起来还行"。

**做法**：每条 `Observation` 记录当时的列数；`Bucket` 按列分组（`perColumnCount`）；
能力分栏**新增第 3 栏**（`NOT_MEASURED_IN_V01` / `INCONCLUSIVE` / `FAIL` / `PASS`）。

- 列数探测失败 → `null`，**绝不猜 1**（`OracleJsParser.viewportInfo`）。
- 只有一列或列数未知 → `INCONCLUSIVE` + 明确写"不可外推"。

### 1.3 fault injection：证明 `CALIBRATION_SUSPECT` 真会被触发

`CALIBRATION_SUSPECT` 是"标定可疑"才走的分支，而 **AVD 标定一直很干净** ——
不注入就永远走不到，等于**没被验证过**。新增第 5 个设备用例
`v01_faultInjection_corruptCalibrationMustBecomeCalibrationSuspect`。

**注入点：页面自报坐标 `o2`**（详见 §2，这里踩了本轮最大一个坑）。
回撤 2.5% → `scale` 放大 ≈2.56%、`offset` 转深负。

**强断言三条**（不是"跑完没崩"）：
1. `calibrationSuspect > 0` —— 注入**必须**被识别；
2. `explicitFailures == 0` —— 坏标定**不得**记成被测对象的失败；
3. `invalidatedByCalibration` —— overall 必须标记为"结论不可引用"。

---

## 2. ★ 关键决策与理由（**改之前先读这节，否则会重犯**）

### 2.1 fault injection 的注入点**必须**是「页面自报坐标」，不能是「注入点坐标」

**这是本轮最大的坑，且本机单测当时是"绿"的。**

初版把**第二次采样点的屏幕坐标 `s2`** 沿两点连线朝 `s1` 拉 15%。AVD 第一轮直接失败：

```
FAILURES!!!  Tests run: 5,  Failures: 1
AssertionError: fault injection 未生效：CALIBRATION_SUSPECT 必须 > 0（实际 0）
```

**根因 —— 两点标定在数学上恒等自洽**：

```
o   = (s - offset) / scale_true          // 页面自报坐标
dx  = o2 - o1 = (s2 - s1) / scale_true   // 分母
scale_fit = (s2 - s1) / dx ≡ scale_true  // 恒等，与 s 无关
offset_fit = s1 - o1 * scale_fit         // 同样不变
```

分子分母**同比例**变化 → `scale` 与 `offset` **纹丝不动**。
**挪注入点永远骗不过两点标定，因为注入点和自报点是同一件事的两面。**

**正确注入点**：页面自报的那一半（`o2`）。真机坏样的来源就是"采样点与落点对不上"
—— 落点被记成了别的位置，所以退化本来就发生在那一半。

**修正后与真机坏样同源**：

| | scale | offset | suspect |
|---|---|---|---|
| 真机真实坏样 | 2.2903 | `(-31.0, 44.5)` | ✓ |
| 本轮注入（纯 JVM 复算） | 2.3077 | `-9.2` | ✓ |

**⚠️ 更值得记的（防止后人再犯）**：初版注入在**本机 JVM 单测里是"通过"的** ——
因为 fixture 里"只挪注入点、不挪自报点"是**设备上不存在的组合**，人造出了一个偏离。
**fixture 比产品更容易骗过你。** 修正后的单测把两面都钉住：
物理一致的移动 → 断言 `scale_fit ≡ dpr` 且**不可疑**；物理不一致的移动 → 可疑，
但**显式标注"设备上不可能"**，防止后人当证据引用。

### 2.2 `offset` 阈值为什么是 `-8.0` 而不是 `-1.0`

初版阈值 `offset < -1.0`。注入用例的**对照组（不注入）**当场失败：

```
injected scaleX=1.9155 offsetX=59.0   suspect=true
clean    scaleX=2.2535 offsetX=-1.1   suspect=true   ← 健康标定被误判成工具故障
```

`scaleX=2.2535` 只偏 `dpr=2.25` **0.16%**（远在 1% 容差内），完全健康；
`-1.1` 是**采样取整噪声**。真机真实坏样是 `-31.0`，**差一个数量级**。

→ 阈值调整为 **`-8.0`**，并单测钉边界（`-1.1`/`-2.0` 不触发，`-8.1`/`-31.0` 触发）。

**通则：阈值必须落在信号与噪声之间。"更严"不等于"更好"。**
漏报让假结论流出去，**误报让真结论被作废**，两者一样有毒。

### 2.3 "没测到"一律 `null`，**绝不落成 `0`**

能力分栏"跨排版"栏在无数据时曾算出 `0`（`count {}` 在空集上的默认值），
会被读成"0 列达标"。已改为 `null` —— 与语义铁律 `UNOBSERVED = score == null` **同源**。

**实现层面的三个常见漏点**：`count {}` / `sum()` / 默认初值。

### 2.4 列分母 ≠ 全局预注册固定分母

- **列分母** = 该列**实际登记到的样本数**（如 2）
- **全局分母** = **预注册固定值**（32 / 96，**漏测不缩**）

两者口径不同，**不得互相套用**。拿 `verified / 全局分母` 当某一组的率会系统性偏小。
已由 `columnDenominatorIsPerColumnAndNotTheGlobalFixedOne` 钉住。

### 2.5 fault injection 轮次的结论**不得**当产品证据

日志以 `⚠️ FAULT INJECTION 开启：标定将被故意采成坏样（本用例的结论**不得**当作产品证据）`
开头显式标注，并单独打印 `-- V01 FAULT-INJECTION 自检 | …` 行。
**该轮不得与干净轮混读。**

---

## 3. 已验证的结论（可直接引用）

### 3.1 AVD A/B 对照（本轮最有价值的一张表）

**同 APK、同书、背靠背两轮**，`sdk_gphone64_x86_64` / Android 15 / API 35 / x86_64，
`user_rotation=0`（竖屏），1080x2340 @ 440dpi：

| 指标 | 注入轮 `06:33:54` | 干净轮 `06:34:06` |
|---|---|---|
| 固定分母 | 20 | 20 |
| 施测 | 13 | 20 |
| `VERIFIED` | 13 | 20 |
| **`CALIB_SUSPECT`** | **7** | **0** |
| `DRIFT` | **0** | 0 |
| `WRONG` / `AMBIGUOUS` / `NO_EVENT` | 0 / 0 / 0 | 0 / 0 / 0 |
| **`accProbed`** | **1.0000** | 1.0000 |
| `accFixed` | 0.6500（**已标为不可引用**） | 1.0000 |
| `invalidatedByCalibration` | **true** | false |

**`accProbed = 1.0000` 是关键**：能测的 13 条**全对** → reader 没问题；
7 条测不了的被**正确归因给工具**。改造前这 7 条会静默落进 `TAP_DRIFT` 被读成"reader 漂移"
—— **与 §9.1 里 complex-markup 全组被误读是同一机制**。

能力分栏自动附上（**非人工手写**）：
`⚠️ 其中 7 条因**标定退化**被判 CALIB_SUSPECT（测试工具问题，不计入被测对象的失败），该组结论应视为不可用而非失败`

### 3.2 跨排版 / 可见性两栏行为正确

- AVD 竖屏只有 `colCounts=[1]` → 第 3 栏如实报 `[INCONCLUSIVE] num=0 den=1`
  + `⚠️ 只有一列或没有列数信息 → 无法判断跨排版是否一致，不可外推。`
  **没有**在只有一个列的情况下冒充"跨排版达标"。
- 可见性栏仍是 `NOT_MEASURED_IN_V01` 且 **`num=null den=null`**（不是 0）。

### 3.3 全量门禁（14:38，`--rerun-tasks`）

| 模块 | 用例 | 失败 | 错误 | XML 新鲜度 |
|---|---|---|---|---|
| `:app:testDebugUnitTest` | **101** | 0 | 0 | 10/10 ≥14:35 ✓ |
| `:core:domain:test` | 46 | 0 | 0 | 9/9 ✓ |
| `:core:text-processing:test` | 26 | 0 | 0 | 8/8 ✓ |
| `:test-fixtures:test` | 5 | 0 | 0 | 2/2 ✓ |
| **合计** | **178** | **0** | **0** | 29/29 ✓ |

005 尖刺三类 = **41 项**（`Irm005AccountingTest` 13 + `Irm005OracleTallyTest` **20** + `Irm005TapTallyTest` 8）。

---

## 4. 环境约定（复跑必读）

### 4.1 AVD（真机被用户取走后的主通道）

**完整命令见 `docs/spikes/IRM-005-v01-report.md` §12.1.1**，这里只列最容易错的六条：

1. **从 Git Bash 跑必须先** `export PATH="/usr/bin:/bin:$PATH"`（本机 bash 的 PATH 是坏的）。
2. **`adb.exe` 是 Windows 原生程序** → 必须喂盘符反斜杠路径（`cygpath -w`），否则**静默不装**；
   且必须检查输出含 `Success`。
3. **`appops set com.irm.irm.debug 10021 allow` 在 AVD 上必然报
   `IllegalArgumentException: Bad operation #10021`** —— 该 op 是 **MIUI 专属**，
   AVD 无 MIUI 安全中心、也无"启动应用/是否允许"弹窗。**这是预期行为，不是故障，直接跳过。**
4. **判定用 `OK (N tests)` / `FAILURES!!!`**，**不是** `INSTRUMENTATION_CODE`
   （全绿时它也是 `-1`）。
5. **跑前先记方向**：`settings get system user_rotation`（0=竖屏 / 1=横屏）。
   **方向决定 `column-count`，`column-count` 决定失败集合。**
6. 跑完收尾息屏：`svc power stayon false` + `input keyevent 223`。

### 4.2 ⚠️ 取数铁律：必须按**子目录**取，并校验 mtime 窗口

`app/build/test-results/` 下**同时存在**：

- `testDebugUnitTest/` —— 本轮，10 文件
- `testReleaseUnitTest/` —— **陈旧**（2026-09-15 23:50），5 文件

**对整个 `test-results/` 求和会得到虚高的 136，并顺带引用陈旧 release 数**
（这正是 HANDOFF 坑 21「增量拼假绿」的变体）。
→ 必须按子目录分别取数，且**逐个校验 `TEST-*.xml` 的 mtime 落在同一次运行窗口内**。

---

## 5. ⚠️ 未提交状态（**接手第一件事就是决定怎么处理**）

> **v1.1 修正**：v1.0 此处写「以下三个文件是**本轮全部改动**」——**该陈述已核验为假**。
> 实测 `git status --porcelain`：工作区有 **10 个已跟踪文件被修改** + **16 项未跟踪**。
> 三个文件确实 untracked，但**远不是全部**。按 v1.0 只提这三个文件会得到**编译不过的 commit**。

### 5.1 完整清单（2026-09-16 23:1x 实测，HEAD `8943de0`）

**A. 未跟踪 · 005 尖刺代码与资产（必须与三个文件同批提交，否则断链）**

```
?? app/src/androidTest/java/com/irm/irm/spike/Irm005V01Test.kt      949 行 / 5 设备用例
?? app/src/debug/java/com/irm/irm/spike/Irm005OracleTally.kt        880 行 / 判定与统计核心
?? app/src/testDebug/java/com/irm/irm/spike/Irm005OracleTallyTest.kt 670 行 / 20 JVM 用例
?? app/src/debug/java/com/irm/irm/spike/Irm005OracleModel.kt        （oracle 数据模型）
?? app/src/debug/java/com/irm/irm/spike/Irm005Stability.kt          （稳定性四元组）
?? app/src/debug/assets/irm005/irm005-oracle.js                     （设备侧 oracle 脚本）
?? app/src/debug/assets/irm005/irm005-oracle.json                   （预注册 oracle，钉 sha256 74070c58…683c32）
?? spikes/readium-word-interaction/corpus/build_oracle.py           （oracle 离线生成脚本）
```

> 断链依据：`Irm005V01Test.kt` 直接依赖 `Irm005OracleModel` / `Irm005Stability` 与 `assets/irm005/*`；
> `irm005-oracle.json` 与 `build_oracle.py` 是**预注册分母的来源**，缺失即无法复算。

**B. 未跟踪 · 文档（同批提交）**

```
?? docs/spikes/IRM-005-v01-report.md      （完整技术报告，12 节）
?? docs/spikes/IRM-005-v01-session-handoff.md（本文件）
?? docs/qa/IRM-005/{defects,evidence-contract,evidence-validation,l1-audit-baseline-v1,report,testplan}.md
```

**C. 已跟踪被修改（10 项，同样属于本轮/存量 005 工作）**

```
 M app/src/debug/AndroidManifest.xml
 M app/src/debug/java/com/irm/irm/spike/Irm005Acceptance.kt
 M app/src/debug/java/com/irm/irm/spike/Irm005ProbeState.kt
 M app/src/debug/java/com/irm/irm/spike/Irm005TapTally.kt
 M app/src/debug/java/com/irm/irm/spike/Irm005TruthPins.kt
 M app/src/debug/java/com/irm/irm/spike/SpikeActivity.kt
 M app/src/debug/java/com/irm/irm/spike/SpikeRuntime.kt
 M app/src/testDebug/java/com/irm/irm/spike/Irm005TestFiles.kt
 M _shared/lessons-log.md
 M _shared/reusable-knowledge.md
```

**D. 建议不入库（运行产物/运行时目录）**

```
?? .workbuddy/run-logs/**   （各轮 adb/instrument/logcat 原始日志，属运行产物）
?? .workbuddy/backup/  ?? .workbuddy/diag/
```

**E. 独立语义单元，另提**：`.workbuddy/memory/2026-09-16.md`、`MEMORY.md`（工作日志，非 005 交付物）。

### 5.2 提交粒度（**必须按 A+B+C 一个原子单元，不是三文件**）

- 一个 commit = 一个语义单元（`AGENTS.md` §四）：**整棵 005 尖刺树（A+B+C）** 一起提。
- 提交正文末尾带 `Editor-Role` / `Editor-Model` / `Editor-WorkOrder: IRM-005`，中文标题 `feat(IRM-005): …`。
- `workorders/registry.json` **仍未被触碰**（已验 `git diff` 为空），**不要顺手改**。

### 5.3 ⚠️ registry 陈旧（编排层独占，本文件不改，仅上报）

`IRM-005.note` 仍是 **2026-09-14** 版本，**未吸收 09-16 的 V01 真机轮**
（真机横屏 84/96、竖屏 94/96、AVD 96/96 三者**不可通约**，以及两个未解决缺陷）。
后果：**任何人读 registry 都会拿到过时的 005 结论**。建议由编排层同步补 note。

### 5.4 已落库（2026-09-16 23:5x，接手方执行）

`d4ade87` `feat(IRM-005): 落地 V01 尖刺工具链——预注册 oracle 判据、标定/跨排版分列、fault injection`
**26 文件 / +8629 / -8**，按上面 A+B+C 一个原子单元提交（排除 `.workbuddy/run-logs/**`）。

落库前门禁（**同窗口 23:46–23:57**）：

| 项 | 结果 |
|---|---|
| JVM 单测（app 101 + domain 46 + text-processing 26 + fixtures 5） | **178 / 0 失败 / 0 错误** |
| `:app:lintDebug --rerun-tasks` | 41 issues / **0 Error** / 0 Fatal，报告 mtime 23:57 ✓ |
| `assembleDebug` | 通过 |
| `testReleaseUnitTest` | **未复跑（XML 仍 09-15 23:50，35 项）→ 不得引用** |

---

## 6. 沉淀位置索引（别重复写）

| 内容 | 位置 |
|---|---|
| 完整技术报告（含 §9.2 改造、§9.2.4 注入推导、§12.1.1 AVD 复跑） | `docs/spikes/IRM-005-v01-report.md` |
| 本轮踩坑流水账（坑三 ~ 坑六） | `_shared/lessons-log.md`（2026-09-16 下午续段） |
| 可迁移通则：fault injection 注入点 / fixture 物理约束 / 阈值取舍 | `_shared/reusable-knowledge.md` §（三） |
| 本轮工作日志与 A/B 数据 | `.workbuddy/memory/2026-09-16.md`（14:20–14:40 段） |
| 长期项目要点 | `.workbuddy/memory/MEMORY.md`（IRM-005 条目 ⑥） |
| AVD 原始日志 | `.workbuddy/run-logs/avd-v01-hardened-round{1,2}-{instrument,logcat}.txt` |

---

## 7. 未完成事项（**别被"178 全绿"掩盖**）

### 7.1 产品侧真实问题：**一个都没解决**

本轮**只动判定口径与报告口径**，产品代码一行未动。以下两条**依然存在**：

1. **装饰包围盒重叠**（`column-count=1` 失败在 `s023/s025→s026`，`=2` 在 `s015/s017→s018`，
   **数量恒 2/32**）。
   ✅ **2026-09-17 已补上几何证据，且已真机复测**（报告 §9.3，`Irm005Geometry` + `Irm005GeometryProbeTest`）：
   - AVD 横屏：`s026` 跨两行 → bbox 膨胀成 `x=145.8..682.7 / y=50.5..93.7`（宽 537px）。
   - **真机 `2dc04571` 横屏 `col=2`**：`s018` 跨两行 → `x=608.9..1079.0`（宽 470.1px，`≈两行`高 42.9px），
     盖住 `s015/s016/s017`；实测 `s015/s017→s018`。
   - **真机竖屏 `col=1`**：`s026` 跨两行 → `x=65.6..631.7`（宽 566.1px，高 42.8px），
     盖住 `s023/s024/s025`；实测 `s023/s025→s026`。
   - AVD 竖屏 `col=1`：**零重叠**，与 AVD 96/96 自洽（通道没有瞎报）。
   **真因收敛为：装饰跨行 ⇒ bbox 膨胀 ⇒ 覆盖邻居中心；哪些词跨行由"行宽导致的断行位置"决定。**
   ⚠️ **`column-count` 不是因果量**：AVD 竖屏与真机竖屏同为 `col=1`，结果却是 0 与 3。
   ⚠️ **几何预测是保守上界，不是点击结果预测器**：几何预测 3 条、实测真误中 2 条，
   多出的恒为"三个连续词里的中间那条"（横屏 `s016`、竖屏 `s024`），且 `caret` 独立确认也落在自己身上
   （`s024 → caret o=29`，在 `s024` 的 `char=25-35` 内）；横屏 round1/round2 两次一致。
   ⇒ **"union bbox 覆盖中心 ⇒ DOM 序最大者胜"有反例，命中模型不完整**（报告 §9.3.4 / §11-7）。
   → 仍需 §11-6 裁决（已收敛为"生产侧是否允许一个装饰跨行"的 A/B 二选一）。
2. **跨块假词仍误匹配 4/4**。在 AVD、真机横屏、真机竖屏**三种条件下全部复现** ——
   本报告**唯一的"设备无关稳定缺陷"**。→ 需 §11-1 裁决。

### 7.2 待 GPT 裁决项（报告 §11，**共 7 项**；原 6 项**一项未动**，第 7 项为本轮新增）

1. 跨块拼接词的**拒绝责任与表达方式**（最需要裁决）。
2. canonical anchor → 正文实际字符区间的**映射接口归属**（I03 落地）。
3. 生产侧命中消歧多候选时的**失败语义**（`AMBIGUOUS → 显式失败` 还是取最近字形中心）。
4. **支持域是否收窄到"块内词"**（需产品侧显式决策）。
5. 本轮判定实现的**代码落位**。
6. **【真机新增，最需要裁决】装饰包围盒重叠是否算"生产侧必须解决的问题"**
   —— 与 §7.1-1 是同一件事的裁决入口。**已收敛为 A/B 二选一**：
   A「允许一个装饰跨行」⇒ 014 必须做字符级 rect 逐个求交消歧，且**前置依赖 §11-7**；
   B「不允许」⇒ 013 生成期逐行切分，大 box 从根上消失，但引入"一词多装饰"的身份问题。
7. **【2026-09-17 新增】Readium 命中规则存在反例**（§9.3.4 有逐条对照表）。
   ⇒ **013/014 的消歧设计不得建立在现有 union-bbox 模型上**；
   同时它是 §11-3 的新实证（多重覆盖比实际误中更频繁 → 支持"取最近字形中心"而非"显式失败"）。

### 7.3 其它已知缺口（本轮未碰）

- **真机未达标**：横屏 **84/96**、竖屏 **94/96**（均 < AVD 的 96/96）。
  **不得把 AVD 的 96/96 当真机证据**；真机 `page` 恒为 `0/1`，
  "`pageCount` 变化证明真的重排"这条正向证据在真机**缺失**。
- **A5（链接不破坏）无有效证据、A7（内存增量）未测** —— IRM-014 开工前补，需设备。
- **V02 / V03 全部未做**（可见性、生命周期与旧实例拒绝、长章端到端时延等）。
- **计数勘误已留痕**：`Irm005OracleTallyTest` 是 **20 项**（14 → +5 → +1），
  日志里早前误写为"21"，已在报告与记忆中改正（XML `tests="20"` 实证）。

---

## 8. 接手后的建议动作（按优先级）

1. **先读**：本文件 → `_shared/iron-rules.md` → `_shared/two-group-collaboration.md`
   → `_shared/device-guide.md` → `workorders/registry.json`。
2. ~~确认三个 untracked 文件的提交归属~~ —— **已于 `d4ade87` 完成**（见 §5.4）。
   剩余待办只剩 §5.3 的 **registry `IRM-005.note` 补写**（编排层独占，Agent 不得改）。
3. **若继续做 005 工具链**：下一个最有价值的是把**几何测量**补上
   （§7.1-1 的装饰包围盒重叠至今只有"观察结论"、无独立几何证据），
   这需要一条**不依赖"点是否落在目标字符上"**的独立测量通道。
4. **若转做 IRM-013**：005 的两条硬约束**必须带过去** ——
   ① 词级命中消歧用事件 `point` + 词自身**字符级 rect 求交**，不得依赖装饰 rect；
   ② 块边界 = 硬词边界（ADR-0009 已拍板，**沿用即可，不要重新讨论**）。
5. **复跑任何东西之前**：先读 §4.2 的取数铁律，否则大概率产出假绿。
