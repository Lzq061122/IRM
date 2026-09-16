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

## 2026-09-14 — IRM-005 真机矩阵首次跑通：6 个"让结果说谎"的坑

首轮插桩测试**连跑三次才出数**，前两次的失败全与业务代码无关，全在工具链层。

### A. 脚本层三个假信号（都会让"没跑成"看起来像"跑了/通过了"）

- **坑 A1：POSIX 路径喂给 Windows 原生 `adb.exe` → 静默不装。**
  `adb install -r -t /e/IRM/app/build/outputs/.../app-debug.apk` 只打印
  `Performing Streamed Install`，**既不报 Success 也不报错，APK 根本没装**。
  后续 `am instrument` 必然失败，但报错信息指向测试而非安装。
  → 必须 `cygpath -w`（或手写盘符）转成 `E:/IRM/...` 再喂给 adb。**装完要检查输出里有没有 `Success`。**
- **坑 A2：不检查 `gradlew` 退出码 → 拿陈旧 APK 跑测试。**
  编译失败时旧 APK 还在，脚本会照装照跑，得出的结论属于**上一版代码**——比不跑更危险。
  → `GRADLE_RC=$?`，非 0 直接终止；并把 APK 的 mtime/size 打进日志留痕。
- **坑 A3：`INSTRUMENTATION_CODE: -1` 不是成功标志。**
  只要 instrumentation 正常跑完（**哪怕用例全 FAIL**）它就是 `-1`。
  旧脚本靠它判成功，把 `Tests run: 13, Failures: 5` 报成了"结果: 通过"。
  → 只看 `am instrument` 自己的结论行：`OK (N tests)` 才是成功，`FAILURES!!!` 是失败；
  再加超时退出码 `124` 单判。三者都不匹配时报"无法判定"，**不许当通过**。

### B. 测试宿主层两个真 bug（业务代码问题，但都会伪装成"静默超时"）

- **坑 B1：`EpubNavigatorFragment.addDecorationListener()` 看着是 Fragment API，其实是 ViewModel API。**
  源码实证（3.0.0 sources jar）：`EpubNavigatorFragment.kt:302` 是
  `private val viewModel: EpubNavigatorViewModel by viewModels { … }`，
  而 `:754 addDecorationListener()` / `:751 supportsDecorationStyle()` 都只是转发到它。
  fragment **未 attach** 时调用必抛
  `IllegalStateException: Can't access ViewModels from detached fragment` → 5 个验收用例全灭。
  → 注册监听必须在 `commitNow` 返回**之后**。原先"先装监听再 add fragment 以免漏事件"的想法是错的：
  `applyDecorations` 只会在 attach 之后发起，attach 后再注册不会漏。
- **坑 B2：把"attach fragment"寄托在 Compose 的 `AndroidView.update` 回调上 → 静默超时。**
  表现是 `booted=true navigatorReady=false`（每用例 20s 超时，5 个用例共烧掉 105s），
  `lastError` 还是 `null`——因为 attach 压根没被调用过，也谈不上报错。
  → 改为 boot 之后**主动轮询驱动挂载**（`startAttachDriver`），并在自己的超时里
  `fail()` 出具体原因（容器是否进视图树 / commitNow 是否抛异常 / 监听是否注册上）。
  驱动超时必须**小于**测试侧等待超时，否则测试先超时、原因来不及写进 `lastError`。

### C. 可观测性缺口（这次排查最难的地方）

- **坑 C1：`SpikeRuntime.log` 只写内存时间线，不进 logcat。**
  设备上失败时只剩一句 `boot ok=false err=null`，完全推不出卡在哪——光看 boot 结果猜了两轮。
  → 失败路径一律先把 `timeline()` 倒进 logcat（`dumpTimeline()`）再断言。
  **原则：进程内的日志，如果不落 logcat，就等于设备上没有日志。**

### D. 方法论回收

- 三个坑（A1/A3/B1）都是"工具说成功、实际没成功"或"工具说失败、其实没跑"，属于**同一类**：
  **验收链路上每一个"信号"都要问一句"它凭什么这么报"**。详见
  `reusable-knowledge.md` 4.3「冒烟链路上的信号必须可归因」。
- B1 再次验证 `AGENTS.md` 的规则：**第三方库 API 先下 sources jar 逐行读**。
  这次是 `readium-navigator-3.0.0-sources.jar`，一读就定位，没读就在瞎猜。

## 2026-09-14 — 裸 `gradlew test` 在 `:app` 必炸：单测引用了 debug source set

**现象**（对外汇报轮顺手跑全量门禁时撞上）：

```
> Task :app:compileReleaseUnitTestKotlin FAILED
e: Irm005TapTallyTest.kt: Unresolved reference 'ExpectedWord'
e: Irm005TapTallyTest.kt: Unresolved reference 'Irm005TapTally'
Execution failed for task ':app:compileReleaseUnitTestKotlin'.
```

