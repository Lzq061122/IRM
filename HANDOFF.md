<!-- PROMPT META
Name: IRM Handoff
Version: 3.8
Author Role: IRM Project Governance Maintainer
Model: WorkBuddy
Created: 2026-09-12
Updated: 2026-09-16
Target: Incoming Agent (next session)
Scope: IRM
-->

<!-- CHANGE LOG (newest first, keep last 3)
v3.8 2026-09-16 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=全文同步 registry `2026-09-16T02:05` / HEAD `0358b3b`：第 1 节计数改为 DONE 11 / IN_PROGRESS 1（IRM-013）/ PENDING 1（007）/ BLOCKED 12；新增第 3.2 节「IRM-012 已结案」与第 3.3 节「IRM-013 在途」；测试数字改为实测（全模块 JVM 158 用例 / 28 类 0 失败；设备门禁 OK (29 tests)）；第 7 节提交历史补到 0358b3b
v3.7 2026-09-15 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=新增第 3.1 节「IRM-009 已收尾（DONE）」：data/chapter 适配器三件套落地、app 依赖补齐、抓到的 href/index 兜底缺陷；第 1 节计数改为 DONE 10 / PENDING 2 / BLOCKED 13 并写明**下一个最高杠杆是 IRM-012**（013 唯一真实前置）；第 6 节跨块级词边界改为「已由 ADR-0009 拍板」；第 4 节新增坑 20（安全闸拦 rm -rf，改用 --rerun）
v3.6 2026-09-15 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=第 1 节计数改为 DONE 9 / IN_PROGRESS 1 / BLOCKED 13；第 3 节「接手第一件事」改为 IRM-006 已结案，新增「真机不可得时的第三条路：AVD」小节（含 WHPX 判定与三个误导信号、config.ini 三处必改、nohup 会被杀）；作废原「未验证（设备离线）」清单与「IRM-015 在途未验证」小节；第 7 节补 405ce37 / 28eb2a5

v3.5 2026-09-15 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=第 3 节重写"接手第一件事"：新增「🔴 先解决设备连不上」（三层判定法 + setupapi.dev.log 会骗人 + 平板端四项确认 + 无线调试完整步骤与两个致命限制 + 必须单次 Bash 调用内跑完）；如实记录真机门禁首次尝试"因无线掉线失败、未取得任何结论"；第 1 节计数改为 IN_PROGRESS 2 并置顶设备阻塞；IRM-015 改为"子 agent 产出在途、未经任何验证"并列出 9 个待核文件
v3.4 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=坑 17 标注已修（尖刺单测移入 src/testDebug，:app:test 全绿 debug 36 / release 15）；第 4 节新增坑 19（插桩测试 assets 打进哪个 APK 取决于源集，且 test-fixtures/epub 已挂成 debug assets，别再复制）；第 3 节补"错误码不锁死、先当探针"的验收口径与 5 条预判
v3.3 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=IRM-006 开工：第 1 节计数改为 DONE 7 / IN_PROGRESS 1 / PENDING 1 / BLOCKED 16；第 3 节"接手第一件事"改为 IRM-006 进展与真机待办；第 4 节补坑 18（Readium 3.0.0 EPUB 封面必须走 linkWithRel）；第 7 节提交历史补 IRM-006 首轮
v3.2 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=同步状态口径：第 1 节改为"DONE 7 / PENDING 2 / BLOCKED 16"；第 3 节补全量 JVM 单测数字（80 个 / 16 类）、旧副本待删项改为已完成；第 4 节补坑 17（release 单测编译失败）；第 7 节提交历史补到 fb04492
v3.1 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=旧副本已删除：第 0 节改为"已清理 + 留档位置 + 两条教训（删除范围要写清、删除判定要复查路径）"
v3.0 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=IRM-005 结案（CONDITIONAL GO）：改写第 3 节为"已结 + 下一个可开工项"、补 5 个新坑、更新状态计数
-->

# IRM 交接（HANDOFF）

> **接手顺序：先读本文件 → `_shared/` 六件套 → `workorders/registry.json` → 再干活。**
> 更新：2026-09-16 10:2x（同步 registry `2026-09-16T02:05` + git HEAD `0358b3b`）
> **本文件不含生命周期状态；派单状态唯一权威是 `workorders/registry.json`。**

---

## 0. 开工前必做（否则白干）

**把工作区/工程根目录设为 `E:\IRM`（纯 ASCII）。**
09-10 出过一次事故：工作区指向了 `E:\lzq的文件\IRM`（中文路径的废弃旧副本），
**那里的测试其实从未真正跑过**（build 产物是从别处拷来的）。

