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
