# IRM 复盘与教训台账

> 每完成一个 Phase 或一轮并行波次，由编排层追加一条。**只记"踩了什么坑 / 根因 / 下轮怎么避免"**，不记流水账。
> 目的：让下一个 Agent 不用重踩同一个坑。

---

## 2026-09-07 — 中文工程路径导致测试全挂

- **坑**：在 `E:\lzq的文件\IRM` 下，Gradle 测试 worker 报 `ClassNotFoundException`，7 个测试类全挂；主源码编译却正常。
- **根因**：工程路径含中文，Gradle 把测试 worker 的 classpath 转成 `file:///E:/lzq%E7%9A%84%E6%96%87%E4%BB%B6/...`，Java 加载不到类。`android.overridePathCheck=true` 只能绕过 AGP 的路径拒绝，**不解决该问题**。
- **避免**：工程必须放纯 ASCII 路径。已迁至 `E:\IRM`。

## 2026-09-07 — GRADLE_USER_HOME 指向 D 盘反复"拒绝访问"

- **坑**：Gradle 在 `D:\dev\gradle-home` 下写 `.tmp` 与 `build-cache-1` 的新文件时报"拒绝访问"，换回 C 盘默认目录后正常。
- **根因**：新建文件被拒，疑似实时防护/权限，非磁盘空间问题（D 盘 160G 可用）。
- **避免**：不设 `GRADLE_USER_HOME`，用默认 `C:\Users\Administrator\.gradle`。

## 2026-09-07 — 凭印象猜 API / 图标名会返工

- **坑**：假设 `Icons.Filled.Bookmark` 存在，编译直接失败。
- **根因**：material-icons-core 只有 49 个图标，没有"书"类。
- **避免**：不确定就先探针核实（列 aar 内容 / 查 registry），不猜。已引入 `material-icons-extended`。

## 2026-09-10 — 工程多副本导致验证无效

- **坑**：`E:\lzq的文件\IRM` 与 `E:\IRM_ascii` 源码完全一致，但工作区那份的 build 产物是从 ascii 拷贝的，lint 报告里写着 `E:\IRM_ascii`——**工作区的测试其实从未真正跑过**。
- **根因**：为绕过中文路径复制了工程，之后两边并行存在且未收敛。
- **避免**：单一真源。已合并到 `E:\IRM` 并删除其余副本；跨目录验证后不要拷回 build 产物。

## 2026-09-12 — "测试全绿"不等于"验收达标"：语料自指陷阱

- **坑**：子 Agent 报告 IRM-011 词形还原 `precision = 1.0 / recall = 1.0`（1393/1393），测试全绿。看起来完美达标。
- **根因**：核验语料构成——49.7% 是 `w==l` 原形（任何实现都对）、23.3% 直接命中 lemmatizer **自己的** `irregular_en.json`、20% 依赖自己的 `base_en.txt`，**仅 7% 需真实规则推理**。拿自己的查表结果当 gold，是自证预言。另有 58 条重复，且无一条难例（歧义词 `saw`、派生词 `unhappiness`、词表外词、专有名词、连字符）。recall 定义也偏弱：gold 出现在候选**任意位置**即算命中，保守还原器返回多候选时必然虚高。
- **避免**：
  1. 评估语料**不得来自被测实现自己的资源表**，必须独立标注。
  2. 语料必须**包含反例与难例**——只放"必然正确"的样本，指标没有判别力。
  3. recall 若按"候选集合包含 gold"计算，必须同时报告**候选平均数量**，否则多候选会虚高。
  4. 子 Agent 报"全绿"时，编排层**必须独立核验统计口径**，不能只看 BUILD SUCCESSFUL。

## 2026-09-10 — AGP 默认 build-tools 版本不受控

- **坑**：AGP 8.7.3 默认去拉 `build-tools;34.0.0` 并触发许可检查，而本机装的是 35.0.0。
- **避免**：在 `libs.versions.toml` 显式锁 `buildTools` 并在 app 模块 `buildToolsVersion` 引用，不让 AGP 猜。

## 2026-09-13 — MIUI 拦截 instrumentation 启动 Activity，插桩测试永久挂起

- **坑**：真机（小米平板5 / M2105K81AC / Android 13 / MIUI）上跑 `connectedDebugAndroidTest`，凡涉及 Activity 的测试**永久卡死**：`AppSmokeTest`、`createComposeRule()`、连只有 `ActivityScenario.launch()` 的诊断用例也不返回。极易误判为"Compose 测试同步问题""动画未结束""Espresso 兼容性"。
- **根因**：MIUI 的 **`MIUIOP(10021)`（后台弹出界面）** 权限默认 `ignore`，系统直接拒绝 instrumentation 进程（`tuid=10122`）发起的 Activity 启动。logcat 里的决定性证据：
  ```
  ActivityTaskManager: START u0 { ... cmp=com.irm.irm.debug/com.irm.irm.MainActivity }
                       from uid 10234 ... callingPackage com.irm.irm.debug
  ActivityStarterImpl: MIUILOG- Permission Denied Activity : ... uid : 10234 tuid : 10122
  ```
  `am start`（uid 2000/shell）走的是另一条路径所以放行——这正是"手动能启动、测试却卡死"的原因。