> ✅ **该旧副本已于 2026-09-14 删除（进回收站，可恢复）**，`E:\lzq的文件\` 下现在只有 `大学` / `学习cpp`。
> 删除前的独立复核结论：**零独有源码**（只在旧副本里的文件 = 0；6 个同名文件全是更小的旧版）。
>
> 留档（都在 `E:\IRM\.workbuddy\`）：
> - `stale-copy-source-archive-2026-09-14.zip` —— 精简归档，**174 KB / 99 文件**（源码 + `.workbuddy/`），**长期保留**
> - `stale-copy-FULL-archive-2026-09-14.zip` —— 全量包 112 MB / 2287 文件（含 `.gradle`/`.kotlin`/`build` 等
>   **可再生的**构建产物，占 2188 个），仅为删除时的临时安全网，**确认无误后可删**
>
> 复盘教训（值得留着）：此前那句"旧副本零独有内容"是**只比源码树**得出的结论，
> 而旧副本实际带着 189.7 MB 构建产物。**"无独有内容"要写清比的是什么范围**，否则删除时会心虚。
> 另外：`SHFileOperationW` 一次调用没删干净（返回 120，2287 文件只删掉 2286 个、留了 187 个空目录），
> 需**再跑一次**才彻底消失 —— 任何"删除成功"的判定都要以**复查路径是否还在**为准，不能信返回码。

## 1. 30 秒上手

IRM = **从真实英文阅读行为中积累「可解释」词汇证据的、本地优先 EPUB 阅读器**（Android）。
不是 AI 阅读器，不是背词软件。规格基线 `IRM Implementation Specification v0.1.md`（工程内副本）。
派单制推进 IRM-001～025。**当前 DONE 11 个：001 / 002 / 003 / 004 / 005（CONDITIONAL GO）/
006 / 009 / 010 / 011 / 012 / 015；IN_PROGRESS 1 个（IRM-013）；PENDING 1 个（IRM-007）；
BLOCKED 12 个。Phase 0 已 5/5 收口，Phase 2 已 4/5（差 013）。**

> 🎯 **当前最高杠杆是 IRM-013（已在途）**（2026-09-16 02:05）：
> IRM-012 于 2026-09-16 转 DONE，**013 的四项前置（009 / 010 / 011 / 012）已全部满足**，
> 派单书 `docs/qa/IRM-013/dev-workorder.md` 已落盘、registry 转 IN_PROGRESS，三切片代码尚未产出。
> **013 一动，`014 → 016 → 017` 整条链才真正解锁。**
> 平行的第二选择是 **IRM-007（Reader Shell，无阻塞，独占区与 013 不重叠，可并行）**。
（本节计数只为速览，**权威仍是 `workorders/registry.json`**。）

> ✅ **三条已清**（2026-09-15 ~ 09-16）：
> 1. **IRM-015 已验证并提交** `405ce37`（按 09-16 复测口径：全模块 JVM 158 用例 / 28 类 0 失败，lint Exit 0）。
> 2. **IRM-006 已结案**（commit `28eb2a5`）：真机仍连不上，但改用 **AVD** 跑通两轮 `OK (18 tests)`，SAF 手动路径也走通了。
> 3. **IRM-012 已结案**（commit `de59444` + `480bdb9`）：设备门禁 `OK (29 tests)`，见第 3.2 节。
>
> ⚠️ **真机（小米平板5 `2dc04571`）仍未连上** —— Windows 物理层不枚举，
> 需**换线 / 换 USB 口**。但只要不是点名必须真机的派单（只有 IRM-001/005/025 是），
> **用 AVD 就能推进**，别再把"设备连不上"当成停工理由。
> 接手先读第 3 节的「🔴 先解决设备连不上」与「✅ AVD 第三条路」。

对外汇报稿见 `docs/reports/IRM-项目进度汇报-2026-09-14.md`（自包含，可直接转发给外部评审 AI）
—— ⚠️ **该稿停在 09-14（当时 DONE 7），对外转发前必须先按 registry 重出**。

## 2. 必读（先学后做，别跳）

| 文件 | 作用 |
|---|---|
| `_shared/iron-rules.md` | 硬红线：语义铁律、架构纯度、验收红线、数据许可 |
| `_shared/device-guide.md` | **涉真机必读**，含会让测试静默挂死的坑 |
| `_shared/reusable-knowledge.md` | 跨项目通用方法论 |
| `_shared/team-bootstrap.md` | 角色、独占区、回报格式、**卡住自检测** |
| `_shared/lessons-log.md` | 踩坑流水账（排障先翻这里） |
| `AGENTS.md` | 写作规则、单写入方、提交留痕、共享知识层 |
| `WORKFLOW.md` | 派单生命周期、执行六步（含第 0 步先学后做）、并行分区表 |
| `docs/adr/` | 6 份架构决策 |
| `workorders/registry.json` | **派单状态唯一权威** |

## 3. ✅ IRM-005 已结案（CONDITIONAL GO）— go/no-go 咽喉已过

**2026-09-14 真机矩阵跑完，两轮可复现。判定 `CONDITIONAL GO`，方案 A（装饰点击法，不 fork Readium）。**
完整结论见 `docs/spikes/IRM-005.md` 第 8 节。**此节以下内容部分是留档，别再照着重跑。**

### 一句话结果

| 项 | 数字 |
|---|---|
| A1 基线 | **64/64 = 100.00%**（epub2 20/20、epub3 34/34、complex-markup 10/10；notProbed=0、noEvent=0） |
| A1 合成高风险 | **30/32 = 93.75%**，唯一失败类别 softHyphen **2/4**（两轮误匹配方向一致：`s015->s018`、`s017->s018`） |
| A1 跨块级越界控制组 | **4/4 被误匹配**（Readium 的 `Locator.Text` 会跨 `<p>` 拼接文本，把 `green`+`house` 拼成 `greenhouse`） |
| A2 / A3 / A4 / A6 | 达标（A4 度量逐项相等，仅 `decorationCount` 递增） |
| A5 链接 | ⚠️ **无有效证据**（`onJumpToLocator 2→2`、`onTap 0→0`），需重测 |
| A7 性能 | per-word 0.55~1.45ms、50 词 19~36ms；**内存增量未测** |
| A8 可重复 | **计数类指标 0 项不一致**（两轮 `OK (13 tests)`，145.3s / 144.8s） |

> **判定有严格读法**：若把合成高风险表也当关卡（≥98%），A1 未达标 → 应为 NO-GO。
> 本次按"基线达标 + 失败局限于压力语料单一类别且机制清楚"判 CONDITIONAL GO。
> 两种读法都写在派单书 8.4，**改判不需要重跑，数字已在**。

### 🔴 给 IRM-014 / IRM-013 的硬约束（必须带过去）

1. **词级命中消歧用事件自带的 `point` + 目标词自身的字符级 rect 求交**，
   不得依赖装饰元素 rect 的命中测试（软连字符 2/4 失败的根因就是这个）。
2. **跨块级拼接的词不得计入"读者看到的词"**。"词边界能否跨块级"须由 IRM-009 在规格层面拍板；
   拍板前 Readium 定位成功只能当"可装饰"证据，**不能**当"已看过"证据（这直接影响语义铁律）。
3. 只支持 **reflowable + 分页模式**；装饰模板必须**透明零排版影响**；`IrmWordStyle` 的 Parcelable 三件套是硬要求。
4. 沿用 `registerJavascriptInterface` 注入 JS，**不声明 INTERNET 权限**。
5. **装饰监听必须在 fragment attach 之后注册**（否则 `Can't access ViewModels from detached fragment`，见第 4 节坑 12）。

### 历史留档：依赖接入与探针结论（仍然有效，别推翻）
- **依赖接入**：Readium **3.0.0**（版本锁在 `gradle/libs.versions.toml`，**不要升级**）。
  - 三个 Maven 源可达；`dl.google.com` 的 exoplayer 传递依赖已缓存。
  - 开启了 core library desugaring（`desugar_jdk_libs 2.1.5`）——Readium 3.0.0 AAR 元数据强制要求。
  - **关闭了构建缓存**（`org.gradle.caching=false`）。**不要重新打开**，见第 4 节坑 2。
  - **没有声明 INTERNET 权限**，这是刻意的：`WebViewServer` 用 `androidx.webkit.WebViewAssetLoader`
    在虚拟 `https://readium/` 源上 `shouldInterceptRequest` 拦截，**不开 socket**。别被 `GlobalVars.BASE_URL="http://127.0.0.1"` 误导。
