# IRM-005 / V01 执行报告 —— 正确 occurrence 与重排（F01 / F02 修复）

日期：2026-09-16（AVD 轮次 上午 / **真机轮次 下午，见 §9.1**）。执行方：IRM-005 修复执行代理（reader-agent 角色）。
输入：`docs/qa/IRM-005/report.md`（005 一级架构产品审计，**F01 / F02 / V01 为本轮唯一主要输入**）。
本报告**不修改 registry**，不宣布 005 PASS / DONE / GO。

---

## 0. 一句话结论

### AVD（2026-09-16 上午）
V01 在 AVD 上跑通两轮：**预注册固定分母 96/96 命中正确正文 occurrence**，
错目标 / 歧义 / 未测 / 无法测量**全部为 0**；原 `30/32` 的失败在**新判据**下不再出现，
但**旧判据的历史失败记录原样保留**；**跨块假词控制项 4/4 仍然误匹配**（本轮由独立 oracle 证实，
不再是推测）。

### 真机（2026-09-16 下午，§9.1 新增）
同一套 `Irm005V01Test` 已在**点名必须真机的小米平板5**上补跑完毕（`OK (4 tests)` 两轮，逐行 0 差异），
**`caretRangeFromPoint` 在 MIUI 内核上可用**。但**真机没有复现 AVD 的 96/96**：

| 条件 | 主分母 | 失败 |
|---|---|---|
| AVD | **96/96** | 仅跨块控制 4/4 |
| 真机·横屏（用户当前设置，`column-count=2`） | **84/96** | complex-markup 10 条标定退化 + `s015/s017→s018` |
| 真机·竖屏（对照，`column-count=1`） | **94/96** | `s023/s025→s026` |

受控对照实验把差异归因为**两个独立问题**：
① **排版相关的装饰包围盒重叠**（换排版就换一组词中招，数量恒为 2/32）—— 产品侧问题，需 §11-6 裁决；
② **测试标定的鲁棒性**（坏标定被表述成 `TAP_DRIFT`）—— 测试工具问题，需 §9.1.5。
**跨块假词 4/4 误中在三种条件下全部复现**，是与设备无关的最稳定缺陷。

> ⚠️ **不得把 §9.1 读成"真机也 96/96"**；也**不得**把 AVD 的 96/96 当作真机证据。
> **"真机未跑"这一阻塞已关闭；"真机达标"没有成立。**

---

## 1. 修改了哪些文件

### 新增

| 文件 | 作用 |
|---|---|
| `spikes/readium-word-interaction/corpus/build_oracle.py` | **离线正文 oracle 生成器**：直接解析 EPUB 源 XHTML，按固定块级规则 + 固定字符偏移定位每个目标词。不经过 Readium、不读装饰 rect。 |
| `app/src/debug/assets/irm005/irm005-oracle.json` | 生成的 oracle（100 条）。**唯一落点是 debug assets**（设备只能读 assets）。sha256 `74070c58…683c32`，条数 100（96 `IN_BLOCK` + 4 `CROSS_BLOCK_ONLY`）。 |
| `app/src/debug/assets/irm005/irm005-oracle.js` | 设备侧正文 oracle：块枚举 → 字符区间 `Range` → `getClientRects()` → 中间字符点；`caretRangeFromPoint` 独立探针。**不注册监听、不改 DOM、不写 bridge。** |
| `app/src/debug/java/com/irm/irm/spike/Irm005OracleModel.kt` | oracle 模型 + 解析（纯 JVM）。 |
| `app/src/debug/java/com/irm/irm/spike/Irm005OracleTally.kt` | **F01 判定** + **F02 固定分母统计** + 能力分栏 + 设备侧 JS 结果解析（纯 JVM）。**§9.2 后新增**：`CALIBRATION_SUSPECT` 判定、`CalibrationEvidence`、按 `column-count` 分列、能力分栏第 3 栏。 |
| `app/src/debug/java/com/irm/irm/spike/Irm005Stability.kt` | 重排 / 旋转 / 切章往返的**同一正文 occurrence**判定（纯 JVM）。 |
| `app/src/androidTest/java/com/irm/irm/spike/Irm005V01Test.kt` | V01 执行链（**5 个用例**）。**自带 Harness 副本**，历史 A1~A8 文件一字未改。**§9.2 后**：标定证据结构化回传 + 每条观测带 `columnCount` + 报告按列分列 + **fault-injection 用例**（§9.2.4）。 |
| `app/src/testDebug/java/com/irm/irm/spike/Irm005OracleTallyTest.kt` | 本机单测，锁死 oracle 钉子和 F01/F02 口径。**§9.2 后 14 → 20 项**，新增 6 项钉住标定分流、跨排版分列与注入机制。 |

### 修改（均为最小改动）

| 文件 | 改了什么 | 为什么必须 |
|---|---|---|
| `Irm005TapTally.kt` | 新增 `accuracyFixed()`（预注册固定分母）；反向控制新增 `misMatchedOther`，`correctRejections` 只认 `NO_EVENT` | F02：漏测不得缩分母；误中另一词不算干净拒绝 |
| `Irm005TruthPins.kt` | 新增 oracle 的 `ORACLE_SHA256` / `ORACLE_ENTRY_COUNT` / `verifyOracle()` | oracle 与真值表同样要防漂移 |
| `Irm005Acceptance.kt` | 新增 oracle 注入 / `locate` / `oracleRects` / `caretAt` / 翻页 / 方向请求 / 表访问器 | V01 的设备操作面 |
| `SpikeActivity.kt` | 启动时加载 oracle 并校验钉子；记录页号；把 `event.point` 按 dpr 换回 CSS px 存证 | oracle 硬失败防线 + 位置证据 |
| `SpikeRuntime.kt` | 新增 `lastPageIndex/lastPageCount/devicePixelRatio` | 分页位置与坐标换算 |
| `Irm005ProbeState.kt` | `TapRecord` 增 `pointCssX/pointCssY`（默认 null） | 留证"Readium 自己认为激活发生在哪个 CSS 点" |
| `app/src/debug/AndroidManifest.xml` | SpikeActivity 增 `android:configChanges="orientation\|…"` | **旋转不重建 Activity**（debug-only，release 不含） |
| `Irm005TestFiles.kt` | 新增 `ORACLE_ASSET` | 单测读 oracle |

### 明确**未**改动

`Irm005AcceptanceTest.kt`（历史 A1~A8 一字未动）、`irm005-visibility.js`、
`core/domain/**`、`workorders/registry.json`、构建文件、familiarity / learning event 下游。

---

## 2. F01 是怎么修的

**缺陷**：旧 A1 的施测点是**从被测装饰自己的 rect 取中心**，判据只有 `actualId == word.id`。
这只能证明"某个装饰能被点击并回传自身 id"，**不能**证明"动作命中了正文里那一次 word occurrence"。

**修法（建立独立于装饰 rect 的正文 oracle）**

1. **离线 oracle**（`build_oracle.py`）：按固定规则枚举叶块（`p,h1..h6,li,blockquote,td,dd,dt,figcaption,pre,div,aside,section,article,figure,header,footer,main,ul,ol,dl,table,caption`），
   用真值表自带的 `before+surface+after` 作锚，在**块文本用分隔符拼成的全文**中做精确匹配 →
   得到 `(blockIndex, charStart, charEnd, surfaceInBlock, blockOccurrenceIndex, documentOccurrenceIndex)`。
   `before/after` 的空白按 `\s+` 容忍，**surface 逐字符精确**（NBSP / 软连字符保留语义）。
   若 surface 只在"**硬拼接**（无分隔符）"后才成立 → 判 `CROSS_BLOCK_ONLY`（正文里不存在该词）。
   交叉核对：独立推出的跨块集合必须等于真值表 `expectedToFail`，否则生成器直接报冲突（当前 conflicts=0）。
2. **设备侧**：用该 `(blockIndex, charStart, charEnd)` 在**正文块**上建 DOM `Range`，
   `getClientRects()` 取字符级几何，施测点取**中间那个字符自身矩形的中心**（不是整词 boundingRect 中心，
   后者在词跨行时会盖住两行之间的空白）。装饰 rect 只作诊断量 `decoOverlapOracle`。
3. **独立 caret 探针**：在施测点上调 `document.caretRangeFromPoint(cssX, cssY)`，
   由浏览器回答"这个点下面是哪个块的第几个字符"，再与目标区间比对。这条路径**完全绕开装饰与 Readium**。
4. **判定升级（8 类，全部显式）**：`VERIFIED` / `CALLBACK_ONLY`（回传 id 对但没证明点中目标字符 ——
   旧口径的盲区）/ `WRONG_TARGET` / `AMBIGUOUS`（点同时落在 ≥2 个真实目标字符区间内）/
   `TAP_DRIFT` / `NO_EVENT` / `ORACLE_UNMEASURABLE` / `NOT_PROBED`。
   只有 `VERIFIED` 进分子。
5. **重复词**：`repeatInParagraph` 6 条由 `charStart` 精确区分（同一块内第 0/1/2 次出现），
   `documentOccurrenceIndex` 留证；歧义集按字符区间求交，不按文本相等归属。
6. `soft-hyphen` / inline / 跨 block 控制项全部继续纳入（见 §5）。

**没有做的事**：没有改 domain model、没有新增类层级到 domain、没有 fork Readium。

---

## 3. F02 是怎么修的

