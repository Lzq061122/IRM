# IRM-005 EVIDENCE PACK — 代码与契约事实

采集日期：2026-09-16。根目录：`E:\IRM`。角色：独立代码事实整理（QA），不作最终架构裁决。

## 分区、版本与验证边界

| 区域 | 权限 / 本轮动作 |
|---|---|
| `docs/qa/IRM-005/evidence-contract.md` | 本代理独占写入 |
| 005 debug spike、对应 androidTest、必要 domain DTO/port | 只读核查 |
| 生产代码、构建文件、registry、共享知识、其他 QA 文档 | 不修改 |

- HEAD：`8943de0446bf7738cef78ffc412166b080b94442`。
- spike 相关路径最后提交：`644766f6c2cf3fc0f78f4d67d6960294541d210a`，2026-09-14T08:31:44+08:00，`fix(IRM-005): 修复 navigator 挂载与装饰监听时序，堵住测试脚本三处假信号`。
- `ReaderGateway.kt` / `Observations.kt` 最后提交：`e7eb6e19d34bbbe58b87798b38105046ee38a4c6`；这些是已有 domain 契约，不是本轮 spike 新增。
- 核查范围对 HEAD 的 `git diff --exit-code` 无输出且退出 0。工作树原有未跟踪诊断、日志与 `docs/qa/IRM-005/`；未覆盖。
- 已读 AGENTS、iron-rules、two-group-collaboration、reusable-knowledge、team-bootstrap、registry 的 005。按“独立期望、信号可归因、真实数据不小于声称”整理。
- **未执行构建、lint、JVM 测试、JS 测试、设备测试；未操作设备；没有新运行的通过数字。** 本报告中的反例为静态推导，不能当作真机复现。旧运行数据由另一证据整理任务核对。
- 以下 `路径:行号` 均相对 `E:\IRM`，对应上述 HEAD。代码事实、文档声称、未知明确分开。

## 可直接支持主审的事实

### C1 — spike 与正式事件边界

**代码事实：** spike 位于 `app/src/debug/java/com/irm/irm/spike/` 与 debug assets；Activity 仅在 `app/src/debug/AndroidManifest.xml:14–22` 声明。点击链最终写 `SpikeRuntime.probe.recordTap`（`SpikeActivity.kt:411–424`），可见链最终写 `Irm005ProbeState` 内存数组（`Irm005VisibilityBridge.kt:20–25`、`Irm005ProbeState.kt:26–30,59–66`）。限定 spike 源码搜索 `EventRecorder|ENCOUNTER|recordEvent|learning_events|Room|com.irm.domain` 无命中；未发现从 spike 写真实学习事件的调用链。

**已有契约：** `ReaderGateway.kt:10–25` 明确 Flow 是观察而非学习事件，reader 不写 Room；由用例决定 encounter。`Observations.kt:8–10` 重申语义分离。

**文档声称与范围：** 规格 `IRM Implementation Specification v0.1.md:949` 将正式架构、数据库排除出 005；`:1072` 明言“spike 代码不可直接成为生产边界”。因此 spike 缺少生产设施本身不能自动推导为“生产事件已被污染”。

### C2 — 已落地手势链及其输出

**代码事实：** 真值表指定词 → `Irm005Decorations.plan` → `Decoration(id=word.id, Locator.Text(before/highlight/after), IrmWordStyle)`（`Irm005Words.kt:48–88`）→ 空 stylesheet、透明 span、BOUNDS/WRAP 模板（`Irm005Instrument.kt:41–55`）→ `applyDecorations` → Readium 的 `onDecorationActivated` → 记录 `intendedId/actualId/group`，返回 `true` 消费点击（`SpikeActivity.kt:408–424`）。event 的 point/rect 只写日志，未用于字符级求交。普通 `onTap` 仅计数并返回 false（`:331–334`）；外链和 jump 回调仅记录日志/计数（`:310–324`）。

**文档声称：** Readium 内部按 decoration rect 做命中测试的说明见 `Irm005Instrument.kt:9–18` 与 `docs/spikes/IRM-005.md:228–230`；本代理未重新反编译依赖，因此内部算法描述不是本轮独立确认事实。依赖 catalog 确实锁 `readium = "3.0.0"`（`gradle/libs.versions.toml:21`）。

**范围限度：** 005 实际 tap 记录只输出 fixture id，不输出正式 `WordTap(surface, lemma, sentence, locator)`；这些业务字段在 fixture/plan 可查，不等于已通过点击结果独立验证。正式 DTO 在 `core/domain/src/main/kotlin/com/irm/domain/model/Observations.kt:34–47`。

### C3 — 稳定身份、重复词与“所选具体 occurrence”

