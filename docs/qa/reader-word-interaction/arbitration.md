# Work Order1 验收缺口裁决（2026-09-24）

对象为 `prompt/IRM Work Order1：Build Baseline Recovery + Reader Word Interaction Thin Slice.md`，不是登记表中的旧 `IRM-001`。本裁决不改变 `workorders/registry.json` 的状态；Work Order1 目前不予整体 PASS。

## 判据与裁决

| 争议 | 判据 | 裁决 | 归属与关闭条件 |
|---|---|---|---|
| “翻页无事件”已有绿灯 | 派单 Test 7 要求无用户点词时翻页、滚动、打开章节不制造 lookup；现有用例命中无 `OnClick` 的 Icon，且单章节 EPUB 没有可用的切章按钮 | 现有绿灯无效。切章与同章内翻页须分别证明动作已生效 | QA 独占新增或扩展自制 CC0 EPUB、手算预期和契约测试；DEV 可修自己的自测。切章须观察前后 `currentHref` 变化；页内翻页须观察同章阅读位置变化；各动作前后 `LOOKUP_OPENED` 增量均为 0。页内翻页若当前 Reader 不支持或无法观测，QA 如实记未覆盖，不以切章代替 |
| 含内部撇号的普通词是否属于本轮 | 派单要求普通、未预装饰正文词可点击；实现的 bridge 接受内部撇号，既有 tokenizer 将其视为一个词，JS 取词边界却只按字母延伸 | 这是需要复现并回流的 P1 契约缺陷；不收窄“普通词”来使现有实现通过 | QA 提供独立正文样本和手算 `[start,end)`，覆盖直撇号与弯撇号、撇号两侧字母的实际点击，记录设备中的 raw surface 与偏移。复现后 DEV 修改生产 JS 取词边界并自测；QA 在原样本上回归。不得改 QA 预期迁就实现 |
| RWI-11 可否用默认 `UNRESOLVED` 结案 | 派单第十五、十六、二十五、二十九节要求尝试映射、失败时不伪造 occurrence/lemma，并验证故障路径；当前 `ReaderLookupStore` 固定写 `UNRESOLVED`，没有解析调用 | **保留原验收范围，RWI-11 继续 `[BLOCKED]`。** 默认未解析只证明没有伪造，不能证明解析尝试后的失败处理。不得把它移到 IRM-013/014 后就宣布 Work Order1 完成 | DEV 先给出接通现有解析能力的最小方案及失败结果/可控故障入口，说明与 IRM-013/014 的边界，再实现可测试切片；QA 独立故障注入，核验 raw 行为保留、失败状态显式、无伪造的 lemma/entry/occurrence，且事件数正确。若该方案需要大范围架构改动，由负责人另行正式修订派单，不由测试报告暗改范围 |

## 执行顺序

1. QA 先交付两类 fixture、手算 oracle 和预期动作/事件数。原有单章节 fixture 的既有 oracle 不得因新增样本而失效。
2. QA 在当前构建上复现含撇号词；DEV 据缺陷证据修复，并修订自己无效的翻页自测。QA 独立复测两项。
3. DEV 交付 RWI-11 最小接线与失败语义；QA 故障注入及回归。任何固定 `UNRESOLVED` 路径都不得记作解析失败验证。
4. QA 更新 `testplan.md`、缺陷状态与最终 Validation Report，逐项列出 `[VERIFIED]`、`[FAILED]`、`[BLOCKED]` 和未覆盖项。DEV 自测不能代替 QA 关单。

在上述验收完成前，不启动 `UserWordState` 投影，不宣布 Work Order1 整体 PASS。

## 2026-09-25 补充裁决：DEV §10 三项契约问题

DEV 已将两条无效的零事件自测改为“本短样本不可验证”的记录。新增证据还显示，原滚动自测同样没有证明阅读位置变化；因此滚动也须由 QA 用有实际溢出的独立样本重测。`OK (7 tests)` 是执行条数，不能写作七条有效覆盖。关于短样本为何无法滚动，189 字符和 progression 不变是线索；QA 应核对实际溢出及动作后的页面/位置变化，不单凭 `goForward` 返回值或 progression 为 0 推断动作生效。