| 审计点 | 修法 | 落点 |
|---|---|---|
| accuracy 分母 | 新增 `accuracyFixed() = VERIFIED / 预注册固定分母`，**作为唯一对外口径**；原 `accuracy()` 降级为"施测内条件口径（仅诊断）" | `Irm005OracleTally.Bucket` / `Irm005TapTally.Tally` |
| notProbed / 未测 | 固定分母**不因漏测缩小**；未测项**逐个点名**（含 `无记录` 情形） | 同上 |
| 反向控制统计 | 旧实现把 `MISMATCH` 算成 `correctRejections`；现在只有"**完全没有激活**"算干净拒绝，另分 `misMatchedOther` | `Irm005TapTally.ExpectedFailTally` |
| 越界控制更严 | 只看"有没有被点中"不够：**只要 Readium 解析出了装饰**就记 `FALSE_MATCH_RESOLVED`（旧口径会漏） | `Irm005OracleTally.classifyControl` |
| 装饰回调 ≠ occurrence | 能力拆成四栏：装饰回调 / 正确 occurrence / 可见性 / UX 与性能；后两栏在 V01 恒为 `NOT_MEASURED_IN_V01`，**不允许被别的栏覆盖** | `Report.capability` |
| 单一总 GO | 代码里不存在任何"总 GO"字段；报告只给分栏结论 | 同上 |
| 原门槛失败记录 | **未修改**：`30/32 = 93.75%` 与其"两轮一致"作为历史事实原样保留；本轮不重算旧口径，也不声称旧门槛已通过 | `docs/spikes/IRM-005.md` §8.2/§8.4 未动 |

---

## 4. V01 的测试设计

**设备/构建绑定（本轮比历史更完整）**

| 项 | 值 |
|---|---|
| 设备 | `sdk_gphone64_x86_64 / emu64xa / Android 15 / API 35 / x86_64`（AVD **IrmApi35**） |
| 屏幕参数 | CSS 视口 393×722，`devicePixelRatio=2.75`，`column-count=1` |
| 源码版本 | git HEAD `8943de0`（本轮改动为未提交工作树，见 `git status`） |
| APK | app `629e7eb9…9bbd7`(32,755,916 B) / androidTest `173fce1e…58e24`(1,241,197 B) |
| oracle | sha256 `74070c58…683c32`，100 条（钉子 `Irm005TruthPins.ORACLE_SHA256`） |
| 真值表 | baseline `3ea6c7ab…5a0c5a`(64) / synthetic `60d2fb11…cc3b84`(36)（钉子未改） |
| 命令 | `am instrument -w -r -e class com.irm.irm.spike.Irm005V01Test`（绕开 UTP） |
| 结果 | 两轮均 `OK (4 tests)`，`Time: 167.458s` / `167.810s` |
| 触摸量 | 131 次真实触摸/轮（96 主分母 + 4 控制 + 31 稳定性相位） |
| 原始日志 | `.workbuddy/run-logs/v01-round{1,2}-logcat.txt`（255 行/轮）、`v01-round{1,2}-instrument.txt`、`v01-apk-fingerprint.txt`、`v01-dryrun-logcat.txt` |

**判据链（每次触摸走完 5 步）**：oracle 定位 → （必要时用 Readium 自己的翻页把目标带入视口）→
标定换算到屏幕坐标 → 真实 `UiAutomation` 触摸 → 页面自报 `clientX/clientY` + `caretRangeFromPoint` +
歧义集（目标字符区间求交）+ Readium 回传 id。

**预注册固定分母**：主分母 96（baseline 64 + synthetic 32）、控制 4、reflow 4、rotation 3、chapterReturn 5。
分母在 `irm005-oracle.json` 里写死并由 `OracleParser` 校验自洽（`mainDenominator != mainSet.size` 直接抛异常），
所以"跑完改分母"做不到。

**覆盖矩阵**：普通 occurrence（baseline 64 条） / 重复上下文（repeatInParagraph 6） / soft-hyphen（4） /
inline（6） / 跨 block 控制（4） / 非初始位置字号变化（4 条，块索引>0 且资源非该书首个文档，1.0→1.5→1.0） /
旋转（3 条，竖向→横向→竖向） / 切章后返回（5 条，全部资源走完后倒序回到各资源复核）。

**跨排版维度（2026-09-16 真机复跑后新增，见 §9.2.2）**：每条观测额外记录当时的
`column-count`（设备侧 `getComputedStyle`，解析失败给 `null`），汇总时**按列分列独立算率**，
并由能力分栏第 3 栏给"每一列是否都达标"的结论。**理由**：同一份 APK 在 1 列 / 2 列下
失败样本会换人（`s023/s025→s026` vs `s015/s017→s018`，数量恒 2/32），合并报数会让达标列掩盖不达标列。
**单列轮次的结论不得外推为"跨排版达标"。**

**重排身份判据（替换旧 A3 的"locator 字符串没变"）**：同一 id 在各相位的
`(blockIndex, charStart, charEnd, surfaceInDom)` **四元组必须逐项相等**，且每次触摸回传 id 仍等于目标。

---

## 5. 每个固定样本的结果统计（第一轮 = 第二轮，逐行可比）

| 组 | 固定分母 | VERIFIED | 其他 | accFixed |
|---|---:|---:|---|---:|
| high-risk 合成 主分母 | 32 | **32** | 全部 0 | **1.0000** |
| ├ inlineTagSplit | 6 | 6 | — | 1.0000 |
| ├ nbspInsideWord | 4 | 4 | — | 1.0000 |
| ├ nbspAroundWord | 4 | 4 | — | 1.0000 |
| ├ **softHyphen** | 4 | **4** | — | 1.0000 |
| ├ apostrophe | 4 | 4 | — | 1.0000 |
| ├ hyphenCompound | 4 | 4 | — | 1.0000 |
| └ repeatInParagraph | 6 | 6 | — | 1.0000 |
| epub2-reflowable（baseline） | 20 | 20 | — | 1.0000 |
| epub3-reflowable（baseline） | 34 | 34 | — | 1.0000 |
| complex-markup（baseline） | 10 | 10 | — | 1.0000 |
| **主分母合计** | **96** | **96** | **0** | **1.0000** |
| **越界控制**（正文里不存在该词） | 4 | 干净拒绝 **0** | 误中自身 **4** | cleanRejectRate **0.0000** |

`CALLBACK_ONLY / WRONG_TARGET / AMBIGUOUS / TAP_DRIFT / NO_EVENT / ORACLE_UNMEASURABLE / NOT_PROBED`
在主分母 96 条上**全部为 0**；`notProbed=0`、`noEvent=0`、`duplicates=[]`。

**两轮可重复性**：两份 255 行日志去除时间/PID/坐标数值后逐行比对，
**唯一差异是 10 行 `applyMs` 耗时**（其余全部逐字符相同）。

---

## 6. 是否仍有错目标 / 歧义 / 未测

| 类别 | 结果 |
|---|---|
| 错目标 WRONG_TARGET | **0 / 96** |
| 歧义 AMBIGUOUS | **0 / 96** |
| 只认证装饰 id CALLBACK_ONLY | **0 / 96** |
| 点击漂移 TAP_DRIFT | **0 / 96** |
| 无事件 NO_EVENT | **0 / 96** |
| 无法测量 ORACLE_UNMEASURABLE | **0 / 96** |
| 未测 NOT_PROBED | **0 / 96**（含 1 次翻页后补测：`s015` CH_BACK 翻 1 页 → `page=1/2`，随后 VERIFIED） |
| **越界控制 误匹配** | **4 / 4**（`s033 greenhouse` / `s034 sandstone` / `s035 railway` / `s036 landmark`，装饰**均存在**且**均被激活**） |

> 第一次 AVD 试跑暴露并已修掉一个**测量口径缺陷**：`oracleRectsForHref` 原先只按 href 过滤，
> 而三本 baseline 语料的正文都叫 `OEBPS/chapter1.xhtml`，于是别的书的条目被算进本页歧义集
> （complex-markup 的 `w060` 与 epub3 的 `w039` 互相"歧义"）。修正为**同时按 bookId 过滤**后，
> 两处 AMBIGUOUS 消失且两轮复现为 VERIFIED。该缺陷只影响歧义集，不影响其它判据；
> 试跑日志留在 `v01-dryrun-logcat.txt`。

---

## 7. 原 `30/32` 问题现在是什么结果

**历史事实（原样保留，未修改）**：合成高风险 N=32，两轮均 `30/32 = 93.75%`，
失败为 `s015->s018`、`s017->s018`（soft-hyphen 两个词被误归属到同段最后一个词）。

**本轮（新判据）**：同样这 32 条，`VERIFIED = 32/32`，其中 softHyphen `4/4`。

**必须讲清楚的三点，不许混为一谈：**

1. 两个数字量的**不是同一件事**。旧口径的真值取自**装饰 overlay 自身 rect 的中心**；
   本轮真值取自**目标字符的字形中心**并额外要求 caret 独立确认。
   `93.75% → 100%` 的差额由**施测点选取方式**解释，不是"同样的测试现在通过了"。
2. **机制已定位（读 Readium 3.0.0 的 minified `readium-reflowable.js` 确认，非推测）**：
   点击命中测试是 `document` 的 click 处理器里，对每个 group 的
   `items.**reverse()**` 逐个取 `clickableElement.getBoundingClientRect()` 做**矩形包含**判定
   （`Android.onDecorationActivated({id, group, rect, click})`），**第一个包含该点的矩形胜出**。
   同一段 4 个软连字符词相邻、装饰包围盒（`Layout.BOUNDS`）互相重叠时，
   以 overlay 中心施测就会稳定落到 DOM 序靠后的那个装饰 → 这正是 `s015/s017 → s018` 两轮一致的原因。
   本轮把施测点改到"目标词自己的字形中心"后，30/32 → 32/32。
   **同时**这也从正面验证了 §8.5-1 的硬约束（`point` + 目标词字符级 rect 求交）方向是对的。
3. **旧门槛的失败记录没有被洗掉**：本轮不重算旧口径、不修改 §8.2/§8.4 的数字，
   也不主张"原 ≥98% 门槛现已满足"。若产品要把合成表当关卡，仍应按 §8.2 的原数字判定。

**跨块控制 4/4 的结果没有变化**，但现在**有了独立证据**：离线 oracle 证明
`greenhouse/sandstone/railway/landmark` 在正文里**不存在**（surface 分别被劈在块 5|6、7|8、9|10、11|12），
而 Readium 为这 4 条**都解析出了装饰**、触摸后**都激活了**。
即：`EXACT` 在这些条目上确实是误匹配，理由从"预注册前提"升级为"独立正文真值"。

