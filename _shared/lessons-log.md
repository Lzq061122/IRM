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

---

## 2026-09-17（IRM-007 · 设备验证：AVD 侧完成，真机待跑）

- **坑（过程）**：本期 AVD 由我（AI）在后台任务里启动，**用户不知道设备还在被使用，把它关了**。
  → **通则：凡需要真机 / 模拟器的会话，开工前必须先显式告知用户「设备需保持在线，测试期间不要关闭 / 拔线 / 息屏」，
  并在每轮测试开始与结束时各通报一次。** 这不是礼貌，是会直接毁掉一轮测试的操作约束。
- **坑（纠正既有认知）**：旧笔记写「AVD 必须 `run_in_background` 常驻」——**不准确**。
  实测即使显式用了 `run_in_background`，AVD 仍在约 30 分钟后随后台任务结算被回收。
  → **修正后的通则：AVD 的存活期受后台任务生命周期约束，不是真常驻；
  需要设备的那一轮直前再起模拟器，别在会话开头就起。**
- **坑（Compose 测试六连）**，均在 `feature/reader/ReaderTestFixture.kt` 注释里留了痕：
  ① Compose 1.7.6 **没有 `createAndroidIntentComposeRule`**（javap 查 `ui-test-junit4-1.7.6` 确认无该符号），
     带 Intent 只能手搓 `AndroidComposeTestRule(ActivityScenarioRule(intent)) { it.scenario... }`；
     → 代价是**一个类一个 Intent**，四态因此拆成 4 个测试类，是刻意设计不是冗余。
  ② **Kotlin 尾随 lambda 只落在最后一个形参**：`awaitX(condition, timeoutMs=...) {}` 报 "expected Long"，
     有默认值的 `timeoutMs` 必须排在 lambda 形参前面。
  ③ **`Lifecycle.State` 没有 STOPPED**，切后台用 `CREATED`。
  ④ object 的**成员扩展**必须在每个调用点 import（同包也不例外）→ 跨文件 helper 写成顶层函数。
  ⑤ 插桩导入语料要**保留真 importer**、只换 assets 版 `ImportSourceOpener`，
     但必须挂 **`container.database` / `container.bookFileStorage`**，否则写进另一个 Room 实例，Activity 读不到。
  ⑥ **纯 JVM 模块的任务名是 `test` 不是 `testDebugUnitTest`** —— 只跑后者会漏掉 domain 46 + tp 26 + fixtures 5 共 77 条。
- **假绿避雷：一次成功的收紧案例**：初版断言「点下一章后 `currentHref` 变化」有假绿路径
  （初始 href 为 null 时，navigator 首个 locator 自然到达即可通过，没证明点击起作用）。
  收紧为「必须是 readingOrder 紧后一项」+ **变异检验**（把期望改错一格→如期 FAIL，
  并吐出真数据 `order=[OEBPS/nav.xhtml, OEBPS/chapter1.xhtml, OEBPS/chapter2.xhtml]，0 → 1`）。
  → **通则：凡"操作后某状态变化"的断言，先问"这个变化会不会由别的东西自然导致"；
  再问"期望值改错，这条测试会不会红"。**
- **文档矛盾待修**：`scripts/device-prep.ps1` 末尾 `[5/5]` 建议用 `gradlew connectedDebugAndroidTest`，
  **与本项目铁律冲突**（UTP 重装 → appops 复位 → 卡 MIUI 弹窗且一年不自失败）。
  新会话须用 §3 的手工/过滤路径；是否修脚本上报编排层，DEV 不顺手改。
- **结果**：AVD `emulator-5554` / API35 / 竖屏 `OK (9 tests)`；JVM clean 后 190/0/0；lint 33 issues / 0 Error。
  **仍未覆盖**：真机（2dc04571 未连线）、WebView 能否滑动（浮层吞触摸，**只能人工 smoke**）、
  Loading 瞬时态（无稳定捕获手段 → 记未覆盖，不许写成"通过"）。
- **记录**：`docs/handoff/2026-09-17-IRM-007-S1-真机验证交接.md`；
  原始日志 `.workbuddy/run-logs/irm007-reader-avd-portrait-final-instrument.txt`、`irm007-mutation-check-instrument.txt`。

## 2026-09-17 | IRM-007 S1 真机验证（DEV group）—— 真机三项已跑，但踩到四个"会让结论说谎"的坑

**结果**：真机 `2dc04571`（小米平板5 / MIUI `V816.0.2.0.TKYCNXM` / API33）
竖屏 `OK (9 tests)`/14.692s、横屏 `OK (9 tests)`/14.207s、还原后复跑 `OK (9 tests)`/14.32s；
真机侧**变异检验 5/5 如期 FAIL 且吐真数据**。JVM 190/0/0，lint 30 issues / 0 Error。

