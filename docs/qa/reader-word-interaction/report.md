# Work Order1 Reader 交互 — QA 独立复测报告（2026-09-25）

## 判定

**Work Order1 不予整体 PASS；RWI-11 继续 `[BLOCKED]`。** 词法第一切片的真实点击链、解析异常留 raw、受控失败码和事件数由 QA 独立验证；第二切片的可注入点击链在模拟器两轮通过，但生产默认路径仍未接通，并有 QA 独立判别测试复现的位置映射与句边界缺陷。occurrence 仍无生产路径。六个含内部撇号的真实点击在修复版上经 QA 原样本两轮复测通过，[QA-001](defects.md) 已由 QA 关闭。长正文切章与同章横向翻页动作已证明生效并保持零 lookup；纵向划动无位置变化，滚动保持未覆盖。`UserWordState` 投影不进入本次验收。

本次 QA 以 `workorders/registry.json` 为派单状态权威，按 `AGENTS.md`、`_shared/iron-rules.md`、`two-group-collaboration.md`、`device-guide.md`、`reusable-knowledge.md`、`team-bootstrap.md` 和 `arbitration.md` 执行。DEV 的自测结果没有计入以下 QA 统计。

## RWI-11 第二切片独立复核（2026-09-25 12:24 UTC）

| 范围 | DEV 报告 / 自测 | QA 独立证据与判定 |
|---|---|---|
| 默认生产接线 | DEV 交接已承认 `positionResolverOverride` 默认 null，待注入 Publication provider | 源码 `ReaderActivity.kt:255,282` 将默认 null 直接传给 store；`ReaderLookupStore.kt` 的默认位置解析器亦为 null。**生产默认点击不调用 `DefaultWordPositionResolver`**，仍 `[BLOCKED]` |
| DEV 定位单测条数 | 回报称 `WordPositionResolverTest` 9 例 | QA 单独重跑该类 `BUILD SUCCESSFUL`；XML `<testsuite tests="8" failures="0" errors="0" skipped="0">`，快照 `test-fixtures/reader-word-interaction/arbitration/position-dev-count.xml`，源码也只有 8 个 `@Test`；9 例口径未获 XML 支持 |
| 注入入口与 raw | DEV 报 `LexicalFailure OK (11)` 两轮、自测 `SelfCheck OK (10)` 两轮 | QA 在真实 Reader 屏幕点击 `rush`、相同 `ReaderLookupStore` 落库链路注入 5 类位置 fake；每例相对基线恰好 1 条 raw，LOCATOR/SENTENCE/异常阶段码、空派生 ID、异常文字不落 payload、词法失败短路均通过。Android 35 **模拟器**两轮原文分别 `Time: 6.089 / OK (5 tests)` 与 `Time: 6.145 / OK (5 tests)`；日志 `test-fixtures/reader-word-interaction/arbitration/qa-position-run-1.txt`、`qa-position-run-2.txt`。这是注入边界验证，不是生产默认解析成功验收 |
| 真实 ChapterText 定位 | DEV 用两段纯 `p` 块验证 `p[2]`，并称可取真实章节文本 | QA 自写 `position-mapping.xhtml` 同时含 `h1/p/div/p` 和多空格；`WordPositionMappingQaTest` 6 例均失败（XML timestamp `2026-09-25T12:24:43`，errors/skipped=0），其中四例明确复现混排/层级序号或空白折叠破坏映射。详见 QA-002 |
| 句子边界 | DEV 报真实句切分 | QA 手算 `Go!Next` 的 `[0,3)`、`[3,7)`，实际 `StatementLocator.locate(...,3)` 返回 `(0,3)`；QA-003 |
| href 缺资源 | DEV 称“href 取不到文本”为真实失败环节 | `chapterTexts.chapterText()==null` 实际返回 `Unresolved`，store 记无失败阶段；QA 预期 `Failed(LOCATOR)` 反例失败。DEV 文档与运行语义冲突，按仲裁“确已尝试而失败时原因码非空”回流；QA-004，待编排层确认合同解释 |