---

## 8. 重排、旋转、切章返回后的结果

两轮一致，全部 `IDENTITY_STABLE_AND_TAP_OK`（四元组相等 + 每次触摸回传 id 正确）：

| 集合 | 分母（本轮实际测到） | 结果 | 证据 |
|---|---:|---|---|
| reflowSet（字号 1.0→1.5→1.0，非初始位置） | 4 | **4/4 STABLE** | `s029 @block2 char55-65 lighthouse`、`s032 @block3 char45-54 staircase`、`w050 @block1 char60-66 keeper`、`w054 @block1 char108-113 quiet`，三相位四元组逐项相同 |
| rotationSet（竖→横→竖） | 3 | **3/3 STABLE** | `s027 @block2 char4-14 lighthouse`、`s032`、`w050`；横向时 `pageCount 1→2`（**证明真的重排了**，不是"没变化所以稳定"） |
| chapterReturnSet（全部资源走完后倒序回访） | 5 | **5/5 STABLE** | `s015 @block9 char2-13 light­house`、`s023 @block13 char4-14 well-known`、`s027`、`w021 @block0 char4-14 Lighthouse`、`w050`；`s015` 需要翻 1 页回到 `page=1/2` 才复测 |

关键点：**判据不是"locator 字符串没变"**（旧 A3 的弱判据），而是"同一正文块、同一字符区间的同一个 surface"，
且重排/旋转确实改变了分页（`pageCount` 变化）——"没重排所以稳定"这种伪通过被排除。

**证据不足的部分（如实登记）**：`reflow/rotation/chapterReturn` 三个集合的成员是**人工挑选**的
（`build_oracle.py` 的 `v01` 段写死），只覆盖 4/3/5 条，不足以支撑"所有词都稳定"的结论；
且都只在 AVD 上验证过。

---

## 9. 已满足的 GPT-6 审计要求

| 审计条目 | 满足情况 |
|---|---|
| F01 Required action：解析结果须为"已验证的具体目标 / 无匹配 / 歧义或不可测"等可解释状态 | ✅ 8 类显式判定 |
| F01：补充**独立正文 oracle**，施测位置与期望文字不读被测装饰 rect | ✅ 离线 oracle（钉 sha256）+ 设备侧字符 `Range`；装饰 rect 仅作诊断 |
| F01：重排前后核对同一文本目标 | ✅ 四元组逐项相等 |
| F01：重复上下文必须消歧或拒绝 | ✅ `charStart` 精确区分 + 字符区间求交判歧义 |
| F01：坐标只用于本次命中，不能独自定义永久 identity | ✅ 未引入任何由坐标派生的身份 |
| F02：保留原门槛失败记录，不事后修改分母 | ✅ 未改动 §8.2/§8.4；本轮另用预注册固定分母 |
| F02：统计使用预注册固定分母 | ✅ 96/4/4/3/5，由 `OracleParser` 强校验 |
| F02：反向控制把错目标 / 无事件 / 明确拒绝分开 | ✅ `CLEAN_REJECT` / `FALSE_MATCH_RESOLVED` / `FALSE_MATCH_SELF` / `FALSE_MATCH_OTHER` / `NOT_PROBED` |
| F02：decoration callback 成功 ≠ occurrence 验证成功 | ✅ 两栏完全独立；`CALLBACK_ONLY` 单列且不算通过 |
| F02：能力分四栏，不用一个总 GO 覆盖 | ✅ 代码中无总 GO 字段 |
| F02：A5/A7 与 V01 前置挂到具体交付节点 | ✅ 见 §10（未关闭项） |
| V01：覆盖普通/重复/soft-hyphen/inline/跨 block 控制 | ✅ |
| V01：加入非起始位置的字号、旋转和切章往返 | ✅ |
| V01：错目标/歧义须显式失败 | ✅ |
| V01：保留完整分母，两轮复核 | ✅ 两轮逐行可比，仅耗时不同 |
| §6 KEEP：保留 §8.5 的字符级命中消歧、跨块边界限制、分页 reflowable 支持域 | ✅ 未放宽任何一条 |

---

## 9.1 真机复跑（2026-09-16 下午，同一执行代理）

**这一节是报告的新增部分：把 V01 在真机小米平板5 上补跑完毕。**
设备已连通（此前"USB 物理层不枚举"的阻塞在本日已解除），**未重启模拟器、未改任何产品代码、未改判据**。

### 9.1.1 设备/构建绑定

| 项 | 值 |
|---|---|
| 设备 | `M2105K81AC / elish / Android 13 / API 33 / arm64-v8a`（小米平板5，序列号 `2dc04571`） |
| ROM | MIUI `V816`，内核 `4.19.157-perf-gf8cf95f4dc15` |
| WebView | `com.google.android.webview 151.0.7922.199` |
| 源码版本 | git HEAD `8943de0`（与 AVD 轮次相同；本轮改动仍为未提交工作树） |
| APK | app `629e7eb9…9bbd7`(32,755,916 B) / androidTest `173fce1e…58e24`(1,241,197 B) —— **与 AVD 轮次逐字节相同** |
| oracle | sha256 `74070c58…683c32`，100 条（钉子未改） |
| 命令 | `am instrument -w -r -e class com.irm.irm.spike.Irm005V01Test`（绕开 UTP） |
| 原始日志 | `.workbuddy/run-logs/v01-realdevice-round{1,2}-logcat.txt`（各 269 行）、`v01-realdevice-portrait-logcat.txt`（257 行）、`v01-realdevice-apk-fingerprint.txt` |

**真机第一轮** `OK (4 tests)` / `Time: 199.65s`；**第二轮** `OK (4 tests)` / `Time: 183.282s`。
两轮日志归一化后（去时间戳/PID/耗时/坐标数值）**逐行 0 差异** —— 比 AVD 两轮更干净（AVD 还差 `applyMs`）。

### 9.1.2 `caretRangeFromPoint` 在 MIUI 内核上可用（原 §10-9 的顾虑已消除）

真机全部 96 条的 `caret=[…,sup=true]`，且探针返回值与 oracle 目标区间一致。
**原报告担心的"真机上不可用 → 退化为 ORACLE_UNMEASURABLE"没有发生**，主判据在真机上成立。

### 9.1.3 真机结果：**与 AVD 不一致，且差异被对照实验归因**

真机首两轮跑在**用户当前设备状态**下：`user_rotation=1`（锁定横屏）→
`cssViewport=1138×668`、**`column-count=2`（双列排版）**。AVD 是竖屏 `column-count=1`。

| 组 | 真机·横屏（两轮一致） | AVD（两轮一致） |
|---|---|---|
| epub2-reflowable（baseline） | **20/20** | 20/20 |
| epub3-reflowable（baseline） | **34/34** | 34/34 |
| complex-markup（baseline） | **0/10**（DRIFT=**10**） | 10/10 |
| high-risk 合成（主分母） | **30/32**（WRONG=2） | 32/32 |
| └ softHyphen | **2/4**（`s015`/`s017` → `s018`） | 4/4 |
| 越界控制 | **4/4 误中自身** | 4/4 误中自身 |
| 稳定性 | **3 OK / 2 `IDENTITY_STABLE_TAP_FAILED`** | 全部 OK |
| **主分母合计** | **84/96 = 0.8750** | 96/96 |

### 9.1.4 受控对照实验：切到竖屏后失败**全部消失**（关键证据）

为把"横屏双列"这个变量单独隔离，临时把设备设为 `user_rotation=0` 重跑一轮
（**跑完已恢复 `user_rotation=1`**）。结果：

| 项 | 横屏 | **竖屏（对照）** |
|---|---|---|
| `column-count` | **2** | **1** |
| cssViewport | 1138×668 | 711×1095 |
| complex-markup | 0/10 | **10/10** |
| **softHyphen** | 2/4 | **4/4** |
| **high-risk 主分母** | 30/32 | **30/32**（但失败换成了**另一组词**：`s023`/`s025` → `s026`） |
| 稳定性 | 3 OK / 2 FAILED | **5/5 OK** |
| 标定 | 出现一处坏值 `offset=(-31.0,44.5)` | 全部干净（`offset=(1.8,60.8)`） |
| 越界控制 | 4/4 误中 | 4/4 误中（**不变**） |
| **主分母合计** | 84/96 | **94/96** |

**三条结论（按证据强度排序）**

1. **`s015/s017→s018` 的根因不是软连字符文本处理，而是排版相关的装饰包围盒重叠。**
   判据：竖屏下同样这 4 条软连字符词 `actual` 全部正确（`s015→s015`、`s017→s017`、`s016→s016`、`s018→s018`）；
   横屏下才错。**同一份代码、同一个 APK、同一个 oracle，只换排版就翻转。**
2. **失败位置随排版漂移，证明问题是结构性的而非词汇性的。**
   竖屏下失败从 `s015/s017→s018` **换成** `s023/s025→s026`（`repeatInParagraph` 段内相邻重复词），
   数量仍是 2 条。→ 只要同段相邻装饰的包围盒重叠，就取决于哪个装饰在校验序里胜出。
   这与 §7-2 记录的机制（Readium 对 `items.reverse()` 逐个做矩形包含判定、**第一个命中者胜出**）**完全一致**，
   并且**正面证实了 §8.5-1 硬约束（`point` + 目标词字符级 rect 求交）的必要性**。
3. **complex-markup 全灭是测试工具的标定缺陷，不是产品缺陷。**
   唯一一次坏标定 `scale=2.2903 offset=(-31.0,44.5)`（其余全为 `scale=2.2500 offset=(1.0,61.4)`），
   导致该组 10 条同向偏移 `d≈(+12,+5)` CSS px —— 与 `TAP_POINT_TOLERANCE_CSS=3.0` 的判定口径冲突，
   于是在判据 (a) 就被记为 `TAP_DRIFT`，**没走到 (c) 的 caret 检查**。
   竖屏下该组标定恢复干净（`offset=(1.8,60.8)`），**10/10 全过**。