### 坑一（最险）：`dumpsys activity top` 混入**多个 app 的视图树**，按 `DecorView[ActivityName]` 认人会认错
- 本机装了 **Mihon**（`eu.kanade.tachiyomi.*`，v0.20.4），**它的阅读器也叫 `ReaderActivity`**，
  且同样有 `compose_overlay` / `reader_container` / `ViewPager`。
- 我据第一段 `DecorView@xxx[ReaderActivity]` 直接做了"Compose 浮层吞触摸"的根因归因，
  **实际读的是 Mihon 的树**，整段归因作废，白跑一轮。
- **规矩**：`dumpsys activity top` 输出里用 `grep -n "Package:"` 找**目标包那一行**，
  再 `sed -n '<那行>,<下一行 Package>p'` 切片读视图树。**永不用 `[ReaderActivity]` 这类类名认人**。

### 坑二：`uiautomator dump` 会把 ViewPager **所有预加载页**的文本一起返回
- 现象：dump 阅读器时同时出现 `"The Lighthouse on Driftwood Point"` 与目录的 `"1. The Lighthouse"`，
  我一度以为**目录抽屉被误打开了**，还据此中断了流程去"关抽屉"。
- 实际是 `R2ViewPager` 预加载的相邻页（`nav.xhtml`）也在语义树里。
- **规矩**：`uiautomator dump` **不能用来判断"当前显示哪一页"**；
  它也不保留 Compose 层级深度，**不能据此断定某节点属于哪个 Composable**。

### 坑三：判定 WebView 分页状态**必须走 CDP**，且两个环境陷阱必踩
- 正路：`adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>` → `http://127.0.0.1:9222/json`。
- ⚠️ **本机系统代理会把 `127.0.0.1` 拦成 `502 Bad Gateway`** →
  Python 侧必须 `build_opener(ProxyHandler({}))` 绕过；`curl` 不受影响，所以"curl 能通、Python 报 502"是代理。
- ⚠️ **`adb forward` 常在一次连接后失效**（报 `ConnectionRefusedError`）→ **每次探测前重建 forward**，
  且 socket 名（`..._remote_<pid>`）会随 app 重启变化，要现取。
- 基座脚本：`.workbuddy/run-logs/cdp_pager.py`。

### 坑四：**语料不足一屏 ⇒ "滑不动"是正确行为，不是缺陷**（差点报假缺陷）
- `test-fixtures/epub/*` 与尖刺语料**最大单章仅 150 词**；`epub3-reflowable.epub` 的 chapter1 只有 **64 词**，
  CDP 实测 `docWidth == winWidth == 1138` ⇒ `maxScrollX = 0` ⇒ 物理上无页可翻。
- **`docWidth == winWidth` 是"本页只有一屏"的判据**；此时对"横滑无响应"必须报**不可判定**，
  绝不能写成"滑动缺陷"。**交接件 §4 指定用 `epub3-reflowable.epub` 做滑动 smoke，与它自己的语料不匹配**。
- 正确做法：自造长章节 EPUB（本轮 6526 词单章，`docWidth=12515` ⇒ 跨约 11 页），
  放 `.workbuddy/run-logs/`、`adb push` 后用 **SAF 真实路径导入**（**不进 test-fixtures / assets / git**）。

### 坑五：并行跑 gradle 会互相踩 `build/intermediates`
- 同时起两个 gradle 任务 → **双双 `BUILD FAILED`，报的是 "New files were found / a process is still writing"**，
  **不是测试失败**，极易误读成回归。**门禁任务必须串行。**

### 坑六：`input swipe` 是否等于真实手指？**本轮未证实，须标注**
- 在跨 11 页的长章节上：横滑双向 ×8、竖滑双向 ×2、左右 tap ×2 → `scrollX` **恒 0**、正文首句不变、截图一致。
- **对照实验（关键）**：CDP `window.scrollTo(600/1200/3000)` → `scrollX` **精确响应**，无 JS 重置回流。
  ⇒ `scrollX` 是有效观测量，**页内滚动能力真实存在且未被锁定**，但触摸到不了 WebView。
- **但仍不能断言产品缺陷**：`input swipe` 是**合成手势**，理论上可能被 Readium 的手势识别器忽略。
  **必须由人在真机上用手指复验**，或做"Compose 覆盖层减控实验"。
  → **通则：用 `input swipe/tap` 得出的"无响应"结论，一律标注"合成手势，未与真人手势交叉验证"。**