QA 新增 JVM 用例运行命令为 `scripts/gradle-windows.ps1 :app:testDebugUnitTest --tests com.irm.irm.feature.reader.qa.WordPositionMappingQaTest --console=plain`，原文 `6 tests completed, 6 failed / BUILD FAILED`。失败是 QA 预注册期望与当前实现不符，**不是通过门禁**。原始 XML 快照为 `test-fixtures/reader-word-interaction/arbitration/position-mapping-qa.xml`（Gradle 后续按单类重跑会清理上一次 XML）。输入和人工预期在 `testplan.md` 的 RWI-P01–P05；生产源码与 DEV 自测未由 QA 修改。

设备门禁：本地与已安装 app APK SHA-256 均为 `4F19786D56E732A32721D11D0F766F3F179A2CAB2228422DC7413CF2B9003450`；test APK 均为 `799495BD20A68334F0C78641969ECC4BE50EB967545803E6D4D4390577A49AD9`，两次安装均 `Success`，`mWakefulness=Awake`、API 35。`adb devices -l` 只有 `emulator-5554`；**没有在线真实设备，本轮不能给真机验收结论**。前轮的纵向滚动未生效正控仍未覆盖；本轮没有声称它通过。旧版真实 v2 payload 仍缺可追溯输入，不关历史兼容缺口。

## 修复版独立复测（最新结论）

被测 app APK SHA-256 为 `126A738332FCF893C6EA7BFDE6589DAD295517A523FFD365D29BC2D9A03C628A`（UTC 08:45:54）；QA test APK 为 `1F3B32C798A12AE172894ABD52E20A92DC5BDF13A11EB132D103540CC5E37072`（UTC 08:57:49）。`scripts/gradle-windows.ps1 :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` 返回 `BUILD SUCCESSFUL in 1s`、71 项均 up-to-date，两个 APK 安装均为 `Success`。设备为 `emulator-5554` / Android API 35，测试前确认 `mWakefulness=Awake`。EPUB 与手算 oracle 沿用旧版复现时的原文件；测试预期没有为修复改动。

| QA 运行 | 原文结论 | 证据 |
|---|---|---|
| 完整 QA 包第 1 轮 | `Time: 31.357`；`Tests run: 21, Failures: 1`；20 个用例状态码 0 | `test-fixtures/reader-word-interaction/arbitration/qa-avd-fixed-run-2.txt`，UTC 09:05:08 |
| 完整 QA 包第 2 轮 | `Time: 31.351`；`Tests run: 21, Failures: 1`；20 个用例状态码 0 | `qa-avd-fixed-run-3.txt`，UTC 09:06:26 |
| 六个撇号触点第 1 轮 | `Time: 6.389`；`OK (6 tests)` | `qa-avd-fixed-apostrophe-1.txt`，UTC 09:07:41 |
| 六个撇号触点第 2 轮 | `Time: 6.573`；`OK (6 tests)` | `qa-avd-fixed-apostrophe-2.txt`，UTC 09:08:08 |

完整 QA 包命令与下文相同；六触点单独运行使用 `adb ... am instrument -w -r -e class`，列出 `ReaderArbitrationTest` 的六个撇号测试方法。每个触点断言 **新增事件恰好 1 条**、raw surface、块内起点和 href 等于独立 oracle。第二轮后从设备 Room 只读抽取最近六条 payload，原文保存在 `qa-avd-fixed-payloads.txt`：`Don't`/offset 0 两条，`can’t`/offset 4 两条，`river’s`/offset 4 两条；href 均为 `OEBPS/apostrophes.xhtml`。六例和原 `ReaderWordInteractionTest` 八例在两轮完整包中均为状态码 0。QA-001 据此关闭。

