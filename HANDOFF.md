<!-- PROMPT META
Name: IRM Handoff
Version: 3.5
Author Role: IRM Project Governance Maintainer
Model: WorkBuddy
Created: 2026-09-12
Updated: 2026-09-15
Target: Incoming Agent (next session)
Scope: IRM
-->

<!-- CHANGE LOG (newest first, keep last 3)
v3.5 2026-09-15 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=第 3 节重写"接手第一件事"：新增「🔴 先解决设备连不上」（三层判定法 + setupapi.dev.log 会骗人 + 平板端四项确认 + 无线调试完整步骤与两个致命限制 + 必须单次 Bash 调用内跑完）；如实记录真机门禁首次尝试"因无线掉线失败、未取得任何结论"；第 1 节计数改为 IN_PROGRESS 2 并置顶设备阻塞；IRM-015 改为"子 agent 产出在途、未经任何验证"并列出 9 个待核文件
v3.4 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=坑 17 标注已修（尖刺单测移入 src/testDebug，:app:test 全绿 debug 36 / release 15）；第 4 节新增坑 19（插桩测试 assets 打进哪个 APK 取决于源集，且 test-fixtures/epub 已挂成 debug assets，别再复制）；第 3 节补"错误码不锁死、先当探针"的验收口径与 5 条预判
v3.3 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=IRM-006 开工：第 1 节计数改为 DONE 7 / IN_PROGRESS 1 / PENDING 1 / BLOCKED 16；第 3 节"接手第一件事"改为 IRM-006 进展与真机待办；第 4 节补坑 18（Readium 3.0.0 EPUB 封面必须走 linkWithRel）；第 7 节提交历史补 IRM-006 首轮
v3.2 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=同步状态口径：第 1 节改为"DONE 7 / PENDING 2 / BLOCKED 16"；第 3 节补全量 JVM 单测数字（80 个 / 16 类）、旧副本待删项改为已完成；第 4 节补坑 17（release 单测编译失败）；第 7 节提交历史补到 fb04492
v3.1 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=旧副本已删除：第 0 节改为"已清理 + 留档位置 + 两条教训（删除范围要写清、删除判定要复查路径）"
v3.0 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=IRM-005 结案（CONDITIONAL GO）：改写第 3 节为"已结 + 下一个可开工项"、补 5 个新坑、更新状态计数
-->

# IRM 交接（HANDOFF）

> **接手顺序：先读本文件 → `_shared/` 四件套 → `workorders/registry.json` → 再干活。**
> 更新：2026-09-14 12:05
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
派单制推进 IRM-001～025。**当前 DONE 7 个：001 / 002 / 003 / 004 / 005（CONDITIONAL GO）/ 010 / 011；
IN_PROGRESS 2 个：006（主干已建成，**卡真机验收**）、015（子 agent 产出在途、**未经任何验证**）；
BLOCKED 16 个。Phase 0 已 5/5 收口。**
（本节计数只为速览，**权威仍是 `workorders/registry.json`**。）

> ⚠️ **当前最大的阻塞不是代码，是设备连不上。** USB 在 Windows 物理层就不枚举，
> 无线调试能配对但会掉线。**接手先读第 3 节的「🔴 先解决设备连不上」**。

对外汇报稿见 `docs/reports/IRM-项目进度汇报-2026-09-14.md`（自包含，可直接转发给外部评审 AI）。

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

### 接手第一件事：把 IRM-006 的真机那道门过了

IRM-006（Atomic EPUB Import and Bookshelf）**主干已建成并转 IN_PROGRESS**，
DoD 要求"真机从文件选择到打开入口完整"，**这一步至今没做完**。

#### 🔴 先解决「设备连不上」—— 这一项卡了整整一个会话

**USB 路径：Windows 那一侧完全感知不到平板。** 不是驱动、不是 adb、不是授权，
是物理层就没建立。判定按"逐层更底层"的顺序查，实测有效：

1. `adb devices` → 空
2. Windows PnP 设备类 → `WPD` 与 `AndroidUsbDeviceClass` **全空**；
   USB 列表里只有键鼠/麦克风/蓝牙 → 电脑没看到任何新设备进来
3. `C:\Windows\INF\setupapi.dev.log` 的**最后修改时间** → 用它判断有没有插拔事件。
   ⚠️ **时间戳会骗人**：本轮它跳了一次，解码后发现是 **Xbox Gaming Services 在重装自己的驱动**
   （`xvdf.inf` / `gameflt.inf`）外加一条 Hyper-V 的 `ROOT\VMBUS`，**跟平板毫无关系**。
   **必须看内容，不能只看 mtime。**（该文件是 UTF-16LE，从尾部截取再 decode 容易错位成乱码汉字。）