- **探针结论（都是从官方 sources jar 逐行读出来的，不是文档记忆）**：
  - `Streamer` 与 `FileAsset` 在 3.0.0 是 `@Deprecated(level = **ERROR**)` —— 用了直接编译失败。
    正确入口：`AssetRetriever(contentResolver, httpClient)` → `retrieve(file)` →
    `DefaultPublicationParser(...)` → `PublicationOpener(parser).open(asset, ...)`。
  - **不必 fork Readium**：`EpubNavigatorFragment.Configuration.registerJavascriptInterface(name){ link -> Any? }`
    + 自定义 `HtmlDecorationTemplate(element = { "<span .../>" })` 就能"只 instrument 指定词"。
  - 装饰模板按 `decoration.style::class` 查表 → **必须自定义 Parcelable 的 `Decoration.Style` 子类型**。
  - 点击回传靠 `DecorableNavigator.addDecorationListener(group)` → `OnActivatedEvent(decoration, group, rect, point)`。
- **语料**：真值表 `spikes/readium-word-interaction/corpus/expected-words.json`（**N=64**）
  + 合成高风险语料 `corpus/synthetic/high-risk.epub` + `expected-words-synthetic.json`（**36 条**，
  覆盖跨 inline 标签切开 / NBSP / 软连字符 / 撇号变体 / 连字符复合词 / 段内重复 / 跨块级假匹配）。
- **尖刺代码**：`app/src/debug/java/com/irm/irm/spike/**`（R1 渲染 + R2 装饰 instrument + R3 JS bridge 批量上报）
  + `app/src/test/java/com/irm/irm/spike/**`（统计口径，纯 JVM）
  + `app/src/androidTest/java/com/irm/irm/spike/Irm005AcceptanceTest.kt`（R4 验收矩阵）。

### 验证证据（2026-09-14 08:35 最终）

```
# 本机
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest
-> BUILD SUCCESSFUL；app 模块单测 24 个 0 失败（IrmDestinationTest 3 / Irm005AccountingTest 13 / Irm005TapTallyTest 8）

# 本机（全模块口径，2026-09-14 复核）
./gradlew :core:domain:test :core:text-processing:test :test-fixtures:test :app:testDebugUnitTest
-> BUILD SUCCESSFUL；全工程 80 个单测 / 16 个测试类 / 0 失败
   （core:domain 42 / app 24 / core:text-processing 9 / test-fixtures 5）
   依据：build/test-results/**/TEST-*.xml 逐类汇总（failures=0 errors=0 skipped=0）
   日志：.workbuddy/run-logs/jvm-test-gate-2026-09-14.txt
   ⚠️ 别用聚合任务 `gradlew test` / `check`，见第 4 节坑 17

# 真机（两轮）
bash scripts/run-instrumented-tests.sh
-> OK (13 tests) / Time: 145.319s   （13 = IRM-005 验收 5 + 存量 8）
-> OK (13 tests) / Time: 144.784s
原始日志：.workbuddy/run-logs/run{1,2}-script.log、run{1,2}-report.txt（logcat tag IRM005-R4）
```
**首轮跑通花了 3 次尝试**，前两次失败全在工具链层（不是业务代码）。新增的 5 个坑见第 4 节 12~16。

### ❌ 结案时仍未拿到的证据（留给下轮，不阻塞开工）
- **A5 无有效证据**：`chapter1.xhtml#fn1` 点击注入了，但 `onJumpToLocator` / `onTap` 都没变。
  该轮 complex-markup 的标定残差偏大（`meanCssPx=15.67`，其余三本 ≤0.65）→ 先修标定再重测。
- **A7 缺内存增量**：耗时数字有了，内存没有（需注入前后取 PSS）。
- **A3 证据偏弱**：locator 的 `progression` 恒为 0.0、`text` 为空，不足以支撑"≤1 段落"精度表述。

### ✅ IRM-009 已收尾（2026-09-15 晚，编排层）—— 细节见第 3.1 节

抽取内核（`d656af9`）之外的最后一块拼图 `data/chapter` 已落地，009 转 **DONE**。
残留与下一步见第 3.1 节与 registry；**别再在 009 上打磨，去推进 IRM-013。**

#### 3.1 IRM-009 收尾：data/chapter 适配器

| 部件 | 位置 | 作用 |
|---|---|---|
| 端口 | `data/chapter/ChapterExtractionPorts.kt` | `ChapterResourceReader`（读字节）/ `ChapterTextExtractor` / `ChapterExtractionOutcome` + 5 态状态枚举。**无 Android/Readium 类型** → 编排可纯 JVM 测 |
| 编排 | `data/chapter/DefaultChapterTextExtractor.kt` | 字节 → 解码（BOM / 无 BOM UTF-16 端序 / XML 声明编码）→ `XhtmlChapterExtractor`；非 XHTML 跳过、资源缺失、读取异常三态分开 |
| Readium 适配 | `data/chapter/ReadiumChapterResourceReader.kt` | 全工程**唯一**出现 `org.readium.*` 的抽取类：按 href 取 spine 资源字节 |

验证（同一运行窗口）：全模块 JVM **168 用例 / 31 类 / 0 失败**（23:40:59–23:41:17，`--rerun` 强制重跑）；
`:app:lintDebug` Exit 0（`abortOnError=true`）；设备门禁 **OK (20 tests) / 155.146s**（AVD `emulator-5554`
= 存量 18 + 新增 2）。新增 15 例：JVM `ChapterTextExtractorTest` 8 + `ChapterExtractionCorpusTest` 5
（**真实 epub 语料字节**，块文本与人工预期一致、块间空隙不拼词、锚点往返）+ 插桩
`ReadiumChapterExtractionTest` 2（真 Readium 按 href 取字节）。

⚠️ **抓到的真缺陷（值得记住）**：初版 `resolveLink` 在 href 失配时按 `spineIndex` 兜底，
把"这一章读不到"伪装成 OK 并**读成另一章的文本** —— 静默污染证据，比崩溃危险。
已改为**只认 href**（精确 + 带 `/` 边界后缀），由插桩用例守住。
教训：**身份匹配失败时不要拿"位置"兜底**（详见 `lessons-log.md` 2026-09-15 条）。

**残留（不掩盖）**：① 状态/诊断只在返回结果可见，**未落库**（`processing_status`/`text_hash`/`token_count`
的口径归 IRM-013 章节缓存一次定清）；② anchor 只做章节内映射，**落到 Readium Locator 属 IRM-013/014**；
③ 用 AVD 顶替真机属口径变更（规格点名必须真机的只有 001/005/025，009 不在其列）。