**根因**：`app/src/test/` 下的 `Irm005AccountingTest` / `Irm005TapTallyTest` 引用了
`app/src/debug/java/com/irm/irm/spike/ExpectedWords.kt`（`ExpectedWord`）与 `Irm005TapTally.kt`。
AGP 的 **debug** unit-test source set 会带上 `src/debug` 的产物，**release** 不会
→ release 变体在**编译期**就找不到符号（不是测试失败，是编译失败）。

**为什么一直没暴露**：门禁命令始终是 `:app:testDebugUnitTest`（只编 debug 变体），
`HANDOFF.md` / `AGENT_CONTEXT.md` 里从未出现过裸 `test` / `check`。

**规则（写下来别再踩）**：
1. **debug-only 代码（尖刺、调试工具）的伴随单测必须放 `src/testDebug/`**，不能放 `src/test/`。
2. 说"单测全绿"之前先问：**跑的是哪个 variant**。`:app:testDebugUnitTest` 绿 ≠ `test` 绿。
3. 门禁命令**显式写全四个模块的 test 任务**，不要用聚合任务 `test` / `check`——它们在 `:app` 上必失败，
   会给出与业务代码无关的假警报。
4. 反过来说：**看到"构建失败"先分清楚是编译失败还是测试失败**——本例业务代码完全没问题。

## 2026-09-14 — 本机的"送回收站"是坏的：连自己刚建的临时文件都删不掉

想清掉几条自己刚写下的临时输出（`gitlog*.txt` / `gitstatus*.txt`），`Remove-Item -Force` 全部失败：

```
[safe-delete][SAFE_DELETE_FAIL_CLOSED] {"reason":"trash-failed",
 "detail":"Error during a `trash` operation: Unknown { description: \"Some operations were aborted\" }"}
```

- 宿主的删除走**回收站（safe-delete）**，而本机回收站 API 本身不稳
  —— 与 09-14 那次 `SHFileOperationW` 返回 120 同源（删了 99.96% 却报失败）。
- 注意 `-ErrorAction SilentlyContinue` 会让它**静默不删且返回 0**：**"命令成功"不等于"文件没了"**，
  要复查路径是否存在（这条与旧副本删除的教训同构）。
- **不要为了删自己建的临时文件去绕安全机制**（`rm`、永久删除 API）。
  结论：**能不落地临时文件就不落地**；必须落地时，用完告知用户手动清理。

## 复查两次的元教训：文档里的"状态计数"是最容易腐烂的东西

同一天内，`HANDOFF.md` 第 1 节与 `AGENT_CONTEXT.md` 同时停在"IRM-005 进行中 / 45 个单测 / 8 个插桩"，
而真实状态是"005 已结案 / 80 个单测 / 13 个插桩"。两份文件都**自己声明了"以 registry 为唯一权威"**，
却仍保留了旧数字——**声明免责不解决问题，过期数字照样会被下一个人当真**。

→ 凡在文档里写状态计数（DONE 几个、几个单测），**要么让它可被覆盖，要么同步时把全文搜一遍数字**，
不要只改标题下面那一段。

## 2026-09-15 — 真机不可得时的第三条路：AVD 可用于「规格没点名必须真机」的派单

- **坑**：设备（小米平板5 / `2dc04571`）在 Windows **物理层完全不枚举** —— PnP 的
  `AndroidUsbDeviceClass`（`{eec5ad98-…}`）与 `WPD`（`{6ac27878-…}`）`pnputil /enum-devices /connected`
  均为"在系统上找不到任何设备"，USB 列表里也没有 `VID_18D1`(Google) / `VID_2717`(小米)。
  无线调试能配对但休眠即掉线，一轮 1800s 的真机门禁跑到约 28 分钟失败。**"真机"整条路被卡死。**
