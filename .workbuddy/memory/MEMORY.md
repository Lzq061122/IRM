# IRM 项目长期记忆

> 状态类事实以 `workorders/registry.json` 为准；一手数据以 `docs/spikes/IRM-005-v01-report.md`
> 与 `.workbuddy/memory/YYYY-MM-DD.md` 为准。本文件只留跨会话有用的结论与环境约定。

## 项目定位
Android-first、本地优先的英文 EPUB 阅读器，从真实阅读行为积累**可解释**词汇证据。不是 AI 阅读器，不是背词软件。
规格基线 `Immersive Reading Mentor（IRM）— Implementation Specification v0.1.md`；派单 IRM-001~025，Phase 0 = 001~005。

## 工程落点
- **唯一真源 `E:\IRM`**（纯 ASCII，已 git 化）。旧中文路径副本已删，留档 `.workbuddy/stale-copy-source-archive-2026-09-14.zip`。
- 治理四件套在根：`AGENTS.md` / `WORKFLOW.md` / `AGENT_CONTEXT.md` / `HANDOFF.md`；复盘台账 `_shared/lessons-log.md`。
- **派单状态唯一权威 = `workorders/registry.json`**（优先于文档题头与会话记忆）。
- 共享构建文件（`settings.gradle.kts` / `build.gradle.kts` / `libs.versions.toml` / `gradle.properties` / `registry.json`）
  **编排层独占**，Agent 不得改；也不要自行 commit（提交由编排层统一做）。

## 工程约定
- Kotlin + Compose + Readium **3.0.0**（勿升级）+ Room；minSdk 23 / target 35 / JDK 17 / Gradle 8.9；版本只在 `gradle/libs.versions.toml`。
- 四模块：`:app`（Android）、`:core:domain`、`:core:text-processing`、`:test-fixtures`（后三者纯 Kotlin JVM）。
- domain / text-processing 禁引 `android.*` / `androidx.*` / `org.readium.*` / `com.irm.irm.*`（`DomainPurityTest` 拦截）。
- 依赖方向：UI → domain ports；data/reader-readium/text-processing → domain 抽象。LearnerModel 与 InterventionEngine 不互相调用。
- 时间统一 UTC epoch ms（`IrmInstant`）＋时钟注入；ID 用 value class，occurrence/token ID 由 hash+位置+词形确定性派生。

## 语义铁律（违反即污染数据）
- `TextOccurrence`（文本事实）≠ `ENCOUNTER_CONFIRMED`（行为近似）。预处理/预加载/快翻页不产生 encounter。
- `UNOBSERVED` = `score == null && confidence == 0`，**绝不写成 0**；UI 只说"未观察到"。
- `LocatorHash` **不含 progression**（否则改字号重复计分）。未查词只是封顶的弱证据。
- 算法/阈值变更必须升版本号，不得静默改写历史事件的解释。

## 本机环境
- JDK 17 `D:\dev\jdk17`；SDK `D:\dev\Android\Sdk`（android-35 / build-tools 35.0.0）。构建需显式 `export JAVA_HOME='D:\dev\jdk17'`；**不要设 GRADLE_USER_HOME**（D 盘缓存拒绝访问）。
- 源可达：dl.google.com / plugins.gradle.org / repo1.maven.org；developer.android.com 被拦。curl 大文件用 `--http1.1 -C -`。
- **中文工程路径 → Gradle 测试 worker `ClassNotFoundException`**，`android.overridePathCheck=true` 不解决。
- PowerShell **stdout 会 100% 丢失**（只留 exit code）→ 取输出用 **Bash 工具**（此时须 `export PATH="/usr/bin:/bin:$PATH"`）。
- 设备：真机小米平板5 `2dc04571`（`M2105K81AC / elish / Android 13 / API 33 / arm64-v8a`，MIUI V816）；AVD `IrmApi35`（API 35）备用，**须 `run_in_background` 常驻**（`nohup &` 会被回收）。
- 复跑插桩前必记：`settings get system user_rotation`（0 竖 / 1 横）+ logcat `oracleViewport` 的 `columnCount`——**方向/列数会改变测试结果**。

