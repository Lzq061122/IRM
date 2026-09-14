# IRM-005 尖刺：Readium 单词级交互（R1~R5 全部跑通）

> 状态（2026-09-14 更新）：**A1~A8 真机矩阵已跑完，两轮均可复现**。
> 判定 **CONDITIONAL GO**，方案 A（装饰点击法，不 fork Readium）。
> 完整结论、逐项数字、失败项机制与给 IRM-014 的硬约束见 **`docs/spikes/IRM-005.md` 第 8 节**。
> 本机 unit test 24/24 通过（`IrmDestinationTest` 3 + `Irm005AccountingTest` 13 + `Irm005TapTallyTest` 8）。
> 真机 13 个插桩用例全绿（IRM-005 验收 5 + 存量 8），`OK (13 tests)` / 145.3s、144.8s。

**一句话结论**：真实语料 N=64 **100%** 命中；高风险合成表 N=32 **93.75%**，
唯一失败类别是同行相邻的软连字符词（2/4，误匹配方向两轮一致）；
4 条跨块级越界控制探针**全部被误匹配**（Readium 的 `Locator.Text` 会跨 `<p>` 拼接文本）。

## 一、这一轮做了什么

| 子任务 | 落点 | 状态 |
| --- | --- | --- |
| R1 尖刺 Activity | `app/src/debug/java/com/irm/irm/spike/SpikeActivity.kt` + `app/src/debug/AndroidManifest.xml`（`exported=true`）+ `app/src/debug/res/values/ids.xml` | 编译通过 |
| R2 装饰 instrument | `ExpectedWords.kt` / `IrmWordStyle.kt` / `Irm005Instrument.kt` / `Irm005Words.kt` / `Irm005ProbeState.kt` | 编译通过 + 统计口径有本机测试锁死 |
| R3 JS bridge 批量上报 | `Irm005VisibilityBridge.kt` / `Irm005VisibilityPayload.kt` / `app/src/debug/assets/irm005/irm005-visibility.js` | **真机验证通过**：A2 每资源 1 批、批内条数=该页词数 |
| 打开出版物 | `SpikePublication.kt`（AssetRetriever → DefaultPublicationParser → PublicationOpener） | **真机验证通过**：4 本语料全部正常打开 |
| 统计防放水 | `Irm005ProbeState.kt` + `app/src/test/.../Irm005AccountingTest.kt` | 13/13 PASS |

## 二、Readium 3.0.0 的事实（**反编译确认**，不是照文档猜的）

所有签名都来自 `~/.gradle/caches/modules-2/files-2.1/` 下的 `readium-{shared,streamer,navigator}-3.0.0.aar`，
用 `unzip classes.jar` + `javap -c -p` 逐个核对过。

### 打开链路

```kotlin
val httpClient = DefaultHttpClient()                       // 无参构造可用
val assetRetriever = AssetRetriever(contentResolver, httpClient)
val parser = DefaultPublicationParser(context, httpClient, assetRetriever, pdfFactory = null)
val opener = PublicationOpener(parser)
val publication = opener.open(asset, credentials = null, allowUserInteraction = false).getOrThrow()
```

### 装饰的关键约束

1. `Decoration.Style` 是 **Parcelable 接口**，必须自写三件套 → 所以有 `IrmWordStyle`。
2. `Decoration.Style` 的实现类决定模板：装饰注入时是 `templates[decoration.style::class]` 查出来的，
   用官方的 `Highlight`/`Underline` 会套上可见样式 → 违反 A4。
3. 装饰模板所在包是 **`org.readium.r2.navigator.html`**，不是 `...navigator.decoration`。
   `HtmlDecorationTemplate(layout, width, element: (Decoration) -> String, stylesheet)`。
4. `HtmlDecorationTemplates` 与 `EpubNavigatorFragment.Configuration` 的**主构造都是 private**，
   唯一入口是伴生对象的 `invoke { }`（和 `Json { }` 一个道理）：

   ```kotlin
   HtmlDecorationTemplates { set(IrmWordStyle::class, template) }
   EpubNavigatorFragment.Configuration { decorationTemplates = ...; registerJavascriptInterface(name) { link -> bridge } }
   ```