#### 3.2 IRM-012 已结案（2026-09-16）—— 版本化词表导入

**已 DONE**（`de59444` 落实现转 DONE，`480bdb9` 落 QA 第二波 A-001 行号口径）。落点 `data/vocabulary` + `feature/vocabulary_import`。

- **设备门禁 `OK (29 tests)` / 145.98s**（AVD）= IRM-009 存量 20 + 本派单新增 9
  （`data/vocabulary` 的 8 个**真 Room** 用例 + `feature` 的 1 个 **UI 端到端**）。
- 规格三条验收均有断言：行级错误可见（缺 lemma / 空行 / 列数异常 / 非法 rank / 含空白，全部带行号 rejected）、
  重复导入幂等（同 `sourceHash` 不产生第二 revision）、revision 不覆盖历史（新增 revision 且旧 revision 与 members 完好）。
- 事务 rollback、删除级联 members/revisions 但保留共享 entry、非法 UTF-8 整份拒绝、大表超限拒绝
  均为**真 Room** 断言（不是 Fake）。
- UI 端到端在 AVD 上真跑通：进入词汇页 → 载入示例模板 → 预览 → 提交 → 列表出现 → 停用 → 删除 → 空状态。
- **两条仲裁留痕**：A-002（DEV 越界改了 `IrmDatabase.kt` 的 KDoc，降级不阻断）；
  A-001（行号口径已裁决：`totalLines` 不含表头、`RejectedRow.lineNumber` 用物理行号）。
- **一次事故**：本轮两次子 agent 派发遇宿主 429 额度耗尽而失联，落盘产出由编排层自行复核后接管验证。

#### 3.3 IRM-013 在途（2026-09-16 开工）—— 当前最高杠杆

**状态 IN_PROGRESS**，派单书 `docs/qa/IRM-013/dev-workorder.md` 已落盘（commit `0358b3b`），**三切片代码尚未产出**。

- 切片：**S1** 匹配内核（纯 Kotlin，`core/text-processing/match`）/ **S2** 章节缓存
  （cache key = `contentHash + resourceHref + revisionSetHash + processorVersion`）/ **S3** 落库与端到端（`data/occurrence`）。
- **关键前提（已核实，别重复造轮子）**：domain 侧契约全部就位且冻结——`VocabularySnapshot` /
  `VocabularyMatch` / `ProcessedChapter` / `Token` / `TextOccurrence.create`（确定性 ID + sentenceHash 已内建），
  DEV 必须复用、不得改签名。
- **设计收敛点**：`VocabularyEntry` 唯一键 `(language, normalizedLemma, entryType)` 且 IRM-012 跨词表共享 entry，
  故"同 lemma 属多个词表"在 entry 层天然收敛为一个 `entryId` → occurrence 只存一份，
  **不需要新建 occurrence↔list 关联表**。
- 待确认 **D1**：未命中词表的 token 不落 occurrence（按 Non-Scope 判定，DEV 有反证须上报）。

### ✅ IRM-006 已结案（2026-09-15）—— 细节见下方小节

IRM-006（Atomic EPUB Import and Bookshelf）**已 DONE**：插桩两轮 `OK (18 tests)`、
SAF 手动路径走通、错误码按实测固化。详细结论见下方「IRM-006 已结案」小节与 commit `28eb2a5`。

**原先那句"DoD 要求真机、这一步至今没做完"已作废** —— 参见下方 AVD 小节：
规格点名必须真机的只有 IRM-001/005/025，**IRM-006 从来不在其列**，
"真机"是接手时的过度解读。

#### 🔴 先解决「设备连不上」—— 已用 AVD 绕过，真机仍未通

**结论先说**：真机（小米平板5 `2dc04571`）**至今仍未连上**，但 IRM-006 的验收
**不需要真机**，已改用 Android 系统模拟器跑通（见下方）。真机留给点名必须真机的
IRM-025 性能验收，以及 A5/A7 补测。

**真机现状（2026-09-15 第三次复查，判定不变）**：Windows 那一侧完全感知不到平板。
不是驱动、不是 adb、不是授权，是**物理层没建立链路**。

1. `adb devices` → 空
2. `pnputil /enum-devices /connected /class {eec5ad98-…}`（AndroidUsbDeviceClass）与
   `{6ac27878-…}`（WPD）**三次全空**；USB 列表里也没有 `VID_18D1`(Google) / `VID_2717`(小米)
   → 电脑没看到任何新设备进来
3. `C:\Windows\INF\setupapi.dev.log` 的**内容**（最后修改时间 00:31，用户插拔之后没有任何新事件）。
   ⚠️ **时间戳会骗人**：上一轮它跳了一次，解码后发现是 **Xbox Gaming Services 在重装自己的驱动**
   （`xvdf.inf` / `gameflt.inf`）外加一条 Hyper-V 的 `ROOT\VMBUS`，**跟平板毫无关系**。
   **必须看内容，不能只看 mtime。**（该文件是 UTF-16LE，从尾部截取再 decode 容易错位成乱码汉字。）

**平板端要确认的四件事**（已确认过，但不是当前瓶颈）：屏幕解锁；通知栏「正在通过 USB 充电」
→ 改成「传输文件 (MTP)」；开发者选项 → USB 调试已开；**默认 USB 配置选 MTP**。
注意 **默认 USB 配置只对下一次插入生效，改完必须拔掉重插**。

> ❌ **两条"想当然"的补救，实测都不可行，别再试**：
> - **`adb tcpip 5555`**：它是发给**已连接**设备的命令（要求 `adb devices` 里已有该设备），
>   用来把已建立的 USB adb 会话切成 TCP。设备不在列表里时执行只会得到
>   `error: no devices/emulators found` —— 鸡生蛋问题，救不了。
> - **「USB 调试（安全设置）」**：它只管"允许通过 USB 修改系统/模拟输入"
>   （比如装 APK 时免手点确认），**不参与 adb 链路建立**。开它对连通性零影响。
>
> 屏幕上没有出现「允许 USB 调试吗」，恰恰是因为 **Windows 连"仅充电"的 USB 设备都没收到**。

**下一步只该做一件事：换一根线 / 换一个 USB 口（优先主板后置直连口，别走集线器）。**
注意宿主 USB 树里挂着 4 级集线器（`VID_05E3` 系列），这类口对 MIUI 设备很敏感。
已知"同一根线连手机是通的"，所以线材大概率没问题 —— 但也正因为如此，
**现在最该排除的就是"这条线×平板"的组合**，而不是继续在平板端设置里打转。

---

#### ✅ 真机不可得时的第三条路：AVD（已跑通，IRM-006 走的就是这条）