## 设备插桩铁律（MIUI：违反必静默挂死）
- **不要直接 `./gradlew connectedDebugAndroidTest`**：UTP 重装 APK → MIUI 重置 appops → `MIUIOP(10021)` 回 `ignore` → 卡「启动应用/是否允许」弹窗；`am_instrument_timeout` 是一年，不会自失败。
- 正确路径：先 `scripts/device-prep.ps1`，再 `bash scripts/run-instrumented-tests.sh`（编译→装 APK→设 appops→`am instrument`）。
- 必备前置：① `appops set com.irm.irm.debug 10021 allow`（**每次重装后重设**；真机对 `…debug.test` 静默失败；**AVD 无此 op，必报 Bad operation #10021，属预期，跳过**）；② 屏幕常亮 `svc power stayon true` + `input keyevent 224`，三项动画缩放 1.0；③ 加超时（默认 900s）。跑完息屏：`svc power stayon false` + `input keyevent 223`。
- 诊断：卡住看 `dumpsys activity activities | grep topResumedActivity`（出现 `com.miui.securitycenter/...ConfirmStartActivity` 即此坑）+ `appops get <pkg> | grep 10021`。设备离线先查 USB 物理层是否枚举。

### 脚本层"让结果说谎"的三个坑（已修）
- POSIX 路径喂原生 `adb.exe` → **静默不装**：必须 `cygpath -w` 转 \; 并检查输出含 `Success`。
- **`timeout 300 <shell 函数> ...` 报 `failed to run command`** → 两轮 `am instrument` **静默空跑**，
  却看不出失败。带超时的 adb 必须写**全路径命令**（不能用 `A()` 函数别名），
  且必须断言输出含 `OK (` / `FAILURES!!!`。
- 不查 `gradlew` 退出码 → 编译失败时拿陈旧 APK 跑。
- `INSTRUMENTATION_CODE: -1` **不是成功标志**（全挂也是 -1）：必须解析 `OK (N tests)` / `FAILURES!!!`。

## 取数铁律（防假绿）
- 判"绿"必须逐个校验 `build/test-results/**/TEST-*.xml` 的 **mtime 落在同一运行窗口**（增量会拼假绿）；别用聚合任务 `gradlew test`。
- **必须按子目录取数**：`app/build/test-results/` 下 `testDebugUnitTest/`（新）与陈旧的 `testReleaseUnitTest/` 并存，对整个目录求和会虚高。
- "没测到"一律记 `null`，**绝不落成 `0`**（`count{}`/`sum()`/默认初值三个漏点）——与 `UNOBSERVED` 同源。

## 进度台账（2026-09-16）
- DONE 11：001 / 002 / 003 / 004 / **005（CONDITIONAL GO）** / 006 / 009 / 010 / 011 / 012 / 015。
  IN_PROGRESS 1：**013**（派单书已落盘 `docs/qa/IRM-013/dev-workorder.md`，三切片代码未产出，**当前最高杠杆**）。
  PENDING 1：007（无阻塞，可与 013 并行）。BLOCKED 12：008 / 014 / 016~025。
- 关键路径：013 → 014 → 016 → 017 → 019/020 → 021/022 → 023 → 024 → 025。
  外部阻塞：① 词典数据源许可未确认（018/019，连带锁 020~024）；② 真机（仅 025 非真机不可）。
- 门禁基线：JVM 全模块 **190 用例 / 0 失败**（app 113 + domain 46 + text-processing 26 + fixtures 5，2026-09-17 00:33 `--rerun-tasks`）；`:app:lintDebug --rerun-tasks` 41 issues / 0 Error。⚠️ **release 未复跑，不得引用其数字**；⚠️ **lint 也必须 `--rerun-tasks`**（否则报告 mtime 停在上一轮 → 读的是陈旧报告）。

## IRM-005 关键结论（go/no-go 咽喉）
- 两条硬约束（已挂 013/014，013 沿用即可不再讨论）：
  ① 词级命中消歧用**事件 `point` + 词自身字符级 rect 求交**，不得依赖装饰 rect（ADR 已定）；
  ② Readium `Locator.Text` 会跨块拼接 → **块边界 = 硬词边界**（ADR-0009）。