5. Readium 内部占用的 JS interface 名是 **`Android`**（`readium-reflowable.js` 里调 `Android.onDecorationActivated`）。
   我们的 bridge 因此取名 **`IRM005`**，绝不能叫 `Android`。
6. 装饰 DOM 结构：Readium 在 `body` 上挂一个 `#r2-decoration-N` 容器，每个装饰是
   **绝对定位**的 `div`（`pointer-events:none`）包着我们的 `<span data-irm-id>`。
   点击判定是 document 级 click 里**按坐标对所有装饰 rect 做命中测试**（不是 DOM target）。
   ⇒ 这是"透明模板不影响排版、但仍然能收到点击"的结构性依据，也是 A4 敢用空样式表的理由。
7. `EpubNavigatorFragment.go(Link, Boolean): Boolean` 是**非 suspend**，
   `applyDecorations(...) / evaluateJavascript(...)` 是 suspend。
8. `EpubNavigatorFragment.Listener` 继承链上唯一**没有默认实现**的方法是
   `onExternalLinkActivated(AbsoluteUrl)`（其余在 `$DefaultImpls` 里有默认），必须显式实现。

## 三、防放水设计（给编排层复核用）

`Irm005ProbeState` 故意做成**纯 JVM**，不带 android 依赖，
这样编排层可以脱离设备用 unit test 独立复核统计口径（iron-rules 三.5）。已经锁死 5 条：

1. **`expectedToFail == true`（crossBlockFalseMatch ×4）不入 tap 准确率分母**；判据取反，定位到 = 缺陷。
2. **`expectedToFail == true` 但所在 href 从未被探测** → 单独列 `expectedFailuresNotProbed`，
   **不算"正确拒绝"**。否则"没跑到那一章"会被自动记成 4/4 通过。
3. **`expectedToFail == false` 但没被探测** → 单独列 `notProbed` 并点名 id，
   既不进分子也不进分母。少测几个绝不能提高准确率。
4. **没有登记意图的点击不计入 A1 分母**（`intendedId == null` 单独计数）。
5. **0 次点击返回 `null` 而不是 100%**；0 个被探测词同理返回 `null`。

本机 `Irm005AccountingTest` 12 条全绿，关键打印（真实输出，非构造）：

```
baseline total=64 denominator=64 expectedFailures=0
baseline per-book={epub2-reflowable=20, epub3-reflowable=34, complex-markup=10}
synthetic total=36 denominator=32 expectedFailures=[s033, s034, s035, s036]
corpus sha256=3ea6c7ab…a0c5a  ==  debug asset sha256（副本无漂移）
tap accuracy = totalTaps=10 tapsWithKnownIntent=8 exactMatches=7 mismatches=[s199->s200]   -> 0.875
partial locate report: located=3 missed=2 probedTotal=5 notProbed=3 expectedFailuresNotProbed=2 rate=0.6
degenerate batching: batchCount=3 batchSizes=[1,1,1] maxBatchSize=1
```

## 四、怎么用

```bash
# 默认：epub2-reflowable.epub + irm005/expected-words.json，自动跑 probe
adb shell am start -n com.irm.irm.debug/com.irm.irm.spike.SpikeActivity

# 切到高风险合成语料（含 4 条 expectedToFail 越界探针）
adb shell am start -n com.irm.irm.debug/com.irm.irm.spike.SpikeActivity \
  -a android.intent.action.MAIN \
  --es com.irm.irm.spike.EPUB_ASSET high-risk.epub \
  --es com.irm.irm.spike.TRUTH_ASSET expected-words-synthetic.json \
  --es com.irm.irm.spike.TARGET_BOOK_ID high-risk
```

观测面在 `SpikeRuntime`（同进程，插桩测试直接读）：
`probe.locateReport(table)` / `probe.tapAccuracy()` / `probe.batchReport()` / `timeline()` / `tail()`。