**关键判断**：规格里点名必须真机的**只有 IRM-001 验收 / IRM-005 go-no-go / IRM-025 性能验收**。
**IRM-006 不在其列**。此前"AVD 不可用"的结论（`system-images\android-34\…\x86_64\`
只剩 `.installer` 空壳）**只是没下载过，不是不能用**。

本机可行性（2026-09-15 实测）：
- `emulator` 包与 qemu 二进制早已安装；`platforms/android-35` + `build-tools 35.0.0` 齐全
- `emulator-check accel` → **`WHPX(10.0.26200) is installed and usable`**
  ⚠️ **三个误导信号别信**：`Get-WindowsOptionalFeature` 显示 `Microsoft-Hyper-V-All=Disabled`、
  `HypervisorPlatform=Disabled`，`Win32_Processor.VirtualizationFirmwareEnabled=False`
  —— **一切以 emulator-check 为准**（`HypervisorPresent=True` 才是真的）
- 磁盘：C 113G / D 151G 可用

一次性准备（约 8 分钟，1.5GB）：
```powershell
# 1) 下镜像
$env:JAVA_HOME='D:\dev\jdk17'
"y" | & "D:\dev\Android\Sdk\cmdline-tools\latest\bin\sdkmanager.bat" `
  --install "system-images;android-35;google_apis;x86_64" --sdk_root="D:\dev\Android\Sdk"
# 2) 建 AVD
"" | & "D:\dev\Android\Sdk\cmdline-tools\latest\bin\avdmanager.bat" `
  create avd -n IrmApi35 -k "system-images;android-35;google_apis;x86_64" -d "pixel_5" --force
