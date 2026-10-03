# 外部既有经验与可复用成果调研报告

- 日期：2026-09-25
- 触发：用户要求调研能否复用外部现成经验/成果，**必须调用 anysearch**，设调研额度上限，产出项目报告
- 调研对象：IRM（Android/Kotlin/Compose/Room + Readium 3.0.0）Reader Word Interaction 方向
- 证据纪律：**每条都标注取证强度**。禁止把"读到 README 自述"说成"源码实测"，禁止把"推断"说成"文档明写"

---

## 0. 预算与额度执行情况

| 项 | 预算 | 实际 | 是否超支 |
|---|---|---|---|
| 调研维度 | 4 条并行 | 4 条 + 父 agent 自补 1 条 | 否（自补在父 agent 自有额度内） |
| 每子任务检索上限 | 6 次 | 6 / 6 / 7 / 6 | **1 条超 1 次**（已声明原因） |
| 每子任务抓取上限 | 2 次 | 2 / 3 / 4 / 3 | **3 条超限**（均因通用搜索返回噪声，改走 GitHub API） |
| 父 agent 补充检索 | — | 3 次 code.snippet + 4 次 pwsh(GitHub API/raw) | 自有额度内 |

**工具可用性实测结论（重要，影响后续调研）**：
- `anysearch` 有效 tag：`code.snippet`（params 仅 `lang`/`path`/`repo`）、`code.doc`、`academic.*`。**`general` 不是合法 tag**（HTTP 400 Invalid tag）。批量接口 `items[].lang` 不合法，必须在 single 调用里传 params。
- `web_fetch` 在本机**不稳定**：对 raw.githubusercontent.com 报 `TypeError: fetch failed`；换 `pwsh Invoke-WebRequest/Invoke-RestMethod` 即成功。→ **后续取证优先用 pwsh，不用 web_fetch**。
- GitHub raw 的 404 常见原因是**分支名猜错**（ts-fsrs 默认分支是 `main` 不是 `master`）。解法：先打 GitHub API 取 `default_branch`。

---

## 1. EPUB 位置标识：CFI 就是标准答案，不要自造

### 1.1 结论

**CFI（Canonical Fragment Identifier）正是为"reflow 稳定定位"设计的**，这和我们自造 `LocatorHash` 想解决的问题是同一个。

- 机制：从 Package Document spine 出发的**子节点索引步**（偶数=元素、奇数=文本节点）+ 字符 offset + Text Location Assertion。因为依赖 DOM 树而非渲染几何，改字号/分栏/分页不漂移。（取证强度：**规范层面理解，未逐字抓取验证**）
- 规范入口：`https://w3c.github.io/epub-specs/epub33/epubcfi/`（EPUB 3.3 现行）
- 已知坑：CFI 是**相对 spine/资源文件**的地址，同一本书重排版/换版本会失效。

### 1.2 Readium Locator 真实字段（源码实测）

文件：`readium/shared/src/main/java/org/readium/r2/shared/publication/Locator.kt`

```
Locator(href: Url, mediaType: MediaType, title: String?, locations: Locations, text: Text)
Locations(fragments: List<String>, progression: Double?, position: Int?,
          totalProgression: Double?, otherLocations: Map<String,Any>)
Text(before: String?, highlight: String?, after: String?)
```

- `otherLocations` 就是 CFI / cssSelector 的**官方扩展槽**，有语法糖 `locations["cssSelector"]`
- HTML 扩展见 `readium/shared/src/main/java/org/readium/r2/shared/publication/html/Locator.kt`：`Locator.Locations.domRange`
- 规范：https://readium.org/architecture/models/locators/extensions/html.html （`partialCfi` / `cssSelector` / `domRange`）

### 1.3 关键否决点

**r2-shared 是 Android 模块**（含 `import android.os.Parcelable` + `@Parcelize`），**进不了 `core:domain` 的纯 JVM 边界**。
→ 这是硬约束，不能在 domain 层直接依赖 Locator 类型。

### 1.4 候选清单

| 名称 | URL | 许可证 | 维护 | 可复用 | 纯JVM |
|---|---|---|---|---|---|
| EPUB CFI 1.1 规范 | w3c.github.io/epub-specs/epub33/epubcfi/ | — | EPUB3.3 现行 | 语法 + reflow 稳定语义 | 规范 |
| readium/kotlin-toolkit Locator | github.com/readium/kotlin-toolkit | BSD（头部，实测） | develop 活跃 | Locator/Locations/Text + JSON | **否**，含 Parcelable |
| readium-cfi-js | github.com/readium/readium-cfi-js | **BSD-3-Clause**（README 明示） | 低（README 仍写 Node v4+/Travis） | CFI 生成/解析，UMD+ESM | WebView 可；**依赖 jQuery+DOM，Node 不支持** |
| fread-ink/epub-cfi-resolver | github.com/fread-ink/epub-cfi-resolver | **未查证** | **未查证** | npm CFI parse/resolve/generate | JS，非 JVM |
| Java/Kotlin 原生 CFI 库 | — | — | — | **检索无结果** | — |