### 遗留线索（**已于 11:45 闭环**，见下方「坑七」）

### 坑七：**"触摸没到"类结论必须先做正控**，否则观测手段本身可能就是坏的
- 安装 JS 触摸监听器后读到"计数全 0"，**不能直接断定"事件没到"** —— 也可能是：
  监听器挂在错误的执行上下文 / frame、被 CSP 拦、`TouchEvent` 构造函数不可用、页面根本没加载。
- **正控做法**（`cdp_touchproof2.py`）：在**同一个 DOM** 里手工 `new TouchEvent(...)` 并
  `dispatchEvent`，然后读同一批计数器。
  - 正控**能**收到 ⇒ 监听器链路健康 ⇒ 真手势读 0 = **真没到**。
  - 正控也收不到 ⇒ 观测手段坏，**上一轮结论作废**，必须换手段。
- 本轮正控 `ts 0→1 / te 0→1`，且 `doc_cap_ts=win_cap_ts=body_bub_ts=1`（三路都收到），
  坐标 `lastX=100` 正确读回 ⇒ 观测有效，**"触摸未到达 WebView" 成立**。
- **通则：凡基于"未观测到 X"的断言，必须先给出"观测手段能看到 X"的正控证据。**

### 坑八：★ **Compose 浮层吞触摸的判定，不能看 View 的 `isClickable`**
- **反例（本轮实证）**：`ReaderActivity.kt:64` 写了 `overlay.isClickable = false`，注释声称
  "不声明可点击，触摸才能穿透到下层 WebView"。**这个防护无效。**
  - View 的 `clickable` 只影响**该 View 自己** `onTouchEvent` 的返回值；
  - Compose 的命中测试走 `AndroidComposeView.dispatchTouchEvent → ComposeRootNode`，
    **完全绕过 View 的 `clickable` 标志**；
  - 父 View 也**不会**因为自身 `clickable=false` 就拦截**子 View 已消费**的事件。
- **真正的判据是"往返实验"，不是读标志位**：
  ① 对**下层目标**发手势 → 观测下层是否响应（本轮 `scrollX` Δ=0）；
  ② 对**上层 Compose 元素**发同一手势 → 观测上层是否响应（本轮 tap 返回按钮 → Activity 真的 finish）。
  - 上层响应 + 下层不响应 ⇒ **上层在 Compose 内部消费了命中**，实锤。
- **View 标志位仍有参考价值但不能单独定论**：本轮 `ComposeView`/`AndroidComposeView` 均**无 `C`**，
  说明"Compose 声明为 clickable 所以吞事件"的**朴素解释是错的**；
  真正消费点在其**内部**（`ModalNavigationDrawer` 的 scrim / `Box(fillMaxSize())`）。
- **系统层旁证**：`logcat` 的 `MIUIInput [MotionEvent] publisher ... channel '.../ReaderActivity (server)'`
  可确认 **DOWN/UP 是否投递到目标窗口**，用于排除"MIUI 手势层吃掉 / 没投递到 app"。

### 坑九：**注释自述的设计意图 ≠ 实现**，必须拿代码复核
- `ReaderScreen.kt:46-53` 注释写"阅读态中间**刻意不放任何 composable**，触摸才会落到下层 WebView"；
  但 `ReaderScreen.kt:83` 写的是 `Box(Modifier.fillMaxSize())` —— **它本身就是铺满整屏的 composable**，
  直接违反同文件的自述意图。
- **通则：看到"设计上不会发生 X"的注释时，去 grep 出实现再判，不要采信注释。**

### 坑十：★ **测量前必须断言屏幕方向**，否则结论的适用条件会失控
- **反例（本轮实证）**：抓了一张截图 + 读了一组 CDP 指标，**没有断言方向**就把两者当成同一状态，
  写进结论。事后用户发来一张内容逐像素一致的图并指出"**横屏是这样的**"，
  才发现在抓图的那一刻设备其实是横屏，而 CDP 那组 `winW=711 / cols=1` 是**另一时刻**（真竖屏）的读数。
  → 结论本身（触摸到不了 WebView）方向无关、仍然成立，**但"在什么条件下成立"当时是说不清的**。
