# IRM-005 Evidence Pack — 验证证据独立整理

日期：2026-09-16。角色：验证证据整理代理；最终裁决由主审作出。判据为已冻结的 `l1-audit-baseline-v1.md`。本轮仅静态读文件、解析历史日志/XML 和核对 Git，**没有执行构建、单测、设备测试或人工 UX**。

## 1. 来源与版本边界

- 本轮读取 HEAD：`8943de0446bf7738cef78ffc412166b080b94442`。
- 初始 spike 提交：`43b80a7f1ca0db9e833b12718f69295e3f6ff424`，2026-09-14 07:57:08 +08:00；时序修复提交：`644766f6c2cf3fc0f78f4d67d6960294541d210a`，08:31:44；结案文档提交：`5bc97414d9ecf797d651c4bacd9cc76b66a96cfc`，08:31:53。
- 修复提交到当前 HEAD 的 `app/src/debug/java/com/irm/irm/spike`、`app/src/androidTest/java/com/irm/irm/spike`、`app/src/debug/assets/irm005` 无 diff；本轮这些路径也无未提交改动。因此以下代码事实可与修复后实现对照。
- 历史原始文件确实存在且已纳入 Git：`.workbuddy/run-logs/run1-report.txt`、`run2-report.txt`，不是只剩报告声称。运行日志没有记录源码 SHA / APK hash，不能把其版本绑定提升为严格可验证的构建来源。
- `run1-script.log:8–9` 记录 APK mtime 为 2026-09-14 08:21:53 / 08:22:02，`:17–18` 为安装 Success；`:55` 为 Time: 145.319、`:57` 为 OK (13 tests)。`run2-script.log:55,57` 为 Time: 144.784 / OK (13 tests)。日志设备序列号见两份 script 的 `:5`，型号/API 见两份 report 的 `:5`：M2105K81AC / elish / Android 13 / API 33。
- 第一轮 report 结果时间为 09-14 08:22:50–08:24:39，第二轮为 08:26:12–08:28:00；文件 mtime 分别 2026-09-14 08:24:42 / 08:28:03 +08:00。时间、安装记录和后续提交形成历史关联，但缺 APK hash 与当次源码清单。

## 2. 日志事实：逐项复核

下表由两份原始 report 的 per-book 行直接读取，百分比用 exact / expected 重算；两份文件相同行号对应同一指标。不要把书、risk 和 overall 重复相加。

| 组 | run1 | run2 | 原始位置（两份 report） |
|---|---:|---:|---|
| epub2 baseline | 20 / 20 | 20 / 20 | `:121` |
| epub3 baseline | 34 / 34 | 34 / 34 | `:92` |
| complex-markup baseline | 10 / 10 | 10 / 10 | `:150` |
| baseline 合计（本轮算术） | 64 / 64 = 100% | 同左 | 上述三行求和 |
| high-risk 主分母 | 30 / 32 = 93.75% | 同左 | `:33` |
| 全部主分母（本轮算术） | 94 / 96 = 97.9167% | 同左 | baseline + high-risk，不含反向控制 |
| 反向控制 | falseMatched 4 / 4，correctRejections 0 | 同左 | `:42`，s033–s036 |

主分母的 notProbed / noEvent 均为 0；每书 duplicates=[] 见 `:32,91,120,149`。high-risk mismatchDetail 为 `s015->s018, s017->s018`（`:29`）。分类行 `:34–41`：inlineTagSplit 6/6、nbspInsideWord 4/4、nbspAroundWord 4/4、softHyphen 2/4、apostrophe 4/4、hyphenCompound 4/4、repeatInParagraph 6/6。失败事实有原始日志支撑；日志本身不能单独证明失败机制必然是 rect 重叠，机制仍需读实现/Range 几何或追加实验。

本轮去除日志时间/PID 前缀后比较每轮 18 行（4 per-book + 10 per-risk + 4 expectedToFail），差异数为 0。**这证明这些汇总输出可重复，不证明 oracle 独立、不证明每次手势轨迹都相同，也不是两组独立实现的交叉验证。**