**平板端要确认的四件事**：屏幕解锁；通知栏「正在通过 USB 充电」→ 改成「传输文件 (MTP)」；
开发者选项 → USB 调试已开；**默认 USB 配置选 MTP，不要选 USB 网络共享**
（后者是 RNDIS 把平板当网卡共享移动数据，跟 adb 无关，选了反而连不上）。
注意 **默认 USB 配置只对下一次插入生效，改完必须拔掉重插**；
重插时平板会弹「允许 USB 调试吗」，勾"一律允许"——这个弹窗只在亮屏解锁时出现，
漏了就得去开发者选项「撤销 USB 调试授权」重来。
> 本项目前状态：**用户已把平板默认 USB 配置改成 MTP，但"重插后是否真的能连上"尚未验证。**
> 另有已知事实：**同一根线连手机是能连上的**，所以线材本身没问题，毛病锁死在平板端的 USB 用途设置。

**无线调试（能配对成功，但会掉线，只当备胎）**：
1. 平板：开发者选项 → 无线调试 → 「使用配对码配对设备」→ 记下 IP / 配对端口 / 6 位配对码
2. `printf '<配对码>\n' | adb pair <IP>:<配对端口>` —— 配对码可以**管道喂**，不必交互。
   成功会打印 `Successfully paired to ... [guid=adb-2dc04571-...]`，
   guid 里含序列号，可当场确认连的是不是目标机
3. **连接端口 ≠ 配对端口**，且随机、每次开都可能变。`5555` 直接被拒；
   `adb mdns services` 在校园网里**发现不到**（mDNS 被拦）→ **直接扫端口**：
   用 `socket.connect_ex` 并发扫 30000–45000，实测约 100 秒出结果
   （本轮扫到 34543 是 adbd，36649 是干扰项）。比让用户再跑一趟看屏幕快得多。

**⚠️ 无线调试的两个致命限制（本轮都踩到了）**：
- **平板休眠或 Wi-Fi 一断，无线调试会话就终止**，IP 与端口都会变，报错是 `10060 连接超时`。
  **它不适合跑长测试**——全量插桩要 15 分钟以上。
- **adb daemon 一重启就丢光全部无线连接**（USB 不受影响，会自动重连）。
  本机 Bash 工具**每次调用结束会回收子进程**，daemon 跟着没了，所以表现为"每次 adb 都 daemon not running"。
  → **必须在同一次 Bash 调用内完成 `connect` + 编译 + 安装 + `am instrument`**，拆开必掉线。

**结论：优先把 USB 修通**，无线只作应急。

#### ⚠️ 本轮真机门禁的尝试结果：**没有结果，不许当通过**

一次完整尝试（connect → 编译 → 安装 → instrument，超时放宽到 1800s）跑到约 28 分钟后
**因无线掉线而失败**；后台任务输出已被回收，**没拿到任何测试结论**。
所以下面「未验证」清单**一条都没消掉**——不许把这次尝试记成通过，也不许记成测试失败。

#### 连接修好之后怎么跑

```bash
export ANDROID_SERIAL=<设备序列号或 IP:端口>
bash scripts/run-instrumented-tests.sh        # 会带上 BookImportMatrixTest（5 类用例）
```

然后**手动走一遍**：SAF 选一个 .epub → 书架出现 → 点卡片能进打开入口。
（脚本判定逻辑是对的：只认 `OK (N tests)` / `FAILURES!!!`，**不看** `INSTRUMENTATION_CODE: -1`。）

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

**验证证据**：app JVM 单测 **36 个 0 失败**（新增 `BookImporterTest` 12 个），
全工程 87 个 0 失败；`lintDebug` 零新增 Error（`abortOnError=true` 通过）；`assembleDebug` 通过。

#### ⚠️ 未验证（设备离线，不许声称通过）

- 语料导入矩阵 `BookImportMatrixTest`：3 本合法书 READY + fixed-layout 拒绝 + 去重 + 删除级联，
  这四类是**强断言**，跑出来就该绿。
- **5 个损坏样本：只断言"必须被拒绝 + 库里不留行 + `filesDir/books` 不残留 `.import-*`"，
  具体错误码先当探针**——实际码打进 logcat，tag `IRM006_CORPUS`，跑完再据实固化为强断言。
  原因：`test-fixtures/README.md` 只规定"应被拒绝"没规定码，码的归属取决于 Readium 在哪一阶段失败；
  未经实测就锁死期望值，不一致时就会去改期望值迁就实现。
  固化时**必须在提交信息写明"依据是实测"**。预判已写在测试的文档注释里，其中
  `corrupt-missing-container` 早先误写成 CONTAINER，按失败阶段推应是 **PACKAGE**（最可能是错的）。
- SAF 选择路径（插桩测试里造不出 content URI，矩阵里把来源换成了 assets）。
- 封面能否真的取到（走 `linkWithRel("cover")` 读原始字节，见坑 18）。

#### IRM-015：子 agent 产出在途，**未经任何验证**

| 派单 | 内容 | 状态 |
|---|---|---|
| **IRM-015** | Idempotent Learning Event Recorder（`domain/events`、`data/events`） | 子 agent 于 2026-09-15 01:07 派出，已落盘 9 个文件；**未提交、未编译、未跑单测** |