UI 根节点带 `Modifier.testTag("irm-spike-root")`。

## 五、已知坑（本轮踩过）

- **Kotlin 块注释可嵌套**：注释正文里出现 `/*` 字面量（例如 `corpus/星号.json`、或写"`/*` 字面量"）
  会把后面的代码整段吞成注释，编译器只报一句 `Unclosed comment`，定位极难。已加扫描脚本检查。
- Gradle Test task 的工作目录是**模块目录** `E:\IRM\app`，不是仓库根；测试里读仓库内文件不能写死 `../`。
- `--tests "*spike*"` 在这套 bash 里会被 glob 展开成 `spikes`，导致 "No tests found"；
  老老实实写全类名 `--tests "com.irm.irm.spike.Irm005AccountingTest"`。

## 六、A1~A8 的实测结果（2026-09-14，已跑完）

| 项 | 结果 |
|---|---|
| A1 tap 映射（基线 N=64） | **64/64 = 100.00%** ✅ |
| A1 tap 映射（合成 N=32） | **30/32 = 93.75%** ❌（仅 softHyphen 2/4） |
| A1 越界控制组 | **4/4 被误匹配** ❌ |
| A2 批量可见 | 每资源 1 批，批内条数 = 该页词数 ✅ |
| A3 重排后重定位 | locator 四项完全不变，locatedCount 10→10 ✅（证据偏弱） |
| A4 真排版前后对比 | 度量逐项相等，仅 decorationCount 递增 ✅ |
| A5 链接 | ⚠️ 无有效证据（`onJumpToLocator 2→2`、`onTap 0→0`），需重测 |
| A6 文本选择 | selection 非空 ✅ |
| A7 性能 | per-word 0.55~1.45ms；50 词 19~36ms；**内存增量未测** ⚠️ |
| A8 两次重复一致 | 计数类指标 **0 项不一致** ✅ |

逐项细节、两个失败项的机制、判定的两种读法、以及给 IRM-014 的 7 条硬约束，
见 `docs/spikes/IRM-005.md` 第 8 节。

---

## 七、R4：A1~A8 真机自动化（**已在真机验证**）

### 落点

| 子任务 | 落点 | 状态 |
| --- | --- | --- |
| 点击注入 | `app/src/androidTest/.../Irm005AcceptanceTest.kt` | **真机跑通**（两轮，13 用例全绿） |
| 设备侧操作面 | `app/src/debug/.../Irm005Acceptance.kt` | 真机跑通 |
| A1/A2 统计口径 | `app/src/debug/.../Irm005TapTally.kt`（纯 JVM）+ `app/src/test/.../Irm005TapTallyTest.kt` | 8/8 PASS |
| 真值表硬失败防线 | `app/src/debug/.../Irm005TruthPins.kt`（钉子）+ SpikeActivity 启动校验 + `Irm005AccountingTest#truthPins_matchCorpusAndHardFailOnDrift` | 本机 PASS + 真机每轮都校验通过 |
| JS 坐标/链接探针 | `app/src/debug/assets/irm005/irm005-visibility.js`（`startClickLog` / `readClickLog` / `viewport` / `linkRects`） | 真机跑通（标定实测 scale=2.25 / offset=(1.0,61.4)） |

### 点击注入为什么用 UiAutomation 而不是 uiautomator / performTouchInput

- **不需要新依赖**：`instrumentation.uiAutomation.injectInputEvent` 是 instrumentation 自带能力（API 18+），
  **没有要求编排层加 `androidx.test.uiautomator`**，构建文件一行未动。
- **是真事件**：注入的是真实 touch，WebView 照常派发 `click`，走的就是 A1 要测的
  "真实坐标 -> Readium 回传哪个 decoration id" 这条链路。
- **不用 Compose `performTouchInput`**：Readium 的内容在 WebView 里，不经过 Compose 语义树与命中测试，
  拿不到这条链路。

### 坐标标定：实测反推，不靠 devicePixelRatio 猜

