# IRM Reader Word Interaction Thin Slice v0.1

日期：2026-09-24。范围：现有 EPUB / Readium Reader 的主动查词薄片；不更新 UserWordState，不产生 ENCOUNTER_CONFIRMED。以下调用链以本轮读取和修改的工作树源码为准；设备验收另见 `docs/qa/IRM Word Interaction Validation Report v0.1.md`。

## 1. Existing Path

修改前，书架通过 `ReaderActivity → ReaderViewModel → ReadiumPublicationOpener → EpubNavigatorFragment` 打开 EPUB。Activity 只订阅 `currentLocator`，展示目录和前后章；正文没有词点击生产回调。`ReaderGateway.observeWordTaps()` 只是 domain 端口，没有生产实现。`RoomEventRecorder → RoomEventLocalSource → learning_events` 已有落库能力，但 AppContainer/Reader 没有调用它。IRM-005 的目标词 decoration 属 debug spike，不是生产查词链。

现有 `LOOKUP_OPENED` 契约强制要求 `vocabularyEntryId`，`IrmDedupeKeys.lookup` 也要求 `occurrenceId`。对于未入词表的普通词、歧义词或映射失败的词，强行满足这两个前提会制造伪 entry/occurrence，或者丢掉真实点击。

## 2. New Minimal Path

```text
Readium 可见 XHTML 中用户真实 click
  → DOM caret + 实际字形矩形命中验证
  → 同一块内的 surface、DOM block path、块内文本 offset、短上下文
  → RawWordTapBridge（资源 href 来自 Readium Link）
  → ReaderLookupPanel 立即打开，自制小词典查词或显示“暂无释义”
  → ReaderLookupStore 建立的 reading_session + RoomEventRecorder
  → LOOKUP_OPENED（event schema v2）
```

页面脚本只处理 `isTrusted` 的 click；同一 Activity nonce 不重复安装，旋转后 nonce 改变时移除旧监听器并重装。点击必须落在计算出的词字形矩形内；链接、按钮和输入控件不进入词点击路径。DOM 文本只在最近的块元素中展开；跨嵌套块加分隔空隙。普通正文词无需 decoration、VocabularyEntry 或 Learning Goal membership。面板打开期间忽略后续点击；关闭再点开是新动作。

## 3. Fact vs Derived Fields

| 字段 | 类别 | 来源和约束 |
|---|---|---|
| 主动点击、原词形 `rawSurface` | 直接交互观察 | 可信 click 的 caret 与字形矩形求交；保留原大小写，不换成 lemma。若无法稳定命中，则不宣称词级点击。 |
| `bookId`, `sessionId`, `occurredAt` | 行为关联事实 | 已打开书籍、当前 Reader 会话、处理点击时注入的时钟；`recordedAt` 由 EventRecorder 分配。 |
| `resourceHref`, `blockPath`, `blockTextOffset` | 位置观察 | href 来自 Readium Link；块路径与 0 基偏移来自当前 DOM，和字号、分页 progression 无关。没有将页码当成词身份。 |
| `contextBefore/After` | 位置观察 | 各最多 32 字符，帮助区分同形词；事件不保存完整句子/整章。 |
| 词典命中 `dictionaryHit` | 查词结果 | 自制小词典是否返回结果；不代表当前义项正确。 |
| lemma / entry / POS / sense | 派生解释 | 本轮不做可靠消歧，保持空与 `UNRESOLVED`；不因词典命中而自动创建 VocabularyEntry。 |
| chapter / occurrence / sentence | 派生映射 | 当前 Reader DOM 与 IRM-013 章节缓存尚未建立可靠生产映射，本轮不写虚假 chapterId/occurrenceId/整句。 |

## 4. Failure Semantics

- `ResolutionStatus` 有 `RESOLVED / AMBIGUOUS / UNRESOLVED` 三态。当前生产薄片的 lexical 与 occurrence 均明确写 `UNRESOLVED`，`vocabularyEntryId` / `occurrenceId` 为 null；歧义词如 `saw` 不猜词义。
- DOM caret 不可用、点击落在空白/标点/控件、字形矩形不覆盖触点、词跨块或原词形不合法时，不打开查词面板，不写 lookup event。这个拒绝是“未可靠采到词级动作”，不能解释成“用户没有求助”。
- 词典无结果仍打开面板、写 `dictionaryHit=false` 的真实 lookup。
- 会话或事件落库失败时面板显示“查词记录未保存”，不得声称落库成功。Room 的 `Rejected` 不转成 `Inserted`。

## 5. Event Contract / Dedupe

原始查词事件要求：`LOOKUP_OPENED` + `LookupOpenedPayload(WORD_TAP)`、非空 `bookId/sessionId`、原词形、资源 href、块路径与偏移。可空：`chapterId`、`vocabularyEntryId`、`occurrenceId`、lemma（本契约未存）、词典释义。`dictionaryVersion` 标明自制 fixture；结果有 `dictionaryHit`。