已落盘（**我没逐行读过，一条都没验证过**）：
- domain 主体：`core/domain/src/main/kotlin/com/irm/domain/model/Events.kt`、
  `.../domain/events/LearningEventFactory.kt`、`.../domain/ports/EventRecorder.kt`
- domain 测试：`.../domain/events/LearningEventFactoryTest.kt`、`.../domain/LearningEventContractTest.kt`
- data 层：`app/src/main/java/com/irm/irm/data/events/`（`EventLocalSource.kt`、`EventMappers.kt`、
  `RoomEventLocalSource.kt`、`RoomEventRecorder.kt`）
- 另有改动：`app/src/main/java/com/irm/irm/data/local/db/IrmDaos.kt`

**接手后必须做的**：读 diff 判断是否靠谱 → 跑 `./gradlew :app:testDebugUnitTest` 与
`./gradlew :core:domain:test` → 绿了再提交（带 `Editor-Role/Model/WorkOrder` trailer），
不绿就修或整体退回。**在验证通过之前，IRM-015 一律不成立。**
特别注意规格可能没定义的地方（事件类型、`dedupeKey` 构成规则），子 agent 若自己拍板过，
要**逐条核对这些假设**并写进 ADR 或注释。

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

## 5. 语义铁律（违反会污染数据且不可修复）

- `TextOccurrence`（文本事实）≠ `ENCOUNTER_CONFIRMED`（行为近似）。预处理/预加载/快速翻页不产生 encounter。
- `UNOBSERVED` = `score == null && confidence == 0`，**绝不能写成 score = 0**。UI 只能说"未观察到"。
- `LocatorHash` **不含 progression**（否则改字号会重复计分）。
- `core/domain` 与 `core/text-processing` **不得**引用 `android.*` / `androidx.*` / `org.readium.*` / `com.irm.irm.*`，
  由 `DomainPurityTest` 强制。
- 任何算法/阈值变更都要新版本号，不得静默改写历史事件的解释。

## 6. 其它未决

- **⚠️ 跨块级词边界待拍板**：IRM-005 实测 Readium 的 `Locator.Text` 会跨 `<p>` 边界拼接文本
  （`green`+`house` → `greenhouse`），4/4 命中。**"词边界是否允许跨块级"必须在规格层面明确**，
  否则 IRM-013 的词匹配会把读者没看过的"词"计入证据。归属：IRM-009。
- **A5（链接不破坏）无有效证据、A7（内存增量）未测**：均在 IRM-014 开工前补，需设备。
  补测前先修 complex-markup 的标定流程（该轮残差 `meanCssPx=15.67`，其余三本 ≤0.65）。
- **旧副本已清理完毕**（2026-09-14，用户确认后进回收站）。留档与教训见第 0 节。
- **IRM-018 词典数据源许可未确认** → IRM-018/019 阻塞；未确认前只能用自制测试小词典。
- 可用设备：小米平板5 `M2105K81AC`（序列号 `2dc04571`，Android 13 / API 33 / arm64-v8a）。
  曾用的小米手机 `6f587f13` 因 USB 线接触不良弃用。
  **2026-09-14 实测：平板拔掉时 Windows 侧连 USB 设备都不会枚举**（不是驱动/授权问题）——
  排查"设备离线"先看 PnP 有没有 Android 设备，再看 adb。

## 7. 提交历史（近期）

```
fb04492 chore(IRM): 删除废弃旧副本，留档精简归档并记录两条教训
16a05a0 docs(memory): 记录 IRM-005 真机结案过程与新学到的工具链坑
5bc9741 docs(IRM-005): 真机矩阵两轮跑通，结案 CONDITIONAL GO
644766f fix(IRM-005): 修复 navigator 挂载与装饰监听时序，堵住测试脚本三处假信号
e26df93 docs(IRM): 重写交接文档，锁定 IRM-005 接手入口
43b80a7 feat(IRM-005): 接入 Readium 3.0.0 并落地词交互尖刺（R1~R4）
7c7bcf7 feat(IRM-005): 建立词定位真值表与高风险合成语料
d063e93 chore(IRM): 补共享知识层并定稿 IRM-005 派单书
22a905b docs(memory): 记录真机门禁跑通与 MIUI 插桩测试铁律
99ac6c7 IRM-001/003 真机验收通过；修复 MIUI 插桩测试静默挂死
```

> **HEAD = `fb04492`**（2026-09-14）。结案轮的四处动作依次见上表：修复 navigator 挂载/监听时序（`644766f`）
> → 跑通两轮矩阵并结案（`5bc9741`）→ registry IRM-005 `IN_PROGRESS → DONE`、IRM-006 转 PENDING（随 `5bc9741`）
> → 本文件升 v3.x。
> 本文件 v3.2 与 `docs/reports/IRM-项目进度汇报-2026-09-14.md`、`_shared/lessons-log.md` 新增的坑 17
> 属**同一批次，尚未提交**。