1. 反编译 `readium-reflowable.js` 确认：命中测试用的是 **`event.clientX/clientY`**（CSS px、相对视口），
   对 `clickableElements`（装饰容器的子元素）的 `getBoundingClientRect()` 做点内判定。
2. 页面里装**捕获阶段** click 记录器（Readium 的处理器在冒泡阶段，捕获阶段必然先看到）。
3. 点两个已知屏幕点，读回 Readium 看到的 CSS 坐标 → 两点解出 `screen = css * scale + offset`。
   先验猜测（`webView.width / cssViewportWidth`）只用来决定"点在哪"，不参与最终映射。
4. 逐词点击时持续比对"打算点的 CSS 中心"与"实际观测到的 CSS 点"，把残差打进日志。

### A1 口径（[Irm005TapTally]，纯 JVM，8 条单测锁死）

- 分母 = `EXACT + MISMATCH + NO_EVENT`；`NO_EVENT`（点击确实注入了、但 Readium 没回传 decoration）
  **在分母里**，否则漏报会被洗成高分。
- `NOT_PROBED`（没定位到 / 视口外 / 注入失败 / 没产生 click 事件）**既不进分子也不进分母**，单独点名。
- `expectedToFail` 判据取反，且不进主分母；未施测的越界探针单列，不算"正确拒绝"。
- 重复登记只认第一次；分母为 0 返回 `null`，绝不返回 100%。

### 怎么跑（设备在线后）

```bash
export PATH="/usr/bin:/bin:$PATH"        # 本机 bash 的 PATH 是坏的，不补会缺 dirname/coreutils
export JAVA_HOME='D:\dev\jdk17'
export ANDROID_HOME='D:\dev\Android\Sdk'
export ANDROID_SERIAL=2dc04571
bash E:/IRM/scripts/run-instrumented-tests.sh
# 报告在 logcat（脚本自己也会抓）：tag = IRM005-R4
"D:/dev/Android/Sdk/platform-tools/adb.exe" logcat -d -s IRM005-R4:V "*:S"

# 只跑验收用例（脚本默认跑 androidTest 全部 13 个；想只跑 5 个验收就用这条）
adb shell am instrument -w -r -e class com.irm.irm.spike.Irm005AcceptanceTest \
  com.irm.irm.debug.test/androidx.test.runner.AndroidJUnitRunner
```

> `am instrument` 的墙钟上限默认 **900s**（可用 `TIMEOUT_SECS=…` 覆盖）。
> 别再用 300 —— IRM-005 的矩阵实测要 145s，加上前序 8 个存量用例会贴边。

跑完把 pad 息屏：`adb shell svc power stayon false` + `adb shell input keyevent 223`。

### 已修掉的"会假装失败/假装通过"的坑

- `goTo` 在**首资源**上常常不触发 `onPageLoaded`（navigator 建好时已在该页）→ 会整章被误记 `GO_TIMEOUT`。
  已加兜底：`currentLocator.href` 已匹配即视为到位。
- A3 若未先上装饰，"重排后还在不在"无从谈起 → 已改成先 apply 再改字号。
- **`addDecorationListener` / `supportsDecorationStyle` 必须在 fragment attach 之后调**
  （它们是 `by viewModels` 转发，detached 时必抛 `Can't access ViewModels from detached fragment`）。
- **attach fragment 不能指望 Compose 的 `AndroidView.update` 回调** → 已改为主动轮询驱动。
- **`SpikeRuntime.log` 只写内存**，设备上失败会只剩一句 `err=null` → 失败路径已加 `dumpTimeline()`。
- **脚本侧的三个假信号**（都已在 `scripts/run-instrumented-tests.sh` 修掉）：
  POSIX 路径喂给 Windows 原生 `adb.exe` 会**静默不装**；`gradlew` 退出码不检查会**拿陈旧 APK 跑测试**；
  `INSTRUMENTATION_CODE: -1` **不是成功标志**（用例全挂它也是 -1），必须看 `OK (` / `FAILURES!!!`。
