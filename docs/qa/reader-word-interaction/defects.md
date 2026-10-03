# Reader Word Interaction — QA 缺陷回流（2026-09-25）

原缺陷基于 QA 独立三章节 CC0 样本及 Android 35 模拟器 `emulator-5554` 两轮实测。原始输出：`test-fixtures/reader-word-interaction/arbitration/qa-avd-run-4.txt` 和 `qa-avd-run-5.txt`；两轮均 `Tests run: 21, Failures: 7`，其中下列六例稳定失败。**2026-09-25 QA 已用原 oracle 在修复版独立复测并关单，证据见文末。**

| ID | 级别 | 模块 | 复现步骤 | 期望 vs 实际 | 证据 | 状态 |
|---|---|---|---|---|---|---|
| QA-001 | P1 | Reader JS 取词边界 | 导入 `arbitration/qa-arbitration.epub`，分别在首章三个含撇号词的撇号两侧字母作真实屏幕点击；每例单独启动 Reader 并查本书新增事件 | 旧版只沿字母延伸、raw 被撇号截断；修复版六例均返回完整原词、原起点且每次仅一条事件 | 旧版原始行见下表；修复版日志及落库样本见文末 | **Closed，QA 两轮原样本复测** |

`oracle.json` 的偏移是 **0 起点、块内 `[start,end)`、end 不含**；本样本均为 BMP 字符，Unicode 码点与 UTF-16 单元一致。触点来自手写 oracle 对应的 DOM 字符 `Range`，并用 `caretRangeFromPoint` 核验落在目标字母侧。两轮实际值一致：

| 目标与点击侧 | 预期 raw / 起点 / 区间 | 实际 raw / 起点 | run-4 原始行；run-5 同值 |
|---|---|---|---|
| `Don't` 左侧 `Don` | `Don't` / 0 / `[0,5)` | `Don` / 0 | 155–162 |
| `Don't` 右侧 `t` | `Don't` / 0 / `[0,5)` | `t` / 4 | 116–123 |
| `can’t` 左侧 `can` | `can’t` / 4 / `[4,9)` | `can` / 4 | 205–212 |
| `can’t` 右侧 `t` | `can’t` / 4 / `[4,9)` | `t` / 8 | 13–20 |
| `river’s` 左侧 `river` | `river’s` / 4 / `[4,11)` | `river` / 4 | 180–187 |
| `river’s` 右侧 `s` | `river’s` / 4 / `[4,11)` | `s` / 10 | 38–45 |

**回归关闭条件**：同一六个触点各写恰好一条 lookup，raw 与起点均等于独立 oracle；两轮结果一致。检查原非撇号 QA 用例无回归。生产代码由 DEV 修改，QA 未改预期。

**单列未覆盖项**：纵向划动在长正文上两轮均未观察到位置变化（locator progression `0.0→0.0`，首段 DOM `top 0→0`，run-4 第 77–84 行）。这不能证明滚动后零 lookup；当前 Reader 可能处于分页模式。保持 RWI-A06 `[BLOCKED/未覆盖]`，由编排层按产品要求决定是否需要可滚动模式样本或实现，不把无位移动作直接定性为产品缺陷。

## QA-001 关单记录：修复版独立复测

- 被测 app APK SHA-256 `126A738332FCF893C6EA7BFDE6589DAD295517A523FFD365D29BC2D9A03C628A`；QA test APK SHA-256 `1F3B32C798A12AE172894ABD52E20A92DC5BDF13A11EB132D103540CC5E37072`。原三章节 EPUB 和 `oracle.json` 预期未变。
- 设备 `emulator-5554` / Android API 35。唤醒并确认 `mWakefulness=Awake` 后，完整 QA 包两轮 `qa-avd-fixed-run-2.txt`、`qa-avd-fixed-run-3.txt` 均为 `Tests run: 21, Failures: 1`，仅纵向滚动动作正控未生效；每轮其余 20 例状态码 0，包括六个撇号触点和原八例。
- 六触点单独复跑两轮：`qa-avd-fixed-apostrophe-1.txt` 为 `Time: 6.389 / OK (6 tests)`，`qa-avd-fixed-apostrophe-2.txt` 为 `Time: 6.573 / OK (6 tests)`。每个用例比较独立 oracle 的完整 raw、块内起点、href，并断言相对基线恰好一条新事件。
- 第二轮后的设备 Room 原始最近六条 payload 在 `qa-avd-fixed-payloads.txt`：`Don't`/offset 0 两条、`can’t`/offset 4 两条、`river’s`/offset 4 两条，href 均为 `OEBPS/apostrophes.xhtml`。两侧点击都回到同一手算 `[start,end)`。