| 能力 | 原始日志事实 | Tests prove | Tests do NOT prove |
|---|---|---|---|
| A1 输入→装饰回调 | 两轮上述计数；complex 标定残差 mean=15.67 / max=18.83 CSS px（run1 `:140`） | 指定设备/fixture/布局上真实输入系统触摸后可回传 decoration id；确实捕获两次主分母错 id 与四项控制失败 | 独立正文 occurrence 命中率、正确句子/offset/上下文；所有 EPUB 的 ≥98% |
| A2 批量桥接 | 两轮各 6 个资源窗口，单批 sizes=[26],[10],[24],[10],[20],[10]，见 `:14,21,73,80,109,138` | 安装 observer 后可收到批次，装饰条数与批条数在此样本相等 | 真实翻页/dwell/后台边界；ratio 对正文词几何的正确性；被动 encounter 已可用 |
| A3 重排 | `:49–53`：字体 1.5，locatedCount 10→10；locator 均 position=1、progression=0、text 空 | 字号设置前后仍有 10 个装饰，资源 locator 未变 | 同一正文目标 ≤1 段落恢复；旋转、非起始页、跨章往返的稳定 identity |
| A4 布局 | 六资源 before/after JSON 在 `:9/13,16/20,68/72,75/79,104/108,133/137`，尺寸/textLength 相同，仅 decorationCount 变化 | 这些粗粒度 DOM 尺寸与文本长度无变化 | 逐页截图一致、行数/行高一致、字形遮挡、阅读 UX 无破坏 |
| A5 链接 | `:54–58`：injected=true、jump 2→2、tap 0→0、locatorChanged=false | 注入动作有记录 | 链接已跳转正确；外链、内链功能无破坏 |
| A6 选择 | `:59–60`：长按后 selection 非空，highlight=Marginalia | 一处长按选择可用 | 复制已成功，全部选择/翻页手势无冲突，人工低打扰体验 |
| A7 计时 | padded50 第一轮 19/36/24/19ms；第二轮 20/30/39/18ms，见各报告 `:25,84,113,142` | 对当前实现同步 applyDecorations 调用时间有数字 | 50 个独立词的端到端稳定渲染时延、内存、长章节、最低设备预算 |
| A8 重复性 | 18 行计数比较零差异 | 相同 harness 两次结果一致 | 消除共同 oracle 偏差、跨 ROM/设备稳定性 |

## 3. 代码事实：真实触摸与 oracle 的精确边界

1. `Irm005AcceptanceTest.kt:182` 调 `host.injectTap`；`:503–518` 用 UiAutomation 注入 SOURCE_TOUCHSCREEN 的 ACTION_DOWN / ACTION_UP。这条验收路径不是 JS `activateDecoration`/直接回调。`SpikeActivity.kt:412–416` 分开记录 intendedTapId 和来自 `event.decoration.id` 的 actualId。
2. 但动作目标来自被测装饰：测试 `:162–175` 读取 acc.rects，按 word.id 找装饰 rect 后点击中心。`irm005-visibility.js:178–193` 对 `[data-irm-id]` 元素调用 getBoundingClientRect；不是独立正文字符 Range。
3. 命中后测试 `:202–206` 只比较 callback id 与 word.id，没有实际正文 Range、surface、句子、offset 或 occurrence 序号的交叉断言。坐标残差 `:195–200` 比较 click 与同一装饰中心；不能证明装饰被放在正确正文出现位置。如果装饰自己错位但仍回传自己的 id，此 harness 可能通过。这是证据盲区，不是已复现该错误的断言。
4. `Irm005TruthPins.kt:44–56` 只校验 JSON hash/条数；`Irm005AccountingTest.kt:81,99` 对副本一致及 pins 漂移进行检查。pins 防错表，不能认证屏幕 Range 正确。基线 JSON `:141` 自述 64 条只覆盖简单词、没有跨 inline 词，三本书渲染字符数极小；将其 100% 泛化到全部正文是不成立的。
5. `Irm005AcceptanceTest.kt:88,90,240,248` 的断言守启动、session 与导航；A1–A7 的结果主要记日志（`:216–220,252–307`），未自动 assert ≥98% 或链接成功。这作为报告式 spike 可以接受，**OK (13 tests) 仅代表这些有限断言通过，不能替代人工验收裁决**。
6. `Irm005Acceptance.kt:124–130` 只计 nav.applyDecorations 调用；稳定等待在测试 `:143` 的另一步。`:137–157` 的 50 条负载通过重复已有 locator、增加 id 补齐，未代表 50 处独立文本目标。