- **权威判据**（本轮实测厘清）：
  | 数据源 | 报什么 | 能否判方向 |
  |---|---|---|
  | `wm size` | `Physical size: 1600x2560`（**物理基准，不随旋转变**） | ❌ 会误导 |
  | **`dumpsys window displays \| grep -oE "cur=[0-9]+x[0-9]+"`** | 竖 `cur=1600x2560` / 横 `cur=2560x1600` | ✅ **权威** |
  | `dumpsys display` 的 `mOverrideDisplayInfo ... rotation N` | `0`=竖 / `1`=横 | ✅ 交叉验证 |
  | `screencap -p` 的 PNG 尺寸 | **跟随逻辑方向** | ⚠️ 可粗判 |
  我犯的具体错误：**据 `screencap` 尺寸（跟随方向）推断"设备横屏+app 竖屏运行"，
  又据 `wm size`（不跟随）推断"设备竖屏"—— 两个推断互斥而未察觉，因为混用了语义不同的数据源。**
- **强制某方向要两个开关一起设**：`accelerometer_rotation 0` **且** `user_rotation N`。
  只设 `user_rotation` 而 `accelerometer_rotation=1` 时，**系统听重力传感器**，物理横放就仍报横屏。
  另：`settings put` 后 `mRotation` **不会立刻变**，需 3-4s 或触发 Activity 重建。
- **正解**：把方向断言写进脚本入口（本轮 `cdp_orientprobe.py`），**不符即拒绝出结论**。

### 坑十一：★ **点击类实验必须取 `uiautomator dump` 的真实 `bounds`，不得按屏幕比例估算**
- **本轮反例**：横屏下按 `PW*0.025, PH*0.045` 算得 `(64,72)` 点"返回"按钮 → 落在状态栏 → 没点中
  → 我据此**误报"Compose 返回按钮在横屏下失效"**（差点写成"横屏下触摸连 Compose 都到不了"，
  那会把根因归到完全错误的方向）。
  用 `uiautomator dump` 取真实值：`content-desc="返回书架"` `bounds=[36,101][90,155]` → 中心 `(63,128)`
  → 点下去 **Activity 真的 finish**，假象消除。
- **历史同类坑**：更早一次把横屏截图（2560 宽）当 1080 宽算坐标，连点空两次。
- **通则**：`bounds` 现取现用；**且同一 UI 元素在竖屏/横屏下 bounds 不同**
  （本轮 `Paging Probe` 卡片：竖 `[36,222][398,765]`、横 `[36,222][369,722]`），
  **不要复用上一轮的坐标**。

### 坑十二：★ **铺满 ≠ 吞触摸** —— 别凭 `fillMaxSize()` 判根因，必须做 AB 减证实验
- **反例（2026-09-19 实证，推翻了前两版诊断）**：我曾判定元凶是 `Box(Modifier.fillMaxSize())`，
  理由是"它铺满整屏所以参与命中"。**这是错的。**
  Compose 只有**声明了 `pointerInput`**（或其封装如 `clickable`）的节点才参与命中测试；
  **裸 `Box` 即便 `fillMaxSize()` 也不消费事件。**
- **真凶是 `ModalNavigationDrawer`**：它的 scrim 在 **closed 态仍是一个铺满且参与命中的节点**
  （用于"点遮罩关抽屉"）。`gesturesEnabled = false` 只关拖拽手势，**不关 scrim 的命中区域**。
- **AB 减证实验（唯一可靠做法）**：只去掉一个嫌疑组件，编译装上设备测，再对照。
  | 版本 | 改动 | WebView `tm` 计数 |
  |---|---|---|
  | A | 去 `ModalNavigationDrawer`，**保留** `Box(fillMaxSize)` | **+12/+14/+11** ✅穿透 |
  | B | 恢复 `ModalNavigationDrawer` | **+0/+0** ❌未穿透 |
  两个版本各跑 2~3 轮、100% 稳定 ⇒ 差异完全由该组件造成。
- **反向佐证（变异检验）**：在原版下断言"抽屉关着时组合树里不该有目录标题"→ FAIL 并报
  **"实测 1 个"** ⇒ closed 态确实把 drawerContent 留在了语义树里。

### 坑十三：**选错判据会产生"部分修复"的假象**（本轮差点误判）
- 现象：4 个手势里只有 1 个（`横滑左→右`）到达 WebView，其余 3 个恒 0，且**高度可复现**。
- 真因：**"右→左"会翻页 → `R2ViewPager` 换 WebView 实例 → 旧页的监听器读不到**，
  属**观测假象**，不是"没穿透"。而"左→右"是"上一页"手势，第 0 页无法翻页 →
  ViewPager 不消费 → 手势必然传给 WebView ⇒ **这才是干净判据**。
- **通则：选判据时要先想清楚"被测动作会不会改变被测对象本身"**。
  凡会切换页面/重建实例的观测点，都要重新 attach 再读，或改用不会触发切换的动作。