QA-001 **由 QA 关闭**。纵向滚动未覆盖与 RWI-11 其余三路径不随本缺陷关单而关闭。

## 2026-09-25 RWI-11 第二切片：QA 独立回流

自制 `test-fixtures/reader-word-interaction/position-mapping.xhtml` 的预期按 DOM 原文手算，独占 QA 测试在 `app/src/test/java/com/irm/irm/feature/reader/qa/WordPositionMappingQaTest.kt`。本次 XML 快照为 `test-fixtures/reader-word-interaction/arbitration/position-mapping-qa.xml`，时间戳 `2026-09-25T12:24:43`，**6 tests / 6 failures / 0 errors / 0 skipped**。下列缺陷均未由 QA 修改生产实现，状态 Open。

| ID | 级别 | 模块 | 复现步骤与证据 | 期望 vs 实际 | 状态 |
|---|---|---|---|---|---|
| QA-002 | P0 | locator 块映射及 DOM 偏移 | XHTML 顺序 `h1 / p / div>p / p`；点击 `p[1]` 的 Alpha、嵌套 `div[1]/p[1]` 的 One；再用 `One        two.` 原 DOM offset 11 点 two。QA JVM 四例失败；`WordPositionResolver.kt:119,121` 以末段序号减一选全章块，`RawWordInteraction.kt:67-73,95` 按同类兄弟算路径、保留原 textContent，`XhtmlChapterExtractor.kt:139,180` 折叠空白。XML 原文分别为 `Resolved(blockIndex=0...)`、`Resolved(blockIndex=0...)`、`Failed(stage=LOCATOR)`；单块隔离样本也为 `Failed(stage=LOCATOR)` | 前两次应分别定位抽取块 1、2；原 DOM offset 11 是合法的 two 起点，不能丢失或静默错指。实际分别错指 Heading、错指 Heading、误报 LOCATOR | **Open，DEV 修复后 QA 原样本复测** |
| QA-003 | P1 | sentence 半开区间 | `SentenceSegmenter.segment("Go!Next")` 实测为 `[0,3)`、`[3,7)`；点击 Next 首字符 offset 3，`StatementLocator.locate` 实际返回 `(0,3)`；`WordPositionResolver.kt:143` 使用 `<= span.end`；QA JVM `sentenceStartIsExcludedFromPreviousHalfOpenSpan` 失败 | offset 3 应属 `[3,7)`，实际属前句 `[0,3)` | **Open** |
| QA-004 | P1 | 缺章节文本的失败阶段 | 注入 `ChapterTextProvider { null }` 模拟 href 请求后资源缺失；`WordPositionResolver.kt:78-81` 返回 `Unresolved`；QA JVM `missingHrefAfterAttemptRecordsLocatorFailure` 失败，XML 显示 `expected Failed(stage=LOCATOR) but was Unresolved` | 仲裁定义“确已尝试而失败时原因码非空”；DEV 又把 href 取不到列为真实失败环节。实际事件无失败码，无法区分资源缺失与无失败 | **Open，编排层确认语义后 DEV 修复或修订契约** |

另有生产接线阻塞：`ReaderActivity.kt:255,282` 只传默认 null 的 `positionResolverOverride`；位置解析器尚未被生产默认点击调用。这是切片未交付的范围项，未用 fake 两轮绿灯关单。QA 注入包两轮 `OK (5 tests)` 的原始输出见 `arbitration/qa-position-run-1.txt` 与 `qa-position-run-2.txt`。只有模拟器在线，真机证据尚缺。occurrence、滚动生效、历史真实 v2 payload 各保持原阻塞。