```
**建完务必改 `~/.android/avd/IrmApi35.avd/config.ini` 三处**（默认值跑 Compose 插桩太慢）：
`hw.ramSize=4096M`、`disk.dataPartition.size=4096M`、`hw.gpu.enabled=yes`
（另把 `firstboot.bootFromDownloadableSnapshot` 改 `no`，避免首启卡在下载快照）。

启动（**必须用后台任务方式常驻**）：
```bash
"D:/dev/Android/Sdk/emulator/emulator.exe" -avd IrmApi35 -no-audio -no-boot-anim -no-snapshot-save
# 等待 boot_completed=1（约 1 分钟）
adb -s emulator-5554 shell getprop sys.boot_completed
```
> ⚠️ **用 `nohup ... &` 启动会被连带杀掉**：本机 Bash 工具在调用结束时回收子进程，
> 模拟器跟着死。必须走 run_in_background 的常驻方式。
>
> ✅ **额外好处**：模拟器上没有 MIUI 的 `MIUIOP(10021)` 后台启动拦截，
> `device-guide.md` 那一整套插桩前置（appops / 屏幕常亮 / 动画缩放）**全部不需要**。
> 既有 `scripts/run-instrumented-tests.sh` 可直接复用（appops 那条会静默失败，无副作用）。

**验收口径要写清楚**：用 AVD 顶替真机属于**口径变更**，须在提交信息与 registry 里
写明依据与适用范围，**不能悄悄把派单书的"真机"改成"跑过就行"**。

#### IRM-006 已结案（2026-09-15）

插桩门禁两轮一致 **`OK (18 tests)`**（97.369s / 127.395s）= IRM-005 存量 13 + 导入矩阵 5。
**SAF 路径手动实测通过**：推 epub3-reflowable.epub 到 `/sdcard/Download` → 点「导入 EPUB」
→ PickActivity 打开 → Downloads 里可见 .epub → 选中后书架出卡片（标题/作者解析正确）
→ 点封面后 Toast 为 `library_msg_reader_pending`，证明 `repository.open()` 成功返回 `Opened`。

**5 个损坏样本的实测错误码已固化**（详见 commit `28eb2a5` 的提交信息）：
`mimetype-wrong=PACKAGE`（原预判 CONTAINER 是错的）、`missing-container=PACKAGE`、
`opf-broken=PACKAGE`、`spine-missing=RESOURCE`。
⚠️ **`corrupt-mimetype-not-first` 实测未被拒绝**（Readium 3.0.0 不校验 mimetype 须在 ZIP 首条目，
该样本事实上是合法书）→ 与 `test-fixtures/README.md` 的"应被拒绝"**口径冲突**，
按 ADR-0008 记为 `knownAccepted` 待规格拍板，**没有改期望值去迁就实现**。


#### 已落地（不需要设备，已验证）

| 部件 | 位置 | 说明 |
|---|---|---|
| 导入管线 | `data/publication/BookImporter.kt` | 复制+哈希单次读 → 查重 → 校验 → 原子晋升 → 事务落库；任一阶段失败都补偿删文件 |
| 端口 | `data/publication/ImportPorts.kt` | 四个端口全用 `java.io.File`，因此能纯 JVM 单测 |
| Readium 校验 | `reader/readium/importer/ReadiumPublicationInspector.kt` | 错误码分 CONTAINER / PACKAGE / RESOURCE / DRM |
| 落库 | `data/publication/RoomBookLocalSource.kt` | book+chapters 同事务；`detachEventsFromBook` 实现"删书保留历史" |
| 书架 UI | `feature/library/` | ViewModel + Compose 网格 + SAF 选择 |
| 装配 | `di/AppContainer.kt` + `IrmApplication.kt` | 手写容器，未引 DI 框架（规格 I2） |
| 决策留档 | `docs/adr/ADR-0008-import-atomicity-and-dedupe.md` | 十条规定，含"为什么失败不留 FAILED 行" |

**验证证据（2026-09-14 建主干时）**：app JVM 单测 36 个 0 失败（新增 `BookImporterTest` 12 个），
`lintDebug` 零新增 Error（`abortOnError=true` 通过）；`assembleDebug` 通过。
> ⚠️ 附件里那句"全工程 87 个"**已过期**：2026-09-15 按 `test-results/**/TEST-*.xml` 逐类汇总，
> 真实数字是 **debug 变体 103 个 / 19 类、release 变体 22 个 / 3 类，均 0 失败**（含 IRM-015 新增 17 个）。
> 又一次印证：**文档里的状态计数是最容易腐烂的东西**，别引用，自己去数 XML。

#### ✅ 全部已验证（2026-09-15，设备 OK (18 tests)）

- 语料导入矩阵 `BookImportMatrixTest`：3 本合法书 READY+可 open、fixed-layout 拒绝、
  去重不产生第二行、删除级联——**全部通过**。
- **5 个损坏样本：错误码已按实测固化**（`mimetype-wrong=PACKAGE`、`missing-container=PACKAGE`、
  `opf-broken=PACKAGE`、`spine-missing=RESOURCE`），硬断言"必须被拒绝 + 库里不留行 +
  `filesDir/books` 不残留 `.import-*`"通过。
  ⚠️ 例外：**`corrupt-mimetype-not-first` 实测未被拒绝**（见上文"IRM-006 已结案"），
  已记 `knownAccepted` 待规格拍板。
- **SAF 选择路径：手动实测通过**（推 epub 到 `/sdcard/Download` → 选书 → 书架出卡片 →
  点击后 Toast 证明 `open()` 返回 `Opened`）。
- **仍未断言**：封面能否真的取到（走 `linkWithRel("cover")` 读原始字节，见坑 18）。
  卡片当前显示的是占位图标而非真封面 —— 这一点**没有验证过，不许声称支持**。

#### ✅ IRM-015：已独立验证并提交（`405ce37`）

| 派单 | 内容 | 状态 |
|---|---|---|
| **IRM-015** | Idempotent Learning Event Recorder（`domain/events`、`data/events`） | **DONE**，8 文件 +585 行，debug 125 / release 22 用例全 0 失败 |

**接手时那条"重点核对子 agent 自行拍板的假设"是误判，已纠正**：
事件类型取自规格 L 第 311 行；`dedupeKey` 由 IRM-002 基线既有的 `IrmDedupeKeys`
（`core/domain/.../model/Hashes.kt`，ADR-0005 禁止调用方拼字符串）集中定义；
`Events.kt` / `EventRecorder.kt` / `LearningEventContractTest.kt` 早在 `e7eb6e1`（治理基线）
就已提交。子 agent 真正新增的只有 `LearningEventFactory` + data 层 4 个文件。
→ **教训：复核落盘产出前先 `git log -- <路径>` 分清"新建"与"复用"**，
把既有基线的设计当成本次拍板去审，会审错对象。

**遗留缺口（已写进 registry，不掩盖）**：规格要求 concurrency 与 rollback，
现有测试用的是 **Fake 存储**，只能证明**编排语义**、证明不了**存储契约**
（`dedupe_key` 唯一索引 ABORT、事务回滚）。真实 Room 层需 androidTest ——
**AVD 现已可用，这是下一步最值得做的事。**

另外两件挂起的事：
- **A5 / A7 补测**：要设备，且需先修 complex-markup 的标定流程。可在开 IRM-006 的同时另开一轮。
- ~~旧副本 `E:\lzq的文件\IRM` 待删~~ → **已于 2026-09-14 删除完毕**（用户确认后进回收站，留档见第 0 节）。
- ~~**测试布局待收口**~~ → **2026-09-14 晚已收口**：三个尖刺单测移入 `app/src/testDebug/`，
  `:app:test` 全绿（debug 36 / release 15，均 0 失败），见第 4 节坑 17 的更新说明。

### 判据（已执行，留档备查，不许松动）
- A1 tap 映射 **≥98%**；分母 = 64（基线表），合成表分母 = 32（排除 4 条 `expectedToFail`）。
- **判定要用 `exact / denominatorExpected`，不许引用 `accuracy()`** —— 后者分母是 `probed`，
  少测几个词会让百分比变好看。这条在派单书 7.1 已预注册。
- `expectedToFail` 那 4 条**判据取反**（读不到才算对），且**不计入准确率分母**，单独记"误匹配率"。
- 未施测的词进 `notProbed` 并**点名**，既不算通过也不算失败。
- 合成表 **N=36 要按 riskCategory 分类看**（±1 条 = ±2.8pp），别只看总数。
- 若某类大面积失败 —— **那正是尖刺的价值**。如实报。

## 4. 最容易踩的坑（全部实测过）

1. **中文/非 ASCII 工程路径** → Gradle 测试 worker classpath 被 URL 编码 → `ClassNotFoundException`。
   `android.overridePathCheck=true` 只能绕过 AGP 的路径拒绝，**不解决该问题**。工程必须放纯 ASCII 路径。
2. **「拒绝访问」不只发生在 D 盘** —— C 盘默认缓存目录同样会中招，且是**间歇性**的：
   - `…\.gradle\.tmp\gradle_download*.bin (拒绝访问)` → 依赖下载类失败，**先重试一次**，大概率自愈。
   - `…\caches\build-cache-1\*.part (拒绝访问)` → 反复复现，**解法是 `org.gradle.caching=false`**（已设）。
   > 这**修正**了 09-07 那条"换回 C 盘就正常"的旧结论。
3. **MIUI 插桩测试静默挂死**：`MIUIOP(10021)` 被 UTP 重装 APK 重置为 ignore → 卡在系统弹窗，
   UTP 超时一年不自失败。解法与诊断见 `_shared/device-guide.md`。
4. **`GRADLE_USER_HOME` 不要设**（D 盘缓存目录会拒绝访问），用默认 `C:\Users\Administrator\.gradle`。
5. **AGP 默认要 build-tools 34.0.0** → catalog 已锁 `buildTools = "35.0.0"`，不要删。
6. **`material-icons-core` 只有 49 个图标**（无"书"类）→ 已引入 `material-icons-extended`。
7. **并行 Agent 改共享构建文件必冲突** → `settings.gradle.kts` / `app/build.gradle.kts` /
   `gradle/libs.versions.toml` / `gradle.properties` / `registry.json` **由编排层独占**。
8. **本机 Bash 的 PATH 是坏的** → 每条命令前加 `export PATH="/usr/bin:/bin:$PATH"`。
9. **PowerShell 5.1**：不支持 `&&`；stdout 捕获不稳定 → 让它写文件再读。
10. **沙箱拦截 `Add-Type` 与 `New-Object -ComObject`** → 无法用回收站 API 删文件。
11. **第三方库 API 先下 sources jar 逐行读**，不要凭文档记忆/网上教程写。本轮靠这招提前避掉 3 个编译期死路。
12. **`addDecorationListener` / `supportsDecorationStyle` 必须在 fragment attach 之后调。**
    它们看着是 Fragment API，**实际是 ViewModel API**（sources 实证：`EpubNavigatorFragment.kt:302` 的
    `by viewModels`，`:751/:754` 转发）→ attach 前调用必抛
    `IllegalStateException: Can't access ViewModels from detached fragment`。**首轮 5 个验收用例全灭在此。**
13. **不要指望 Compose 的 `AndroidView.update` 回调去 attach fragment** → 表现为
    `booted=true navigatorReady=false` 静默超时（每个用例烧 20s）。已改为主动轮询驱动
    （`startAttachDriver`，超时 12s < 测试侧 20s，保证 `lastError` 里能看到原因）。