### 坑十四：**验证交互状态时，中间不能插入会改变该状态的探测**
- 反例：想验证"返回键关抽屉"，但在打开抽屉后、按返回键前，先跑了 CDP 探测脚本。
  脚本发出的手势**先把抽屉关掉了**，于是返回键自然退出 Activity → 误判 `BackHandler` 失效。
- **通则：被测状态是"瞬态"的（抽屉开/关、焦点、选中项）时，验证动作必须紧邻设置动作，
  中间不插任何探测。**

### 坑十五：`dumpsys activity activities | grep -m1 "<pkg>.*Activity"` **会匹配到历史 task**
- 反例：用 `grep -m1 -oE "com\.irm\.irm\.[A-Za-z.]*Activity"` 看当前 Activity，
  读到的是**上一个** Activity（历史 task 记录），导致"点书后没进阅读器"的假象。
- **正确写法**：先 `grep topResumedActivity` 再从中提取：
  ```bash
  adb shell dumpsys activity activities | grep -m1 "topResumedActivity" | grep -oE "com\.irm\.irm\.[A-Za-z.]*Activity"
  ```

### 坑十六：Compose UI Test 1.7.6 的两个 API 坑
- **`assertDoesNotExist` 在本版本不可用**（`AssertionsKt` 里只有 `assertIsNotDisplayed` 等）。
  替代：`onAllNodesWithText(...).fetchSemanticsNodes()` 判空。
- **`fetchSemanticsNodes` 是 `SemanticsNodeInteractionCollection` 的成员方法，不是顶层扩展函数** ——
  `import androidx.compose.ui.test.fetchSemanticsNodes` 会报 "Unresolved reference"。
  **不要 import，直接调用。**
- 查证方法：解压 `ui-test-release-runtime.jar`，看类名
  `SemanticsNodeInteractionCollection$fetchSemanticsNodes$1` 即可判定它是成员方法。

### 过程约定（本轮新增，已写进 `USER.md` 层面的习惯）
凡用真机/模拟器的会话，**开工前必须显式告知用户"测试期间不要拔线/息屏/关机"**，
并在**每轮开始与结束各通报一次**。

### 坑十七：Windows JDK Unix-domain socket 临时目录可让 Gradle 在任务前失败
- **日期与来源**：2026-09-24，IRM Build Baseline Recovery。
- Windows 上 Gradle 任务尚未开始就报 `Unable to establish loopback connection` / `PipeImpl` 时，分别探测 TCP、`Pipe.open()` 与 `Selector.open()`，并检查 JDK `jdk.net.unixdomain.tmpdir`；只改 `java.io.tmpdir` 未必有效。
- 本机证据：Microsoft OpenJDK 17.0.20.1 默认临时目录下 `Pipe.open()` 失败；设置 `-Djdk.net.unixdomain.tmpdir=E:\IRM\.gradle` 后探针和 Gradle wrapper 成功。仓库级临时修复应只作用于 wrapper 子进程，不改全局环境。

### 坑十八：横屏词点击失败先确认触点是否进入 WebView
- **日期与来源**：2026-09-24，IRM Reader Word Interaction QA。
- 旋转后目标字形落在 Compose 顶栏覆盖区时，真实触点不会到达 WebView（观察到 WebView click=0）；不能直接归因为 DOM 词识别失败。
- 先核对目标字形、屏幕坐标、WebView 可见区域及真实 click 计数。给测试 fixture 移动目标只能验证无遮挡时的点击链，不能声称自然布局遮挡已修复或横屏可见性已通过。

### 坑十九：给生产代码加诊断日志时，`Set-Content`/`-replace` 会破坏 UTF-8 且 Gradle 报 UP-TO-DATE 会掩盖编译失败
- **日期与来源**：2026-09-24，IRM Reader Word Interaction Hardening。
- 用 PowerShell `(Get-Content -Raw) -replace ... | Set-Content` 改写含中文注释的 Kotlin 源文件，会**破坏编码**并**吃掉行尾换行**，产生 `Class '<anonymous>' is not abstract and does not implement abstract member` 这类莫名其妙的编译错误。
- 更危险的是：`Set-Content -NoNewline` 之后 Gradle 可能报任务 **UP-TO-DATE**（或不刷新 APK），于是**拿着陈旧 APK 跑验证**，得出一轮完全无效的 A/B 结论。本次实际发生。
- **通则**：改写源文件一律用 `edit`/`write` 工具，不用 PowerShell 重写；每次设备验证前**比对源文件与 APK 的 mtime**（源新于 APK ⇒ 结论作废），并显式检查编译真的发生了。