### 9.1.5 判据链的一个真实弱点（本轮暴露，必须登记）

判定 (a)「页面收到的点 vs 我们请求的点」容差 `TAP_POINT_TOLERANCE_CSS = 3.0` 是**按 AVD 的标定精度定的**。
真机上 96 条里 86 条偏差 ≤3px（平均绝对偏差仅 `|dx|=1.46 / |dy|=0.78`），
但**一旦标定采样退化，整组会被判 `TAP_DRIFT` 而全部挡在 (c) 之前** —— 于是"标定坏了"被表述成"reader 漂移了"。
**这两个原因必须能被区分**，否则真机报告会指错方向。本轮是靠人工比对 `calib` 行的 `offset` 才分开的，
建议后续把标定残差直接写进判定结果（例如把 `calib.evidence` 带进 `Observation`）。

### 9.1.6 真机新增的稳健性观察（不改判据，仅留证）

- **`page` 恒为 `0/1`**：真机横屏（1138×668）与竖屏（711×1095）下语料都未超一屏，
  故 §8 里"横向时 `pageCount 1→2` 证明真的重排"这一条**在真机上没有出现**。
  → 真机的稳定性结论目前只由"四元组相等"支撑，**"确实重排了"的正向证据在真机上缺失**（如实登记）。
- 稳定性四元组身份在真机上同样**100% 相等**（`9:2-13:lighthouse` 等在所有相位逐项一致），
  说明 oracle 定位在重排/旋转/切章往返下稳定。

### 9.1.7 真机复跑后，005 证据要求的实际状态

- **"真机未跑"这一条已关闭**：同一套 `Irm005V01Test` 已在点名必须真机的设备上跑完，两轮可复现。
- **但"真机达标"没有成立**：真机在用户当前（横屏双列）状态下主分母为 **84/96**，
  在竖屏对照下为 **94/96**，**均低于 AVD 的 96/96**。
  → 结论口径应为：**V01 的 AVD 结论不能外推到真机；真机上存在两个独立问题（排版相关的装饰重叠、测试标定的鲁棒性）。**
- **跨块假词 4/4 误中在三种条件下（AVD 竖屏 / 真机横屏 / 真机竖屏）全部复现** ——
  这是本报告里**唯一与设备无关、最稳定的缺陷**，也最需要 §11-1 的裁决。

---

## 9.2 依据 §9.1 / §10 反馈所做的工具改造（2026-09-16 下午，同一执行代理）

§9.1 的真机复跑暴露了两个**工具侧**的问题：判定容差把"标定退化"混同于"reader 漂移"（§9.1.5），
以及"只在单列下达标"会持续给出虚假安全感。这两条已在本轮改造完毕，**只动判定口径与报告口径，
不动产品代码、不动已冻结的 oracle、不动预注册分母**。

### 9.2.1 标定残差进入判定：新增 `CALIBRATION_SUSPECT`

| 位置 | 改动 |
|---|---|
| `Irm005OracleTally.Verdict` | 新增 `CALIBRATION_SUSPECT` |
| `Irm005OracleTally.CalibrationEvidence` | 新增数据结构 + `of()` 自洽性检查 |
| `Irm005OracleTally.Observation` | 新增 `calibration` / `columnCount` 字段 |
| `Irm005OracleTally.classify()` | 判据 (a) 的坐标失配**分流**：标定可疑 → `CALIBRATION_SUSPECT`；标定健康 → `TAP_DRIFT` |
| `Irm005OracleTally.Bucket` | 新增 `calibrationSuspect` / `perColumnCount` / `invalidatedByCalibration` |
| `Irm005V01Test.calibrate()` | 把标定证据结构化回传（原先只有一行字符串） |

**判定规则（刻意保守，避免循环论证）**：只有当**标定采样本身退化**时才置 `suspect` ——
`scale` 偏离 `dpr` 超 1%，或任一 `offset` 低于 `OFFSET_SUSPECT_THRESHOLD = -8.0`
（webView 左上角不可能在窗口之外；阈值为何是 -8 见 §9.2.5）。

| 样本 | 来源 | `suspect` |
|---|---|---|
| `scale=2.2500 offset=(1.0,61.4)` | 真机横屏实测（健康） | `false` |
| `scale=2.2535 offset=(-1.1,61.4)` | fault-injection 对照组的健康标定 | `false`（**-1.1 是取整噪声，修正后不再误报**） |
| `scale=2.2903 offset=(-31.0,44.5)` | 真机 complex-markup 那组（坏） | `true`（`offsetX深度为负` + `scaleX偏离dpr`） |

**关键性质**：`CALIBRATION_SUSPECT` **单列，不进 `explicitFailures`** ——
它既不算被测对象的失败，也不算通过，而是"**这一组的结论因工具问题作废**"。
这正是 §9.1.5 的诉求：真机报告不许再把测试工具的问题写成产品缺陷。

> 注意：这不是"原门槛现已通过"。标定修好后 complex-markup 那 10 条**回到了正常判定流程**，
> 它们**是否真的达标**取决于重跑结果；本改造只保证失败**不再被错误归因**。

### 9.2.2 跨排版（`column-count`）成为常驻维度

真机铁证（§9.1.4）：同一份 APK、同一份 oracle，`column-count=1` 时失败在 `s023/s025→s026`，
`=2` 时在 `s015/s017→s018`，**数量恒为 2/32 —— 失败会换人**。
合并报一个数字，就是"达标的那一列掩盖了不达标的那一列"。

因此：

1. 每条 `Observation` 记录当时的 `columnCount`（从设备侧 `getComputedStyle().columnCount` 取，
   **解析失败给 `null`，不猜 1**）；
2. `Bucket.perColumnCount` 按列分列，每列独立算 `accuracyFixed()`；
3. 能力分栏新增**第 3 栏**「跨排版（column-count）是否一致达标」，与其他栏并列、**互不覆盖**。

**第 3 栏的状态语义**：

| 状态 | 条件 |
|---|---|
| `NOT_MEASURED_IN_V01` | 本轮没有任何列数信息（分子/分母均为 `null`，不是 0） |
| `INCONCLUSIVE` | 只有一列（如纯竖屏轮次）—— 无法判断"跨排版一致" |
| `FAIL` | 任一列存在显式失败 / 漏测 / 无法测量 / 整列被标定作废 |
| `PASS` | 每一列的 `accuracyFixed` 均为 1.0 |

**口径陷阱（已在单测里钉住）**：列分母是该列**实际登记到的目标数**，
与全局**预注册固定分母 32** 不是同一口径 —— 列分母之和 ≤ 全局分母。
不得拿 `verified / 32` 去当某一列的准确率。

### 9.2.3 本机验证（可独立复核）

```
:app:testDebugUnitTest --tests '*Irm005OracleTallyTest*' --rerun   → 20 用例全绿
:app:compileDebugAndroidTestKotlin                                  → EXIT=0
```

新增/加强的用例：

| 用例 | 钉住什么 |
|---|---|
| `suspectCalibrationDowngradesTapDriftInsteadOfBlamingReader` | 同样坐标失配，标定健康→`TAP_DRIFT`，标定可疑→`CALIBRATION_SUSPECT`；后者不计入 `explicitFailures` |
| `calibrationEvidenceSuspectRulesAreConservativeAndPhysical` | 1% 阈值边界（0.9% 不报 / 1.1% 报）；无 `dpr` 时**不得**用 `scale` 反推（防循环论证），但负 `offset` 仍须抓；`offset` 阈值边界（`-1.1`/`-2.0` 不报，`-8.1`/`-31.0` 报，见 §9.2.5） |
| `perColumnBreakdownExposesThatSingleColumnPassDoesNotGeneralize` | 单列 1.0 / 双列 0.5 → 第 3 栏必须 `FAIL`，而不是被合并口径稀释成"还行" |
| `columnDenominatorIsPerColumnAndNotTheGlobalFixedOne` | 列分母 ≠ 全局固定分母 32 |
| `perColumnSectionIsInconclusiveWhenColumnCountIsUnknown` | 列数未知 → `null` 不入列 + `INCONCLUSIVE`，不伪装成某一列 |
| `faultInjectionMathActuallyExceedsSuspectThreshold` | **fault injection 的机制自检**：同一段注入算法在纯 JVM 复算。**并正面钉死"改注入点是 no-op"**（见 §9.2.4）—— 这条断言在 AVD 上第一次跑就抓到了我自己的注入错误 |

### 9.2.4 fault injection：让 `CALIBRATION_SUSPECT` 在设备上真的被触发一次

`CALIBRATION_SUSPECT` 是"标定可疑"时才走的分支，而 **AVD 的标定一直很干净** ——
不注入就永远走不到那条分支，等于**没被验证过**。只靠本机单测只能证明"给定坏证据时判定正确"，
证明不了"设备链路上真能把坏证据识别出来并送达判定"。

因此新增用例 `v01_faultInjection_corruptCalibrationMustBecomeCalibrationSuspect`
（`Irm005V01Test`，第 5 个用例）。

#### 第一次注入是**错的**，被设备侧断言当场抓住

初版把**第二次采样点的屏幕坐标**沿两点连线朝第一次拉 15%。AVD 第一轮结果：

```
FAILURES!!!  Tests run: 5,  Failures: 1
java.lang.AssertionError: fault injection 未生效：CALIBRATION_SUSPECT 必须 > 0（实际 0）
```

**根因是两点标定在数学上恒等自洽**，改注入点骗不过它：

```
o   = (s - offset) / scale_true          // 页面自报坐标
dx  = o2 - o1 = (s2 - s1) / scale_true   // 分母
scale_fit = (s2 - s1) / dx ≡ scale_true  // 恒等，与 s 无关
offset_fit = s1 - o1 * scale_fit         // 同样不变
```