一次面板打开只创建一个新的 interaction UUID，并交给 `IrmDedupeKeys.rawLookup(sessionId, interactionId)`；同一写入重试应复用原事件和 key。面板打开期间的快速重复点击不再开新面板；关闭后再点是新的 UUID、新事件。数据库 `dedupe_key` 唯一索引继续负责存储幂等。预处理、翻页和页面加载只安装监听器，不调用 `recordLookup`。

## 6. Schema Changes

- Room 仍为 v1，`learning_events` 原有 nullable `vocabulary_entry_id/occurrence_id` 与 `payload_json` 足以保存本薄片；无表结构变化与 migration。
- `LookupOpenedPayload` 增加可选原始词/定位/短上下文/解析状态字段。旧 entry-only payload 仍可反序列化和通过旧契约；新 raw lookup 强制事件 `schemaVersion >= 2`。
- `ReadingDao.insertSession` 复用现有 `reading_sessions` 表，每次 Reader ViewModel 打开书时创建最小会话。事件以 book/session FK 关联。当前未实现会话时长、结束与 `reading_positions` 持久化；事件自身的 href + DOM 块位置足以给本次 lookup 定位。

## 7. Compatibility and Limits

- IRM-005：复用真实触点、独立 oracle 与跨块风险经验；不复用 target-only decoration 或其“已验收”结论。历史 AVD/真机数字不证明本薄片。
- IRM-013：不读取尚未可靠接入的 occurrence 缓存；待其章节/DOM 映射有独立测试后才可将 `occurrenceResolution` 提升到 `RESOLVED`。
- IRM-015：仍经 `EventRecorder` 唯一入口和 Room 幂等索引；新增 raw payload 后旧事件可读，按 entry 查询的诊断接口不会返回 entry-null 的 raw lookup，分析端须显式兼容。
- 未来 Vocabulary Model：应投影真实 lookup 与其解析质量，不能把 `UNRESOLVED` 硬转成 lemma/entry，更不能自动把 UserWordState score 改成“不认识”。
- Readium 页面脚本的可信 click 与每个 Activity 随机生成的 nonce 提高了对脚本伪调用的约束；未证明可抵御主动恶意 EPUB 脚本。本薄片也尚未完成多设备、所有 EPUB 排版与完整句子/occurrence 映射验收。

## 8. Validation Status and Limits

- **[VERIFIED]** 2026-09-24 在 `emulator-5554` / Android API 35 x86_64、单一手工编写的 CC0 EPUB fixture 上，`ReaderWordInteractionTest` 连续两轮各 `OK (8 tests)`（13.784s、13.598s）。测试核验普通非目标 `man`、重复 `saw` 的两个不同 offset、`running/went/saw/better` raw surface、`quartzlet` 无结果仍落事件、无正文点按无事件、关闭再查词新增事件、跨块 `green`/`house` 不合成 `greenhouse`，以及字号和方向改变后的目标点击。
- **[FAILED → 修正后通过，适用范围有限]** 初次旋转用例中，目标屏幕位置被 Compose 顶栏覆盖，WebView click 计数为 0。测试给 fixture 的 `repeat` 段增加 120px 上边距后，目标落在可见区域，旋转后的 nonce 更新与 word tap 通过。此结果只验证目标无遮挡后的重排路径；没有修复或验证自然横屏时顶栏覆盖正文的可见性问题。
- **[BLOCKED / 未执行]** RWI-11 的 locator/tokenizer 故障注入没有跑，当前没有可控 seam 或等价的真实故障步骤。
- **[CODE]** 生产 Reader 当前把词典与 occurrence/lexical resolution 作为 fixture/未解析状态处理；本轮测试没有注入 QA `dictionary.json`。已有 VocabularyEntry 关联、真实词典数据、完整 sentence/chapter/occurrence 映射均未验证；entry/occurrence 仍可空，resolution 留为 `UNRESOLVED`。
- **[未验证]** 真机、多 EPUB 与多种排版参数（行距、行首/末、各类 reflow）未在这两轮结果中覆盖。无点击路径仅验证了打开阅读器并打开目录的测试动作，不代表所有导航与生命周期组合。

重现实测命令、完整两轮 stdout、原始失败和限制列表见 `docs/qa/IRM Word Interaction Validation Report v0.1.md`；用例逐项状态见 `docs/qa/reader-word-interaction/testplan.md`。

## DESIGN ISSUE

**Issue:** 旧 `LOOKUP_OPENED` 以 `VocabularyEntryId` 为硬前置，旧 lookup dedupe 以 `OccurrenceId` 为硬前置。**Evidence:** `Events.kt` 的原契约与 `Hashes.kt` 的 `lookup` 参数；生产 Reader 无 occurrence 查询链。**Why it blocks correctness:** 非目标词和歧义词会丢失或被伪造解释。**Minimal options:** 增加平行 raw 事件类型，或兼容扩展现有 lookup payload。**Recommended / implemented:** 兼容扩展既有事件，并按 interaction UUID 新增 raw lookup 去重键。**Compatibility impact:** 旧事件和旧去重 API 保留；新事件 schema v2，分析消费者必须处理 entry/occurrence 为 null。