### 坑二十：验证"触点是否到达 WebView"时，计数器必须装在 `window` 的 capture 相位
- **日期与来源**：2026-09-24，同上。
- 生产 word-tap handler 在 `document` 上以 capture 注册并调用 `stopImmediatePropagation()`。探针若把计数器装在同一节点/同相位的**后面**注册，生产 handler 一旦正常消费，计数器就读到 0。
- 后果：**"生产 handler 正常消费"与"触点根本没到"无法区分**，会把修复成功误判为仍然失败（本次实际发生，浪费了数轮实验）。
- **做法**：计数器装 `window` 的 capture 相位（先于 `document` 收到），并**必须带正控**（在 WebView 正中打一发，正控收不到 ⇒ 本轮观测手段作废）。

### 坑二十一：注入"保存失败"时删父行会级联删掉**别的用例**的事件，制造假失败
- **日期与来源**：2026-09-24，IRM Reader Word Interaction DEV 切片（失败路径）。
- 现象：新增的"落库失败"用例单独跑 `OK (1 test)`，与另一个用例同跑必失败：
  `失败时不得写入任何事件 expected:<1> but was:<0>`。看起来像生产 bug。
- 真因：用例为制造 FK 失败执行了 `DELETE FROM reading_sessions WHERE book_id = ?`（删**该书全部**会话）。
  而 `learning_events.session_id` 是 **ON DELETE CASCADE** —— 同一次 instrumentation 里
  **先前用例已落库的事件被连带删除**，导致本用例的 `before` 基线由 0 变 1，断言基准失真。
- **通则**：注入失败时**只切断本用例自己的依赖行**（本次：只删"本次启动"那一条 session，
  按 `ORDER BY started_at DESC LIMIT 1` 取），不要用宽条件删父行；
  并且断言前先确认 `before` 的实际值符合预期，别默认它是 0。
- 附带教训：`sqlite3` 直查 app 内 DB 时**必须先 `PRAGMA wal_checkpoint(FULL)`**，
  否则读到的是旧 WAL 视图 —— 本次因此一度看到"4 条事件只回来 1 条"的假象。

### 坑二十二：负路径用例必须配**变异检验**，否则"全绿"没有判别力
- **日期与来源**：同上。
- 新增失败路径用例 3 轮全绿 ≠ 它真的能发现问题。把生产 `ReaderActivity.kt` 的
  `saved = result is RecordResult.Inserted || result is RecordResult.Duplicate` 改成 `saved = true`
  （即"失败不再显示"）后重建，用例立刻
  `java.lang.AssertionError: 失败态未在面板上显示` ⇒ 证明有判别力。
- **做法**：任何"失败态/负路径"用例，交付前至少做一次反向变异，并在报告里附**变异后的原始失败行**；
  变异后**逐字节还原**（用 sha256 前后比对，不要靠肉眼或想当然）。

### 坑二十三：`useUnmergedTree = true` + `performClick()` 会点到**没有 OnClick 的 Icon 节点**，制造"空绿"
- **日期与来源**：2026-09-24，Work Order1 审计后 DEV 复核（翻页无事件用例）。
- 现象：`pageNavigationWithoutTappingAddsNoLookup` 连续 5 轮 `OK`，看起来证明了"翻页不产生事件"。
- 真因有两层，**只查一层会得出错误结论**：
  1. 该 fixture 的 `<spine>` 只有 1 个 `itemref` → `readingOrder size = 1` →
     `canGoPrevious=canGoNext=false`（`ReaderScreen.kt:303,309` 传入 `enabled=false`）。
  2. 但 `onNodeWithContentDescription(..., useUnmergedTree = true)` 命中的是
     **`Icon` 节点**，该节点 `disabled=false, hasOnClick=false` ——
     `performClick()` 因此**什么也没触发**。实测同一时刻 merged 树里 `disabled=true, hasOnClick=true`。
- **所以用例连"禁用按钮不产生日志"都没证明到**，只是"点了一个没有点击动作的节点"。
- **通则**：
  - 用 `useUnmergedTree = true` 取到带 `contentDescription` 的节点时，**必须确认它持有 OnClick**；
    要做"能不能点"的判定，用 **merged 树**（`useUnmergedTree = false`）或直接断言 `Disabled` 语义。
  - 负路径用例必须配**正控**：先证明"该动作在应当生效时确实生效"，再断言"不该生效时不生效"。
    只断言"增量为 0"而不证明"动作真的发出了"，等于没测。
- 注：本项目的 Compose 断言口径（`substring=false` + `useUnmergedTree=true`）是为兼容合并语义树
  而定的，**不能无条件沿用到需要判定可点击性的场景**。

