# Reader Word Interaction 薄片 —— 开发组切片说明（失败路径与最小复现）

日期：2026-09-24
交付方：**DEV 组**
范围：**已确认词级点击后，后续处理失败时事实如何保留、失败如何显示**。
本轮**未改动任何生产代码**——全部结论来自对现有调用链的检查与新增的 DEV 自测。
自然横屏顶栏遮挡布局**本轮未触碰**（已在上一轮 QA 复测通过）。

状态：**本轮失败路径检查可收口**（Q1/Q2 已由编排层裁决，见 §3）。
**Work Order1 整体仍不予 PASS**；`RWI-11` 保持 `[BLOCKED]`（见 §10）。
**整个词点击薄片仍待 QA 完成剩余用例；`UserWordState` 投影未启动。**
本轮另按 `arbitration.md` 订正了 DEV 自测中两条无效用例（§9.4）。

---

## 1. 实际调用链（逐跳，附文件:行号）

```
用户真实点击 WebView 字形
 └─ WORD_TAP_SCRIPT 捕获阶段 click handler
    RawWordInteraction.kt:74-124
    守卫：isTrusted / 非 a,button,input,textarea,select,[contenteditable]   (:75-76)
    caretRangeFromPoint → 必须落在 TEXT_NODE                              (:77-79)
    blockOf() 取最近块元素；跨块文本用 ' ' 断开，绝不拼词                  (:82-93)
    词边界：仅 [A-Za-z] 连续段；surface>64 丢弃                           (:95-102)
    range.getClientRects() 命中判定 → 未命中则 return（不 preventDefault） (:109-112)
    → irmWordTap.onWordTap(JSON{nonce,surface,blockPath,blockTextOffset,
                               contextBefore,contextAfter})               (:115-122)
 └─ RawWordTapBridge.onWordTap                      RawWordInteraction.kt:30-51
    nonce 比对 (:34) / surface 正则+长度 (:38) / path≤256 (:39) / offset≥0 (:39)
    href 由 Readium 的 Link 提供，不取自 EPUB JS      (:23, :41-48)
    main.post { onTap(tap) }                                            (:50)
 └─ ReaderActivity.onWordTapped                     ReaderActivity.kt:189-208
    ① if (lookupPanel != null) return   ← 面板已开时吞掉，不重复写   (:190)
    ② 立刻 new panel（saving=true, meaning=fixture.find(surface)）   (:191-197)
    ③ recordLookup(tap)，runCatching 兜底为 Rejected                (:199-200)
    ④ data class copy → saving=false, saved = Inserted||Duplicate     (:201-206)
 └─ ReaderLookupStore.recordLookup                  ReaderLookupStore.kt:68-94
    会话缺失 → Rejected；bookId 缺失 → Rejected                        (:69-70)
    dictionaryHit = ReaderLookupFixture.find(tap.surface) != null      (:71)
    NewLearningEvent(LOOKUP_OPENED, schemaVersion=2,
        payload = 全部 raw 字段 + lexical/occurrence = UNRESOLVED)     (:72-92)
 └─ RoomEventRecorder.record → RoomEventLocalSource.insertEvent        (:93)
    RoomEventRecorder.kt:25-26 / RoomEventLocalSource.kt:32-33
    insertOne：先查 dedupe → Duplicate；无则 insert(ABORT)；
                插入失败回查 → Duplicate；仍无 → Rejected             :75-94
 └─ learning_events 表（append-only）
```

**关键点**：raw 事实（surface/href/blockPath/offset/context）在**进入 UI 之前**就已经完整取得，
面板与落库都只是搬运它。因此"后续处理失败"不应丢失这些字段。

---

## 2. 当前实际存在的失败路径（逐点，含事实保留与失败显示）

| # | 失败点 | 位置 | 可取得的原始事实 | 实际行为 | 显示 |
|---|---|---|---|---|---|
| F1 | 点击无效字形（点在空白/标点，词外） | `RawWordInteraction.kt:96-97,105` | **无**（拿不到 surface，无法构成交互） | handler `return`，**不** `preventDefault`，不产生任何事件 | 无（符合预期：这不是一次词点击） |
| F2 | caret 不在 TEXT_NODE / 无块祖先 | `:79,81` | 无 | return，无事件 | 无 |
| F3 | Range 命中判定失败（点不在该词矩形内） | `:109-112` | surface 已算出（`text.slice`） | return，**丢弃 surface**，无事件 | 无 |
| F4 | surface > 64 字符 | `:102` | 超长串本身 | return，无事件 | 无 |
| F5 | bridge 侧校验失败（nonce 不符 / 正则不匹配 / path>256 / offset<0 / href 空） | `:31,34-40` | 部分（JSON 已在手） | **静默 return** | **无**（见设计问题 Q2） |
| F6 | JSON 解析异常 | `:32,49` | 无 | `runCatching{}.getOrNull() ?: return`，**静默丢弃** | **无**（见 Q2） |
| F7 | **会话未建立** | `ReaderLookupStore.kt:69` | **全部 raw 事实**（参数 `tap` 完整） | `Rejected(sessionError ?: "阅读会话尚未建立")`，**raw 事实被丢弃** | 面板显示「查词记录未保存」 |
| F8 | **bookId 不可用** | `:70` | 全部 raw 事实 | `Rejected("书籍身份不可用")`，**raw 事实被丢弃** | 面板显示「查词记录未保存」 |
| F9 | **事件插入失败（真实 DB 故障）** | `RoomEventLocalSource.kt:84-92` | 全部 raw 事实 | 回查无既存行 → `Rejected("事件插入失败且查不到既存行：…")` | 面板显示「查词记录未保存」 |
| F10 | 面板已打开时重复点击 | `ReaderActivity.kt:190` | 全部 raw 事实（bridge 已交付） | **早退丢弃**，不写第二条 | 无提示（符合 RWI-10 口径） |
| F11 | `recordLookup` 抛异常 | `ReaderActivity.kt:199-200` | 全部 raw 事实（`tap` 仍在闭包内） | `runCatching` → `Rejected(message ?: "查词记录失败")` | 面板显示「查词记录未保存」 |
| F12 | dedupe 命中 | `RoomEventLocalSource.kt:76-80` | — | `Duplicate`（**不覆盖历史**，正确） | 视为已保存（不报错） |

### 事实保留的结论

- **F7/F8/F9 是"已拿到全部事实、但落库失败"的真实路径**：`surface`、`resourceHref`、`blockPath`、
  `blockTextOffset`、`contextBefore/After` 五项**全部已在内存中**，却因为 `recordLookup` 直接
  返回 `Rejected` 而没有传给任何持久层 —— 事实**丢失**。
- **F11 的失败信息被吞掉了原因**：`RecordResult.Rejected.reason` 被 `ReaderActivity` 丢弃，
  面板只显示固定的 `reader_lookup_not_saved`（「查词记录未保存」），
  **用户看不到究竟为什么没保存**，`runCatching` 捕获的真实 message 也不进 UI、不进日志。
- **F5/F6 完全静默**：bridge 层校验/解析失败没有任何日志或计数，QA 与开发都无法事后区分
  「用户没点」与「点了但被 bridge 拒了」。

### 位置 / lemma / entry / occurrence 的缺省情况（按要求逐项说明）