**代码事实：** `Irm005Words.kt:72–86` 的定位只将 before/highlight/after 放入 Readium locator；`ordinalInHref` 仅放 extras，不参与 resolver；`ExpectedWords.kt:26–38` 没有块/字符偏移字段。href resolver 按精确、去前导斜杠、带 `/` 后缀依次 first-match（`Irm005Words.kt:31–35`），失败进入 unresolved 列表（`:57–70`）。无 ambiguity typed result、无“实际解析 DOM 字符区间等于目标 occurrence”校验。

**关键证据覆盖限制：** `Irm005AcceptanceTest.kt:162–180` 从 `acc.rects()` 返回的 decoration 自身 rect 按 word.id 选择点并登记 intendedId；`:202–206` 用回传 id 是否相等判 exact。rect 数据来自 `[data-irm-id]` 的 `getBoundingClientRect`（`irm005-visibility.js:177–193`）。该测试验证“装饰当前位置的点击能否回传该装饰 id”，没有独立取得真值词本体的字符 Range，再验证装饰是否落到正确的一次出现。`Irm005ProbeState.kt:106–114` 的 located 也只看 id 在 DOM 集合中。

**静态反例推导，未运行：** 若某词因相同上下文被 Readium 解析到同资源另一处，但 decoration id 保持原值，测试会点击那处错误 decoration 自身中心；若返回同 id，`:205` 仍记 exact。故 existing exact 不单独证明 occurrence 位置正确。不同 fixture id、相同 href/before/highlight/after/不同 ordinal 会产生相同定位输入；代码没使用 ordinal 消歧。是否在真实语料发生、如何降级，仍需独立目标 Range 实驗。

**正式身份代码事实：** `core/domain/.../model/Occurrence.kt:53–68` 使用 contentHash + href + textStart + lemma 派生 occurrence id；`Hashes.kt:24–34` 的 locator hash 只含 href/text before/highlight/after，不含 progression。两者不是同一键。`Locator.kt:29–43` 的恢复位置仍声明依赖 href + text context。spike 不接收 `TextOccurrence`，因此它没有证明这两种坐标之间的端到端映射。

**已有声明边界：** `docs/adr/ADR-0009-block-level-word-boundary.md:44–48` 明确 ChapterAnchor 到 Readium Locator 属于后续 reader 适配层，未声称已实现。本报告只引用该边界，不审核 009 实现。

### C4 — 重排证据对应什么

**代码事实：** A3 在 `Irm005AcceptanceTest.kt:252–265` 应用装饰、保存 current locator 字符串与装饰数量、修改字号、等待，再记录 locator 字符串与数量。没有逐 occurrence 的字符位置比对；该片段未调用旋转，也未对“误差 ≤1 段落”作断言。`Irm005Acceptance.kt:265–273` 字符串包含 href、position、progression、totalProgression、fragments、前 40 字 highlight。

**已有声称中的保留：** `docs/spikes/IRM-005.md:210,283` 已注明 A3 证据偏弱，progression=0、text 为空不能支撑段落精度。不能将该段日志提升为重排后同 occurrence identity 已证。

### C5 — visibility 是 IO 批量输入，不是完整当前集合

**代码事实：** JS `elements()` 枚举 instrument 的 `[data-irm-id]`（`irm005-visibility.js:55–57`）；`install` 注册 IntersectionObserver（`:137–155`）；实际 batch item 来源为 IO entries，仅 `isIntersecting=true` 才 schedule（`:106–119`），150 ms 合并（`:22–23,96–103`）。因此批量 payload **不是直接把所有 DOM 元素无条件当可见**。

但它是“正向相交通知的窗口聚合”：threshold 只有 `[0]`（`:146–150`），不输出 exit，不提供 50% 跨阈值通知，不测连续 dwell；pending 数组不按 id 去重（`:96–103`）。`locatedIds()` 才是 DOM 全量枚举（`:165–175`），不能与 visibility 等同。A2 测试只在安装后统计窗口内批次数与条数（`Irm005AcceptanceTest.kt:151–158`），未判每项来自当前 resource，也未证明任一时刻完整当前可见集合。

**正式契约：** `ReaderGateway.kt:20–21` 名称为批量可视观测，但签名是 `Flow<VisibilityObservation>`，每个 DTO 含单 occurrenceId；没有完整集合/快照承诺。`Observations.kt:19–25` 已承诺 ratio、连续 dwellMillis、observedAt、viewportStable（默认 true）。本轮在 app/src/main 与 core/domain/src/main 搜索该接口/DTO，只有 domain 声明，无生产实现或消费链。这些字段如何由 spike 观测可靠得到仍未知。

### C6 — JS/native 生命周期、时间与信任边界