### 坑二十四：给"无事发生"类用例补正控时，**同批的其它用例往往也是空绿**
- **日期与来源**：2026-09-24，Work Order1 裁决后 DEV 订正自测。
- 修完翻页用例后，顺手给**滚动**用例补了同款正控（"滚动确实改变了阅读位置"），
  立刻**失败**：`AssertionError: 滚动未改变阅读位置 … Actual: 0.0`。
  原因与翻页同源：样本正文仅 **189 字符**，单屏即可容纳，**没有可滚动溢出**，
  `scrollIntoView` 什么也滚不动。于是"事件增量为 0"同样只是"什么都没发生"。
- **通则**：
  1. 一处出现"空绿"，**要把同一批里所有形如『做了 X，某计数为 0』的用例全部过一遍正控** ——
     它们共用同一个 fixture 时，往往因同一个原因集体失效。
  2. **短样本（单屏可容纳）无法验证滚动与翻页**。要验证这两类动作，
     fixture 必须有**真实的可滚动/可翻页溢出**（同章多页），否则只能如实记"不可验证"。
  3. 直接调用 Readium `nav.goForward(animated=false)` **返回 `true` 也不代表位置变了**；
     必须核对 `currentLocator.progression` / `href` 的实际变化。
- **反向印证**：这次不是靠"再读一遍代码"发现的，而是靠**加正控**发现的 ——
  与坑二十三的"负路径必须配正控"是同一条纪律的第二次兑现。

### 坑二十五：`@get:Rule` 在**测试方法体之前**跑，方法体里设的注入永远是 null
- **日期与来源**：2026-09-25，IRM RWI-11 第一切片（词法解析故障注入）。
- 现象：`ReaderActivity.lexicalResolverOverride = fake` 写在 `@Test` 方法体第一行，
  但事件里始终没有失败码。加日志后实测工厂打印
  `factory: override=null`，正控用例报 `seen=[]`。
- 真因：JUnit4 顺序为 **构造测试类 → 应用 `@Rule`（启动 Activity、构造 ViewModel）→ 执行方法体**。
  方法体里赋值，对"构造期读取"的依赖已经太晚。
- **正确做法**：用 `RuleChain.outerRule(注入规则).around(composeRule)`，
  让注入规则先执行。改后日志显示
  `override=…Test$resolverFor$1`，用例转绿。
- **通则**：凡是"构造期消费"的注入点（静态 override、全局单例、DI 容器缓存），
  注入时机必须早于**创建被测对象的那个规则**；在方法体里设一律视为无效。
- **再次印证**：没有那个正控用例，这次会表现为"3 个用例全绿但什么都没测" ——
  空绿第三次被同一纪律拦下。

### 坑二十六：被调用方**抛异常**与**返回失败**是两条不同的路径，只测后者会漏掉"事件整个丢失"
- **日期与来源**：2026-09-25，IRM RWI-11 第一切片 QA 回流。
- 现象：DEV 的故障注入用例只让 fake **返回** `Failed(LEXICAL)`，全绿；QA 走查指出
  `ReaderLookupStore` 直接调 `lexicalResolver.resolve(tap)`，**若它抛异常，事件根本不会被构造**，
  raw 点击直接丢失。
- **实证**：补一条"抛异常"用例后，把 store 的 `try/catch` 去掉做变异检验，
  立刻出现 `lookup event count did not reach 1; actual=0` —— 确认原实现确实会丢事件。
- **通则**：故障注入必须覆盖**两类**失败：①被调用方返回失败结果；②被调用方抛异常。
  只测 ① 会漏掉②导致的"整条记录消失"，而后者恰恰是最严重的数据丢失。
  边界处（本例是"记录 lookup 事件"这个边界）必须把异常转成受控失败，且**不得把异常消息写入 payload**。
- 同类检查点：任何"外部依赖 + 本系统要留痕"的边界（写事件、存文件、发网络请求）都应确认
  异常路径是否仍留下可解释的记录。

### 坑二十七：日志/计数器清理不足会让"正控"本身空绿
- **日期与来源**：同上，QA 回流第 5 条。
- 正控用例依赖 companion 里的静态 `calls` 列表，但**没有每轮清空**；
  `calls.contains("man")` 可能读到上一轮甚至上一次仪器运行的残留值 —— 正控自己变成空绿。
- **做法**：①在注入规则的 `evaluate()` 进入前与 `finally` 里都重置计数；
  ②断言**本轮的增量**（`count == 1`）而不是 `contains`；
  ③仍要配变异检验（把注入改回"永远用生产实现"）确认它真会失败。