1. **状态契约：保留 `ResolutionStatus` 三态，不增 `FAILED`。** `UNRESOLVED` 表示尚无可靠解析结果；“解析尝试后发生故障”在事件 payload 增加默认可空、受控枚举的失败原因码来区分，原因码须标明失败阶段（如 tokenizer、locator、sentence、occurrence），不得保存原文、异常消息或任意字符串。未尝试时原因码为空；确已尝试而失败时原因码非空。新写事件的 schema 版本递增，旧 payload 仍能解码；不为此改 Room 表结构。只有能够在事件中保留被核验的 lemma 事实时，`lexicalResolution` 才可写 `RESOLVED`；当前 payload 没有 lemma 字段，不能把“函数返回候选词”直接记成已解析。`occurrenceResolution == RESOLVED` 仍必须有真实 `occurrenceId`。
2. **边界：认可只复用 IRM-009/010/011、不提前做 IRM-013/014 的词表匹配、occurrence 落库及 Reader 词桥，作为第一切片。** 但该切片只能验证词法解析的尝试与失败，**不能单独关闭 RWI-11**：原用例还要求 locator、sentence 与 occurrence 映射失败语义。DEV 在交接中分别列明已接通的生产路径、未接通路径和 QA 可注入的故障；未接通项保持 `[BLOCKED]`，不以一个 tokenizer fake 的通过代替整个 RWI-11。若要推迟剩余路径，须另行正式修订 Work Order1 完成判据。本裁决没有修订该判据。
3. **故障注入入口：允许放在 `feature/reader`，由 DEV 独占生产实现，QA 在自己的测试包注入 fake。** 入口必须参与真实 Reader 点击到 `ReaderLookupStore` 记录事件的同一调用链；至少一个非故障用例须证明生产实现确实被调用，再注入受控故障验证 raw 行为保留、失败码、空派生字段和事件数。仅直接调用 fake 得到预设 `Failed` 不算生产失败路径验收。接口输入必须来自真实可取得的数据：当前 `RawWordInteraction` 仅有 surface、href、blockPath、offset 和有限上下文，**没有完整 `blockText`**；不得凭该签名假定完整块文本已可用，也不得用截断上下文冒充整句/整块进行 occurrence 映射。

DEV 可据此推进第一切片，无需再等待契约选择；含撇号词的生产修复仍按上表等待 QA 独立样本与设备复现。QA 保有最终回归与缺陷关单权。

## 2026-09-25 第一切片独立走查：回流 DEV

已看到 DEV 的 3 条设备自测绿灯和生产接线；它们证明了真实点击能到达注入入口、fake 返回 `Failed(LEXICAL)` 时失败阶段码能随事件落库。**这还不足以认定“tokenizer 失败仍保留 raw 事件”通过**，第一切片保持待修复、待 QA 独立验收。具体缺口：

1. `ReaderLookupStore.recordLookup()` 直接调用 `lexicalResolver.resolve(tap)`，调用抛异常时不会构造或记录 lookup 事件；测试 fake 只是**返回** `Failed`，没有施加异常。这与“解析故障不丢真实行为”相冲突。DEV 应在记录边界把解析异常转为受控 `LEXICAL` 失败，保留 raw 事件，并用抛异常的 fake 经真实点击链验证恰好一条事件；不得把异常消息或正文写入 payload。
2. 名为 `TokenizingLexicalResolver` 的生产实现没有调用 `Tokenizer.tokenize()`，而是手工构造 `Token`，默认 `flags` 为空。`Tokenizer` 原本负责规范化、数字标志与内部撇号标志；因此当前实现和测试不能声称已验证 IRM-010 tokenizer 或其失败路径。DEV 应调用现有 tokenizer，并以独立预期验证至少一个正常词的 token/lemma 处理结果；仍不得凭候选词把事件标为 lexical `RESOLVED`。含撇号词的设备修复仍等 QA 样本，不因本项提前修改 JS 取词边界。
3. `resolutionFailureStage == null` 只能表示“**没有记录失败**”，不能反推“未尝试”：当前 `ReaderLookupStore` 在 `Resolved` 与 `Unresolved` 两种返回下都写 null。DEV 应更正契约注释、交接文档和用例命名/断言口径；若业务确实需要从已存事件区分“未尝试”与“尝试成功但未持久化 lemma”，须另有显式事实字段，不能给 null 偷加语义。
4. 事件契约目前只要求 raw lookup 的 `schemaVersion >= 2`；带非空 `resolutionFailureStage` 的 payload 仍可被 schema v2 事件接受，与“新字段使用 schema v3”不一致。DEV 应补 v3 约束及旧 payload 解码用例。词法 fake 返回 `LOCATOR`/`SENTENCE`/`OCCURRENCE` 时，当前 store 也会原样落库，尽管词法入口没执行这些阶段；本切片须限定该入口只能产生 `LEXICAL` 失败码。
5. 正控用例的 `calls` 是 companion object 中的静态列表，当前没有在每个用例开始前清空；`calls.contains("man")` 可能读取前一次运行留下的值。DEV 应在外层注入规则启动前清空计数，并断言本次点击使调用数从 0 增至 1，避免正控本身再次空绿。