**代码事实：** 注册接口的 lambda 丢弃 Readium 传入的 Link，所有资源返回同一 `SpikeRuntime.bridge`（`SpikeActivity.kt:352–356`）。page changed/loaded 信号只服务导航等待（`:338–348`）。导航辅助可核对 currentLocator href（`Irm005Acceptance.kt:104–111`），但这个核对没有用于 batch admission。

`VisibleBatch` 仅有 version、可空 href/timestamp、items（`Irm005VisibilityPayload.kt:29–35`）。其注释声称“判定以 Kotlin 侧为准”，实际 `parse:44–58` 只解析后存入 probe，无 native resource、允许 id、版本白名单、ratio 范围、大小上限、序号或 session 校验。unknown version 被保留，缺 version 默认 1；缺 ratio 为 null。JS `t` 优先用 `performance.now()`、否则 Date.now（`irm005-visibility.js:45–48`），不是已统一的 domain epoch 时间。

JS `uninstall()` 会 disconnect observer、清 timer、丢 pending（`:125–135`），并由同一脚本实例的 `install()` 先调用（`:137–138`）。但每次 `injectScript` 都重新执行 IIFE（`Irm005Acceptance.kt:80–83`），没有先调用上一实例 uninstall；没有 guard 复用旧实例。Activity 可见生命周期只观察到 onCreate reset 和 onDestroy close（`SpikeActivity.kt:145–163`），没有 onPause/onStop 的观测取消处理。是否发生旧 observer 残留/资源晚回调需要运行证明；这里只说明代码没有跨实例 generation fence。

**已知生产化前置，而非已证安全事故：** 规格 `:1072–1081` 已明确 014 负责不可信输入、payload 大小、resource lifecycle 注入/清理、health/fallback；`:1102–1107` 把 50%/1.5s、session/30min、后台取消和时钟状态机测试分配给 016。`docs/spikes/IRM-005.md:256–268` 的七条交接约束自身没有 exit/dwell/session 方案。本轮未调查或实验书内脚本、frame/source policy 的利用条件，不能断言漏洞可利用或真实事件可被伪造。

### C7 — 纯度相关核查

**代码事实：** `core/domain/src/main` 与 `core/text-processing/src/main` 的 import/package 行扫描未见 `android.*`、`androidx.*`、`org.readium.*`、`com.irm.irm.*`。全文命中仅 text-processing 的说明注释（不是 import）。spike 对 Readium/Android 的依赖留在 app debug 区。正式 reader port 与 DTO 使用 domain 类型及 Flow。此结论仅为源码 import/package 静态核查，**不等同本轮 DomainPurityTest 已运行**。

## 既有 §8.5 七项交接约束（原文）

来源：`docs/spikes/IRM-005.md:256–268`。以下是既有文档要求，不代表本代理确认实现或验收完成。

1. （258–259）**词级命中消歧必须用事件自带的 `point` + 目标词自身的字符级 rect 求交**，不得依赖装饰元素 rect 的命中测试（理由：8.3(1)）。
2. （260–261）**跨块级拼接的词不得计入“读者看到的词”**。IRM-013 匹配前先由 IRM-009 拍板“词边界是否允许跨块级”；拍板前，Readium 定位成功只能当“可装饰”证据，不能当“已看过”证据。
3. （262）只支持 **reflowable + 分页模式**；fixed-layout 不在范围（沿用规格 Non-Scope）。
4. （263–264）装饰模板必须**透明、零排版影响**（A4 已证：只递增 `decorationCount`）；`IrmWordStyle` 的 Parcelable 三件套是硬要求（模板按 `style::class` 查表）。
5. （265–266）沿用 `Configuration.registerJavascriptInterface` 注入 JS，**不声明 INTERNET 权限**（`WebViewAssetLoader` 虚拟源，不开 socket）。
6. （267）**装饰监听必须在 fragment attach 之后注册**（见 8.6 的坑）。
7. （268）IRM-014 开工前先补测 A5 与 A7 内存。

**文字覆盖事实：** 第 1 项已指定目标词字符级 rect 的消歧方向；第 2 项已禁止跨块拼词，并把定位成功与看到分开。七项没有写出“如何由既定 occurrence/offset 独立解析到该次出现的字符 Range”“重复上下文无法唯一归属如何返回 unknown”“重排后重新验证同一 occurrence”。其缺失是交接契约与验证具体性的缺口，不足以据此推断团队已经选择错误实现。

**裁决边界提示：** EG-C03/EG-C05 是已有生产化责任尚未验收，不能称为当前生产缺陷。epoch/sequence/source token 可以由生产 reader adapter 内部维护并在输出 DTO 之前处理；这些信息未出现在 domain DTO 中不自动构成契约错误，也不要求强行扩充 domain DTO。需要证明的是交付给 domain 的连续时长、位置、时间与稳定性可信，方案的字段布局应留给正式设计。