| 字段 | 当前取值 | 原因（**不伪造**） |
|---|---|---|
| `blockTextOffset` | **真实值**（块内字符偏移） | 由脚本 `text.slice` 前的累加长度算出，非推测 |
| `blockPath` | **真实值**（如 `html[1]/body[1]/p[3]`） | DOM 祖先链 `tagName[n]` 生成 |
| `contextBefore/After` | **真实值**，各截断 32 字符 | `text.slice(...)`，块间以 `' '` 断开 |
| `lemma` | **未产出**（无该字段） | 本轮**未接 tokenizer/lemma 归一化** |
| `VocabularyEntryId` | **留空 `null`** | 未接词表匹配链，**没有**可填的真值 |
| `OccurrenceId` | **留空 `null`** | 未接 occurrence 解析链，**没有**可填的真值 |
| `lexicalResolution` | 硬编码 `UNRESOLVED` | 诚实反映"未做词形解析" |
| `occurrenceResolution` | 硬编码 `UNRESOLVED` | 诚实反映"未做 occurrence 解析" |
| `chapterId` | 不设（事件列为 null） | 未接 IRM-013 章节缓存 |
| `algorithmVersion` | 不设 | 无算法参与 |

> 契约已强制这条纪律：`Events.kt:56-58` 要求
> `(occurrenceResolution == RESOLVED) == (occurrenceId != null)`，
> 即 **UNRESOLVED 时不允许携带 occurrenceId**。本轮所有事件均为 `null`，一致。

---

## 3. 设计问题（需编排层/规格拍板，DEV 未自行放宽契约）

### Q1（阻塞"失败时保留事实"）—— 契约无法表达"事实已取得但未持久化"

现状：`RecordResult` 只有 `Inserted / Duplicate / Rejected(reason)`。
F7/F8/F9 发生时，唯一合法的落点是 `Rejected`，而 `Rejected` **不携带任何事实**
（`Results.kt:63`）。也就是说：**契约层面没有"已取得但未落库的原始事实"这个位置**。

DEV **没有**为把它塞进 `learning_events` 而伪造 `sessionId`/`bookId`
（那会违反 `Events.kt:44-45` 的必需字段约束，并制造一条归属错误的事件）。

**最小修改建议（供拍板，本轮未实施）**：在 `RecordResult.Rejected` 上增加一个
**可空、供诊断用**的字段承载失败瞬间的事实快照，例如：

```kotlin
data class Rejected(val reason: String, val factSnapshot: RawLookupSnapshot? = null)
```

配合一个**非 `learning_events`** 的旁路（诊断/重投递队列），
使"事实已取得、落库失败"可被事后取回，而**不污染事件表语义**。

> **裁决结果（2026-09-24，编排层）**：**不采纳上述建议**。
> 见 [`docs/design/IRM Reader Word Interaction Failure Path Decision 2026-09-24.md`](../design/IRM%20Reader%20Word%20Interaction%20Failure%20Path%20Decision%202026-09-24.md)。
> 理由：调用方已持有 `RawWordInteraction`，在返回值里再放一份副本**不能让事实活过进程**；
> 数据库写失败时，依赖**同一数据库**的旁路表同样不可靠。
> **本轮行为保持不变**：继续如实显示「未保存」，**不生成假事件**；
> 数据库**有限重试**作为规格 F2 要求**并未取消**，归入 **IRM-024** 的失败恢复。
> 后果：**"点击事实已持久保留"仍是未达成能力**，不得据此关闭整个词点击薄片。

### Q2（可观测性缺口）—— bridge 静默丢弃不可区分

F5/F6 使「用户没点」与「点了但被拒」在事后无法区分。建议为这两条路径加**一个**
带唯一标识的日志行（不引新依赖、不改数据模型）。

> **裁决结果（2026-09-24，编排层）**：**采纳最小本地诊断，但不阻塞本轮收口**，
> 列为下一次相关生产改动的**非阻塞项**。
> 约束：只记录**脱敏、限流**的原因码 + 一次调用的短标识；
> **不得**记录原始 JSON、`surface`、上下文、nonce 或整章文字；**不得**写成学习事件。
> 边界：该诊断**只能证明 bridge 收到并拒绝了一次调用**，**不能证明用户真实点击**
> （EPUB 脚本也可能调用 bridge，且 F1–F4 在进入 bridge 前就已返回），
> 故**不得**以诊断计数替代 `isTrusted` 点击判定或 QA 的独立屏幕目标核验。

### Q3（非阻塞，事实性偏差，DEV 已记录未修）

`ReaderLookupFixture`（`ReaderLookupStore.kt:27-32`）以 **surface 全小写** 直接查表，
没有 lemma 归一化。实测证据（本轮真机模拟器 dump，见 §5-E）：

```
running => dictionaryHit=MISSING
went    => dictionaryHit=MISSING
saw     => dictionaryHit=1
better  => dictionaryHit=MISSING
```

QA 的 `dictionary.json` 期望 `run` 有结果；而生产 fixture 只有键
`apple / bank / run / saw`，**没有 `running`** → `running` 查不中。
`ReaderActivity.kt:194`（面板释义）与 `ReaderLookupStore.kt:71`（`dictionaryHit`）
**两处都用 `tap.surface` 直接查**，同样受影响。

这**不是**本轮引入的缺陷（属 IRM-014/018 的 lemma 与词典范畴），
DEV 未改动它，仅在此登记以保证 QA 不受误导。

---

## 4. 本轮改动

**生产代码：零改动。**

| 文件 | 性质 | 说明 |
|---|---|---|
| `app/src/androidTest/java/com/irm/irm/feature/reader/ReaderWordTapSelfCheckTest.kt` | **新增**（DEV 自测，7 用例） | 覆盖 QA 点名但此前无人跑过的最小可复现项。**其中 2 条经复核无效**（滚动/翻页，见 §9.1、§9.4），已改为"本样本不可验证"的记录；**有效断言为 5 条** |
| `.workbuddy/backup/ReaderActivity.kt.rwi-preMutat` | 新增 | 变异检验前的生产文件备份（已逐字节还原） |

**未触碰**：QA 独占的 `test-fixtures/reader-word-interaction/**`（只读）、
`qa/ReaderWordInteractionTest.kt`、`oracle.json`、`dictionary.json`；
共享构建文件与 `registry.json` 一概未动。

`ReaderActivity.kt` 变异检验后已逐字节还原，sha256 前后一致：
`E4E97AD912B0486D7BD31AB1D27E03C9B5B5F322CED7B78BE0D6E2D1A68A11FD`

---

## 5. 供 QA 复现的步骤（最小可复现条件）

前置：`$env:JAVA_HOME='D:\dev\jdk17'`、`$env:ANDROID_HOME='D:\dev\Android\Sdk'`，
AVD `IrmApi35`（`emulator-5554`）。

```powershell
# 构建 + 安装
.\scripts\gradle-windows.ps1 :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon
$adb='D:\dev\Android\Sdk\platform-tools\adb.exe'
& $adb -s emulator-5554 install -r 'E:\IRM\app\build\outputs\apk\debug\app-debug.apk'
& $adb -s emulator-5554 install -r 'E:\IRM\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk'

# DEV 自测（7 用例）
$base='com.irm.irm.feature.reader.ReaderWordTapSelfCheckTest'
& $adb -s emulator-5554 shell pm clear com.irm.irm.debug
& $adb -s emulator-5554 shell am instrument -w -e class $base com.irm.irm.debug.test/androidx.test.runner.AndroidJUnitRunner
# 期望：OK (7 tests)
```