- **排除过程（可复用）**：用**日志插桩法**逐层二分，无 root 也能定位。
  1. 纯 JVM 断言（无 UI）→ **0.006s 通过** ⇒ Instrumentation 通道正常。
  2. `ActivityScenario.launch()` → 卡死 ⇒ 问题在 Activity 启动，与 Compose/Espresso 无关。
  3. 在 `@get:Rule` 前后打日志 → 连 `STAGE_1` 都没输出 ⇒ 卡在 **Rule 初始化**，即 Activity 启动阶段。
  4. `dumpsys activity activities | grep topResumedActivity` → 测试卡住时顶层仍是桌面 ⇒ 测试 Activity **从未被创建**。
- **修复**：
  ```bash
  adb shell appops set <pkg> 10021 allow
  ```
  设置后同一用例 **OK (1 test) / Time: 45.84s** 通过。
- **另需一并处理的两个设备侧配置**（否则换机/重装后会复发）：
  - `animator_duration_scale` 在部分 MIUI 上为 `null`，需 `settings put global animator_duration_scale 1.0`（并在 app 模块开启 `testOptions { animationsDisabled = true }`）。
  - 屏幕休眠会让测试永久挂起，UTP 的 `am_instrument_timeout` 默认是**一年**，不会自行失败 —— 跑测试前必须 `svc power stayon true` + `input keyevent 224`。**给测试命令加超时是强制动作**，否则无人值守时会静默挂死。
- **避免**：MIUI 真机做插桩测试前，固定执行设备预置脚本（见 `scripts/`）。看到"测试不返回"先查 `appops get <pkg> | grep 10021`，不要先怀疑测试代码。

---

## 2026-09-14 — 「拒绝访问」不只发生在 D 盘，C 盘默认缓存目录同样会中招

- **坑**：接入 Readium 后，`checkDebugAarMetadata` 与 `checkDebugDuplicateClasses` 反复失败，报
  `C:/Users/Administrator/.gradle/.tmp/gradle_download*.bin (拒绝访问。)` 和
  `...\caches\build-cache-1\*.part (拒绝访问。)`。
- **不是网络问题**：同一时刻 curl 三个源（dl.google.com / repo1.maven.org / plugins.gradle.org）全部 200，
  且绝大多数构件都下载成功了，只有零星几次写临时文件被拒。用 bash `touch` 测同目录 → 可写。
- **根因**：与 2026-09-07 那条**同因**（本机对新文件的实时防护/权限拦截），但**换到 C 盘默认目录并不能根治** ——
  这修正了 09-07 记录的"换回 C 盘就正常"的结论。表现是**间歇性**的。
- **避免**：
  1. **关闭构建缓存**：`gradle.properties` 设 `org.gradle.caching=false`。缓存只是加速手段，关了不影响正确性。
     `build-cache-1\*.part` 的失败由此消失。
  2. 依赖下载类失败（`.tmp\*bin`）**先重试一次**，大概率自愈；不要一看到就改依赖排除。
  3. 任何构建/测试命令**显式加超时**，避免无人值守时静默挂死。

## 2026-09-14 — Readium 3.0.0 接入的三个硬要求（照老教程写必返工）

- **坑 1**：`org.readium.r2.streamer.Streamer` 与 `org.readium.r2.shared.publication.asset.FileAsset`
  在 3.0.0 里是 `@Deprecated(level = DeprecationLevel.ERROR)` —— **是 ERROR 级，不是警告级**，用了直接编译失败。
- **正确入口**：`AssetRetriever(contentResolver, httpClient)` → `retrieve(file)`；
  `DefaultPublicationParser(context, httpClient, assetRetriever, pdfFactory)`；`PublicationOpener(parser).open(asset, ...)`。
- **坑 2**：Readium 3.0.0 的 AAR 元数据**强制要求 core library desugaring**，
  否则 `checkDebugAarMetadata` 报 "requires core library desugaring to be enabled"。
  → `compileOptions { isCoreLibraryDesugaringEnabled = true }` + `coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")`。
- **坑 3**：`HtmlDecorationTemplates` 与 `EpubNavigatorFragment.Configuration` 的**主构造器是 private**，
  只能走伴生 `invoke { }`；且装饰模板是按 `decoration.style::class` 查表的，
  所以**要自定义一个 Parcelable 的 `Decoration.Style` 子类型**，现成的只有 `Highlight` / `Underline`。
- **不要 fork Readium**：`registerJavascriptInterface(name) { link -> Any? }` + 自定义 `HtmlDecorationTemplate`
  已足够做"只 instrument 指定词"。且 `WebViewServer` 用 `WebViewAssetLoader` 走虚拟 `https://readium/` 源，
  **不开 socket、不需要 INTERNET 权限**（保住规格的隐私红线）。
- **避免**：涉及第三方库的 API，**先下载 sources jar 逐行读**，不要凭文档记忆或网上教程写。本轮靠这招提前避掉了 3 个编译期死路。

## 2026-09-14 — 子 Agent 被限流中断时，落盘代码是"未验证"状态，必须独立复核

- **坑**：reader-agent 做 R4 时被 429 限流打断，**没有返回报告**，但代码已写入磁盘（跑了约 35 分钟）。
  如果直接相信"文件在 = 活干完了"，就可能把未编译的代码当成可用成果。
- **避免**：拿到落盘产物后，编排层**必须独立重跑编译 + 测试**，再据实判断。
  本轮复核结论：`:app:assembleDebug` + `:app:testDebugUnitTest` + `:app:assembleDebugAndroidTest` 全绿，
  24 个单测 0 失败 —— 代码确实处于可用状态，但**「能编译」不等于「验收通过」**：
  A1~A8 的验收数字一个都没有，因为设备离线、插桩测试根本没跑。
