<!-- PROMPT META
Name: IRM Handoff
Version: 2.0
Author Role: IRM Project Governance Maintainer
Model: WorkBuddy
Created: 2026-09-12
Updated: 2026-09-14
Target: Incoming Agent (next session)
Scope: IRM
-->

<!-- CHANGE LOG (newest first, keep last 3)
v2.0 2026-09-14 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=重写：补共享知识层必读、IRM-005 精确卡点、构建缓存坑修正、接手第一步的可执行命令
v1.0 2026-09-12 | role=Project Governance Maintainer | model=WorkBuddy | editor=orchestrator | note=首版交接
-->

# IRM 交接（HANDOFF）

> **接手顺序：先读本文件 → `_shared/` 四件套 → `workorders/registry.json` → 再干活。**
> 更新：2026-09-14 08:10
> **本文件不含生命周期状态；派单状态唯一权威是 `workorders/registry.json`。**

---

## 0. 开工前必做（否则白干）

**把工作区/工程根目录设为 `E:\IRM`（纯 ASCII）。**
`E:\lzq的文件\IRM` 是**废弃旧副本**（停在 09-10，缺 `:core:text-processing` 与 `:test-fixtures` 两个模块）。
09-10 出过一次事故：工作区指向旧副本，**那里的测试其实从未真正跑过**（build 产物是从别处拷来的）。
旧副本核查结论：**无任何独有内容**，可删除；仅其 `.workbuddy/` 已留档在
`E:\IRM\.workbuddy\stale-copy-archive-2026-09-14.zip`。
> 注意：旧副本此前删不掉，因为它被 WorkBuddy 当作工作区根目录占用（`Move-Item` 报"项正在使用中"）。
> 切换工作区到 `E:\IRM` 之后即可删除。

## 1. 30 秒上手

IRM = **从真实英文阅读行为中积累「可解释」词汇证据的、本地优先 EPUB 阅读器**（Android）。
不是 AI 阅读器，不是背词软件。规格基线 `IRM Implementation Specification v0.1.md`（工程内副本）。
派单制推进 IRM-001～025。**当前 DONE 6 个：001/002/003/004/010/011；IN_PROGRESS：IRM-005；BLOCKED 18 个（多数卡在 005）**。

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

## 3. 🔴 当前进行中：IRM-005（go/no-go 咽喉）

**这是唯一需要立刻推进的事。** 它决定 IRM-014 之后能不能开工。

### 已完成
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

### 验证证据（截至 2026-09-14 08:00）
```
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest
-> BUILD SUCCESSFUL
单测 24 个 0 失败：IrmDestinationTest 3 / Irm005AccountingTest 13 / Irm005TapTallyTest 8
```

### ❌ 未完成 / 卡点
- **A1~A8 验收数字一个都没有** —— `docs/spikes/IRM-005.md` 第 4 节的矩阵全部未跑。
- **根因：设备离线**。`adb devices` 返回空。
- R4 那一轮 reader-agent **被 429 限流打断，没返回报告**；其落盘代码我已独立复核（编译 + 单测全绿），
  但**「能编译」≠「验收通过」**，不得据此判 GO。

### 接手第一件事（设备一上线就执行）
```bash
export PATH="/usr/bin:/bin:$PATH"
export JAVA_HOME='D:\dev\jdk17'
export ANDROID_HOME='D:\dev\Android\Sdk'
"$ANDROID_HOME/platform-tools/adb.exe" devices        # 先确认有设备
pwsh -File E:\IRM\scripts\device-prep.ps1             # 或按 device-guide 手工预置
bash E:\IRM\scripts\run-instrumented-tests.sh
```
- **禁止**直接跑 `connectedDebugAndroidTest`（会撞 MIUI appops 重置 → 静默挂死）。
- 所有命令**显式加超时**（`timeout 600`）；UTP 的 `am_instrument_timeout` 是**一年**。
- **连跑两次**（验收 A8 要可重复性），两次数字都要留。
- **跑完把 pad 息屏**：`svc power stayon false` + `input keyevent 223`。
- 拿到数字后填 `docs/spikes/IRM-005.md` 第 8 节，出 **GO / CONDITIONAL GO / NO-GO** + 生产 bridge 约束。

### 判据（不许放水）
- A1 tap 映射 **≥98%**；分母 = 64（基线表），合成表分母 = 32（排除 4 条 `expectedToFail`）。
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

## 5. 语义铁律（违反会污染数据且不可修复）

- `TextOccurrence`（文本事实）≠ `ENCOUNTER_CONFIRMED`（行为近似）。预处理/预加载/快速翻页不产生 encounter。
- `UNOBSERVED` = `score == null && confidence == 0`，**绝不能写成 score = 0**。UI 只能说"未观察到"。
- `LocatorHash` **不含 progression**（否则改字号会重复计分）。
- `core/domain` 与 `core/text-processing` **不得**引用 `android.*` / `androidx.*` / `org.readium.*` / `com.irm.irm.*`，
  由 `DomainPurityTest` 强制。
- 任何算法/阈值变更都要新版本号，不得静默改写历史事件的解释。

## 6. 其它未决

- **旧副本 `E:\lzq的文件\IRM` 待删**：切工作区到 `E:\IRM` 后即可移除（已核查无独有内容 + 已留档）。
- **IRM-018 词典数据源许可未确认** → IRM-018/019 阻塞；未确认前只能用自制测试小词典。
- 可用设备：小米平板5 `M2105K81AC`（序列号 `2dc04571`，Android 13 / API 33 / arm64-v8a）。
  曾用的小米手机 `6f587f13` 因 USB 线接触不良弃用。

## 7. 提交历史（近期）

```
43b80a7 feat(IRM-005): 接入 Readium 3.0.0 并落地词交互尖刺（R1~R4）
7c7bcf7 feat(IRM-005): 建立词定位真值表与高风险合成语料
d063e93 chore(IRM): 补共享知识层并定稿 IRM-005 派单书
22a905b docs(memory): 记录真机门禁跑通与 MIUI 插桩测试铁律
99ac6c7 IRM-001/003 真机验收通过；修复 MIUI 插桩测试静默挂死
```