动作正控原始 `RWI_QA` logcat 分别在 `qa-avd-fixed-logcat-2.txt`、`qa-avd-fixed-logcat-3.txt`：切章 `OEBPS/apostrophes.xhtml → OEBPS/long.xhtml`；长章节正文有 `scrollWidth=5498`、视口宽 `393`，横向触屏划动让首段 DOM `left 20 → -119.2727`，两轮一致，同章页内动作成立，lookup 增量 0。navigator progression 此次仍为 `0.0→0.0`，**页内正控取自独立源段 DOM 几何变化**，没有把不变的 progression 写成通过证据。纵向划动两轮均 `progression 0.0→0.0`、首段 `top 0→0`；完整包唯一失败就是此正控，故滚动未覆盖。

修复版第一次尝试的 `qa-avd-fixed-run-1.txt` 是**无效环境轮次**：设备当时 `mWakefulness=Asleep`，WebView renderer 连续退出，测试在 bridge 安装前失败；QA 中断该轮，按 `_shared/device-guide.md` 唤醒、保持常亮、解锁、恢复动画后再跑上述两轮。不能把这段输出归为产品回归。QA 未使用 DEV 的 `OK (10)` 自测代替独立结论。

## 修复前运行身份与原始证据（历史复现）

| 项 | 本轮实测 |
|---|---|
| Git / 工作树 | 开工 HEAD `2692a0ea24d91fefc9f06ea9d0d99a2a06b8965d`；生产与 QA 路径均已有大量未提交文件，写前核对并仅修改 QA 独占区 |
| 设备 | `emulator-5554`，`sdk_gphone64_x86_64`，Android API 35；`adb devices -l` 最初为空，16:28 启动 `IrmApi35` AVD 后 `sys.boot_completed=1`。**不代表真机验收** |
| QA EPUB | `arbitration/qa-arbitration.epub` SHA-256 `518714CB302D418E2138EEC556E644542D8CE89EDA5DC268E3C436F6C7F2F280`；三章，其中长章节 80 段 |
| 被测 APK | `app-debug.apk` SHA-256 `485250893EB6B8FE7650911B3CB45F821F7BF434AFFAA14824E18F2021274BD6`，UTC 08:38:06；QA 测试 APK SHA-256 `073F28C3B4067331C3999D2FF40A8086E42929F7DAF2227857F98A5B3C105247` |
| 构建 | `scripts/gradle-windows.ps1 :core:domain:test :app:assembleDebug :app:assembleDebugAndroidTest --console=plain`，`BUILD SUCCESSFUL in 3s`；后续 QA Android 测试代码变更重建测试 APK，`BUILD SUCCESSFUL in 2s`，并重新安装 `Success` |
| JVM | `core/domain/build/test-results/test/TEST-*.xml` 同一 2026-09-25 08:38:07 UTC 运行窗口，54 tests、failures/errors/skipped 均 0；QA 新增 `V2PayloadDecodeQaTest` 1 例 XML 时间戳 `2026-09-25T08:38:07` |
| QA 设备命令 | `adb -s emulator-5554 shell am instrument -w -r -e class com.irm.irm.feature.reader.qa.ReaderArbitrationTest,com.irm.irm.feature.reader.qa.ReaderWordInteractionTest com.irm.irm.debug.test/androidx.test.runner.AndroidJUnitRunner` |
| 两轮原始输出 | `test-fixtures/reader-word-interaction/arbitration/qa-avd-run-4.txt`（UTC 08:43:17，`Time: 30.86`）与 `qa-avd-run-5.txt`（UTC 08:44:00，`Time: 30.625`），两轮均 **`Tests run: 21, Failures: 7`**；逐用例状态码 14 个 0、7 个 -2 |

首次 9/9 失败来自 QA 测试 helper 在主线程重复调用 `runOnMainSync`，修正后重建复跑；该轮没有用来判断产品。中间 QA 轮次 20 例/7 失败两次；最终 21 例/7 失败两次增加了独立 `mp3` 解析器判别断言。Gradle 的 `BUILD SUCCESSFUL` 只证明构建成功，设备结论以上述 `am instrument` 原文为准。

## 修复前覆盖矩阵（历史复现）