分子分母**同比例**变化 → `scale` 与 `offset` 纹丝不动。
**设备上不可能出现"挪了注入点但页面自报点不动"的组合**，因为那本来就是同一件事的两面。

> 这条踩坑尤其值得记：初版在**纯 JVM 单测里是"通过"的** ——
> 因为那个 fixture 把"注入点挪了、自报点不挪"这个物理上不存在的组合凑在了一起，
> 于是人造出了一个偏离。**fixture 替代码说了谎**，只有真机/AVD 才把它戳穿。
> 修正后的单测把这两面都钉住：物理一致的移动 = 不可疑（断言 `scale_fit ≡ dpr`），
> 物理不一致的移动 = 可疑但**标注为设备上不可能**。

#### 正确注入点：**页面自报坐标**

真机坏样（`scale=2.2903 offset=(-31.0,44.5)`）的来源是**采样点与页面落点对不上**
（落点被记成了别的位置），所以注入必须落在"页面自报的那一半"上，让 `o2` 与真实落点脱钩。

| 项 | 做法 |
|---|---|
| 注入方式 | `calibrate()` 里把**页面自报的第二次落点** `o2` 朝 `o1` 回撤 2.5% → 分母被压低 → `scale` 放大 ≈ 2.56%（越过 1% 容差），`offset` 同步转深负 |
| 与真机同源性 | 真机坏样 `scale=2.2903 offset=(-31.0,44.5)`；本注入纯 JVM 复算得 `scale=2.3077 offset=-9.2` —— **同号、同量级、同判据命中** |
| **不是**伪造布尔值 | 没有直接把 `suspect=true` 塞进判定；判定链必须自己从几何量里识别出来 |

**用例自带强断言（不只是"跑完没崩"）**：

1. `calibrationSuspect > 0` —— 注入**必须**被识别，否则说明坏标定没走到判定链；
2. `explicitFailures == 0` —— 坏标定**不得**被记成被测对象的失败；
3. `invalidatedByCalibration` —— overall 必须被标记为"结论不可引用"，否则下游仍会引用假准确率。

> ⚠️ **该用例的结论不得当作产品证据**：它测的是"工具能不能识别自己的退化"，不是 reader 行为。
> 日志里以 `FAULT INJECTION 开启` 开头显式标注，并单独打印 `FAULT-INJECTION 自检` 行。

#### AVD 实测结果（2026-09-16 14:31–14:34，`sdk_gphone64_x86_64` / API 35 / x86_64）

`OK (5 tests)` / 208.127s。**同一个 APK、同一本书、背靠背两轮的 A/B 对照**：

| 指标 | 注入轮 06:33:54 | 干净轮 06:34:06（同书对照） |
|---|---|---|
| 固定分母 | 20 | 20 |
| 施测 | 13 | 20 |
| `VERIFIED` | 13 | 20 |
| **`CALIB_SUSPECT`** | **7** | **0** |
| `DRIFT` | **0** | 0 |
| `WRONG` / `AMBIGUOUS` / `NO_EVENT` | 0 / 0 / 0 | 0 / 0 / 0 |
| `accProbed` | **1.0000** | 1.0000 |
| `accFixed` | 0.6500（**已标为不可引用**） | 1.0000 |
| `invalidatedByCalibration` | **true** | false |

**这张表就是这项改造的全部意义**：

- 注入轮 `accProbed = 1.0000` —— 能测的 13 条**全对**，说明 reader 没问题；
- 7 条测不了的被正确归因为**工具侧退化**，而不是记成 `TAP_DRIFT`；
- 改造前，这 7 条会静默落进 `TAP_DRIFT`，被读成"reader 漂移" ——
  **这正是真机 §9.1 里 complex-markup 全组 10 条被误读的同一机制**。

能力分栏同时自动附上说明（非人工手写）：
`⚠️ 其中 7 条因**标定退化**被判 CALIB_SUSPECT（测试工具问题，不计入被测对象的失败），该组结论应视为不可用而非失败`

**同时确认跨排版维度行为正确**：AVD 竖屏只有 `colCounts=[1]`，第 3 栏如实报
`[INCONCLUSIVE] num=0 den=1` + `⚠️ 只有一列或没有列数信息 → 无法判断跨排版是否一致，不可外推。`
—— **没有**在只有一个列的情况下冒充"跨排版达标"。可见性栏仍是 `NOT_MEASURED_IN_V01` 且
`num=null den=null`（不是 0）。

> ⚠️ **本轮是 AVD 上的"工具自检"，不是产品达标证据**。AVD 竖屏单列下的
> `perColAccFixed=1:1.0000` **不得**与真机的 84/96（横屏）、94/96（竖屏）混读；
> 真机的两个真实问题（装饰包围盒重叠、跨块假词误匹配）本轮**未被触碰**。

### 9.2.5 fault injection 抓到的真实缺陷：`offset` 阈值曾是噪声敏感

注入用例的**对照组**（不注入）在第一批运行中就失败了，暴露了一个真实的自欺风险：

```
injected scaleX=1.9155 offsetX=59.0   suspect=true  [scaleX偏离dpr]
clean    scaleX=2.2535 offsetX=-1.1   suspect=true   ← 健康标定被误判为工具故障
```

`scaleX=2.2535` 只偏离 `dpr=2.25` **0.16%**（远在 1% 容差内），完全健康；
但当时 `offset` 阈值是 `-1.0`，而 `-1.1` 恰好越线 —— 那是**采样点取整噪声**，
不是"webView 跑到窗口外面去了"（真机真实坏样是 `-31.0`，差一个数量级）。

**修正**：阈值 `-1.0` → **`-8.0`**（常量 `OFFSET_SUSPECT_THRESHOLD`），
并在单测里钉住边界（`-1.1` / `-2.0` 不触发，`-8.1` / `-31.0` 触发）。

**教训**：一个"看起来更严"的阈值，如果它比噪声还小，就会把健康样本判成故障 ——
**误报和漏报一样有毒**，只是方向不同：漏报让假结论流出去，误报让真结论被作废。
阈值必须**落在信号与噪声之间**，而不是"越严越好"。

> 注：本节上方那段 `injected scaleX=1.9155` 是**修正注入点之前**的旧证据 ——
> 那个 1.9155 是"改注入点"造出来的假象（见 §9.2.4）。修正注入点后，
> 真正的注入证据是 `scaleX=2.3077 offsetX=-9.2`。

### 9.2.6 这两项改造**没有**改变什么（防止被误读成"问题已解决"）

- 产品代码（`app/src/main`、`core/**`）**一行未动**。
- oracle（`irm005-oracle.json`）与预注册分母（96/4/4/3/5）**未动**，sha256 钉子仍为 `74070c58…683c32`。
- 真机的两个真实问题（**装饰包围盒重叠**、**跨块假词误匹配**）**依然存在**，仍需 §11-1 / §11-6 裁决。
- **AVD 那一轮的 `perColAccFixed=1:1.0000` 不是"005 达标"**：AVD 竖屏只有单列，
  跨排版栏已如实报 `INCONCLUSIVE`；这一栏**恰恰是**用来阻止"单列达标 → 外推为达标"的。
- registry / 005 状态**未改**：本改造是"让下一轮报告说实话"的前提，不是"005 通过"。

---

## 9.3 装饰包围盒的**独立几何测量**（2026-09-17）—— 缺陷 ① 首次拿到几何证据

### 9.3.1 为什么必须补这一节

缺陷 ①「装饰包围盒重叠导致错目标」在 2026-09-16 之前**只有观察结论**：
换排版就换一组词中招（横屏 `s015/s017→s018`、竖屏 `s023/s025→s026`，数量恒 2/32），
但**没有任何不依赖施测结果的几何证据** —— 也就是说，"重叠"这个词一直是推测。

新增通道（`Irm005Geometry` + 设备用例 `Irm005GeometryProbeTest`）**不点击**，只量三件事：

1. 目标词**自身字符矩形**（预注册 oracle，非装饰）与各个装饰矩形的相交面积 / IoU；
2. 目标词字形中心被**几个**装饰矩形覆盖；
3. 按 Readium 命中规则（`items.reverse()` + 矩形包含、第一个命中者胜出）推出的**预期命中者**
   —— ⚠️ 该规则已被 §9.3.4 证明**不完整**，此列只能作**保守上界**，不得当点击结果预测器。

它的结论与"这次点击命中了没有"完全无关 —— 这正是它作为独立证据的价值。

### 9.3.2 实测（AVD `IrmApi35` + 真机 `2dc04571`，同 APK 同一个 oracle）

| 设备 / 条件 | `column-count` | 页数 | 可测目标 | 多重覆盖 | 几何预测会错目标 |
|---|---|---|---|---|---|
| AVD 竖屏 `user_rotation=0` | 1 | 2 | 26 | **0** | **0** |
| AVD 横屏 `user_rotation=1` | 1 | 3 | 23 | **3**（`s023/s024/s025`） | **3**（均指向 `s026`） |
| **真机横屏** `user_rotation=1` | **2** | 1 | 26/26 | **3**（`s015/s016/s017`） | **3**（均指向 `s018`） |
| **真机竖屏** `user_rotation=0` | 1 | 1 | 26/26 | **3**（`s023/s024/s025`） | **3**（均指向 `s026`） |

（真机两轮：2026-09-17 00:52–00:53，`am instrument -e class …Irm005GeometryProbeTest`，两轮均 `OK (1 test)`。）

三条必须先立的口径：

1. AVD 竖屏那一栏很重要：**26 条目标与任何"别人家"装饰矩形零相交** ——
   通道没有瞎报重叠，与 AVD 竖屏 **96/96 全通过**自洽。
2. **真机横屏 `col=2` 已经补上了**，AVD 横屏 `col=1` 的缺口不再存在。
   真机横屏的失败集合是 `s015/s016/s017`，与真机竖屏的 `s023/s024/s025` **不是同一组词**。