- **Readium 命中机制**（读 minified `readium-reflowable.js` 实证）：click 对每组 `items.reverse()` 逐个做 `getBoundingClientRect()` **矩形包含**，**第一个命中者胜出** → 从装饰 overlay 中心施测会稳定落到 DOM 序靠后者。改到目标词字形中心后 30/32 → 32/32。**两数字量的不是同一件事，不得说成"原门槛现已通过"。**
- 判据改造成果（只改 `app/src/debug` + `testDebug`，**产品代码未动**）：预注册正文 oracle（`irm005-oracle.json`，钉 sha256 `74070c58…683c32`）+ 设备侧字符 Range + `caretRangeFromPoint` 独立确认；装饰 rect 降级为诊断量；8 类判定只有 `VERIFIED` 进分子；新增 `accuracyFixed()`（固定分母 96/4/4/3/5，漏测不缩分母）；能力分四栏，**代码里不存在总 GO**。
  - `CALIBRATION_SUSPECT`：标定自洽性坏（scale 偏 dpr >1% 或 `offset < -8.0`）→ **单列、不进 explicitFailures**（工具问题不写成产品缺陷，也不算通过）。
  - 跨排版 `column-count` 成常驻维度（第 3 栏：`NOT_MEASURED_IN_V01` / `INCONCLUSIVE` / `FAIL` / `PASS`）；列数解析失败给 `null` 不猜 1；**列分母 ≠ 全局预注册固定分母，不得互相套用**。
- **三种条件下的实测（不得互相混读）**：
  AVD 竖屏（单列）**96/96 VERIFIED**；真机横屏（`col=2`）**84/96**；真机竖屏 **94/96**。
  AVD 单列的跨排版栏如实报 `INCONCLUSIVE`，是工具自检通道，**不是产品达标证据**。
- **几何测量通道（2026-09-17，`Irm005Geometry` + `Irm005GeometryProbeTest`，报告 §9.3）**：
  不点击、只量"目标词字形中心被几个装饰 rect 覆盖"+ 相交面积/IoU + 按命中规则推出的 `predictedWinner`。
  AVD 竖屏 26 条零重叠（与 96/96 自洽）；AVD 横屏第 3 页量到 `s026` 装饰**跨两行** →
  bounding box 膨胀成 537x43 的大 box → 盖住 `s023`/`s025` 中心 → 必然误中 `s026`。
  **真因 = 装饰跨行 ⇒ bbox 膨胀 ⇒ 覆盖邻居中心；哪些词跨行由排版决定**（解释恒 2/32）。
  → 正面支持硬约束①（字符级 rect 求交）。
- **几何通道已真机复测（2026-09-17，真机 `2dc04571` 横竖两轮 `OK (1 test)`）**：
  真机横屏 col=2 → 多重覆盖 `s015/s016/s017`（→`s018`，盒宽 470.1px）；
  真机竖屏 col=1 → `s023/s024/s025`（→`s026`，盒宽 566.1px）；AVD 竖屏 col=1 **零重叠**。
  **两端同构，缺陷①几何证据闭合。**
  ⚠️ **真因口径**：是**行宽导致的断行位置**决定哪个词跨行，**`column-count` 只是代理量不是因果量**
  （AVD 竖屏与真机竖屏同为 col=1，结果却是 0 与 3）。不得写成"双列导致失败"。
  ⚠️ **`predictedWinner` 是保守上界，不是点击结果预测器**：几何预测 3 条，实测真误中 2 条，
  多出的**恒为三个连续词里的中间那条**（横屏 `s016`、竖屏 `s024`），且 caret 独立确认也落在自己身上，
  横屏 round1/round2 两次一致 → **"union bbox 覆盖中心 ⇒ DOM 序最大者胜"有反例，模型不完整**。
  存在性证据（覆盖/IoU/膨胀）与预测器**必须分开写、分开读**。
- **两个产品侧真实缺陷（至今未解决）**：
  ① **装饰跨行导致 bbox 膨胀盖住邻居中心**→错目标（横屏 `s015/s017→s018`、竖屏 `s023/s025→s026`，**恒 2/32**）——**已有独立几何证据**（AVD + 真机两端）；⚠️ 命中规则反例未查明，见上；
  ② **跨块假词 4/4 误中**，AVD 竖屏 / 真机横屏 / 真机竖屏三种条件**全部复现**——唯一的"设备无关稳定缺陷"。