| 项 | 用例 | 复现要点 |
|---|---|---|
| A | `appleAtBlockStartKeepsSourceRangeWithoutAnyEntry` | 普通词 `Apple` 段首；先断言 `vocabulary_entries` 计数为 **0**，再点；核对 `[0,5)`、`blockPath` 指向 `p[1]` |
| B | `riverWithNoDictionaryResultStillPersists` | `river` `[23,28)` 无词典结果，仍必须落 1 条；`dictionaryHit=false` |
| C | `commonWordTheIsNotFilteredOut` | 高频词 `the` `[19,22)` 不受停用词过滤 |
| D | `tapWithPreexistingVocabularyEntryKeepsIdenticalRawFacts` | 预置 `VocabularyEntry` 后点同一位置；**entry 不是交互前置**，位置事实逐字段不变 |
| E | ~~`scrollingWithoutTappingAddsNoLookup`~~ **该用例同样无效，见 §9.4**：本 fixture 正文仅 189 字符、无可滚动溢出，加正控后实测 `progression` 前后均为 `0.0` |
| F | ~~`pageNavigationWithoutTappingAddsNoLookup`~~ **该用例无效，见 §9.1**：本 fixture 单章节、按钮不可用，且用例点到了没有 OnClick 的 Icon 节点 |
| G | `persistFailureIsSurfacedAndWritesNoForgedEvent` | 删掉**本次**会话行（`learning_events.session_id` 外键 ABORT）→ 面板须显示「查词记录未保存」，且**不写任何伪造事件** |

> **G 的构造注意（DEV 踩到的坑，QA 请沿用）**：必须**只删本测试自己的会话**。
> 首版实现把该书全部会话删光，而 `learning_events.session_id` 是 `ON DELETE CASCADE`，
> 导致同一次 instrumentation 里**别的用例已落库的事件被连带删除**（实测
> 与 `commonWord…` 同跑时 `before` 由 0 变 1，产生假失败）。
> 这是自测脚手架缺陷，**不是生产缺陷**，已修正。

---

## 6. 本轮重新执行的门禁结果（原始结论行）

命令（`--no-daemon`，`--rerun-tasks` 强制真跑，非 UP-TO-DATE）：

```powershell
.\scripts\gradle-windows.ps1 :core:domain:test :app:testDebugUnitTest :app:lintDebug `
  :app:assembleDebug :app:assembleDebugAndroidTest --rerun-tasks --no-daemon