3. **AVD 竖屏与真机竖屏同为 `col=1`，结果却不同（0 vs 3）** ——
   说明决定因素**不是列数本身，而是行宽导致的断行位置**（哪个词恰好跨行）。
   `column-count` 只是行宽的一个代理量，不得当成因果量。

### 9.3.3 关键几何事实（实测数字）

真机**横屏** `col=2`：

```
s015 probe=(664.2,59.6) rect=(624.3,50.2-704.1,68.9)  covering=[s015,s018] winner=s018 mismatch=true  IoU(s018)=0.074
s016 probe=(763.1,59.6) rect=(708.3,50.2-818.0,68.9)  covering=[s016,s018] winner=s018 mismatch=true  IoU(s018)=0.102
s017 probe=(928.3,59.6) rect=(905.7,50.2-950.9,68.9)  covering=[s017,s018] winner=s018 mismatch=true  IoU(s018)=0.042
s018 probe=(844.0,71.7) rect=(608.9,50.2-1079.0,93.1) covering=[s018]      winner=s018 mismatch=false
```

真机**竖屏** `col=1`：

```
s023 probe=(143.4,927.6) rect=( 98.2,918.3-188.5,936.9) covering=[s023,s026] winner=s026 mismatch=true IoU(s026)=0.069
s024 probe=(320.3,927.6) rect=(275.7,918.3-364.8,936.9) covering=[s024,s026] winner=s026 mismatch=true IoU(s026)=0.068
s025 probe=(427.6,927.6) rect=(402.2,918.3-452.9,936.9) covering=[s025,s026] winner=s026 mismatch=true IoU(s026)=0.039
s026 probe=(348.6,939.7) rect=( 65.6,918.3-631.7,961.1) covering=[s026]      winner=s026 mismatch=false
```

（AVD 横屏同型：`s026 rect=(145.8,50.5-682.7,93.7)`，宽 537px、高 43.2px。）

两个跨行装饰的膨胀盒：

- 横屏 `s018`（`keep­sake`）：`x=608.9..1079.0` **宽 470.1px**、`y=50.2..93.1` **高 42.9px ≈ 两行**；
  同行三个邻居 `s015/s016/s017` 的字形中心全在其 x 区间内。
- 竖屏 `s026`（`state-of-the-art`）：`x=65.6..631.7` **宽 566.1px**、`y=918.3..961.1` **高 42.8px ≈ 两行**；
  同行三个邻居 `s023/s024/s025` 的字形中心全在其 x 区间内。

**所以缺陷 ① 的真因不是泛泛的"包围盒重叠"，而是：**
**某个装饰一旦跨行（或跨列），它的 bounding box 就会膨胀成覆盖邻居中心的大矩形；**
**哪些词跨行由行宽/排版决定 → 于是"换排版就换一组词中招"。**

### 9.3.4 ⚠️ 几何预测是保守上界，不是点击结果预测器（本轮最重要的负面结论）

把几何预测与真机点击实测逐条对照（`v01-realdevice-round1/2-logcat.txt` 横屏两次一致、
`v01-realdevice-portrait-logcat.txt` 竖屏一次）：

真机**竖屏**：

| id | 点击 `point` | `caret` 独立确认 | 点击 `actual` | 几何 `predictedWinner` | 预测对否 |
|---|---|---|---|---|---|
| s023 | (132.99, 927.60) | `b=13,o=9`（落在 s023 内） | **s026** ❌ | s026 | ✔ |
| s024 | (317.26, 927.60) | `b=13,o=29`（落在 s024 内） | s024 ✅ | s026 | **✘** |
| s025 | (429.31, 927.60) | `b=13,o=43`（落在 s025 内） | **s026** ❌ | s026 | ✔ |
| s026 | (594.52, 927.60) | `b=13,o=69`（落在 s026 内） | s026 ✅ | s026 | ✔ |

真机**横屏**（round1 与 round2 完全一致）：

| id | 点击 `point` | 点击 `actual` | 几何 `predictedWinner` | 预测对否 |
|---|---|---|---|---|
| s015 | (664.23, 59.56) | **s018** ❌ | s018 | ✔ |
| s016 | (759.93, 59.56) | s016 ✅ | s018 | **✘** |
| s017 | (928.28, 59.56) | **s018** ❌ | s018 | ✔ |
| s018 | (1076.53, 59.56) | s018 ✅ | s018 | ✔ |

**结论（三个条件、共四轮测量，模式恒定）：**

1. **几何预测 3 条，实测真误中 2 条，多出来的恒为三个连续词里的"中间那条"**
   （横屏 `s016`、竖屏 `s024`），且该条的 `caret` 独立确认**也落在它自己身上** ——
   它不是"没测到"，是**真的命中正确**。
2. 因此现有命中模型（`items.reverse()` + union bbox 矩形包含、DOM 序最大者胜）
   **存在反例，不完整**。跨两行的 union box 覆盖了中间那个词的中心，但它仍然赢。
   **不要拿 §9.3.2 的"几何预测会错目标"列去推算点击通过率，也不要反过来用它给产品开脱。**
3. 这条**不削弱**缺陷 ① 的几何证据 —— 膨胀盒覆盖邻居中心是**纯几何量，与命中模型无关**，
   且横屏 `s015/s017`、竖屏 `s023/s025` 的确实测被抢走（两次运行可复现）。
   被削弱的只是**预测器**，不是**存在性证据**。

### 9.3.5 对硬约束与 §11-6 裁决的输入

- **正面支持 §8.5-1 硬约束**：命中消歧**必须**用事件 `point` + 词自身**字符级 rect 逐个求交**，
  **不能**用装饰的 bounding box —— 后者在跨行时会包含本来不属于它的点。
  这条此前靠"机制推理"定，现在有真机 + AVD 两侧实测几何量支撑。
- §11-6（装饰包围盒重叠是否算生产侧必须解决的问题）据此收敛为更具体的问题：
  **生产侧是否允许"一个装饰跨行"？** 若允许 → 必须按字符级 rect 判定；
  若不允许（把跨行装饰拆成每行一个）→ 大 box 问题从根上消失。
- **新增待办**：`s016` / `s024` 的反例机制未查明（见 §9.3.4）。
  它不影响缺陷定性，但意味着"命中规则"仍未被完整建模，
  **IRM-013/014 若要用几何判据做消歧，必须先解决这个反例，不能假设 union bbox 模型成立**。

### 9.3.6 限制（不得过度读）

- 真机两轮**各只测到 1 页**（`pages=1`，横屏 `page=0` / 竖屏 `page=-1`），`measured=26/26`
  指的是**当前视口内可见样本**，不是全书 96 条。几何通道未做全书扫描。
- 竖屏 `page` 索引显示 `-1`（横屏为 `0`），hop 计数口径存在差异，本轮未深究 ——
  不影响已量到的几何数字，但**不要拿页数/页码做任何推断**。
- 跨块假词 4/4 误中（缺陷 ②）与本通道无关，仍待 §11-1 裁决。

---

## 10. 仍未满足的要求（不得被本轮结果掩盖）

1. ~~**真机证据缺失（最重要）**~~ → **已于 2026-09-16 下午补跑（见 §9.1）**。
   **但要求只关闭了一半**：真机跑过了，**真机未达标**（横屏 84/96、竖屏 94/96，均 < AVD 的 96/96），
   且差异已归因为"排版相关的装饰包围盒重叠"与"测试标定鲁棒性"两个独立问题。
   **不得把 §9.1 读成"真机也 96/96"。**
2. **跨块假词仍然误匹配 4/4**：`greenhouse` 这类跨块拼接词会被 Readium 判为可定位并被激活。
   ⇒ 支持域尚未收敛，且**必须由 reader 适配层显式拒绝**（见 §11-1）。
   **真机复跑后这条更强了**：在 AVD、真机横屏、真机竖屏三种条件下**全部 4/4 复现**，
   是本报告唯一的"设备无关稳定缺陷"。
3. **原门槛的显式决策仍未产生**：审计要求"若产品决定缩小支持域，先明确输入限制、可检测的降级、
   用户体验与新的验收规则，形成显式决策后再验证"。本轮**没有**代替这个产品决定，也没有改门槛。
4. **V02 / V03 全部未做**（本轮范围外）：可见性（enter/ratio/exit/dwell）、
   生命周期与旧实例拒绝、A5 链接、复制、内存增量、长章端到端时延。
   §8.5-7「IRM-014 开工前先补测 A5 与 A7 内存」**仍然有效且未关闭**。
5. **A1~A8 历史矩阵本轮未复跑**（本轮只跑 V01）。历史结论仍只在其原始窗口内成立。
6. **构建/设备绑定仍非"自校验"**：本轮补齐了 git HEAD / APK sha256 / 设备指纹 / oracle sha256，
   但没有做到"测试进程在运行期读取自身 APK hash 并写入证据"。
7. **稳定性样本量小**（4/3/5 条），且集合是人工挑选，不能外推为"全部词重排稳定"。
8. **`非初始位置`的覆盖有限**：定义为"块索引>0 且资源非该书首个 reading-order 文档"+ 实际触达
   `page=1/2`；未覆盖"同一章内翻到很深的页再改字号"的极端情形。
9. **Readium 命中规则未被完整建模（2026-09-17 新增）**：几何通道的 `predictedWinner`
   在真机横屏/竖屏**各多预测 1 条**（`s016` / `s024`），而这两条点击实测**命中正确**、
   `caret` 独立确认也落在自己身上。即"union bbox 覆盖字形中心 ⇒ 必被 DOM 序最大者抢走"**有反例**。
   ⇒ **不得把几何通道当点击结果预测器**；IRM-013/014 若要用几何判据做消歧，
   必须先查明该反例机制（见 §9.3.4）。
9. ~~**未验证 `caretRangeFromPoint` 在其它 ROM/内核上的可用性**~~ → **已验证可用（见 §9.1.2）**：
   真机 MIUI V816 / Android 13 / WebView 151 上全部 96 条 `sup=true`，主判据成立。