14. **`SpikeRuntime.log` 只写内存、不进 logcat** → 设备上失败只剩 `err=null`。
    已在测试失败路径加 `dumpTimeline()`。**原则：不落 logcat 的日志 = 设备上没有日志。**
15. **脚本层三个假信号**（已全部修掉，见 `scripts/run-instrumented-tests.sh`）：
    ① POSIX 路径喂 Windows 原生 `adb.exe` → **静默不装**（必须 `cygpath -w`，且检查输出含 `Success`）；
    ② 不查 `gradlew` 退出码 → 编译失败时**拿陈旧 APK 跑测试**；
    ③ `INSTRUMENTATION_CODE: -1` **不是成功标志**（用例全挂也是 -1）→ 必须看 `OK (` / `FAILURES!!!`。
16. **从 Git Bash 跑脚本必须先 `export PATH="/usr/bin:/bin:$PATH"`**，否则 `dirname` 等 coreutils 全部找不到
    （脚本用 `dirname "$0"` 定位工程根）。另：`timeout` 是外部程序，**不能执行 shell 函数**。
17. **裸 `gradlew test`（聚合任务）在 `:app` 必失败**（2026-09-14 实测）：
    `:app:compileReleaseUnitTestKotlin` 报 `Unresolved reference 'ExpectedWord' / 'Irm005TapTally'`。
    根因：IRM-005 的两个单测在 `app/src/test/`（**不是** `src/testDebug/`），却引用了 `app/src/debug/` 的尖刺类型；
    **debug 变体的单测能看到 debug source set，release 变体看不到** → release 变体编译期就挂。
    → 门禁必须显式写 `:app:testDebugUnitTest`；说"单测全绿"前先问一句**跑的是哪个 variant**。
    → 看到"构建失败"先分清**编译失败**还是**测试失败** —— 本例业务代码完全没问题。
    详见 `_shared/lessons-log.md` 2026-09-14「裸 `gradlew test` 在 `:app` 必炸」。
    > **2026-09-14 晚已修**：三个尖刺单测（含辅助 `Irm005TestFiles`）已移入 `app/src/testDebug/`，
    > `:app:test` 全绿 —— debug 变体 36 个用例（3+12+13+8）、release 变体 15 个（3+12），均 0 失败。
    > 门禁仍建议显式写变体（聚合任务更慢），但"跑全量必炸"这个陷阱不复存在。
18. **Readium 3.0.0 的 EPUB 封面：`Publication.cover()` 恒为 null，`coverLink` 又废弃到 ERROR 级。**
    从 r2-streamer 源码看，**只有 PDF 解析器**注册了 `InMemoryCoverService`
    （`parser/pdf/PdfParser.kt`），EPUB 走 `cover()` 什么都拿不到。
    正确路径：`publication.linkWithRel("cover")`（未废弃，语义与 `coverLink` 完全相同）
    → `publication.get(link)` → `resource.read()` 取原始字节。
    **凡是"文档说该用 A"的 API，先确认它在这个内容类型上真的被注册过。**
19. **插桩测试的 assets 打进哪个 APK，取决于放哪个源集**（2026-09-14 实测，差点埋雷）：
    - `app/src/androidTest/assets/` → 打进**测试 APK**；
    - `app/src/debug/assets/` 与 `build.gradle.kts` 里 `debug.assets.srcDir(...)` → 打进**被测 app-debug APK**。
    - `ApplicationProvider.getApplicationContext()` 返回的是**被测 app** 的 Context，
      `context.assets` 读的是 **app-debug APK**；想读测试 APK 的 assets 必须显式用
      `InstrumentationRegistry.getInstrumentation().context.assets`。用错了就是
      `FileNotFoundException`，而且报错不会告诉你是 APK 装错了。
    - **`app/build.gradle.kts:50` 已把 `test-fixtures/epub` 与 spikes 合成语料挂成 debug assets**
      （IRM-005 立的规矩：不把 epub 二进制再复制一份进仓库造成双份真源）。
      写 androidTest 语料测试时**直接 `context.assets.open("xxx.epub")`**，别再复制一份。
    - 验证办法：`unzip -l app/build/outputs/apk/{androidTest/debug/*,debug/*}.apk | grep epub`。
20. **安全闸会拦 `rm -rf build/test-results`（一次 >50 个文件）**，表现为
    `SAFE_DELETE_BULK_CONFIRM_REQUIRED`，整条 Gradle 命令根本没跑。
    → 用 Gradle 7.6+ 的**内置任务选项 `--rerun`**（`gradlew :app:testDebugUnitTest --rerun`）
    强制重跑指定任务，既不动文件，又比 `--rerun-tasks`（重跑整条依赖链）快得多。
21. **Gradle 增量会把「全量门禁」拼成假证据**（2026-09-15 实测）：一次跑五个测试任务，输出
    `BUILD SUCCESSFUL in 29s`、退出码 0，看着全绿；实际是 `9 executed, 85 up-to-date` ——
    **只有 `:app:testReleaseUnitTest` 真跑了**，其余四个模块被增量跳过，`TEST-*.xml` 全是旧文件
    （四个模块分别停在 `01:02` / `02:06` / `14:35` / `09-12`，被拼成一份"同一时刻跑绿"的结论）。
    → **判据不是 `BUILD SUCCESSFUL`、也不是退出码，而是逐类读 `build/test-results/**/TEST-*.xml` 的 mtime
    是否落在同一次运行窗口内**。加 `--rerun` 后 2026-09-16 02:04 全量重跑：**158 用例 / 28 类 / 0 失败**
    （core:domain 46 / core:text-processing 26 / test-fixtures 5 / app(debug) 81；含 release 变体 193 / 33）。
22. **引用"门禁覆盖范围"前，先读脚本本身**（2026-09-16 自纠）：`scripts/verify.ps1` **曾经**只跑
    `:core:domain:test` + `:app` 一条链，`:core:text-processing`（26 例）与 `:test-fixtures`（5 例）
    长期在门禁之外 —— **该缺口已于 2026-09-15 补齐**，现在脚本依次跑六个任务
    （domain / text-processing / test-fixtures / app debug / lint / assemble）。
    ⚠️ 本次文档同步时曾据 `_shared/lessons-log.md` 的旧记录把它写成"仍覆盖不全"，
    而那条记录写的是**当时的缺口**、事后已修。→ **任何"某处有缺口"的结论都要打开现状文件核实，
    不能只读教训记录**（教训是流水账，不带时效）。

## 5. 语义铁律（违反会污染数据且不可修复）