> 警惕：存在与 readium-cfi-js **同名 fork 且许可为 By-NC-ND 2.0** 的包，选包认 readium 官方 org + BSD-3-Clause。

### 1.5 取证强度

- **源码实测**：kotlin-toolkit Locator.kt 全文（含 android import、字段名、JSON key）、html/Locator.kt 的 domRange、readium-cfi-js README 全文（均 curl 到正文）
- **搜索结果标题级**：CFI 规范 URL
- **未逐字验证**：reflow 稳定的 assert 语法细节 → 落地前须再确认一次
- **未查证**：fread-ink/epub-cfi-resolver 许可与维护；Java/Kotlin 库"检索无结果"≠确认不存在

---

## 2. 点词取词：Readium 规范明确说**不要规范化**，我们的做法与之相反

### 2.1 最有价值的一条：对方也说并存两套坐标

Readest（`https://github.com/readest/readest`，AGPL-3.0，24598★，近期有 push，均 GitHub API 实测）在 `apps/readest-app/src/types/book.ts`（源码实测）里：

```ts
BookNote{cfi, xpointer0, xpointer1, page, text, style, color, note,
         createdAt, updatedAt, deletedAt, global}
BookConfig{location, xpointer, booknotes, rsvpPosition:{cfi, wordText}}
SearchResultLocator{section, start, end, runs}
```

**主坐标 CFI + 并存 xpointer/offset，与我们"CFI + LocatorHash 并存"同构。** 不同处是**谁当真相源**：Readest 注释原文 ——

> "the CFI is resolved lazily on click so searching never needs live DOM Ranges"

即：**CFI 是真相源，offset 只是缓存**。我们目前是"JS 上报的块序号为准"，取向相反。这是个需要裁决的点。

### 2.2 直接冲击我们当前实现的规范条文

Readium Locators for HTML 规范（原文抓取）：**`locator.text.before/highlight/after` 必须使用原始 DOM 字符数据（含多余空白），只在显示时清洗。**

→ 我们"抽取规范化文本块列表 + 折叠 DOM 偏移"这条路，**本身就不符合规范**；QA-002 的偏移漂移正是规范试图避免的问题。我们打的补丁（JS 上报块序号 + 内容唯一性校验）方向对了但仍是补丁。

### 2.3 候选清单

| 名称 | 仓库 | 许可证 | 活跃度 | 可复用物 | 风险 |
|---|---|---|---|---|---|
| **Readest** | readest/readest | AGPL-3.0（实测） | 24598★，近 3 天 push（实测） | BookNote / BookConfig / SearchResultLocator 数据模型 | **AGPL 传染性强，只能抄数据模型不能抄代码** |
| Readium 架构规范 | readium.org/architecture/models/locators/extensions/html.html | 公开规范 | — | domRange 序列化 + raw-DOM 文本原则 | 无 |
| jidoujisho | arianneorpilla/jidoujisho | GPL-3.0（实测） | 1771★，最后 push 2025-10（实测） | **未查证**（未读源码） | 停更近一年 |
| lute-v3 / Yomitan / 10ten / Ttu / VocabSieve | — | — | — | **零取证，未查证** | 预算耗尽 |

### 2.4 与我们的差异（诚实指出）

- 我们的坐标**没有 RFC/标准依据**
- Readest 的上下文很克制（text + 页码 + 定位 + 批注 + 墓碑时间戳），**不存前后句**。要抄上下文，应抄 Readium 的 before/after 三件套，而不是抄 Readest
- 换算函数（Readest `librarySearchService` locator→CFI）**未查证**，只确认了类型定义与注释

---

## 3. SRS / 知识追踪：FSRS 的 Card vs Revlog 分离，是我们要抄的架构

*（本条因第一轮子任务工具链失效，由父 agent 用 pwsh + GitHub API 自行补做，取到**源码级证据**）*

### 3.1 源码实测证据

仓库 `open-spaced-repetition/ts-fsrs`（GitHub API 实测：**MIT**，796★，`pushed=2026-09-25T16:20:30Z`，默认分支 **`main`**）
文件 `packages/fsrs/src/models.ts`（实际拉取，SHA256 前缀 `49230B8EB5550FBF`，3962 bytes，146 行；`default.ts` SHA256 前缀 `697AA98E9CF9578D`，6424 bytes）