10. ~~**判定 (a) 的容差 3.0 CSS px 把"标定退化"混同于"reader 漂移"**（见 §9.1.5）~~
    → **工具侧已改（见 §9.2.1）**：新增 `CALIBRATION_SUSPECT`，标定可疑时不再记成 `TAP_DRIFT`，
    且单列不计入 `explicitFailures`。**但产品侧问题并未因此消失** —— 重跑若仍失败，就要在
    "标定健康 → 真 `TAP_DRIFT`"下解释，不能再拿标定当挡箭牌。
11. **稳定性缺"确实重排了"的正向证据**（见 §9.1.6）：
    真机两种方向下 `page` 恒为 `0/1`，§8 依赖的 `pageCount` 变化没有出现。
    → **本轮未解决**（需要产品侧提供独立于 `pageIndex/pageCount` 的重排信号，如布局指纹）。
12. **装饰包围盒重叠的具体触发条件未定**（见 §9.1.4）：
    `column-count=1` 时失败在 `s023/s025→s026`，`column-count=2` 时在 `s015/s017→s018`，
    **数量恒为 2/32**。这一规律目前是观察结论，未做独立的几何测量（本轮只测了"点是否在目标字符上"）。
    → **本轮只把"列数"变成可观测维度（§9.2.2），未做几何测量**；触发条件仍未定。

---

## 11. 需要 GPT 再做架构裁决的问题

1. **跨块拼接词的拒绝责任与表达方式（最需要裁决）**
   实测：Readium 的 `Locator.Text` 定位容忍块级边界，跨块拼接的假词会被解析成可定位装饰并激活。
   ADR-0009 已拍板"块边界 = 硬词边界"，但**没有规定 reader 侧如何检测"这次解析结果跨了块"以及用什么
   typed result 表达拒绝**。候选：(a) 014 在 WordTap 路径上给出 `NO_BODY_OCCURRENCE` 型拒绝；
   (b) 009/013 在 canonical anchor 层吸收（anchor 就带块边界，跨块直接不成立）；
   (c) 两者都做（013 生成期拦截 + 014 运行期兜底）。**本轮不实现，等裁决。**
2. **canonical anchor → 正文实际字符区间的映射接口归属（I03 的落地）**
   V01 靠"oracle 给出块索引+字符区间，再在 DOM 上建 Range"完成了映射；生产侧不能依赖 oracle 文件，
   需要一条由 013（occurrence cache / anchor）与 014（reader 适配）共同承担的正式接口。
   该接口归属与 DTO 形态**需要裁决**（本轮刻意没有往 domain 加类）。
3. **生产侧命中消歧的失败语义**
   §8.5-1 要求 `point + 字符 rect 求交`；实测证明"用户点哪儿"不受我们控制，
   所以生产侧必然存在"多个候选 rect 都包含该点"的情形。该情形应表达为
   `AMBIGUOUS → 显式失败`（本轮口径）还是"取最接近字形中心者"，**需要产品/架构裁决**。
   **【2026-09-17 补充实证】** 几何实测显示"多个候选都包含该点"**比实际导致错目标更频繁**
   （真机横屏/竖屏各：几何多重覆盖 3 条 vs 实测真误中 2 条，见 §9.3.4 与 §11-7）。
   若裁成"显式失败"，误报率会高于按几何推算的数字 —— 请连同 §11-7 一起裁。
4. **支持域是否收窄到"块内词"**
   若采纳"块内词"为支持域，则需要在产品层声明：输入限制、可检测的降级、用户可见行为、
   以及新的验收规则（这是审计 §8 F02 Required action 明确要求由产品侧显式决定的）。
5. **本轮的判定实现放哪里**
   目前它在 `app/src/debug/.../spike/`（尖刺区）。若 014 要复用这套"独立 oracle + caret + 歧义集"口径，
   需要裁决是把它提升为正式的验证工具链（如 `test-fixtures/` 或独立 Gradle 模块），还是保持尖刺私有。

6. **【真机新增，最需要裁决】装饰包围盒重叠是否算"生产侧必须解决的问题"**
   真机对照实验证明：**同一份代码、同一份 APK、同一个 oracle，只改排版（`column-count` 1↔2）
   就会让 32 条里的 2 条在"点中了正确字符（caret 独立确认）"的前提下被 Readium 回传成相邻词**。
   §8.5-1 的硬约束（`point` + 目标词字符级 rect 求交）**在原理上能解**，
   但真机数据说明：**这个场景在真实设备上不是边角情形，而是随排版必然出现的**（96 条里稳定 2 条）。
   请裁决：(a) 014 是否**必须**实现字符级 rect 求交消歧（而非依赖装饰 rect）；
   (b) 若实现，当"多个候选字符区间都包含该点"时按 §11-3 显式失败还是取最近字形中心；
   (c) 是否需要在 `Irm005V01Test` 之外新增一条**跨排版（单列/双列）矩阵**作为 014 的常驻门禁
   —— 因为本轮证明"只在单列下达标"会给出虚假的安全感。

   **【2026-09-17 几何通道新增证据】本项已可收敛为一个更具体、可二选一的问题。** 实测（§9.3）：

   - 真机横屏 `col=2`：`s018`（`keep­sake`）跨两行 → 装饰盒膨胀为
     `x=608.9..1079.0`（**宽 470.1px**）、`y=50.2..93.1`（**高 42.9px ≈ 两行**），
     盖住同行 `s015/s016/s017` 三个邻居的字形中心；实测 `s015/s017` 被 `s018` 抢走。
   - 真机竖屏 `col=1`：`s026`（`state-of-the-art`）跨两行 → 装饰盒膨胀为
     `x=65.6..631.7`（**宽 566.1px**）、`y=918.3..961.1`（**高 42.8px ≈ 两行**），
     盖住同行 `s023/s024/s025` 三个邻居的字形中心；实测 `s023/s025` 被 `s026` 抢走。
   - AVD 竖屏同排版下**零重叠**，与 AVD 96/96 自洽 —— 通道没有瞎报。
   - **决定因素是行宽导致的断行位置，不是 `column-count` 本身**（AVD 竖屏与真机竖屏同为 `col=1`
     却给出 0 与 3 两种结果）。

   ⇒ 本项收敛为：**生产侧是否允许"一个装饰跨行（跨列）"？**

   | 选项 | 含义 | 代价 | 风险 |
   |---|---|---|---|
   | **A. 允许跨行** | 一个词 = 一个装饰，跨行时天然产生 union box | 014 **必须**按字符级 rect 逐个求交消歧，不能碰装饰 bbox | 命中模型已被证明不完整（见 §11-7），需先补建模 |
   | **B. 不允许跨行** | 把一个跨行装饰拆成**每行一个**装饰 | 装饰数量上升；需 013 在生成期支持"逐行切分" | 大 box 问题从根上消失，但引入新的"同一词多装饰"身份问题 |

   **本轮不建议由执行侧替产品拍板。** 但请注意：选项 A 的代价里包含 §11-7。

7. **【2026-09-17 新增】Readium 命中规则存在反例，014 的消歧设计不得建立在现有模型上**
   几何通道按"union bbox 覆盖字形中心 ⇒ DOM 序最大者胜"预测，在真机**横屏/竖屏各多预测 1 条**
   （`s016` / `s024`，即三个连续词里的**中间那条**），而这两条**点击实测命中正确**，
   且 `caret` 独立确认**也落在自己身上**（`s024 → caret o=29`，落在 `s024` 的 `char=25-35` 内）。
   横屏 round1/round2 两次完全一致；竖屏同样模式。**这不是噪声，是稳定反例。**

   影响面：

   - (a) **§11-3 的成本被低估了**：几何上"多个候选包含该点"比实际导致错目标的情况**更频繁**
     （预测 3 → 实测错 2）。若 §11-3 裁成 `AMBIGUOUS → 显式失败`，
     实际误报率会高于按几何推算的数字 —— **这是支持"取最接近字形中心者"的一条实证**。
   - (b) **§11-6 选项 A 的前置条件**：字符级 rect 求交要能正确工作，
     必须先知道 Readium 到底按什么规则选出胜者。现有模型**不足以支撑**该实现。
   - (c) 请裁决：是否在 013/014 开工前**先补一轮命中规则探测**
     （例如在设备上枚举同一行内多装饰的命中顺序，读出真实的排序/判定依据），
     还是接受"按最接近字形中心者"这一不依赖完整模型也能自洽的启发式。

---

## 12. 复跑方法（含本机坑）

```bash
export PATH="/usr/bin:/bin:$PATH"          # 本机 bash 的 PATH 缺 coreutils
export JAVA_HOME='D:\dev\jdk17'
export ANDROID_HOME='D:\dev\Android\Sdk'
ADB='D:/dev/Android/Sdk/platform-tools/adb.exe'
S=emulator-5554                             # AVD IrmApi35

./gradlew assembleDebug assembleDebugAndroidTest
"$ADB" -s $S install -r -t "$(cygpath -w app/build/outputs/apk/debug/app-debug.apk)"
"$ADB" -s $S install -r -t "$(cygpath -w app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk)"
"$ADB" -s $S logcat -c
"$ADB" -s $S shell am instrument -w -r -e class com.irm.irm.spike.Irm005V01Test \
    com.irm.irm.debug.test/androidx.test.runner.AndroidJUnitRunner
"$ADB" -s $S logcat -d -s IRM005-V01:V
```

本轮新踩的两个坑（已写进 `_shared/lessons-log.md`）：

1. **`assembleDebug` 在 dexBuilderDebug 报 `拒绝访问`**（`desugar_graph/.../graph.bin`、
   `project_dex_archive/.../*.dex`）：Gradle 增量状态被上次运行留下的只读/占用文件卡住。
   处置：`./gradlew --stop` + 删 `app/build/intermediates/{desugar_graph,project_dex_archive,dex}` +
   `app/build/tmp/kotlin-classes/debug`，再编。**不要**因此怀疑源码问题。