- 其它缺口：A5（链接不破坏）无有效证据、A7 内存增量未测（014 开工前补，需设备）；V02/V03 全未做。
- **§11 裁决项现状（2026-09-17）**：原六项仍待 GPT 裁决；**§11-6 已收敛**为「生产侧是否允许一个装饰跨行」
  A/B 二选一（A 允许→014 必须字符级 rect 消歧；B 不允许→013 逐行切分，但引入"一词多装饰"身份问题）；
  **新增 §11-7**：命中规则反例 ⇒ **013/014 消歧设计不得建立在现有 union-bbox 模型上**。

## 2026-09-17 起的分工（外部 HY4 开工指令，已落 `docs/handoff/2026-09-17-IRM-007-P0-开工交接.md`）
- **P0 = IRM-007** 阅读器外壳 / TOC / 阅读偏好（registry：PENDING 无阻塞，依赖 006 已 DONE）。
  P1 = **IRM-013 切片 S1**（纯词汇匹配内核）并行。→ **最高杠杆从 013 移到 007**。
- **013 红线（最高优先约束）**：**IRM-009 Stable Anchor 正在一级审计** → 审计结论前**不得固化**
  occurrence identity / Stable Anchor 语义 / anchor persistence contract / occurrence DB schema /
  JS bridge 侧 anchor 语义。**能做的只有 S1 纯匹配内核**（不落库、不定 anchor 语义、不改 schema）。
- **007 边界**：不碰 014 / encounter / lookup / 高亮 / Familiarity Model；
  **不得因 `app/src/debug` 里有 spike 代码就复制成生产架构**（005 仍在独立审计、且是 CONDITIONAL GO）。
- **档案缺口（要记住）**：`docs/qa/` 下**没有 IRM-007 派单书**（只有 005/012/013）。
  007 的权威来源 = registry 那一条 note + 规格 §IRM-007；开工前须向编排层确认派单书是否另行下发。
- **交接件目录约定**：`docs/handoff/`（与 spikes / qa / adr / reports 并列）放**可独立执行的开工交接提示词**；
  `docs/spikes/IRM-005-v01-session-handoff.md` 是**会话级**交接，二者性质不同不要混。

### fault injection 教训（已沉淀为通则）
- 注入点**必须是页面自报坐标 `o2`**，不能是采样屏幕坐标 `s2`：两点标定在数学上恒等自洽（分子分母同比例变化，scale/offset 纹丝不动）→ 挪注入点是 no-op。
- **初版错误方案在 JVM 单测里是"绿"的**：fixture 组合出了设备上不存在的情形。**fixture 比产品更容易骗过你**：必须把物理一致/不一致两面都钉住，并对不一致组合显式标注"设备上不可能"。
- 阈值 `offset` 从 `-1.0` 调到 `-8.0`（`-1.1` 是采样噪声，真机真坏样 `-31.0`）：**阈值须落在信号与噪声之间，"更严"≠"更好"**。
- A/B（同 APK 同书）：注入轮 `accProbed=1.0000`（可读作 reader 没问题）、`calibSuspect=7`、`accFixed=0.65(invalidated)`；干净轮 `accFixed=1.0000`。**注入轮结论不得当产品证据。**

## 其它模块要点
- IRM-001：冷启动 832ms。IRM-003：FK 拒孤儿行、contentHash/dedupeKey 唯一、事务回滚、级联删除、10 索引齐全。
- IRM-009（内核 `d656af9` + 适配器 `c9e566d`）：真缺陷是 `resolveLink` 按 `spineIndex` 兜底 → 把"读不到"伪装成 OK 并读成另一章。**通则：身份匹配失败不要拿"位置"兜底**。`verify.ps1` 门禁现六任务。
- IRM-010/011：纯 JVM NLP 内核先行，与 009 集成推迟到 013。011 指标 precision 98.6% / recall 99.5%（门槛 97%/95%）。
- IRM-012（`de59444` + QA `480bdb9`）：`data/vocabulary` + `feature/vocabulary_import`。仲裁 A-001（`totalLines` 不含表头、`RejectedRow.lineNumber` 用物理行号）、A-002（DEV 越界改 KDoc，降级不阻断）。