**观测层 `ReviewLog`**（用户的实际行为，不可篡改的历史）：
```
rating: Rating          // Again/Hard/Good/Easy —— 观测到的用户显式打分
due: Date               // 上次调度时间
review: Date            // 这次复习的时间戳
```
**推断层（`Card` / ReviewLog 中混放的 memory state）**：
```
stability: number       // FSRS 推断出的记忆稳定性
difficulty: number      // FSRS 推断出的难度
elapsed_days / last_elapsed_days  // @deprecated, will be removed in 6.0.0
scheduled_days, learning_steps, reps, lapses, state
```

**可直接抄的三点**：

1. **观测 vs 推断的字段级共存但语义隔离**：`ReviewLog` 同时带 `rating`（观测）和 `stability/difficulty`（推断），且注释显式写明 `stability: number // Memory stability during the review`、`difficulty: number // Difficulty of the card during the review`——**不是**_card during review_ 这种会让人误以为是观测量的措辞。这正对应我们 `TextOccurrence`（事实）vs `ENCOUNTER_CONFIRMED`（推断）的铁律。
2. **`CardInput` 用 `Omit<Card,'state'|'due'|'last_review'>` 实现"输入不允许自带推断结果"** —— 类型层面禁止调用方伪造推断状态。这和我们"sensor 侧永远写 `lexicalResolution = UNRESOLVED`、禁止 lexical RESOLVED"是同一个设计意图，但 FSRS 用类型系统强制，我们目前只靠 `require` 运行时校验。
3. **参数自带迁移函数**：`default.ts:82 export const migrateParameters = (...)`，`default.ts:135 const w = migrateParameters(...)` —— 参数本身带迁移函数，即**承认漂移并处理漂移**，而不是假装没有。另有 `@deprecated ... removed in version 6.0.0` 三处（models.ts:30/34/55）。

### 3.2 重要限制（必须说清）

- **FSRS 的版本化是参数迁移**（`migrateParameters`），**不是**我们想要的"每条落库事件带 schemaVersion / 算法版本、可追溯到当时规则"。**没查到** FSRS 在日志行级持久化 algorithm version 的证据。
- 也就是说：**我们现有的 `schemaVersion` + `IrmVersions.EVENT_SCHEMA_WITH_RESOLUTION_FAILURE` 做法，比 FSRS 更严格**，这块不需要抄，反而可以作为我们的差异化。
- 未见明确处理"信息不足时不充数"（如 `stability` 缺失/null）的证据——FSRS 全部用 `number` 非空，这与我们的"`UNOBSERVED` 必须 `score == null` 禁止 0"**冲突**。→ **不要抄它的 nullable 处理**。
- **未取证**：rs-fsrs / py-fsrs / fsrs4anki / anki rslib 的源码（第一轮工具失效后未补）。但仅 ts-fsrs 已足够支撑本节的借鉴结论。

### 3.3 取证强度

- **源码实测**：ts-fsrs `models.ts` 全文 + `default.ts` grep 迁移函数；GitHub API 的 license/stars/pushed_at/default_branch
- **推断**：上述三点对我们的适用性判断（见 3.2 明示的限制）

---

## 4. 端侧 NLP：没有轮子可抄，但有 MIT 词表可复用

### 4.1 结论

1. **未检索到** JVM/Kotlin 原生轻量 lemmatizer（`lemmatizer/wordforms language:Java|Kotlin` GitHub 搜索 0 条）。**这是"检索未命中"，不等于不存在**——JVM 生态未充分覆盖。
2. **可复用词表存在**：`michmech/lemmatization-lists`（lemma-token 对，23 语言）。
3. **许可证是 ODbL-1.0（GitHub license 字段明写），不是 Apache/MIT**——copyleft 型数据许可，进 APK 有再分发/署名义务，需决策。

### 4.2 候选清单

| 名称 | URL | 许可 | 体积 | 纯JVM直用 | 风险 |
|---|---|---|---|---|---|
| michmech/lemmatization-lists | github.com/michmech/lemmatization-lists | **ODbL-1.0**（实测） | 仓库 22571 KB；**英文单文件条目数未查证** | 否，纯数据需自建加载器（**推断**） | ODbL 义务；**最后 push 2022-01-29，停更约 4 年** |
| adbar/simplemma | github.com/adbar/simplemma | **MIT**（实测） | 仓库 771456 KB（含数据），代码本体小 | 否（Python），逻辑可移植 | 移植正确性自负（**推断**） |
| JVM/Kotlin 原生 lemmatizer | — | 未查证 | 未查证 | 未查证 | **未覆盖** |

**推荐实施路线**：以 simplemma 的**算法**（词典查表 + 后缀规则，MIT，逻辑简单）为模板写 Kotlin 实现，**词表用我们自己可控来源**，避开 ODbL 传染。

---