| 范围 | QA 实际断言与结果 | 判定 |
|---|---|---|
| 字段语义 | 走查 `Events.kt:114,150`、`WordLexicalResolver.kt:29,37,44`：`null` 表示没有记录失败，`Unresolved` 不等同未尝试；生产正常词点击的 payload 允许省略默认 null。文档未把 null 反推为“未尝试” | `[CODE + VERIFIED 正常点击]` |
| 词法正控 | QA 包装生产 `TokenizingLexicalResolver`，真实屏幕点击 `rush [6,10)` 后调用列表从空到仅 `rush`，新增恰好 1 条 raw lookup；schema v3、无派生 entry/occurrence | `[VERIFIED]`，两轮状态码 0 |
| 异常与 typed failure | QA 分别注入抛 `IllegalStateException("QA injected secret exception text")` 与返回 `Failed(LEXICAL)` 的 fake，均经过同一真实点击链；每次新增恰好 1 条 raw 事件，`resolutionFailureStage=LEXICAL`，无 entry/occurrence/lemma；异常文本不在 payload | `[VERIFIED]`，各两轮状态码 0 |
| Tokenizer 绕过判别 | QA 测试直接调用 tokenizer/解析器：`mp3` 得 `DIGITS` 与 `Unresolved`；空 flags 手工 Token 得非空候选。样本能区分手工绕过路径 | `[VERIFIED]`，但属于**设备测试中的直接解析器断言**，不是设备点击，也不计 JVM 单测；未独立执行源码变异 |
| 固定 v2 形态 JSON | QA `V2PayloadDecodeQaTest` 经 `LearningEventPayload.serializer()` 真解码一个**手写固定 v2 形态** JSON，断言 raw `quartzlet`、offset 2、失败阶段 null；XML 1/0 | `[VERIFIED 固定形态]`；**历史真实 payload 兼容性未实证** |
| 撇号词 | 直/弯撇号词的左右两侧共 6 个屏幕点击，均写出 1 条事件但 raw 拆词；预期/实际及偏移见 `defects.md` | `[FAILED]` QA-001，两个最终运行窗口均一致 |
| 切章 | 第一章点击下一章，`currentHref` 从 `OEBPS/apostrophes.xhtml` 变成 `OEBPS/long.xhtml`，lookup 增量 0 | `[VERIFIED]`，两轮状态码 0 |
| 同章翻页 | 长正文先证明页面宽/高有溢出，再用真实横向屏幕划动；页内 locator progression 增加或首段 DOM 横向位置明确改变，lookup 增量 0 | `[VERIFIED]`，两轮状态码 0 |
| 纵向滚动 | 长正文真实纵向划动；locator progression 两轮均 `0.0→0.0`，首段 DOM `top 0→0`，未取得动作生效正控 | `[BLOCKED/未覆盖]`；不能以零 lookup 宣称滚动后无事件 |
| 原单章节 QA 回归 | `ReaderWordInteractionTest` 8 例在上述两轮中均状态码 0；其历史覆盖范围和限制仍按原 `testplan.md` | `[VERIFIED]` 仅限该 8 例 |
| locator / sentence / occurrence 故障 | 生产第一切片未接通三条映射路径，也无对应故障注入结果 | `[BLOCKED]`，不能由词法用例代替 |

关于“真实旧版 JSON”：QA 搜索当前仓库文档/日志，未找到可溯源的历史 v2 `payload_json`；当前 AVD 应用库执行 `select schema_version,count(*) from learning_events group by schema_version;` 得 `3|21`，没有 v2 行。DEV 与 QA 的现有解码用例都使用固定 v2 形态字符串。故只承认**当前解码器接受此固定形态**，不宣称历史已保存 payload 全量兼容。若要关闭历史兼容性证据缺口，需由旧构建的真实落库行或旧 serializer 产物提供脱敏、可追溯样本，再用当前读取路径复测。

本轮未写 registry、生产源码、DEV 自测或共享构建文件；QA-001 已由 QA 关单。后续仍需接通 locator、sentence、occurrence 的真实生产路径并独立故障注入，另取得实际发生的滚动样本，才可继续判断 Work Order1 整体验收。