2. **模拟器上跑插桩测试时动画要关**（`animator/window/transition_duration_scale=0`）：
   `scripts/run-instrumented-tests.sh` 是按 MIUI 真机的需要把三者设成 1.0 的，
   在模拟器上会拖慢 Compose/`ActivityScenario` 的 RESUMED 等待。AVD 上是反的。

跑完把日志留存：`.workbuddy/run-logs/v01-round{1,2}-logcat.txt`（255 行/轮，含全部逐样本原始行）。

### 12.1.1 AVD 复跑方法（2026-09-16 14:31 用的就是这套 —— 真机被拿走后走这条）

```bash
export PATH="/usr/bin:/bin:$PATH"        # 本机 bash 的 PATH 是坏的，必须先修
export JAVA_HOME='D:\dev\jdk17'
export ANDROID_HOME='D:\dev\Android\Sdk'
ADB="$ANDROID_HOME/platform-tools/adb.exe"
S=emulator-5554

# 0) 确认 AVD 在线（离线就先冷启 IrmApi35，须 run_in_background 常驻）
"$ADB" -s $S shell getprop ro.build.version.sdk          # 期望 35

# 1) **先记方向**——方向决定 column-count，column-count 决定失败集合
"$ADB" -s $S shell settings get system user_rotation     # 0=竖屏（本轮=0，与历史 96/96 同条件）
"$ADB" -s $S shell wm size; "$ADB" -s $S shell wm density

# 2) 构建 + 安装（adb.exe 是 Windows 原生程序 → 必须喂盘符反斜杠路径）
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -q
APK=$(cygpath -w app/build/outputs/apk/debug/app-debug.apk)
TAPK=$(cygpath -w app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk)
"$ADB" -s $S install -r "$APK"    # 输出必须含 Success
"$ADB" -s $S install -r "$TAPK"   # 输出必须含 Success

# 3) 常亮 + 动画 1.0
"$ADB" -s $S shell svc power stayon true
"$ADB" -s $S shell input keyevent 224
for s in window_animation_scale transition_animation_scale animator_duration_scale; do
  "$ADB" -s $S shell settings put global $s 1.0
done

# 4) appops 10021 —— **AVD 上必然失败，这是预期的，不是故障**
"$ADB" -s $S shell appops set com.irm.irm.debug 10021 allow
# → IllegalArgumentException: Bad operation #10021
# 该 op 是 MIUI 专属；AVD 没有「启动应用/是否允许」弹窗，故无需设置，直接跳过即可。

# 5) 跑（先清 logcat，再后台抓，再前台跑）
"$ADB" -s $S logcat -c
"$ADB" -s $S logcat -v time > .workbuddy/run-logs/avd-logcat.txt 2>&1 &
LOGPID=$!; sleep 3
timeout 900 "$ADB" -s $S shell am instrument -w -r \
    -e class com.irm.irm.spike.Irm005V01Test \
    com.irm.irm.debug.test/androidx.test.runner.AndroidJUnitRunner \
    > .workbuddy/run-logs/avd-instrument.txt 2>&1
kill $LOGPID 2>/dev/null

# 6) 判定用 **`OK (N tests)` / `FAILURES!!!`**，不是 INSTRUMENTATION_CODE（-1 也出现在全绿时）
grep -E "OK \(|FAILURES" .workbuddy/run-logs/avd-instrument.txt

# 7) 收尾息屏
"$ADB" -s $S shell svc power stayon false
"$ADB" -s $S shell input keyevent 223
```

**从设备日志里取本轮结论的固定几行**：

```bash
grep -a "FAULT INJECTION\|V01 门禁一行\|能力分栏" .workbuddy/run-logs/avd-logcat.txt
```

- `V01 门禁一行 | book=… | calibSuspect=N | colCounts=[…] | perColAccFixed=…` ——
  一眼看出该轮标定是否可疑、设备是几列排版；
- `⚠️ FAULT INJECTION 开启…` —— 有此行的轮次**结论不得当产品证据**；
- `-- V01 FAULT-INJECTION 自检 | calibSuspect=N tapDrift=M explicitFailures=K invalidated=…` ——
  注入是否真的生效（`calibSuspect>0` 且 `explicitFailures==0`）。

### 12.1 真机（小米平板5）复跑方法 —— §9.1 用的就是这套

```bash
export PATH="/usr/bin:/bin:$PATH"
export JAVA_HOME='D:\dev\jdk17'
export ANDROID_HOME='D:\dev\Android\Sdk'
ADB='D:/dev/Android/Sdk/platform-tools/adb.exe'
S=2dc04571                                  # 真机小米平板5

./gradlew assembleDebug assembleDebugAndroidTest --console=plain -q
# adb.exe 是 Windows 原生程序 → 必须喂 E:\ 反斜杠路径，否则静默不装
"$ADB" -s $S install -r -t 'E:\IRM\app\build\outputs\apk\debug\app-debug.apk'
"$ADB" -s $S install -r -t 'E:\IRM\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk'
# 顺序不能反：先装 APK 再设 appops，反过来会被安装动作冲掉
"$ADB" -s $S shell appops set com.irm.irm.debug 10021 allow
# 屏幕常亮 + 动画 1.0（MIUI 真机需要；AVD 上反而要把动画设 0）
"$ADB" -s $S shell input keyevent 224
"$ADB" -s $S shell svc power stayon true
"$ADB" -s $S logcat -c
timeout 900 "$ADB" -s $S shell am instrument -w -r -e class com.irm.irm.spike.Irm005V01Test \
    com.irm.irm.debug.test/androidx.test.runner.AndroidJUnitRunner
"$ADB" -s $S logcat -d -s IRM005-V01:V > realdevice-logcat.txt
```

**真机复跑必须同时记录设备方向**（本轮的关键变量）：
```bash
"$ADB" -s $S shell settings get system user_rotation          # 0=竖屏 1=横屏(90°) 2/3=其它
"$ADB" -s $S shell settings get system accelerometer_rotation  # 0=已锁定
# 并从 logcat 的 oracleViewport 行确认 column-count（1=单列 2=双列）
```

**真机新增的三个坑**

1. **`appops set` 对 `com.irm.irm.debug.test` 静默失败**（真机上 `MIUIOP(10021)` 只对主包定义）：
   `appops get <test包>` 里**没有** 10021 这条 op，命令不报错也不生效。
   → **实际起作用的是主包 `com.irm.irm.debug` 的 10021**，只需设那一个。
2. **设备方向会决定测试结果**：用户把平板锁在横屏 → `column-count=2` → 装饰包围盒重叠加剧 →
   softHyphen 组从 4/4 掉到 2/4、complex-markup 标定退化。**复跑前先确认方向，报告里必须写明。**
3. **临时改方向做对照实验后，必须恢复用户原设置**（本轮：跑完已把 `user_rotation` 改回 `1`）。

### 12.2 本机门禁

**首次真机轮次窗口（13:22:15）**：`:app:testDebugUnitTest` → **95 用例 / 0 失败 / 0 错误 / 0 跳过**，
其中 005 尖刺三个类 **35 项**（`Irm005AccountingTest` 13 + `Irm005OracleTallyTest` 14 + `Irm005TapTallyTest` 8）。

**§9.2 工具改造后窗口（14:38，`--rerun-tasks` 全量，含 AVD 轮次后的最终态）**：

| 任务 | 用例 | 失败 | 错误 | XML 新鲜度 |
|---|---|---|---|---|
| `:app:testDebugUnitTest` | **101**（改造前 95，+6） | 0 | 0 | 10/10 文件 ≥14:35 ✓ |
| `:core:domain:test` | 46 | 0 | 0 | 9/9 ✓ |
| `:core:text-processing:test` | 26 | 0 | 0 | 8/8 ✓ |
| `:test-fixtures:test` | 5 | 0 | 0 | 2/2 ✓ |
| **合计** | **178** | **0** | **0** | 29/29 ✓ |

005 尖刺三类现为 **41 项**（`Irm005AccountingTest` 13 + `Irm005OracleTallyTest` **20** + `Irm005TapTallyTest` 8），
较上一窗口新增 6 项，钉住标定分流（`CALIBRATION_SUSPECT`）、跨排版分列（`perColumnCount`）与注入机制。
`:app:compileDebugAndroidTestKotlin` → **EXIT=0**。

**AVD 插桩（14:31–14:34，`sdk_gphone64_x86_64` / Android 15 / API 35 / x86_64，`user_rotation=0` 竖屏，
1080x2340 @ 440dpi）**：`am instrument -e class …Irm005V01Test` → **`OK (5 tests)` / 208.127s**。
APK 指纹：app `9ebc03ad…` / test `fdd7cb05…`。日志
`.workbuddy/run-logs/avd-v01-hardened-round2-{instrument,logcat}.txt`。

> ⚠️ **`testReleaseUnitTest` 的 XML 仍是 2026-09-15 23:50 的陈旧产物**，本轮**未复跑 release**，
> 因此不得引用"release 193 用例"作为本轮证据（见 HANDOFF 坑 21：增量会拼假绿）。
> 全部计数均取自同一窗口且逐文件核对过 mtime；`app/build/test-results/` 下同时存在
> `testDebugUnitTest/`（10 文件）与**陈旧的** `testReleaseUnitTest/`（5 文件）——
> 直接 `grep -r` 整个 `test-results/` 会把两者相加得到虚高的 136，**必须按子目录分别取数**。
>
> **AVD 轮的 `perColAccFixed=1:1.0000` 不是产品达标证据**：AVD 竖屏只有单列，
> 跨排版栏如实报 `INCONCLUSIVE`；真机（横屏 84/96、竖屏 94/96）的两个真实问题本轮未被触碰。
>
> **真机轮次本身未改任何产品代码**；§9.2 只改 `app/src/debug` 与 `app/src/testDebug` 下的判定与测试代码，
> 产品代码（`app/src/main`、`core/**`）一行未动。