DEV 完成修复与自测后，QA 用独立测试包复测异常、raw 事实、事件数量及旧 payload 兼容。`RWI-11` 的 locator、sentence、occurrence 三项仍保持 `[BLOCKED]`，Work Order1 仍不予整体 PASS。

## 2026-09-25 回流后复核

五条回流中，源码已能确认：`ReaderLookupStore` 捕获解析器抛出的 `RuntimeException` 并继续构造事件；生产词法路径调用 `Tokenizer.tokenize()`；store 把词法入口的失败阶段收敛为 `LEXICAL`；`LearningEvent` 和 `NewLearningEvent` 都对非空失败阶段要求 schema v3；注入规则逐轮清空正控计数。现有 XML 显示 `core:domain` 53 例、`app:testDebugUnitTest` 113 例、失败/错误/跳过均为 0，lint 报告 Error 为 0。DEV 的设备 `OK` 与变异检验由其交付文档报告，尚待 QA 独立复测。

**仍需 DEV 修正以下证据与口径，才能把五条回流记为完整关闭：**

1. `LookupOpenedPayload.resolutionFailureStage` 字段自己的 KDoc 仍写“`null` = 未尝试”，与同文件枚举说明和 store 的实际行为冲突。生产 `Resolved` 与 `Unresolved` 都会写 null；而生产实现也可能在完成 tokenization、拿不到候选后返回 `Unresolved`。应统一改为“null = 没有记录失败”，并更正 `LexicalResolution.Unresolved` 及相关测试注释里把它等同“未尝试”的说法。
2. `RawLookupContractTest.oldSchemaV2PayloadStillDecodes` 只构造了一个 schema v2 的 Kotlin 对象并读其属性，**没有解码旧版 JSON**。这不能证明“旧 payload 可解码”。应使用不含新字段的固定 v2 JSON，经与落库读取相同的 `LearningEventPayload` 反序列化路径实际解码，再断言失败阶段为空。该用例通过后方可把兼容性标记为已验证。
3. `running → run` 只证明词形还原结果；此前手工构造 `Token` 的实现也可能得到同样结果，不能据此证明测试能拦住“绕过 Tokenizer”的回归。DEV 应补一个依赖 tokenizer 独有规范化或 `TokenFlag` 的判别样本，并用回退到手工构造 token 的变异确认该断言会失败。该样本若不在 Reader bridge 允许的点击字符范围内，只用于解析器级测试，不得写成设备点击覆盖。

此外，DEV 交付文档称“五条均各自通过变异检验”，但所列原始变异失败证据只覆盖异常丢事件和注入正控两项；其余项现有依据是源码走查与测试。报告应按实际证据分别表述，不把未执行的变异称为已执行。
`running → run` 用例位于 `src/androidTest` 的 `ReaderWordTapSelfCheckTest`，不是 JVM 单测；报告中的“纯 JVM 断言”也应改为“设备测试中的直接解析器断言”，并与 53+113 项 JVM 统计分开。

## 2026-09-25 撇号词回流后的 QA 裁决状态

DEV 修复了生产 Reader JS 的内部撇号取词边界；QA 沿用原三章节 CC0 EPUB、原 `oracle.json` 六个左右侧触点及原八例，未修改期望。修复版 app APK SHA-256 `126A738332FCF893C6EA7BFDE6589DAD295517A523FFD365D29BC2D9A03C628A`。Android 35 AVD 独立复测：六触点单独两轮原文均 `OK (6 tests)`；完整 QA 包两轮均 `Tests run: 21, Failures: 1`，唯一失败是纵向滚动无位移正控，六触点与原八例均通过。Room 最近六条 raw/offset 为 `Don't`/0、`can’t`/4、`river’s`/4 各两条。日志及时间见 `report.md`，缺陷关单依据见 `defects.md`。**QA-001 由 QA 关闭。**

长正文切章 href 确实变化，页内横向划动使独立源段 DOM 左移且没有新增 lookup；纵向划动没有观察到阅读位置变化，**滚动仍未覆盖**。RWI-11 的 locator、sentence、occurrence 三条生产映射与故障注入仍未接通，故 **RWI-11 与 Work Order1 仍不予整体 PASS**；不得以撇号缺陷关单或 DEV 自测代替剩余验收。`UserWordState` 投影继续不启动。