## 4. 分母、漏项与记账测试

- `Irm005TapTally.kt:73–106,126` 保留 denominatorExpected；accuracy() 用 exact/probed，NOT_PROBED 不进 probed。主审采用 exact/expected 才满足派单固定分母；本轮历史主分母无 NOT_PROBED，因此这次不影响已报数字。
- 测试 `:107–135,171–193` 将 href/导航/视口/标定/无 click 的缺项逐条记 NOT_PROBED；`:204` 有 click 但没有回调记 NO_EVENT。NO_EVENT 进失败分母；必须保留两种失败来源，不能用缩小的 probed 给 GO。
- `Irm005TapTally.kt:51–57` 重复记录保留首条、另记 duplicates；`:180–190` 反向控制 EXACT 算 falseMatched、NOT_PROBED 单列，其他（包括 MISMATCH）算 correctRejections。后者只能说明没有命中该控制 id，不能自动证明“干净拒绝、未误触别处”。现有两轮四项全为 EXACT，故这一潜在计账宽松不改变本次四项失败结论。
- `Irm005TapTallyTest.kt` 8 个测试覆盖首条保留、空分母、漏测、NO_EVENT、反向控制、分组；`Irm005AccountingTest.kt` 13 个测试覆盖真值表/副本/pins、href、locate/tap/batch 统计与 JS 值归一化。这些证明人工构造输入下的计账契约，不能证明 WebView 定位/手势正确。

## 5. 历史构建、XML 与 lint

| 文件 | 真实文件内容/时间 | 适用范围 |
|---|---|---|
| `app/build/test-results/testDebugUnitTest/TEST-com.irm.irm.spike.Irm005AccountingTest.xml` | tests=13 / failures=0 / errors=0 / skipped=0；mtime 2026-09-16 02:04:21.335 +08:00；XML timestamp=2026-09-15T18:04:19 | 后续已有 JVM 产物，本轮未跑；不是 09-14 真机窗口 |
| 同目录 `TEST-com.irm.irm.spike.Irm005TapTallyTest.xml` | tests=8 / failures=0 / errors=0 / skipped=0；mtime 02:04:21.417 +08:00；同 XML timestamp | 同上。两类合计 21，不能据此确认派单旧称“24 个”的组成 |
| `app/build/outputs/androidTest-results/connected/debug/TEST-IrmApi35(AVD) - 15-_app-.xml:2,31–35` | 总 28 tests / 0 failures/errors/skipped；含 005 的 5 项；timestamp=2026-09-15T16:53:32 | 文件标识 AVD；不能充当 005 必须真机的替代证据 |
| `app/build/reports/lint-results-debug.xml` | mtime 2026-09-16 02:06:31 +08:00；XML 解析 0 Error、40 Warning | 当前留存历史产物；无本轮退出码或同源码构建绑定，不声称本轮 lint 通过 |
| `.workbuddy/run-logs/jvm-test-2026-09-14.txt:100,328` | compileReleaseUnitTestKotlin FAILED / BUILD FAILED | 历史失败应保留，不能只选绿色日志 |
| `.workbuddy/run-logs/jvm-test-gate-2026-09-14.txt:71–72` | BUILD SUCCESSFUL，38 actionable tasks: 38 up-to-date | 增量完成日志，不证明 24 个测试同轮重跑 |