- **被忽略的前提**：`iron-rules.md` 第四节点名必须真机的只有 **IRM-001 验收 / IRM-005 go-no-go /
  IRM-025 性能验收**。**IRM-006 不在其列**。此前"AVD 不可用"的结论（`system-images\android-34\…\x86_64\`
  只剩 `.installer` 空壳）只是**没下载过**，不是**不能用**。
- **本机可行性实测**：`emulator` 包与 qemu 二进制已装；`platforms/android-35` + `build-tools 35.0.0` 齐全；
  `emulator-check accel` 报 **`WHPX(10.0.26200) is installed and usable`**。
  ⚠️ 两个**误导信号**：`Get-WindowsOptionalFeature` 显示 `Microsoft-Hyper-V-All=Disabled`、
  `HypervisorPlatform=Disabled`，`Win32_Processor.VirtualizationFirmwareEnabled=False`——
  **都以 emulator-check 为准**（`HypervisorPresent=True` 才是真的）。磁盘 C 113G / D 151G 可用。
- **修复**：`sdkmanager --install "system-images;android-35;google_apis;x86_64"`（约 1.5GB）。
  额外好处：模拟器上没有 MIUI 的 `MIUIOP(10021)` 后台启动拦截，
  `device-guide.md` 那一整套插桩前置（appops / 屏幕常亮 / 动画缩放）**全部不需要**。
- **避免**：说"这个必须真机"之前，先去规格里确认这条约束**真的写在那个派单上**；
  区分"物理上不可能"与"只是还没做过"——后者往往只差一次下载。
  > 口径提醒：用 AVD 顶替真机属于**验收口径变更**，须在提交信息与 registry 里写明依据与适用范围，
  > 不能悄悄把派单书的"真机"改成"跑过就行"。

## 2026-09-15 — 复核子 agent 产出：先分清「它写的」和「它只是复用的」

- **坑**：HANDOFF v3.5 要接手人"重点核对子 agent 对事件类型、`dedupeKey` 构成自行拍板的假设"。
  实际一查：这两个**都不是子 agent 写的** —— 事件类型取自规格 L 第 311 行，
  `dedupeKey` 由 IRM-002 基线既有的 `IrmDedupeKeys`（`Hashes.kt`，ADR-0005 禁止调用方拼字符串）集中定义；
  `git log -- <文件>` 显示 `Events.kt` / `EventRecorder.kt` / `LearningEventContractTest.kt`
  早在 `e7eb6e1`（治理基线）就已提交。子 agent 真正新增的只有 `LearningEventFactory` + data 层 4 个文件。
- **教训**：复核落盘产出前，先 `git log -- <路径>` / `git status --porcelain` 分清**新建**与**复用**。
  把既有基线的既有设计当成"它拍的板"去审，会审错对象，还会把已存在的 ADR 误判成缺失决策。
- **顺带查出的真缺口**：规格 IRM-015 的 Tests 要求 **concurrency / rollback**，
  而新增的 `RoomEventRecorderTest` 用的是 **Fake 存储** —— 它只能证明**编排语义**，
  证明不了**存储契约**（`dedupe_key` 唯一索引 ABORT、事务回滚）。
  真实 Room 层目前无任何自动化覆盖，需 androidTest。**Fake 测试绿 ≠ 存储层绿。**
- 另：`HANDOFF` 里"87 个 JVM 单测"与实际不符 —— 本次按 XML 逐类汇总为
  debug 103 + release 22。文档计数腐烂这条又中了一次。

## 2026-09-15 — 派单转 DONE 未级联下游，产生「僵尸 BLOCKED」

- **坑**：`registry.json` 里 IRM-007 / IRM-009 / IRM-012 长期停在 `BLOCKED`，`blockingReason` 写的是
  「依赖 IRM-006」/「依赖 IRM-004/005/006」/「依赖 IRM-011」—— 但**这些依赖当时已全部 `DONE`**。
  三条状态与实际依赖关系脱节，并把下游 IRM-013 → IRM-014 / IRM-016 整条链连带锁死。
- **根因**：不是"谁写错了状态"，而是**状态推进时缺了级联步骤**。
  `git diff` 显示 `IRM-006` / `IRM-015` 由 `IN_PROGRESS` 改为 `DONE` 的那一次改动里，
  **只改了自己两条，没有扫描下游**。于是它们从"合法的 BLOCKED"瞬间变成"僵尸 BLOCKED"。
  （IRM-012 的依赖 003/011 更早就是 `DONE`，属更早遗留的同一类缺口。）
- **教训 1**：**转 `DONE` 是一个"广播事件"，不是一个"本地事件"。**
  改完自己那一条后，必须扫描所有 `dependsOn` 包含它的派单，把因此解锁的一并流转。
  已写入 `WORKFLOW.md` §一作为强制条款。
- **教训 2**：**读 registry 判断"能否开工"前，要先反向前置核对 `blockingReason` 是否仍然成立。**
  但不能反向过头 —— `blockingReason` 是**设备 / 许可 / 外部裁决**类的（如 IRM-018 受阻于词典数据源许可），
  **不属状态滞留**，不得误判为僵尸条目。
- **教训 3（方法学）**：判定"谁改的文件"**必须用 `mtime`，不能只看 `git status`**。
  本次 `git status` 显示 `M registry.json`，险些把锅扣在一次只读核查上；
  实际 `mtime` 是 02:14，而该核查运行于 13:18，**相差 11 小时**。
  `git status` 只说明"文件与 HEAD 不一致"，不说明"是谁改的"。
- **顺带发现**：`workorders/registry.json` 与 `HANDOFF.md` 两个**权威文件**长期处于未提交状态
  （改动自 02:14 起）。**权威文件的"当前值"必须以工作树为准还是以 HEAD 为准，需要明确口径** ——
  否则并行 Agent 读到的可能是两种不同的"权威"。

## 2026-09-15 — 「兜底逻辑」把失败伪装成成功：href 失配时用 spineIndex 顶上，读成了另一章

- **坑**：`ReadiumChapterResourceReader.resolveLink` 初版写成"href 精确匹配 → 后缀匹配 → **按 spineIndex 取**"。
  插桩用例（故意传一个不存在的 href）断言 `FAILED_MISSING_RESOURCE`，实测返回 `OK` ——
  index 兜底取到了 spine 第 0 项，**读到了另一章的文本**。
- **危害等级高于崩溃**：它不报错、不返回 null，而是**静默把 A 章文本挂到 B 章的 chapterId 上**，
  污染的是词证据本身（且事后无法从数据看出错了）。
- **规则**：**身份匹配失败时不要拿"位置"兜底**。href 是稳定身份（ADR-0003），
  位置（spineIndex / 序号）只是结构序；二者冲突时**必须失败**，不能猜。
  同类反模式：`indexOf` 找不到时回 0、按序号取列表项当主键、URL 解析失败回退到"第一个"。
- **为什么测试才抓得到**：JVM 的 Fake reader 是按 href 精确给的，天然复现不了这个分支；
  **只有走真实 Readium 定位的插桩用例才能暴露** → 适配器里那一点点"胶水"也值得写设备测试。
- 另一个伴生决策：诊断里只记 `cause.javaClass.simpleName`，**不记 message** ——
  message 可能带容器路径/正文片段，而诊断是允许落库/导出的（规格 P）。

## 2026-09-15 — 安全闸会拦 `rm -rf build/test-results`（>50 文件），改用 `--rerun` 强制重跑

- **坑**：为了防"增量把全量门禁拼成假证据"，惯例是先 `rm -rf <module>/build/test-results` 再跑。
  本次一次删 73 个文件，被宿主的 safe-delete 拦下（`SAFE_DELETE_BULK_CONFIRM_REQUIRED`，阈值 50），
  Gradle 那一步根本没执行。
- **解法**：Gradle 7.6+ 的**内置任务选项 `--rerun`**（`gradlew :app:testDebugUnitTest --rerun`）
  只强制指定任务重跑，不碰文件、也不用 `--rerun-tasks`（那会把依赖链全部重跑，很慢）。
- **验证仍然照旧**：跑完逐类读 `build/test-results/**/TEST-*.xml` 的 **mtime**，
  确认全部落在同一次运行窗口内（本次 23:40:59–23:41:17），再谈"全绿"。

## 2026-09-15 — Gradle 增量把「全量门禁」变成拼接多个历史时刻的假证据

- **坑**：一次调用跑五个测试任务
  （`:core:domain:test :core:text-processing:test :test-fixtures:test :app:testDebugUnitTest :app:testReleaseUnitTest`），
  输出 `BUILD SUCCESSFUL in 29s`、退出码 0，看上去"全量绿"。实际是 `9 executed, 85 up-to-date` ——
  **只有 `:app:testReleaseUnitTest` 真跑了**，其余四个模块的测试被增量跳过，`TEST-*.xml` 全是旧文件。
- **反查方法（关键）**：判据**不是** `BUILD SUCCESSFUL`，也不是退出码，而是
  **逐类读 `build/test-results/**/TEST-*.xml` 的 mtime**。本次实测四个模块分别停在
  `01:02`（core:domain）/ `02:06`（app debug）/ `14:35`（core:text-processing）/ `09-12`（test-fixtures）——
  **四个不同时刻的结果被拼成了一份"同一时刻跑绿"的结论**。
- **解法**：跑前 `rm -rf <module>/build/test-results`（或加 `--rerun-tasks`），再跑，然后
  **用 mtime 校验全部落在同一次运行窗口内**。强制重跑后：`6 executed / 68 up-to-date`，
  142 用例 / 27 类 / 0 失败，全部 `14:53`。
- **伴生缺口**：`scripts/verify.ps1` 的四门禁**不含** `:core:text-processing:test` 与 `:test-fixtures:test`
  → 这 31 个用例（26 + 5）长期在"一键验证"覆盖之外。
  **"verify.ps1 全绿"≠"全工程绿"**，引用前先问一句"哪几个模块在门禁里"。
  > ✅ **该缺口已于 2026-09-15 补齐**：`verify.ps1` 现在依次跑六个任务
  > （domain / text-processing / test-fixtures / app debug / lint / assemble）。
  > ⚠️ **2026-09-16 教训（元级）**：文档同步时曾据本行旧文把"verify.ps1 覆盖不全"写进 HANDOFF/README，
  > 而缺口当时早已修复 —— **本日志是流水账、不带时效**，
  > 任何"某处有缺口/缺失"的结论都必须**打开现状文件核实**，不能只引教训。

## 2026-09-16 — 「能跑通 + 注释写得像样」的生成脚本，oracle 可能是空的

- **坑**：QA agent 遗留的 `make_vocab_fixtures.py` 自称是"fixture 生成器 + 期望 oracle"，
  文档串里把自己该实现的裁决（去重、行级拒绝、BOM、编码）一条条列得很专业。
  实测跑完，**16 个 fixture 的 `dup` 与 `rejected` 全部输出 0** ——
  包括文件名就叫 `duplicates.csv` 的那个（`dup=0`）。
  而手算期望是 `dup=2` / `rejected=2` / `rejected=3`。
  **一个 `rejected` 恒为 0 的 oracle 若被当成期望来源，会让所有拒绝类用例退化成永绿。**
- **判定方法**：不要看脚本"声明了什么"，要看它**对已知答案的样本输出什么**。
  拿 3 个手算过的 fixture 对拍（正例 + 反例 + 边界），反例全 0 即 oracle 未实现。
- **伴生风险**：它同时**覆盖了 3 个字节级 fixture 并覆写了手算的 `expectations.json`**，
  还新增 14 个命名与 README 完全不对应的文件（制造了第三套口径）。
- **解法**：**先备份 → 输出到隔离目录 → 对拍 → 再决定是否覆盖**，绝不原地跑。
  本次因先 `cp -r` 到 `/tmp/vocab-before` 才得以 `diff -rq` 验证 IDENTICAL 无损回滚。
- **裁决入档**：`docs/qa/IRM-012/arbitration.md` §A-003 —— 手写 fixture 为唯一真源，
  脚本移出 QA 独占区仅作留档。可复现性由**字节级 fixture + `.gitattributes`（`*.bin binary` / `*.csv -text`）+ git**保证，不依赖生成脚本。

## 2026-09-16 — 期望数据集内部自相矛盾时，是真缺陷不是笔误级别的小事

- **坑**：`testplan.md` 的 QA-008（P0）写「`bom.csv` 首条 lemma = `abandon`」，
  而真实 fixture 与 `expectations.json` 都是 **`kernel`**（`abandon` 是与 `basic.csv` 串了）。
- **后果**：这类"文档抄串了"的期望会让 P0 用例**永远跑不通**，或被误判为实现 bug，
  排查时大家会先去怀疑解析器，白白烧一轮上下文。
- **做法**：改任何一处口径时，**顺手把用例矩阵里的同一数字全量 grep 一遍**
  （本次就是借 A-001 行号修订才顺带撞见它）。期望数据集与测试计划必须**双向对拍**，不能只改一头。

## 2026-09-16 — 子 agent 派发 429：失败发生的位置决定有没有半成品

- **事实**：本轮派发 IRM-013 DEV agent 返回 **429（03:29 重置）**。
  与 2026-09-16 00:xx 那次不同——上次 agent **已启动并落盘后才失联**（DEV 写了 9 个文件、QA 写了脚本）；
  这次 `core/text-processing/.../match/` **根本没被创建**，即 429 发生在创建阶段，**无半成品污染**。
- **做法**：派发失败后**第一件事是探测有没有落盘**（`find ... -newermt "-10 minutes"` + `git status`），
  别急着抢写同一批文件，也别急着假设"它什么都没做"——**两种可能都存在，要用证据区分**。
- **对策**：派单书 + registry 先落盘再派发。这样即使 agent 创建失败，
  下轮凭 `docs/qa/IRM-013/dev-workorder.md` 可原样重派，不丢上下文。

## 2026-09-16 — 005 真机触摸已跑通，但装饰坐标不能独立证明正文词定位

- **审计事实**：A1 从被测装饰的 rect 选择触摸点，经 UiAutomation 真实输入后只比较回传 id。
  真值 pins 校验 JSON hash/条数，不验证实际正文字符 Range。若装饰先错位再回传自身 id，该判据仍可能成功；这是静态盲区推导，不是本轮设备复现。
- **历史证据复核**：两轮原始 per-book 行均为基线 64/64、合成 30/32，跨块反向控制 falseMatched=4/4；18 行计数比较零差异。
  重复性不能补足位置 oracle 的独立性，也不能把 93.75% 解释成已达到原合成 ≥98% 门槛。
- **下轮避免**：独立标定正文目标后施测，核具体 occurrence、歧义拒绝与重排对应；保留装饰中心测试作回调冒烟。
- **范围**：现有 spike 只写 debug 内存测量，未见真实学习事件污染；生产输入校验/生命周期已分配 014/016，不能把未实现生产前置误判为已发生事故。
- **审计记录**：`docs/qa/IRM-005/report.md`、`evidence-contract.md`、`evidence-validation.md`。本轮未运行构建或设备测试，未变更 registry。

## 2026-09-16 — 005 F01/F02 修复 + V01：判据换了，数字才动

- **做了什么**：按 GPT-6 审计只处理 F01（成功判据只认证装饰 ID）与 F02（门槛/计账口径），
  建了一套**独立正文 oracle**（离线从 EPUB 源 XHTML 推字符区间，钉 sha256；设备侧建 DOM `Range`，
  施测点取**目标字符字形中心**；再用 `caretRangeFromPoint` 独立确认），并在 AVD 上跑两轮 V01。
- **结果**：主分母 96/96 VERIFIED（含 softHyphen 4/4）；**跨块控制 4/4 仍误匹配**；
  稳定性 reflow/rotation/chapterReturn 全绿；两轮只差 `applyMs`。
- **根因（读 minified `readium-reflowable.js` 实证）**：Readium 的装饰命中测试是 click 处理器里
  对每组 `items.**reverse()**` 逐个做 `clickableElement.getBoundingClientRect()` 的**矩形包含**判定，
  **第一个命中者胜出**。旧 A1 从**装饰 overlay 中心**施测，同段相邻软连字符词的包围盒重叠
  → 稳定落到 DOM 序靠后那个 → `s015/s017→s018` 两轮一致；改到目标词字形中心后 30/32→32/32。
- **避免**：
  ① 判据变了就别再拿新旧数字对比当"通过"——两数量的是不同的事，要**并列披露 + 解释差额来源**；
  ② 施测点永远取**被测目标自身的几何**，不取叠加层包围盒；
  ③ 按文件/href 过滤候选时**必须再带 bookId**（三本 baseline 的正文都叫 `OEBPS/chapter1.xhtml`，
     漏掉这层会把别的书条目算进本页歧义集，试跑即踩到）；
  ④ 离线真值生成器的锚**只对上下文窗口放宽空白，词内 NBSP/软连字符必须逐字符精确**，否则高风险样本被抹平。
- **本机两个新坑**：
  ① `assembleDebug` 在 `dexBuilderDebug` 报 `拒绝访问`（`desugar_graph/.../graph.bin`、`project_dex_archive/*.dex`）
     —— Gradle 增量状态被上次运行残留的只读/占用文件卡住。处置：`./gradlew --stop` +
     删 `app/build/intermediates/{desugar_graph,project_dex_archive,dex}` + `app/build/tmp/kotlin-classes/debug` 再编。
     **不要**因此怀疑源码。
  ② 模拟器上跑插桩要**把三项动画缩放置 0**；`scripts/run-instrumented-tests.sh` 是照 MIUI 真机需要设为 1.0 的，
     AVD 上正好相反（会拖慢 `ActivityScenario` 的 RESUMED 等待）。
- **真机未跑**：本轮 V01 只在 AVD（API35/x86_64）上执行。**AVD 结果不等于 005 要求的真机证据**，
  该要求仍未关闭，别拿本轮数字宣布 005 通过。
- **旋转要能不重建 Activity**：debug manifest 给 SpikeActivity 加
  `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|navigation|uiMode"`
  （仅 debug），否则旋转会重建 Activity、整个会话与装饰全丢，根本测不了"旋转后同一 occurrence"。
- **记录**：`docs/spikes/IRM-005-v01-report.md`；原始日志 `.workbuddy/run-logs/v01-round{1,2}-logcat.txt`。

## 2026-09-16 — 005 V01 真机复跑：AVD 的 96/96 没有复现，且差异被对照实验归因

- **坑**：同一份 APK、同一套测试、同一个 oracle，**真机主分母 84/96（横屏）/ 94/96（竖屏）**，
  而 AVD 是 96/96。若只跑真机不看 AVD、或只看用例 `OK (4 tests)`，会得出完全相反的结论
  —— **用例全过 ≠ 判据达标**（判据把 `TAP_DRIFT`/`WRONG_TARGET` 都算"测完了"，不是 fail）。
- **根因一：排版相关的装饰包围盒重叠（产品侧问题）。**
  唯一变量是 `column-count`：真机竖屏 1 列 → softHyphen 4/4；真机横屏 2 列 → 2/4（`s015/s017→s018`）。
  **而且失败会随排版换人**：竖屏下变成 `s023/s025→s026`，数量恒为 2/32。
  → 证明这不是某个词的文本处理问题，而是 §2026-09-16 那条"`items.reverse()` 矩形包含、第一个命中者胜出"
  机制在**真实设备上的必然外溢**。`caretRangeFromPoint` 确认点对了字符，Readium 仍回传相邻词。
- **根因二：标定退化被表述成 reader 漂移（测试工具问题）。**
  complex-markup 全灭 10/10 的真因是**标定采了一次坏样**（`offset=(-31.0,44.5)`，
  其余全部 `offset=(1.0,61.4)`）→ 整组同向偏 `d≈(+12,+5)` CSS px → 撞上
  `TAP_POINT_TOLERANCE_CSS=3.0` → **在判据 (a) 就被记 `TAP_DRIFT`，根本没走到 (c) 的 caret 检查**。
  竖屏下标定恢复干净，该组 10/10 全过。
- **避免**：
  ① **AVD 结果不得外推真机**，反之亦然；两边都跑过才叫"设备无关"结论；
  ② **判据链里"输入保真"（我们请求的点 vs 页面收到的点）与"被测对象行为"必须能分辨**——
     本轮把标定残差带进判定结果就能自动区分，靠人工比对 `calib` 行是运气；
     容差若按某一台设备的标定精度定，换设备必然误判；
  ③ **复跑前先记录设备方向/列数**（`settings get system user_rotation` + logcat 的 `oracleViewport.columnCount`），
     报告里必须写明——这是本轮唯一的自变量；
  ④ 做受控对照（临时改方向）**跑完必须恢复用户原设置**。
- **真机操作新坑**：`appops set` 对 `com.irm.irm.debug.test` **静默失败**（真机 `MIUIOP(10021)`
  只对主包定义，`appops get <test包>` 里根本没这条 op）。**只需设主包那一个**。
- **顺带确认**：`caretRangeFromPoint` 在 MIUI V816 / Android 13 / WebView 151 上**可用**（96 条全 `sup=true`），
  原"真机可能不可用"的顾虑消除；但真机上 `page` 恒为 `0/1`（语料不超一屏），
  **"旋转后 `pageCount` 变化证明真的重排"这条正向证据在真机上缺失**，别顺手写"已验证重排"。
- **记录**：`docs/spikes/IRM-005-v01-report.md` §9.1/§12.1；
  原始日志 `.workbuddy/run-logs/v01-realdevice-round{1,2}-logcat.txt`、`v01-realdevice-portrait-logcat.txt`。

## 2026-09-16 — 判据改造：把"标定退化"与"reader 漂移"分开，并把排版列数变成常驻维度

上一轮的 005 V01 真机报告暴露了两个**工具侧**（非产品侧）缺陷，本轮改完。教训本身有两个。

- **坑一：拿结论去解释前提（循环论证）。**
  发现 complex-markup 全组偏 `d≈(+12,+5)` 后，最省事的修法是"偏差大就算标定坏了"——
  这会让"reader 真的漂移了"永远能被标定背锅。
  **正确姿势**：只判**标定采样本身**是否自洽，与观测结果无关。
  本轮判据：`scale` 偏离 `dpr` 超 1%，或任一 `offset` 为负（webView 左上角不可能在窗口外）。
  `scale=2.2903 offset=(-31.0,44.5)` 因此被抓出，而正常样本 `offset=(1.0,61.4)` 不受影响。
  → **通则：判"工具坏了"的证据必须来自工具自身，不能来自被测对象的表现。**
- **坑二：合并报数 = 用达标的那一列掩盖不达标的那一列。**
  同一份 APK，`column-count=1` 失败在 `s023/s025→s026`，`=2` 在 `s015/s017→s018`，数量恒 2/32。
  合并成一个 `accFixed` 后，两个"各错 2 条"的条件互相稀释成"看起来还行"。
  → **通则：只要存在已知会改变结果的自变量（排版、字号、方向、ROM），报告就必须按该变量分列，
  并且门槛要按"每一列都达标"来判，不能按加权平均。**
- **顺带发现的口径陷阱**：分列后的**列分母 ≠ 全局预注册固定分母**（列分母=该列实际目标数，
  全局=预注册 96/32，漏测不缩）。两者不能互相套用；已在单测里钉住（`columnDenominatorIsPerColumnAndNotTheGlobalFixedOne`）。
- **顺带发现的自欺风险**：能力分栏里"跨排版"栏在无数据时分子曾算出 `0`（`count{}` 的默认值），
  会被读成"0 列达标"。已改为 `null` —— 与铁律 `UNOBSERVED = score == null`（**绝不能写成 0**）同源。
  → **通则：凡是"没测到"的位置，一律 `null`，绝不落成 `0`；`count{}` / `sum()` / 默认初值是最常见的漏点。**
- **避免**：改判定口径时，同步补本机单测（本轮 5 项），并把"这条口径改了"与"问题解决了"分开写进报告
  ——本轮产品问题（装饰重叠、跨块假词）**一个都没解决**，改的只是"下一轮报告会不会说实话"。
- **记录**：`docs/spikes/IRM-005-v01-report.md` §9.2；代码 `app/src/debug/.../Irm005OracleTally.kt`、
  `app/src/androidTest/.../Irm005V01Test.kt`、`app/src/testDebug/.../Irm005OracleTallyTest.kt`。

## 2026-09-16（下午续）— fault injection 的注入点必须落在"能被别的东西看见"的那一半

为了让 `CALIBRATION_SUSPECT`（只在标定可疑时才走的分支）**真的被触发一次**，
本轮加了设备侧 fault-injection 用例。第一版注入是错的，且**本机单测还"通过"了**。

- **坑三：fixture 可以比产品更容易骗过你 —— 注入了一个数学上的 no-op。**
  初版把**第二次采样点的屏幕坐标** `s2` 沿两点连线朝 `s1` 拉 15%，想在设备上造出坏标定。
  AVD 第一轮直接打脸：`Tests run: 5, Failures: 1 — CALIBRATION_SUSPECT 必须 > 0（实际 0）`。
  根因是**两点标定恒等自洽**：
  ```
  o = (s - offset)/scale_true;  dx = o2-o1 = (s2-s1)/scale_true
  scale_fit = (s2-s1)/dx ≡ scale_true      // 分子分母同比例变化，与 s 无关
  ```
  挪注入点永远骗不过两点标定——**因为注入点和自报点本来是同一件事的两面**。
  → **通则：做 fault injection 时，先写下"这个量是被谁看见的"。只改"我注入的那一半"、
  不改"别人观察到的那一半"，等于什么都没改；而两半有确定函数关系时，改任何一半都可能被关系本身吸收掉。**
- **坑四（更值得记）：本机单测之所以"绿"，是因为 fixture 把物理上不可能的组合同框了。**
  初版 JVM 单测"通过"了 —— 因为它的 fixture 只挪 `s2`、不挪页面自报的 `o2`（**设备上不存在这种组合**），
  于是人造出一个偏离，看起来注入生效。**AVD 才是那个说真话的**。
  → **通则：模拟设备两步操作的 fixture，必须保持两步之间的物理约束；
  否则单测证明的是"fixture 自洽"，不是"逻辑正确"。**
  修正后的单测把两面都钉住：物理一致的移动 = 断言 `scale_fit ≡ dpr` 且不可疑；
  物理不一致的移动 = 可疑，但**显式标注"设备上不可能"**，防止后人当证据引用。
- **正确的注入点**：改**页面自报坐标** `o2`（与真机坏样同源——真机坏样就是"采样点与落点对不上"：
  落点被记成了别的位置）。回撤 2.5% → `scale` 放大 2.56%、`offset` 转深负：
  纯 JVM 复算得 `scale=2.3077 offset=-9.2`，与真机坏样 `scale=2.2903 offset=(-31.0,44.5)` **同号同量级同判据命中**。
- **AVD 实测 A/B（同 APK、同书、背靠背）**：注入轮 `calibSuspect=7 tapDrift=0 explicitFailures=0
  accProbed=1.0000 accFixed=0.65(invalidated)`；干净轮 `calibSuspect=0 accFixed=1.0000`。
  **`accProbed=1.0` 是关键**：能测的全对 → reader 没问题；7 条测不了的被正确归给工具。
  改造前这 7 条会静默落进 `TAP_DRIFT` 被读成"reader 漂移"——**与 §9.1 里 complex-markup 被误读是同一机制**。
- **坑五（真机上已修、本轮复现口径）**：`offset` suspect 阈值曾是 `-1.0`，
  结果一组**完全健康**的标定（`scale` 只偏 dpr 0.16%）算出 `offsetX=-1.1` 被误判成工具故障。
  真机真实坏样是 `-31.0`，差一个数量级 → 阈值改为 **`-8.0`**。
  → **通则：阈值必须落在信号与噪声之间。"更严"不是"更好"：漏报让假结论流出去，
  误报让真结论被作废，两者都是有毒的。**
- **坑六（门禁取数）**：`app/build/test-results/` 下同时有 `testDebugUnitTest/`（本轮，10 文件）
  与**陈旧的** `testReleaseUnitTest/`（09-15 23:50，5 文件）。直接对整个 `test-results/` 求和
  会得到虚高的 136 并顺带引用陈旧 release 数（坑 21 的变体）。
  → **取数必须按子目录 + 校验 mtime 窗口**，本轮 29/29 文件全部 ≥14:35 才算数。
- **AVD 口径**：`appops set … 10021` 在 AVD 上必然报 `Bad operation #10021`（MIUI 专属 op），
  **这是预期行为不是故障**，AVD 无需该设置。判定只看 `OK (N tests)` / `FAILURES!!!`
  （`INSTRUMENTATION_CODE: -1` 在全绿时也会出现）。
- **避免**：AVD 竖屏只有 `colCounts=[1]`，跨排版栏如实力报 `INCONCLUSIVE` ——
  **不得**把 AVD 的 `perColAccFixed=1:1.0000` 与真机的 84/96、94/96 混读。AVD 是"工具自检通道"，
  不是"产品达标证据"。
- **记录**：`docs/spikes/IRM-005-v01-report.md` §9.2.4 / §9.2.5 / §12.1.1；
  原始日志 `.workbuddy/run-logs/avd-v01-hardened-round2-{instrument,logcat}.txt`。

---

## 2026-09-17（IRM-005 几何通道 · 真机复测）

- **坑（bash 脚本）**：`timeout 300 A shell am instrument ...`，其中 `A()` 是 shell 函数 ——
  `timeout` 是外部程序，**不能执行 shell 函数**，直接报 `timeout: failed to run command 'A'`。
  更毒的是脚本不报错退出：两次 `am instrument` **全部静默空跑**，`OK (N tests)` 一行都没有，
  而 `grep` 也匹配不到 → 输出看起来像"跑完了但没结果"。
  → **通则：带超时的 adb 调用必须写全绝对路径命令，不要用函数别名；
  并且必须断言输出里出现 `OK (` 或 `FAILURES!!!`，不能只看 exit code。**
- **几何预测器是保守上界，不是点击结果预测器（本轮最重要的负面结论）**：
  按"union bbox 覆盖字形中心 ⇒ DOM 序最大者胜"预测，真机横屏/竖屏**各多预测 1 条**
  （`s016` / `s024`，恒为三个连续词里的中间那条），而这两条**点击实测命中正确**，
  `caret` 独立确认也落在自己身上。横屏 round1/round2 两次完全一致。
  → **通则：几何量（覆盖、IoU、膨胀）是硬证据；由几何量推出的"命中预测"是模型，
  模型必须有反例检查，且不得反过来用它推算通过率。** 存在性证据与预测器要分开写、分开读。
- **真因收敛**：缺陷 ① 不是泛泛的"包围盒重叠"，而是**装饰跨行 ⇒ union bbox 膨胀 ⇒ 盖住同行邻居中心**；
  哪些词跨行由**行宽**决定。反证：AVD 竖屏与真机竖屏同为 `col=1`，结果却是 0 与 3。
  → **`column-count` 只是行宽的代理量，不是因果量**，不得写成"双列导致失败"。
- **记录**：`docs/spikes/IRM-005-v01-report.md` §9.3（重写，含 §9.3.4 反例）、§10-9、§11-6（收敛为 A/B 二选一）、§11-7（新增）；
  原始日志 `.workbuddy/run-logs/geo-real-{landscape,portrait}.txt`。