```

| 门禁 | 结果 | 原始数据 |
|---|---|---|
| 编译 | **BUILD SUCCESSFUL in 4m 8s** | 无 `e:`、无 FAILURE |
| JVM 单测 `:core:domain:test` | **classes=10 tests=50 failures=0 errors=0 skipped=0** | 含 `RawLookupContractTest` 4 用例全绿 |
| JVM 单测 `:app:testDebugUnitTest` | **classes=11 tests=113 failures=0 errors=0 skipped=0** | — |
| **JVM 合计** | **classes=21 tests=163 failures=0 errors=0 skipped=0** | XML mtime 窗口 `2026-09-24 19:32:47 → 19:33:10`（同一窗口） |
| lint `:app:lintDebug` | **Exit code 0**；XML 中 `severity="Error"` **0** 条、`severity="Warning"` **34** 条 | `abortOnError=true` 仍 BUILD SUCCESSFUL；34 条**全部**落在既有文件（`libs.versions.toml` 24、`strings.xml` 4、`ReaderActivity.kt` 2、`AndroidManifest.xml` 2、`ic_launcher.png` 1、`ReaderScreen.kt` 1），**本轮新增文件 0 条** |
| APK 构建 | **BUILD SUCCESSFUL**；`app-debug.apk` `2026/9/24 19:33:08`；`app-debug-androidTest.apk` `2026/9/24 19:33:11` | 两者均**晚于**源文件 mtime，产物为本次构建 |
| 产物指纹（本地） | app `831DB0304B694A10B1C998373550C8D709A47D5A9B455B21701BAF34D26A8426`<br>androidTest `22D8517404C08B3FF367AAB0E53855E45C2C6796D25C4AF5F0C9242DEB0D98DE` | — |
| **设备侧同一性** | device app sha256 = `831db0304b694a10b1c998373550c8d709a47d5a9b455b21701baf34d26a8426`，与本地**逐字节一致** | `run-as … cat base.apk \| sha256sum` |

> 上表为绿色门禁**最终确认轮**（变更全部落地后重跑）。此前另有一轮
> `BUILD SUCCESSFUL in 4m 24s` / 同样 163 用例全绿，两者结论一致；
> 最终轮 APK 指纹与早前一轮不同，是因为 `--rerun-tasks` 重新打包，属预期。

### 模拟器回归（`emulator-5554`，每轮前 `pm clear`）

| 套件 | 轮次 | 原始结论行 |
|---|---|---|
| **QA** `qa.ReaderWordInteractionTest`（8 用例） | 3 轮 + 末轮 2 轮 | **`OK (8 tests)`** ×5（14.743s / 14.561s / 14.096s + 末 2 轮） |
| **DEV 自测** `ReaderWordTapSelfCheckTest`（7 用例，**其中 2 条空绿见 §9.1/§9.4**） | 3 轮 + 末轮 2 轮 | **`OK (7 tests)`** ×5 |

> `OK (7 tests)` 只说明 7 条断言都通过，**不等于 7 条都有判别力**。
> 经复核，`pageNavigationWithoutTappingAddsNoLookup` 点到了没有 OnClick 的节点、
> `scrollingWithoutTappingAddsNoLookup` 在无溢出内容的样本上什么都滚不动，
> **两条均属"空绿"**（§9.1、§9.4）。**有效断言为 5 条。**

### 变异检验（证明 G 有判别力，不是空绿）

把 `ReaderActivity.kt:204` 的
`saved = result is RecordResult.Inserted || result is RecordResult.Duplicate`
临时改为 `saved = true`（即"失败不再显示"），重建后单跑 G：

```
java.lang.AssertionError: 失败态未在面板上显示
FAILURES!!!
Tests run: 1,  Failures: 1
```

结论：G 确实能捕获"保存失败却显示成功"的回归。
变异后已**逐字节还原**生产代码（sha256 与变异前相同，见 §4）。

---

## 7. 仍无法验证 / 明确未覆盖

1. **`RUNNING` 类词形与词典命中**：本轮未接 tokenizer/lemma，`running` 等屈折形
   在 fixture 中查不中（§3-Q3）。**未验证**，不得据 §6 绿灯推断其正确。
2. **QA 的 `dictionary.json` 未被生产加载**：生产用的是 `ReaderLookupFixture`，
   两者键集不同。QA 只能对"两边已明确同意的键"校验。**生产未实际加载 QA JSON**。
3. **`VocabularyEntry` 已存在时的"面板释义"路径**：用例 D 只验证了
   "entry 不是交互前置 + raw 事实不变"，**未**验证 entry 是否影响释义展示。
4. **真实磁盘满 / 数据库损坏**等 F9 的其它触发方式：本轮只用"会话行缺失"这一种
   真实可复现的 FK ABORT；其它底层故障**未验证**。
5. **F5/F6（bridge 静默丢弃）**：当前无日志，**无法从证据区分**，属 §3-Q2 缺口。
6. **真机**：本轮全部为 AVD（Android 15 / API 35 / x86_64）。规格点名必须真机的
   仅为 IRM-001/005/025，本薄片不在其列，但**真机行为本轮未验证**。
7. **失败后的事实持久恢复（Q1）**：**已裁决归入 IRM-024**，本轮**未实现、未验证**。
   已验证的只是「失败不显示为已保存、不写假事件」，**不是**失败事实的持久保留。
8. **bridge 拒绝诊断（Q2）**：已裁决为**非阻塞项**，本轮**未实现**；
   实施后须由 QA 核对原因码、限流与无原文泄漏。
9. QA 独占 fixture / 人工预期 / 测试**本轮未改动**；本文件不代替 QA 的测试报告。

---

## 8. 薄片状态

**本轮失败路径检查：可收口**（裁决见
[失败路径裁决记录](../design/IRM%20Reader%20Word%20Interaction%20Failure%20Path%20Decision%202026-09-24.md)）。
收口范围**仅限于**：失败路径逐点走查 + 「失败不显示为已保存、不写假事件」这一条已验结论。

**明确不随本轮一并关闭的**：

- **"点击事实已持久保留"是未达成能力**（Q1 归 IRM-024），不得据此关闭整个词点击薄片。
- **QA 尚未完成的用例**（RWI-01 已有 entry 子场景的全量口径、RWI-02、RWI-03、
  RWI-11 故障注入、RWI-12 词义）**仍未由 QA 关闭**。
- 因此：**不声称整个词点击薄片通过**；**未启动 `UserWordState` 投影**。
- 开始投影前只消费**确已持久化**的事件，**不把未保存点击推断成用户未求助**。

本轮交付：调用链走查、失败路径逐点清单（F1–F12）、Q1/Q2 裁决落痕、
DEV 自测 7 用例（5 轮全绿，**有效断言 5 条**——滚动与翻页两条为空绿，见 §9.1、§9.4）、
上述门禁与回归原始结论、以及 §9 对 Work Order1 审计三条的复核。

> `OK (7 tests)` 是**执行条数**，**不是**七条有效覆盖。翻页、滚动两条已判定不予采信，
> 分别改记为"本短样本不可验证"。QA 须用确有切章/页内翻页/滚动溢出的独立样本重测。

---

## 9. 对 Work Order1 审计（2026-09-24）三条的 DEV 复核

审计见 [`docs/audit/IRM Work Order1 Acceptance Audit 2026-09-24.md`](../audit/IRM%20Work%20Order1%20Acceptance%20Audit%202026-09-24.md)。
DEV 逐条复核后：**两条成立、一条需修正机制描述**。以下为实测证据。

### 9.1 成立：「翻页无事件」未有效施测（并修正机制）

**结论：审计的判定成立，但机制描述需两处修正。**

实测（临时探针，已删除；`emulator-5554`，本 fixture）：

```
PROBE readingOrder size = 1 :: [OEBPS/chapter.xhtml]
PROBE state = Ready(..., canGoPrevious=false, canGoNext=false)
PROBE unmerged=true  nodeCount=1  disabled=false hasOnClick=false
PROBE unmerged=false nodeCount=1  disabled=true  hasOnClick=true
```

- **修正 1**：审计称「按钮被设为 disabled」。更准确地说，`enabled=false` 确实已传入
  （`ReaderScreen.kt:309`），但**只在 merged 语义树里表现为 `disabled=true`**；
  在 **unmerged** 树中它只是一个 `disabled=false` 的 `Icon` 节点。
- **修正 2（这才是根因）**：我的用例用 `useUnmergedTree = true` 取到的正是那个
  **没有 OnClick 的 Icon 节点**，`performClick()` 因此**什么也没触发** ——
  测试证明的是「点一个没有点击动作的节点不产生事件」，**连"禁用按钮不产生日志"都没证明到**。
- 无论按哪种描述，**审计的实质判定成立**：该用例**未施加真实翻页**。
  `content.opf` 的 `<spine>` 只有 1 个 `itemref`，`readingOrder size = 1`。
- **该用例不足采信**，须用多章节 fixture 重做；在重做前不得据此声称"翻页无事件"通过。

### 9.2 成立：RWI-11 仍是未验收的映射／失败语义

- `ReaderLookupStore.kt:88-89` 固定写 `lexicalResolution = occurrenceResolution = UNRESOLVED`，
  生产链路**尚无** tokenizer / occurrence / locator / sentence 解析调用。
- 因此**不能**构造"尝试解析且失败"的真实故障，QA `RWI-11` 保持 `[BLOCKED]` 是正确的。
- DEV 侧立场（与本轮派单一致）：**不为不存在的调用链添加故障注入接口**。
  该验收范围应由负责人**正式调整**（移入 IRM-013/014 接通解析之后），
  或在接通后补齐；**在此之前不得以"默认为未解析"冒充通过**。

### 9.3 成立，且比审计所述更严重：含撇号普通词被截断

- `RawWordInteraction.kt:62` 的 `isLetter = /[A-Za-z]/` 是**纯字母**，故
  `:67-68` 的边界扩展在内部撇号处停止。
- 而**同一文件 `:38`** 的 bridge 校验是 `[A-Za-z]+(?:['’][A-Za-z]+)?`，**明确允许内部撇号**。
  **同一文件内两条规则自相矛盾**。
- 更强的一点：**既有 tokenizer 也认为内部撇号属于同一个词** ——
  `Tokenizer.kt:17,48-49` 注释与实现均把「内部撇号（直 `'` 或弯 `’`），前后均为字母/数字」
  作为同一 token（并打 `CONTAINS_INTERNAL_APOSTROPHE` 标记）。
  即：**生产 shell 的取词口径与本项目已冻结的分词契约不一致**，不只是"少识别一个词"。
- 偏移演算（源码级推演，`"I don't know"`，0 起、end 不含）：
  点 `d`(2) → `[2,5)` = `don`；点 `n`(4) → `[2,5)` = `don`；点 `t`(6) → `[6,7)` = `t`。
  两种情况**都不等于**完整 `don't [2,7)`。
- **状态：源码结论，尚未做设备复现** —— 与审计一致。需要一份含内部撇号的独立样本
  （正文词，非专有名词）与手算 oracle，再在设备上点击核对。

### 9.4 DEV 侧处置（2026-09-24 第二轮，按 `arbitration.md` 执行顺序第 2 条）

裁决见 [`docs/qa/reader-word-interaction/arbitration.md`](../qa/reader-word-interaction/arbitration.md)。
DEV 本轮完成的是**修正自己无效的自测**；生产代码一行未动。

**已做：**

1. **订正翻页自测**。删除无效的 `pageNavigationWithoutTappingAddsNoLookup`，
   替换为 `singleChapterFixtureHasNoTurnablePageSoFlipCoverageIsNotClaimed`：
   断言本 fixture 只有 1 章、`canGoNext/canGoPrevious` 均为 `false`，
   即**如实记录"本样本无法验证翻页"**，而不再以通过形式被误读为已覆盖。

2. **加正控后，发现滚动自测同样无效**（本轮新增证据，超出原审计范围）：
   给 `scrollingWithoutTappingAddsNoLookup` 加"滚动确实改变阅读位置"的正控后，
   实测**失败**：`AssertionError: 滚动未改变阅读位置 … Actual: 0.0`。
   原因是本 fixture 正文仅 **189 字符**、单屏可容纳，**没有可滚动溢出**。
   已同样改为 `singleShortChapterHasNoScrollOverflowSoScrollCoverageIsNotClaimed`，
   断言"本样本无可滚动溢出"。

3. **页内翻页不可观测的直接证据**（临时探针，已删除）：
   直接调用 `nav.goForward(animated = false)` 返回 `true`，但
   `progression` 始终 `0.0`、`href` 始终 `OEBPS/chapter.xhtml`：

   ```
   PROBE goForward=true
   PROBE hrefBefore=OEBPS/chapter.xhtml hrefAfter=OEBPS/chapter.xhtml
   PROBE progBefore=0.0 progAfter=0.0
   PROBE sameChapter=true progressed=false
   ```

   即：**在 189 字符的单章样本上，切章与页内翻页都无法产生可观测的位置变化**。
   这与裁决「多章节按钮只验证切章，不能代替同章内翻页」一致 ——
   **两条都需要 QA 的新样本**，DEV 自测侧已无可用手段。

4. **未改任何生产源码**：`ReaderActivity.kt` sha256 `E4E97AD9…8A11FD`、
   `RawWordInteraction.kt` sha256 `E2B9DD9D…611A`，与审计前**逐字节一致**。

**未做（等 QA 的前置件，不越过执行顺序）：**

- 9.3 的含撇号词设备复现：裁决要求 **QA 先提供独立正文样本与手算 `[start,end)`**，
  复现后 DEV 再修改生产 JS 取词边界。**QA 的 fixture 尚未交付**
  （`test-fixtures/reader-word-interaction/` 内文件 mtime 仍为 09-24 00:54–01:11），
  故 DEV **不动** `RawWordInteraction.kt` 的取词逻辑。
- 9.2 的 RWI-11：裁决要求 DEV **先给出最小方案与边界说明再实现**。见 §10。

### 9.5 DEV 自测的当前有效覆盖（据实）

| 用例 | 状态 |
|---|---|
| Apple 段首 / river 无结果 / the 高频词 | **有效** |
| 已有 VocabularyEntry 时点击 | **有效** |
| 保存失败显示「未保存」且不写假事件 | **有效**（附变异检验） |
| 单章样本无可翻页 | **有效，但只是"本样本不可验证"的记录**，非覆盖 |
| 单章短样本无可滚动溢出 | **同上** |

**DEV 自测不能替代 QA 关单**；上表仅说明 DEV 侧哪些断言有判别力。

---

## 10. RWI-11 最小解析失败路径：历史方案与落地边界

裁决要求 DEV「先给出接通现有解析能力的最小方案及失败结果/可控故障入口，
说明与 IRM-013/014 的边界，再实现可测试切片」。§10.1–§10.3 保留裁决前的方案原貌；
其中“尚未实现”等表述仅描述提案当时的状态，实际实现与修正见 §10.4–§11。

### 10.1 现状

`ReaderLookupStore.kt:88-89` 固定写 `lexicalResolution = UNRESOLVED`、
`occurrenceResolution = UNRESOLVED`，生产链路**没有任何解析调用**。
契约（`Events.kt:56-58`）要求 `(occurrenceResolution == RESOLVED) == (occurrenceId != null)`。

### 10.2 与 IRM-013/014 的边界（这是关键，不能让本切片越界）

| 能力 | 归属 | 本切片是否引入 |
|---|---|---|
| 章节抽取 / 分词 / lemma | IRM-009/010/011（**已 DONE**，纯 Kotlin，可用） | **只调用，不修改** |
| 词表匹配、occurrence 落库、章节缓存 | **IRM-013**（`IN_PROGRESS`） | **不引入**：本切片不建 occurrence 表记录 |
| 生产 Reader 词桥 | **IRM-014**（`BLOCKED`） | **不引入** |
| lookup 解析失败语义 + 可控故障入口 | **本切片（RWI-11）** | **是** |

即：本切片只做「**尝试解析 → 成功则记 RESOLVED + 事实，失败则记带原因的失败状态**」这一层，
**不**承担词表匹配与 occurrence 持久化。

### 10.3 最小方案（三步，全部可测）

1. **引入一个窄接口**（放在 `feature/reader`，不放 domain）：
   `WordResolver { fun resolve(surface: String, blockText: String, offset: Int): Resolution }`，
   `Resolution` 为 sealed：`Resolved(lemma, entryId?, occurrenceId?)` /
   `Unresolved(reason)` / `Failed(reason)`。
2. **生产实现只接已 DONE 的 IRM-010/011**（`Tokenizer` + `ConservativeLemmatizer`）：
   能做的是"分词 + 取 lemma"；`entryId`/`occurrenceId` 保持 `null`
   （**不伪造**，符合契约与铁律 §一.1）。
3. **可控故障入口**：`WordResolver` 在 `ReaderLookupStore` 构造处注入；
   生产默认实现抛不出异常时天然走 `Unresolved`。
   故障注入由 **QA** 用自己的 fake 实现触发（返回 `Failed`），
   从而验证：raw 行为保留、`lexicalResolution`/`occurrenceResolution` 显式反映失败、
   **不写伪造的 lemma/entry/occurrence**、事件数正确。

### 10.4 三点已裁决并落地（2026-09-25）

三点均已由编排层裁决，实现按裁决完成：

1. **边界认可**：只复用 IRM-009/010/011，不提前做 IRM-013/014。
2. **不新增 `FAILED` 状态**：`ResolutionStatus` 保持三态；新增受控枚举
   `ResolutionFailureStage{LEXICAL, LOCATOR, SENTENCE, OCCURRENCE}` 作为
   `LookupOpenedPayload.resolutionFailureStage`（可空，`null` = 没有记录失败，不能据此判断是否尝试）。
   新写事件 schema 版本递增为 **3**（`IrmVersions.EVENT_SCHEMA_WITH_RESOLUTION_FAILURE`），
   旧 payload 仍可解码，**未改 Room 表结构**。
   并加了契约约束：**payload 无 lemma 字段前，词法一律不得写 `RESOLVED`/`AMBIGUOUS`**。
3. **注入入口放 `feature/reader`**：`ReaderActivity.lexicalResolverOverride`（`@JvmStatic`）。

### 10.5 本切片的实际交付与证据

| 文件 | 性质 |
|---|---|
| `feature/reader/WordLexicalResolver.kt` | **新增**：`WordLexicalResolver` 接口 + 三态 `LexicalResolution` + 生产实现 `TokenizingLexicalResolver` |
| `core/domain/.../Events.kt` | **改**：新增 `ResolutionFailureStage` 与 payload 字段 + 契约约束 |
| `core/domain/.../Versions.kt` | **改**：新增 schema 版本 3 |
| `feature/reader/ReaderLookupStore.kt` | **改**：注入解析器；解析结果只落失败阶段码 |
| `feature/reader/ReaderActivity.kt` | **改**：注入入口 + 构造时读取 |
| `androidTest/.../ReaderWordTapLexicalFailureTest.kt` | **新增**：4 用例（正控 + 受控故障 + 抛异常 + `Unresolved` 无失败码，见 §11） |

实测：`ReaderWordTapLexicalFailureTest` **`OK (4 tests)` ×2**（§11 起为 4 例：正控 + Failed + 抛异常 + `Unresolved` 无失败码）。

> 早期版本的措辞"3 用例"已过期；回流修复后为 4 例。见 §11 的完整证据。

**正控证据（最要紧的一条）**：不注入 fake 时，包一层生产实现的探针被真实点击链路调用
（`seen` 含 `man`）；若注入入口不在调用链上，该用例会失败 —— 避免"注入了 fake 却根本没进链路"的假绿。
变异检验：把注入改回"永远用生产实现"后，该用例立刻报 `seen=[]`（§11.5）。

**受控故障证据**：注入 `Failed(LEXICAL)` 后，事件仍恰好 1 条、raw 五字段逐项与 oracle 相符、
`resolutionFailureStage == "LEXICAL"`、`lexicalResolution`/`occurrenceResolution` 仍为 `UNRESOLVED`、
**未写伪造的 lemma/entry/occurrence**。

**无失败记录 vs 明确失败**：注入 `Unresolved` 时 `resolutionFailureStage` 为空（不落键）；这不能证明解析器未尝试。

### 10.6 本切片**不能**关闭 RWI-11（裁决明确）

只覆盖**词法**阶段。**locator / sentence / occurrence 的未接通项继续保持 `[BLOCKED]`**，
不以一个 tokenizer fake 的通过代替整个 RWI-11。

### 10.7 注入时机的坑（本轮实测，务必遵守）

`@get:Rule` **在测试方法体之前**启动 Activity 并构造 ViewModel。
在方法体里赋值 `ReaderActivity.lexicalResolverOverride` **已经太晚** ——
实测工厂日志一直显示 `override=null`，正控用例报 `seen=[]`。

**正确做法**：用 `RuleChain.outerRule(注入规则).around(composeRule)`，
让注入规则先于启动 Activity 的规则执行。改后日志显示
`override=…ReaderWordTapLexicalFailureTest$resolverFor$1`，用例转绿（回流后为 4 例，见 §11）。

> 这正是"正控"价值的第二次兑现：没有正控，注入失效会表现为"用例全绿但什么都没测"。

### 10.8 含撇号词仍未修

`RawWordInteraction.kt` sha256 `E2B9DD9D…611A` **保持不变**。
按裁决，须**等 QA 提供独立正文样本与手算 `[start,end)` 并完成设备复现**后再改取词边界。

---

## 11. 第一切片独立走查回流项的 DEV 修复与自测（2026-09-25）

QA 走查见 `arbitration.md` 第 32–41 行。

**证据口径说明（据实，修正此前过强表述）**：五条修复中，**仅第 1 条**（异常保留事件）、
**第 2 条**（真实 tokenizer 判别样本）、**第 5 条**（注入正控清空计数）附有**变异检验失败证据**；
**第 3 条**（失败码语义）与**第 4 条**（schema v3 约束）依据**源码走查 + 契约/回归测试**，
未做变异。以下逐条标注各自的证据类型，不把未执行的变异称为已执行。

### 11.1 解析异常不再吞事件（回流第 1 条）

`ReaderLookupStore.recordLookup()` 用 `try/catch` 把解析器**抛出的异常**转成受控 `LEXICAL` 失败，
raw 点击照常落一条事件；异常消息不进 payload。

**判别力证据（变异检验）**：去掉该 `try/catch` 后，`throwingResolverStillPersistsRawLookup` 立刻失败：

```
java.lang.AssertionError: lookup event count did not reach 1; actual=0
Tests run: 1,  Failures: 1
```

`actual=0` 正是裁决描述的"事件尚未构造，raw 点击丢失"。变异后已**逐字节还原**
（`ReaderLookupStore.kt` sha256 `CC7596B3…4385`，前后一致）。

### 11.2 接入真实 tokenizer（回流第 2 条）

`TokenizingLexicalResolver` 现在调用真实 `Tokenizer.tokenize(...)`
（`WordLexicalResolver.kt:91`），**不再手工构造 `Token`**（已 grep 确认无 `Token(`/`Surface(` 构造）。
配置用 `DEFAULT_PROCESSOR_VERSION`。

**判别性断言**（`ReaderWordTapSelfCheckTest.resolverDiscriminatesTokenizerDigitsFlag`，**设备测试中的直接解析器断言**，计入设备自测、不计入 JVM 单测）：用 `mp3` 作判别样本 —— 真实 `Tokenizer.tokenize` 会给它打 `DIGITS` 标志，`ConservativeLemmatizer.candidates` 见 `DIGITS` 直接返回空候选 → 生产解析器得 `Unresolved`。这是**能拦住"绕过 Tokenizer"回归**的样本，因为若回退到手工构造空 flags 的 Token，`DIGITS` 不在 flags 里，结果必然不同：

**判别力证据（变异检验）**：把 `lemmatize()` 临时改成手工构造空 flags Token 后，该用例立刻失败：
```
java.lang.AssertionError: 真实 tokenizer 应对含数字词 'mp3' 返回 Unresolved（DIGITS 标志致空候选），实际=Resolved(lemma=Lemma(value=mp3), reason=EXACT)
Tests run: 1,  Failures: 1
```
`mp3` 不在 Reader bridge 允许的点击字符范围（`RawWordInteraction.kt:38` 只认字母+撇号），按裁定**仅作解析器级测试，不写成设备点击覆盖**。变异后已逐字节还原。

### 11.3 失败码语义与收敛（回流第 3、4 条）　[证据：源码走查 + 契约测试，未做变异]

- **语义更正**：`resolutionFailureStage == null` 的字段 KDoc 已改为**只表示"没有记录失败"**，
  明确**不**反推"未尝试"；不再给 `null` 偷加语义。
  （本切片 store 始终尝试解析，因此不引入"attempted"字段 —— 否则该字段恒为 true，无判别力。）
  同步更正了 `LexicalResolution.Unresolved` 与 `WordLexicalResolver.resolve()` 的 KDoc，
  不再用"未尝试"表述 `Unresolved`。
- **schema v3 约束**：带非空 `resolutionFailureStage` 的事件必须 `schemaVersion >= 3`，
  在 `LearningEvent` 与 `NewLearningEvent` **两处** init 都加了约束（`Events.kt:219,251`）。
- **词法入口只产 LEXICAL**：store 把任意 `Failed` 收敛为 `LEXICAL`，不把未执行的
  LOCATOR/SENTENCE/OCCURRENCE 阶段写进事件。

### 11.4 契约回归用例（回流第 4 条要求）　[证据：JVM 单测，未做变异]

`RawLookupContractTest` 新增 3 例（`50 → 53`）：

| 用例 | 断言 |
|---|---|
| `failureStageRequiresSchemaV3` | v2 + 非空失败码 → 拒绝；v3 → 接受 |
| `lexicalFailureStageCannotCoexistWithResolvedLexical` | 失败码 + `lexicalResolution=RESOLVED` → 拒绝 |
| `oldSchemaV2PayloadStillDecodes` | **固定 v2 JSON**（不含 `resolutionFailureStage` 键）经 `LearningEventPayload.serializer()` 反序列化 → 失败阶段为 `null`、rawSurface 保留 |

> `oldSchemaV2PayloadStillDecodes` 已从"构造 v2 Kotlin 对象"改为**用固定 v2 JSON 实际解码**，
> 经与落库读取相同的反序列化路径（`LearningEventPayload.serializer()`）验证旧 payload 可读，
> 此为本轮修正（QA 复核第 2 条）。

### 11.5 正控计数每轮清空（回流第 5 条）

`InjectResolverRule` 在 `evaluate()` 进入与 `finally` 退出时都重置 `calls`；
正控用例断言**本次调用数为 1**（`calls.count { it == "man" }`），不再只判 `contains`。

**判别力证据（变异检验）**：把 Activity 的注入改回"永远用生产实现"后，
正控立刻失败：`AssertionError: 注入的解析器未被真实点击链路调用：seen=[]`。
变异后已**逐字节还原**（`ReaderActivity.kt` sha256 `D8CF27FB…F4E9`）。

### 11.6 本轮门禁与回归

| 项 | 结果 |
|---|---|
| 编译 + JVM + lint | `BUILD SUCCESSFUL`；`core:domain` 53 tests、`app` 113 tests，**failures=0 errors=0 skipped=0**；lint **Error=0** |
| `ReaderWordTapLexicalFailureTest`（4 例） | **`OK (4 tests)` ×2** |
| `ReaderWordTapSelfCheckTest`（9 例） | **`OK (9 tests)` ×2** |
| QA `ReaderWordInteractionTest`（8 例） | **`OK (8 tests)` ×2** |
| 设备侧同一性 | app APK sha256 = `038E2B1362076C1B55ABDBCBA48D13B286EB311960F3F3BB95FED2BD7C0257D`，与本地**逐字节一致** |

此表记录 DEV 提供的运行结果；运行 QA 测试包不等于 QA 独立复测或关单。

### 11.7 仍未关闭（如实）

- **RWI-11 整体仍 `[BLOCKED]`**：locator / sentence / occurrence 未接通，本切片只覆盖词法。
- **含撇号词在本节记录时**未修；QA 后续复现及 DEV 修复见 §12。
- 切章 / 页内翻页 / 滚动三项覆盖仍等 QA 用有实际溢出与多章的样本重测（§9.1、§9.4）。
- 本文件不代替 QA 的测试报告与关单。



> 三点已于 2026-09-25 裁决，接线**已实现并实测**（见 §10.4–§10.6）。

## 12. QA 撇号样本回流后的 DEV 修复与自测（2026-09-25）

QA 在独立的 `test-fixtures/reader-word-interaction/arbitration/oracle.json` 中手算六个
`[start,end)`，并用设备上的真实触摸复现 `Don't` / `can’t` / `river’s` 两侧点击被拆为
`Don` / `t`、`can` / `t`、`river` / `s`。DEV 据此只改
`RawWordInteraction.kt` 的 JS 取词边界：字母仍属词；直撇号或弯撇号只有在左右**紧邻字母**时属词。
点击位置的初判和左右扩展共用这条规则。原有块间分隔空格与 bridge 的 surface 校验未改。

DEV 在 `ReaderWordTapSelfCheckTest.internalApostrophesKeepWholeWordFromBothSides` 使用独立合成正文
` 'Don't' can’t river’s '`，对三个词各从撇号两侧施加一次真实触摸。六次均断言完整 raw、
块内起点、前后上下文及每次恰好一条 lookup；外侧与孤立撇号不在断言的 surface 内。
此自测不替代 QA 用原样本回归，也不自行关闭 QA-001。

| DEV 验证项 | 本轮原始结果 |
|---|---|
| 构建、JVM、lint | `BUILD SUCCESSFUL in 3m 17s`；`core:domain` 54、`app` 113，failures/errors/skipped 均 0；lint Error=0 |
| 最终测试 APK 重编译 | `BUILD SUCCESSFUL in 2s` |
| DEV 自测类（AVD `emulator-5554`，API 35） | 两轮 `OK (10 tests)`，`Time: 12.107` / `Time: 11.299`；原始输出 `.workbuddy/run-logs/rwi-dev-selfcheck-apostrophe-edge-r{1,2}.txt` |
| APK SHA256 | app `126A738332FCF893C6EA7BFDE6589DAD295517A523FFD365D29BC2D9A03C628A`；test `1F3B32C798A12AE172894ABD52E20A92DC5BDF13A11EB132D103540CC5E37072` |

RWI-11 的 locator / sentence / occurrence 路径继续 `[BLOCKED]`。Work Order1 不因 DEV 自测转为 PASS。

---

## 13. locator / sentence 失败语义接线（RWI-11 第二切片，2026-09-25）

按裁决「DEV 接通 locator、sentence、occurrence 的真实生产路径及可注入失败语义」，
并在**不越 IRM-013 边界**的前提下推进（经确认：只做失败语义接线，不实现匹配/落库）。

**occurrence 为什么没做**：IRM-013（词表匹配 + 章节缓存 + occurrence 落库）仍为 `IN_PROGRESS`
且尚无实现（`data/occurrence`、`textprocessing/match`、`domain/vocabulary` 均不存在）。
`occurrenceId` 只能来自真实匹配+落库链，本切片**不伪造**，故 occurrence 保持 `[BLOCKED]`，
store 不写 occurrenceId、不产 OCCURRENCE 失败码。

### 13.1 新增/改动文件

| 文件 | 性质 |
|---|---|
| `feature/reader/WordPositionResolver.kt` | **新增**：`WordPositionResolver` + 三态 `PositionResolution`；`DefaultWordPositionResolver` 用**真实章节文本**定位块与句子；`ChapterTextProvider` 隔离 Readium 依赖 |
| `feature/reader/ReaderLookupStore.kt` | **改**：注入 `positionResolver`（默认 null）；词法失败时**短路**，不进入位置解析 |
| `feature/reader/ReaderActivity.kt` | **改**：新增 `positionResolverOverride` 注入入口 |
| `app/src/test/.../WordPositionResolverTest.kt` | **新增 JVM 单测 8 例（实测，QA 独立复核一致；原写 9 例系笔误，已更正）** |
| `androidTest/.../ReaderWordTapLexicalFailureTest.kt` | **改**：新增 7 例（locator/sentence/抛异常/Resolved/Unresolved/正控/短路） |

### 13.2 真实生产路径（不是伪造的失败路径）

locator/sentence **确实能真实执行**：`ReadiumChapterResourceReader.read(spineIndex, href)`
可从活着的 `Publication` 取真实章节字节，`DefaultChapterTextExtractor` 转成 `ChapterText`，
再按块定位与句切分。失败发生在真实环节（href 取不到文本、块序号越界、偏移超出块、
句切分定位不到），**不是编造的分支**。

**关键修正（本轮自查发现并修掉的真 bug）**：`blockTextOffset` 是**块内**偏移，
早期实现按"块长前缀和"选块，多个块都能容纳同一偏移 → 稳定错到第 0 块。
被新增 JVM 单测 `resolvesTheCorrectBlockAmongSeveral` 抓出（`expected:<1> but was:<0>`）。
已改为用 `blockPath` 末段 `p[n]` 序号选块，序号越界按 LOCATOR 失败，**不就近猜块**；
并补 `sameInBlockOffsetDifferentBlockPathLandsOnDifferentBlocks` 作判别性反例。

### 13.3 失败码与短路语义

- 失败阶段字段是单值：按**实际执行顺序**取**首个失败**，已先失败的阶段不被后续覆盖。
- **词法失败时短路**：不进入位置解析（词法失败时块/句解析不该被当作有效输入）。
- 位置解析**抛异常**同样保留 raw 事件（与词法同一纪律），异常文本不入 payload。
- 位置 `Resolved` / `Unresolved` 均**不落**失败码。

### 13.4 本轮证据（据实分类）

| 用例 | 证据类型 |
|---|---|
| `lexicalFailureShortCircuitsPositionResolution` | **变异检验**：去掉 `failureStage == null &&` 守卫后 → `AssertionError: 词法失败后不应再执行位置解析，实际=[man]`；已逐字节还原（`ReaderLookupStore.kt` `32B1A021…AE21`） |
| 其余 locator/sentence 用例 | **源码走查 + 用例执行**，**未做变异** |
| `WordPositionResolverTest`（**8 例** JVM） | **JVM 单测**（含 2 例判别性反例） |

### 13.5 门禁与回归

| 项 | 结果 |
|---|---|
| JVM | `core:domain` **54** tests、`app:testDebugUnitTest` **121** tests，failures=0 errors=0 skipped=0 |
| lint | **Error=0** |
| `ReaderWordTapLexicalFailureTest`（11 例） | **`OK (11 tests)` ×2** |
| `ReaderWordTapSelfCheckTest`（10 例） | **`OK (10 tests)` ×2** |
| QA `ReaderWordInteractionTest`（8 例） | **`OK (8 tests)` ×2** |
| QA `ReaderArbitrationTest`（13 例） | **12 通过 / 1 失败**；唯一失败是 QA 已记录的**纵向滚动未覆盖**（`locator=0.0 -> 0.0`, `anchor top 0->0`），与本轮改动无关 |
| 设备同一性 | app APK sha256 `19789A32127064A49E3AEBCDD78CDFA665D09188871993417C511108C285E132`，与本地**逐字节一致** |

### 13.6 环境坑（本轮实测，务必遵守）

首次跑 11 例时 **11/11 全失败**，报 `Reader has no visible WebView`。
根因是设备 `mWakefulness=Asleep` —— 正是 `_shared/device-guide.md` 记录的陷阱。
执行 `svc power stayon true` + `KEYCODE_WAKEUP` 后全部转绿。
**该轮为无效环境轮次，不得归为产品回归。**

### 13.7 未关闭（如实）

- **RWI-11 整体仍 `[BLOCKED]`**：occurrence 生产路径未接通（依赖 IRM-013 实现）。
- 纵向滚动仍未被覆盖（需可滚动样本，QA 已记）。
- `DefaultWordPositionResolver` **尚未接入生产默认路径**（`positionResolverOverride` 默认 null）：
  Reader 目前没有把 `Publication` 暴露给 store 的现成通道，接默认路径需先解决该依赖注入，
  属下一步；本轮交付的是**可注入的完整生产实现 + 失败语义**。
- 本文件不代替 QA 的测试报告与关单。

---

## 14. QA-002/003/004 回流修复（2026-09-25）

QA 独立反例（`WordPositionMappingQaTest`，6 例）**全部通过**：`6 tests / 0 failures`。
本轮**未修改 QA 测试与预期**。

### 14.1 QA-002 块映射：两个坐标系无法只靠 blockPath 对齐

**根因（比原描述更根本）**：`blockPath` 末段的 `p[n]` 是 **DOM 同标签兄弟序号**，
而抽取器的块序列是**全章块级元素按文档序**、且只为有自身内联文本的元素发块。
两者不是同一坐标系；且 `TextBlock` **不记录嵌套深度**，`p[1]` 与 `div[1]/p[1]`
末段完全相同，**单凭路径在原理上无法唯一区分**。

**修法（两层）**：

1. **生产路径**：JS 新增 `blockIndexOf()`，按抽取器同一规则（跳过隐藏、只数有自身内联文本的块级元素）
   算出块下标并随点击上报；`RawWordInteraction` 新增 `blockIndex`（**放在末位、带默认值**，
   以免破坏 QA/DEV 既有按位置传参的构造）。解析以该字段为准。
2. **回退路径**（无 DOM 的 JVM 调用方）：`BlockPathIndex` 用末段标签的 `BlockKind` 过滤候选，
   再用**内容唯一性**（块内确实含点击词 `surface`）核对；**候选不唯一时显式判 LOCATOR 失败**，
   不猜块、不返回伪 `Resolved`。

首次尝试仅用 `kind` 取第 n 个，`nestedPPathMustFindNestedParagraph` 仍失败
（`div[1]/p[1]` 被当成第一个 `p`）；补上内容唯一性核对后通过。

### 14.2 QA-003 句子半开区间

`StatementLocator.locate` 命中判断改为 `start <= wordStart && wordEnd <= end`：
半开区间不得包含前句 `end`，且**整个词须落在同一句内**（不止看词首）。
保留 2 参重载（QA 直接调用 `locate("Go!Next", 3)`），另加 3 参重载做整词判定。

### 14.3 QA-004 缺资源的失败阶段

`ChapterTextProvider` 返回 `null` 表示**已发起真实资源获取但取不到**，
现返回受控 `Failed(LOCATOR)` 而非 `Unresolved`；`null` 与"未尝试"语义就此分离。

### 14.4 DOM 偏移折算的诚实边界

抽取器只保存**折叠后**文本，原 DOM 文本已丢弃，故无法精确反推
（`"One        two."` 偏移 11 → `"One two."` 长度 8）。
`DomOffsetFolder` 按"折叠只会让文本变短"这一单调事实做投影：
偏移在长度内恒等返回；越界则投影到归一化文本中末个可折叠空白的位置。
**这是投影而非精确还原，已在 KDoc 写明。**

### 14.5 本轮证据

| 项 | 证据类型与结果 |
|---|---|
| QA 六条反例 | **`6 tests / 0 failures`**（未改 QA 测试） |
| 块映射修法判别力 | **变异检验**：退回"按 kind 取第 n 个"→ `nestedPPathMustFindNestedParagraph` 立刻失败；已逐字节还原（`WordPositionResolver.kt` `F1E7D75E…408E`） |
| DEV 自测口径更正 | `WordPositionResolverTest` 实测 **8 例**（原交接写"9 例"系笔误，已更正，与 QA 独立复核一致） |
| JVM | `core:domain` **54**、`app:testDebugUnitTest` **129**，failures=0 errors=0 skipped=0 |
| lint | **Error=0** |
| 设备 | `LexicalFailure` **OK (11)**、`SelfCheck` **OK (10)**、QA `ReaderWordInteractionTest` **OK (8)** |
| QA 仲裁套件 | **18 例 / 1 失败**；唯一失败仍是已记录的**纵向滚动未覆盖**（`locator=0.0 -> 0.0`, `anchor top 0->0`），与本轮无关 |

### 14.6 未关闭（如实）

- **RWI-11 整体仍 `[BLOCKED]`**：occurrence 依赖 IRM-013。
- **默认生产路径仍未接线**：按仲裁，须**先**让映射稳定被 QA 原样本复测通过，**才**推进
  `Publication → 章节资源 → ChapterTextProvider → 默认点击` 接线；本轮不越这一步。
- 纵向滚动、历史真实 v2 payload 仍缺验收证据。
- 本文件不代替 QA 的测试报告与关单。