## 6. 团队声称与可追溯差异

- registry 当前权威状态为 DONE / CONDITIONAL GO；`docs/spikes/IRM-005.md:27` 仍写 IN_PROGRESS，属于正文过期，不以其覆盖 registry。
- 派单 `:100,109–111,165–168` 规定 A1 ≥98%，明确基线 N=64 / 合成 N=32，A1 或 A2 FAIL → NO-GO。`:244–254` 坦诚承认合成不达标和严格 NO-GO，但采用宽松 CONDITIONAL GO。本轮限定材料中没有找到独立产品批准修改既定合成分母门槛的原始决策记录；不能把压力样本事后降级当作已获授权的产品决定。规格 `:1272` 允许有条件 GO 的类别，不自动证明本次条件满足。
- A3 报告也承认 text 空、progression=0 无法支持段落精度（派单 `:283–284`）。A5 / 内存缺测已明确记录（`:212,214,268`），不应误报开发方掩盖；但这些缺口仍不能算获证能力。
- 派单 A2 `:209` 列 5 个 sizes，原始有 6 个，漏掉 epub3 chapter2 的 [10]；A7 `:214` 19–36ms 只覆盖首轮，二轮为 18–39ms。属于报告精度修正，不改变主缺口。
- ADR-0009 对跨块词边界作后续规范性决策，不能追溯证明 005 渲染点击链已经修复；其 `:13` “当作被读过的词计入证据”的叙述也不能替代真实事件落库证据。

## 7. EVIDENCE GAP 与最小补查

| 缺口 | 最小有裁决力补查 |
|---|---|
| 独立 occurrence oracle | 对普通/重复词/soft-hyphen/跨 inline/跨 block 少量样本，动作前独立标正文字符 Range 与上下文；真实触摸该 Range，比对实际回传目标，保留所有失败与固定分母，两轮 |
| 错误目标与手势负例 | 同套实验加入空白、翻页、取消、链接；错误/歧义必须拒绝或显式降级，不能静默落另一词 |
| 可见性可消费性 | 独立正文几何及前台时间 oracle；注入预加载、快翻、后台与旧实例迟到，确认不产生合格 encounter；当前批量日志不能替代 |
| A3 稳定恢复 | 非起始位置同一正文目标，字号、旋转、切章往返，对照独立文本引用；仅 locator 无变化不够 |
| A4/A5/A6 与人工 UX | 一轮留存自然阅读/选中复制/内外链/翻页取消记录，补精确跳转目标和必要截图；限定材料内未发现逐页视觉对照或人工 UX 原始记录 |
| 性能 | 50 处不同词和代表性长章，计到稳定可交互，补内存增量；明确最低设备和预算 |
| 版本链 | 同次保存源码 revision、工作树差异、APK hash、设备/fixture/oracle 版本与原始结果，避免只靠文件时间关联 |
| 验收口径授权 | 若缩小支持域，先形成明确能力范围与产品决策，再按新门槛验证；保留旧失败，不能仅重写报告 |

以上 gaps 不要求 005 实现整个生产系统；它们限定当前证据能支持的结论。可继续评价装饰/桥接技术路线的探索价值，但本报告不授予整个词交互或被动 encounter 的 GO。

【做了】核查 005 原始两轮、测试链、计账与版本关联，按代码事实/日志事实/团队声称分开整理。

【证据】两轮 per-book/per-risk/反向控制 18 行比较差异 0；基线 64/64、合成 30/32、falseMatched 4/4；历史真实输入链可追溯到 UiAutomation，oracle 只覆盖装饰 id。

【未解决】第 7 节；本轮没有构建或设备执行。

【需编排层决策】由主审按冻结基准裁决支持域与门禁；建议共享经验记录“输入真实、回调来源真实、oracle 独立是三件分别需要证据的事”，本代理未修改共享文件。