- `TextOccurrence`（文本事实）≠ `ENCOUNTER_CONFIRMED`（行为近似）。预处理/预加载/快速翻页不产生 encounter。
- `UNOBSERVED` = `score == null && confidence == 0`，**绝不能写成 score = 0**。UI 只能说"未观察到"。
- `LocatorHash` **不含 progression**（否则改字号会重复计分）。
- `core/domain` 与 `core/text-processing` **不得**引用 `android.*` / `androidx.*` / `org.readium.*` / `com.irm.irm.*`，
  由 `DomainPurityTest` 强制。
- 任何算法/阈值变更都要新版本号，不得静默改写历史事件的解释。

## 6. 其它未决

- **✅ 跨块级词边界已拍板**（原"待拍板"条目，2026-09-15 关闭）：IRM-005 实测 Readium 的 `Locator.Text`
  会跨 `<p>` 拼接（`green`+`house` → `greenhouse`，4/4 命中）。**ADR-0009 已拍板：块间留 +1 分隔符空隙，
  块边界 = 硬词边界**；IRM-009 的 `ChapterAnchor` 据此建模，`ChapterExtractionCorpusTest` 里有
  "块间空隙不可定位 / 不拼出 PointThe"的断言守住。IRM-013 只需沿用，不要再重新讨论。
- **A5（链接不破坏）无有效证据、A7（内存增量）未测**：均在 IRM-014 开工前补，需设备。
  补测前先修 complex-markup 的标定流程（该轮残差 `meanCssPx=15.67`，其余三本 ≤0.65）。
- **旧副本已清理完毕**（2026-09-14，用户确认后进回收站）。留档与教训见第 0 节。
- **IRM-018 词典数据源许可未确认** → IRM-018/019 阻塞；未确认前只能用自制测试小词典。
  **这是唯一实质性外部门禁**，连带锁死 019/020/021/022/023/024。
- **IRM-013 待确认 D1**：未命中词表的 token 是否落 occurrence（派单书按 Non-Scope 判"不落"，
  DEV 若有反证须上报编排层，不得自行改口径）。
- **IRM-012 留下的越界留痕**：DEV 曾改到禁止区的 `IrmDatabase.kt`（仅 KDoc 中文化，无结构变更），
  仲裁 A-002 降级不阻断；**结构性改动一律退回**。
- **可用设备**：
  - **AVD `IrmApi35`（主力）** —— 无 MIUI 拦截，插桩前置全免，`scripts/run-instrumented-tests.sh` 可直接复用；
    启动必须用后台常驻方式（`nohup ... &` 会被连带杀掉）。
  - 小米平板5 `M2105K81AC`（序列号 `2dc04571`，Android 13 / API 33 / arm64-v8a）—— **USB 物理层不枚举**，
    需换线/换口；只有 IRM-025 非它不可。曾用的小米手机 `6f587f13` 因 USB 线接触不良弃用。
  - **2026-09-14 实测：平板拔掉时 Windows 侧连 USB 设备都不会枚举**（不是驱动/授权问题）——
    排查"设备离线"先看 PnP 有没有 Android 设备，再看 adb。

## 7. 提交历史（近期）

```
4c7a65c docs(IRM): 状态文档全面同步——HANDOFF v3.8 / AGENT_CONTEXT / README / WORKFLOW v1.3
a1e107f docs(memory): 补记 09-15 夜间 IRM-009 收尾，并同步项目长期记忆到 09-16 盘面
0358b3b chore(IRM-013): 落派单书并开工, registry 转 IN_PROGRESS
480bdb9 chore(IRM-012): QA 第二波落地 A-001 行号口径并裁决遗留脚本 A-003
de59444 feat(IRM-012): 落地版本化词表导入（解析+预览+revision+UI），派单转 DONE
b99980b chore(IRM-012): 落地 DEV/QA 两组并行规程，并产出 QA 第一波资产
c9e566d feat(IRM-009): 落地 data/chapter 抽取适配器，派单收尾转 DONE
02b1fa1 docs(memory): 记录本轮核对白天进展与两处状态腐烂
b280e0a docs(IRM): 交接文档 v3.6——IRM-006 结案、新增 AVD 第三条路、作废两处过期小节
61220dd chore(IRM): 派单状态台账——006/015 转 DONE、007/009/012 级联放行、009 转 IN_PROGRESS
683278d docs(IRM): WORKFLOW v1.2 转 DONE 必须级联下游；补两条本日教训
d656af9 feat(IRM-009): 章节 XHTML 抽取与稳定锚点（纯 Kotlin 内核）
28eb2a5 test(IRM-006): 首次跑通设备插桩门禁（OK 18 tests），固化实测错误码并修两处测试缺陷
405ce37 feat(IRM-015): 落地幂等学习事件记录器（domain 工厂 + Room 实现）
c8c833d docs(IRM-006): 交接文档 v3.5，写死设备连接阻塞与 IRM-015 在途状态
6334723 docs(memory): 记录 IRM-006 提交批次与三项设备无关收尾
6d121fb docs(IRM-006): 记录错误码探针口径、assets 归属坑 19，坑 17 标注已修
efb5672 refactor(IRM-006): 收口坑 17，把 IRM-005 尖刺单测移进 testDebug 源集
d30c66f test(IRM-006): 修掉语料导入矩阵的两处自欺风险
c71b9d1 feat(IRM-006): 建成 EPUB 导入管线与书架，真机验收待补
8d869e6 docs(IRM-005): 补齐结案批次留档与真机原始日志
fb04492 chore(IRM): 删除废弃旧副本，留档精简归档并记录两条教训
```

> **HEAD 以 `git log -1` 为准，本行不追新**。最近两个提交：
> `4c7a65c`（本文件 v3.8 与另外三份状态文档的同步）与 `a1e107f`（memory 补记与长期记忆同步）。
> `fb04492` 之后共 21 个提交，主线动作依次为：
> IRM-006 建成并跑通设备门禁（`c71b9d1` → `28eb2a5`）→ IRM-015 落地（`405ce37`）→ IRM-009 抽取内核与适配器收尾
> （`d656af9` → `c9e566d`）→ IRM-012 落地并结案（`b99980b` → `de59444` → `480bdb9`）
> → registry 级联放行与状态台账（`61220dd`）→ IRM-013 派单书落盘并转 IN_PROGRESS（`0358b3b`）
> → 状态文档全面同步（`a1e107f` / `4c7a65c`）。
> 两次设备/文档口径修正见 `b280e0a`（v3.6 交接文档）与 `683278d`（WORKFLOW v1.2）。