## Public contract 索引（限定本次决策相关）

| 契约 | 责任 / 错误表现 | 位置 |
|---|---|---|
| `Irm005Decorations.plan(words, publication): DecorationPlan` | fixture → decorations/resolvedHrefs；资源或 base locator 无法解析列 unresolved；无具体 DOM occurrence 验证 | `Irm005Words.kt:14–20,48–94` |
| `VisibleBatchProtocol.parse(String): VisibleBatch?` | wire JSON → nullable measurement DTO；格式无效 null；非生产验证器 | `Irm005VisibilityPayload.kt:44–58` |
| `Irm005VisibilityBridge.onVisibleBatch(String)` | 窄 JS 方法，交内存 probe；异常记 note | `Irm005VisibilityBridge.kt:20–25` |
| `Irm005ProbeState.recordRawBatch / recordTap` | 同步内存证据；parse error 与 batch 分开 | `Irm005ProbeState.kt:59–79` |
| `ReaderGateway.observeVisibleOccurrences / observeWordTaps` | 正式 domain observation Flow；无 Room 写入 | `core/domain/src/main/kotlin/com/irm/domain/ports/ReaderGateway.kt:10–25` |
| `VisibilityObservation` | 单 occurrence 的 ratio/dwell/time/stability；ratio 0..1、dwell≥0 require | `core/domain/src/main/kotlin/com/irm/domain/model/Observations.kt:13–30` |
| `WordTap` | occurrence 或 lemma 至少有一项；携带 surface/context/locator/time | `core/domain/src/main/kotlin/com/irm/domain/model/Observations.kt:34–47` |

## 会改变 L1 裁决的 EVIDENCE GAP

| ID | 尚未证明什么 | 现有边界 / 建议下一证据（不作裁决） |
|---|---|---|
| EG-C01 | stable anchor / fixture 指定的一次出现确实解析到正确字符区域 | A1 从 decoration 自身坐标取点不能独立证明。补同上下文重复词、inline/soft-hyphen、多行词的人工目标 Range；分别比对目标 Range、实际 decoration、回调 identity。 |
| EG-C02 | 重排与旋转后仍为同一 occurrence，且视觉误差满足约束 | A3 仅字符串/数量日志；现有报告已承认证据弱。补非首页、有文本上下文、重复词的字号与旋转前后独立位置检查。 |
| EG-C03 | 正式连续可见时长可由可信、当前 resource 观测得到 | 生产化前置已分配 014/016；需明确 enter/ratio change/exit 或等价采样、时钟与生命周期取消、旧 generation 抑制。005 IO batch 数字不足以关闭该项。 |
| EG-C04 | point + 字符 rect 的候选解析能消除现有装饰重叠错配 | §8.5:258–259 已作为下游硬约束，但 spike 未实现此路径；需候选唯一区分、无法判定时不归属的正反例。 |
| EG-C05 | 非可信/过期 JS 不能进入正式 observation 流 | 当前只是 measurement parser；014 已要求 validation/lifecycle。需 producer/source/resource 的具体约束与拒绝/降级证据，不能用“不声明 INTERNET”替代证明。 |

## 文档不一致与应避免的推论

- `docs/adr/ADR-0009-block-level-word-boundary.md:13,17–18` 写“当作被读过的词计入证据”、将 TextOccurrence 称为读者真实看到的字形；这与本轮所见 spike 仅内存测量及 `Occurrence.kt:6–12` 的文本事实定义不一致。`:15` 将 softHyphen 根因归为跨节点拼接/词边界，而 spike 报告 `docs/spikes/IRM-005.md:228–230` 声称为装饰 rect 重叠。两处原因归属均不应当作独立事实合并使用。这里不审查或修改 009，只提醒主审别以该叙述反证“005 已写污染事件”。
- 不把 IO 支持批量解释成 50%/1.5s 已可用；不把 id exact 解释成目标 occurrence 正确；不把没有生产 adapter 解释成已采用了错误生产架构。

## 交付回报与沉淀建议

【做了】在 005 范围整理手势、identity、visibility、bridge、正式 DTO 边界与证据缺口。

【证据】静态源码读取与限定搜索；HEAD 与路径最后提交如上；本轮无构建/测试通过声称。

【未解决】EG-C01～EG-C05；旧设备数据有效性由独立证据任务整理。

【需编排层决策】主审按冻结 baseline 对照裁决。本代理不修改 registry，不宣布 GO/NO-GO。

通用经验建议（由编排层查重后决定是否写共享知识）：以被测 locator 生成的 overlay 坐标作为施测目标，再核对同 overlay id，只证明回传闭环；位置真值须来自独立字符 Range/人工坐标。未直接写共享文件以遵守独占区。