## 5. QA 方法论：正控/变异检验有正式工具，但 Compose 用不了

### 5.1 结论

1. **PIT（hcoles/pitest）能在 Kotlin 项目上跑**（有社区示例仓库），但对 **suspend fun 有已记录缺陷**：issue **#1391**（2025-03-11 仍 open）—— Kotlin `suspend fun` 在 Spring `@Component` 下**覆盖率为 0 / 不入报告**，去掉 `@Component` 正常。（证据级别：**issue 报告者提供，非官方结论**）
2. 其它 Kotlin 已知问题：**#841** 大模块 OOM（open, 2020）、**#793** 源码目录与包名不对应导致定位失败（open, 2020）、**#790** mockk 不工作（open, 2020）
3. **Compose / Instrumentation 支持：未查证**。PIT 跑 JVM 字节码变异，Compose instrumentation 跑在设备上 → **推断不支持**，无文档支撑

### 5.2 候选清单

| 工具 | URL | 许可 | Kotlin/Compose/JUnit4 | 已知限制 | 维护 |
|---|---|---|---|---|---|
| PIT | github.com/hcoles/pitest | **未查证** | Kotlin 有社区示例；JUnit4 原生（**推断**）；Compose 未查证 | #1391/#841/#793/#790 | #1391 2025-03 仍 open |
| rogervinas/mutation-testing | github.com/rogervinas/mutation-testing | **license: null 无许可，慎用** | Kotlin+Pitest 示例 | 仅参考，9★ | push 2026-09-14 |
| mutkt | github.com/rodrigotimoteo/mutkt | Apache-2.0 | Kotlin/JVM 零配置自称 | 1★，15 open issues，未验证 | push 2026-07-03 |
| mutaktor | github.com/ioplane/mutaktor | NOASSERTION | Gradle 封装 PIT | 0★，10 open issues | push 2026-05-25 |

**建议**：PIT **只用于 `core:domain` 纯 JVM 模块**（避开 suspend/Compose）；装置测试继续守"正控 + 手工变异"。我们已有的 `_shared/lessons-log.md` 里"负向路径必须有正控 + 变异检验 + sha256 字节还原"这套手工纪律，**短期内无法被工具替换**。

---

## 6. 交叉汇总：可落地的三条

| # | 建议 | 依据强度 | 代价 |
|---|---|---|---|
| **R-1** | **位置标识改为 CFI 主 + LocatorHash 兜底并存**；WebView 侧用 readium-cfi-js（BSD-3）生成，`core:domain` 只接收/校验**字符串**，保持纯 JVM | 源码实测 + 规范原文；Readest 同构实践 | 中（改现有 QA-002 修复的成果，需 QA 重测） |
| **R-2** | **`locator.text` 改用原始 DOM 字符数据**（before/highlight/after 含空白），废弃"规范化折叠"路线 | Readium 规范原文 | 中（直接推翻当前解决 QA-002 的方式） |
| **R-3** | 抄 FSRS 的 **`CardInput = Omit<Card, state|due|last_review>` 类型级禁止伪造推断** + **`migrateParameters` 式显式迁移函数**；**不要抄它的 nullable 处理**（非空 number 与我们 `UNOBSERVED→null` 铁律冲突） | ts-fsrs 源码实测 | 低 |

---

## 7. 明确未覆盖（不许说"调研完毕"时漏掉）

1. jidoujisho / lute-v3 / Yomitan / 10ten / Ttu / VocabSieve 的**具体 card 数据模型** —— 零取证
2. **"点词事件"与"是否真的学会"分开存储**的行业实证 —— 预算内**没找到**。这项含义有两种可能：我们自己的做法可能是独创的，也可能只是别人没公开，不能据此判断优劣。
3. JVM/Kotlin 原生 lemmatizer 是否存在 —— 检索未命中，不等于不存在
4. PIT 对 Compose instrumentation 的官方支持声明 —— 未查证
5. rs-fsrs / py-fsrs / anki rslib 源码 —— 首轮工具失效后未补
6. CFI 的 Text Location Assertion 语法细节 —— 未逐字验证，落地前必须再确认

---

## 8. 许可证速查（任何集成前必看）

| 项目 | 许可 | 能否进我们的 APK |
|---|---|---|
| readium-cfi-js | BSD-3-Clause | 可以（宽松） |
| ts-fsrs（借鉴架构，不引入代码） | MIT | 参考无风险 |
| simplemma（借鉴算法） | MIT | 参考无风险 |
| michmech/lemmatization-lists | **ODbL-1.0** | **有义务，需你决断** |
| **Readest** | **AGPL-3.0** | **只能抄数据模型，禁止抄代码** |
| kotlin-toolkit Locator | BSD | 可用，但**带 android 依赖**不可进 domain |