- **通则**：静态/全局状态做观测点时必须**显式重置 + 断言增量**；
  只断言"存在过"的观测点，跨用例运行时不可信。

### 坑二十八：**块内偏移无法单独定位块** —— 按块长选块会稳定错到第 0 块
- **日期与来源**：2026-09-25，IRM RWI-11 第二切片（locator/sentence 接线）。
- 现象：`DefaultWordPositionResolver` 用"遍历块、`偏移 < 块长` 即命中"来选块，
  多块场景下**永远返回第 0 块**（只要第 0 块够长，就能容纳任何较小的块内偏移）。
- 被抓方式：新写的 JVM 单测 `resolvesTheCorrectBlockAmongSeveral` 直接报
  `expected:<1> but was:<0>` —— **不是靠重读代码，是靠先写断言**。
- **根因**：`blockTextOffset` 是**块内**偏移，不是章节级偏移。
  多个块可以同时容纳同一个块内偏移量，长度信息**不足以**区分块。
- **正确做法**：用能与块序列同序的显式标识选块（本例是 JS `pathOf()` 产出的 `p[n]` 序号），
  序号越界就**如实判失败**，不要"就近取一个块"。
- **通则**：当两个坐标系（DOM 路径 vs 抽取后块序列、块内偏移 vs 章节偏移）混用时，
  先问"这个数属于哪个坐标系"，再决定能不能用它做唯一性判定；
  **不要用"看起来能对上"的近似规则代替唯一标识**。

### 坑二十九：跑设备测试前**必须**确认 `mWakefulness=Awake`
- **日期与来源**：2026-09-25，同上。
- 现象：新增用例后首次运行 **11/11 全失败**，报 `AssertionError: Reader has no visible WebView`。
  看起来像"改动把 Reader 打挂了"，实际是设备处于 `mWakefulness=Asleep`，
  WebView renderer 退出。
- **做法**：跑之前 `adb shell dumpsys power | grep mWakefulness`；
  必要时 `adb shell svc power stayon true` + `input keyevent KEYCODE_WAKEUP`。
- **通则**：**同一轮内多个用例以完全相同的方式集体失败**时，先怀疑环境，
  不要逐个去读产品代码 —— 与 `_shared/device-guide.md` 记录的是同一类陷阱。
  该轮应明确记为**无效环境轮次**，不得计入产品回归，也不要写进交付结论。

### 坑三十：改共享数据类的**参数顺序**会编译不过别人的测试
- **日期与来源**：2026-09-25，IRM RWI-11 第二切片 QA 回流（QA-002）。
- 现象：为加"块索引"给 `RawWordInteraction` 在中间插了个字段，
  结果 QA 独立测试的 `RawWordInteraction(surface, href, path, offset, "", "")`
  位置参数全部错位、编译失败；而 QA 测试属**独占区，DEV 不得修改** —— 等于把对方锁死。
- **做法**：新字段一律**追加到末尾并给默认值**，既有位置参数构造因此继续成立。
- **通则**：跨组共享的数据类/接口，**只允许在末尾追加可选字段**；
  调整顺序、改类型、改语义都要先确认所有调用方（尤其**你无权修改的那些**）。
- 附带教训：`StatementLocator.locate` 同样因改签名打断了 QA 的 `locate("Go!Next", 3)`；
  解法是**保留原重载**、新增更多参数的重载，而不是替换签名。

### 坑三十一：两个坐标系"看起来能对上"时，先证明它**唯一**再说
- **日期与来源**：同上（QA-002 的根本原因）。
- 现象：`blockPath` 的 `p[n]` 被拿来当"全章块序列下标"，`p[1]` 恰好对，
  `div[1]/p[1]` 就错到第 0 块。因为 `p[n]` 是**同标签兄弟序号**，
  而抽取块序列是**全章块级元素文档序**，且只为有自身内联文本的元素发块。
- **更关键**：`TextBlock` 不记录嵌套深度，`p[1]` 与 `div[1]/p[1]` 末段相同 ——
  该数据在原理上不可区分，再怎么调启发式都会在别的输入上翻车。
- **做法**：①换用真正唯一的标识（本例：JS 按抽取器同一规则产出块下标）；
  ②拿不到唯一键时，用**可核验的内容事实**做唯一性核对，**候选不唯一就显式失败**。
- **通则**：任何"路径/序号/名字 → 下标"的映射，先问两件事：
  ①两侧的计数口径是否**同源**？②拿不到唯一键时，失败是否比猜测更安全？
  本项目已多次栽在"近似能对上就当成能对上"（参见坑二十八）。