## 2026-09-25 RWI-11 第二切片独立复核与编排层裁决

本节是对第二切片的新裁决，不改写上方各轮的历史快照。`workorders/registry.json` 中 IRM-013 仍为 `IN_PROGRESS`、IRM-014 为 `BLOCKED`；本 Work Order1 不等于登记表中的 IRM-001，本节不改变登记表状态。

| 项 | 独立证据 | 裁决 |
|---|---|---|
| 注入故障边界 | QA 在 Android 35 模拟器上通过真实屏幕点击向同一 `ReaderLookupStore` 链路注入位置解析 fake，两轮均 `OK (5 tests)`；raw 每次恰好一条，`LOCATOR` / `SENTENCE` / 抛异常的阶段码及词法失败短路符合断言。原始输出为 `test-fixtures/reader-word-interaction/arbitration/qa-position-run-{1,2}.txt` | **`[VERIFIED]` 仅限可注入失败链**；fake 的成功不证明生产默认解析器被调用，也不证明真实章节坐标正确 |
| 默认生产路径 | `ReaderActivity.kt` 将默认值为 `null` 的 `positionResolverOverride` 传给 store；当前生产代码没有实例化 `DefaultWordPositionResolver` 或把活 `Publication` 接成 `ChapterTextProvider` | locator / sentence **默认点击路径 `[BLOCKED]`**；`ReadiumChapterResourceReader` 与抽取器已存在，只能称组件可组合，不能称本切片已在默认 Reader 点击中执行 |
| 块与偏移映射 | QA 自制 `position-mapping.xhtml`，用真实 `XhtmlChapterExtractor` 产出块；QA JVM XML 快照 `position-mapping-qa.xml` 为 **6 tests / 6 failures**。其中 `p[1]` 在 `h1` 后错指标题，嵌套 `div/p[1]` 同样错指，原 DOM 多空格的合法 offset 在抽取文本中失配 | **QA-002 `[FAILED]`，P0 回流 DEV。** `p[n]` 是同标签兄弟序号，不是混合块序列下标；DOM 原始 offset 也不是折叠空白后文本的 offset。存在静默错块/错句风险，默认接线前必须修并由 QA 原样本复测。无法可靠唯一映射时只可显式失败，不得猜最近块或返回伪 `Resolved` |
| 句子边界 | `SentenceSegmenter.segment("Go!Next")` 得 `[0,3)` 与 `[3,7)`；`StatementLocator.locate(...,3)` 实际返回前句 `(0,3)` | **QA-003 `[FAILED]`，P1 回流 DEV。** 句子区间为半开区间；命中判断不得包含前句 `end`。修复后还须核对整个词区间落在同一句，而非仅看词首 |
| 缺章节资源的语义 | QA `ChapterTextProvider { null }` 在请求有效点击 href 后实际返回 `Unresolved`，因此事件不会记录失败阶段；DEV 交接却把“href 取不到文本”列为真实失败。QA-004 的独立断言与现实现不符 | **裁定 QA-004 成立，P1 回流 DEV。** 对有效 Reader 点击已发起章节资源获取，而资源缺失/不可读，属于 locator 阶段已尝试而失败，应返回受控 `Failed(LOCATOR)` 并保留 raw 事件。若以后存在“未尝试/不适用”情况，须用与资源读取失败可区分的显式结果表示，不得把两者压成同一个 `null`。失败码不得携带异常文字或正文 |
| DEV 测试统计 | QA 单独重跑并保留 `position-dev-count.xml`，`WordPositionResolverTest` 为 **8 tests / 0 failures**，源码也只有 8 个 `@Test` | DEV 交接 §13 的“9 例”须更正。原 8 例通过不能抵消 QA 六条反例失败 |

执行顺序：**DEV 先修 QA-002/003/004 的坐标身份与失败语义，并自测；QA 用原独立 XHTML/断言复测。只有映射能够稳定定位或明确拒绝歧义，才推进活 `Publication` → 章节资源 → `ChapterTextProvider` → 默认 Reader 点击的接线；接线后 QA 再用真实点击和真实章节样本独立复测。** 不得只接依赖注入就把当前错误解析器投入生产。occurrence 仍须等待 IRM-013 的真实匹配与落库链；纵向滚动动作正控和可追溯历史 v2 payload 继续单列未覆盖。RWI-11 与 Work Order1 仍不予整体 PASS，不启动 `UserWordState` 投影。
