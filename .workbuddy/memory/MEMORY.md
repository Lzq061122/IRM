# IRM 项目长期记忆

## 项目定位
Android-first、本地优先的英文 EPUB 阅读器，从真实阅读行为积累**可解释**词汇证据。不是 AI 阅读器，不是背词软件。规格基线：`Immersive Reading Mentor（IRM）— Implementation Specification v0.1.md`。开发按 IRM-001～025 派单推进，Phase 0 = 001~005。

## 工程落点（唯一真源）
- **`E:\IRM`**（纯 ASCII 路径，已 git 化）。`E:\lzq的文件\IRM`（中文路径，Obsidian 工作区）与 `E:\IRM_ascii` 均已废弃/删除，中文路径那份**停在 09/08，缺少 text-processing 与 test-fixtures 两个模块**。
- 治理四件套在真源根目录：`AGENTS.md` / `WORKFLOW.md` / `AGENT_CONTEXT.md` / `HANDOFF.md`；复盘台账 `_shared/lessons-log.md`。
- **派单状态唯一权威 = `workorders/registry.json`**，优先于任何文档题头与会话记忆（2026-09-12 建立）。

## 工程约定
- 技术栈：Kotlin + Compose + Readium Kotlin Toolkit + Room；minSdk 23 / target 35 / JDK 17 / Gradle 8.9；依赖只在 `gradle/libs.versions.toml` 锁版本。
- 模块四个：`:app`（Android）、`:core:domain`、`:core:text-processing`、`:test-fixtures`，后三个是纯 Kotlin JVM。domain **禁止**引用 android/androidx/readium/com.irm.irm，由 `DomainPurityTest` 强制。
- 依赖方向：UI → domain ports；data/reader-readium/text-processing → domain 抽象。LearnerModel 与 InterventionEngine 不互相调用。
- 时间统一 UTC epoch ms（`IrmInstant`），时钟注入（`Clock`），禁止在接口内部取当前时间。ID 用 value class，occurrence/token ID 由内容 hash + 位置 + 词形派生（确定性）。

## 语义铁律（不要违反）
- `TextOccurrence`（文本事实）≠ `ENCOUNTER_CONFIRMED`（行为近似）。预处理/预加载/快速翻页不产生 encounter。
- `UNOBSERVED` = `score == null && confidence == 0`，**绝不能**写成 score = 0；UI 文案只能说"未观察到"，不能说"不认识"。
- 稳定位置用 href + text context；`LocatorHash` 不含 progression（否则改字号会重复计分）。
- 未查词只是封顶的弱证据；lookup 表示"本次需要帮助"，不是"不会"。
- 任何算法/阈值变化都需要新版本号，不得静默改写历史事件的解释。

## 本机环境
- JDK 17 → `D:\dev\jdk17`（JAVA_HOME 已设）；Android SDK → `D:\dev\Android\Sdk`（ANDROID_HOME 已设，含 android-35 / build-tools 35.0.0 / platform-tools）；已装 Android Studio。
- 环境变量：PowerShell 5.1（不支持 `&&`）；构建时显式 `export JAVA_HOME='D:\dev\jdk17'`。**不要设 GRADLE_USER_HOME**，D 盘缓存目录会"拒绝访问"，用默认 `C:\Users\Administrator\.gradle`。
- 已实测：**中文工程路径会导致 Gradle 测试 worker 报 ClassNotFoundException**（classpath URL 编码），必须用纯 ASCII 路径构建。`gradle.properties` 里的 `android.overridePathCheck=true` 只是为了绕过 AGP 的路径拒绝，不解决该问题。
- 三个源：dl.google.com、plugins.gradle.org、repo1.maven.org 可达；developer.android.com 被拦。curl 下载大文件用 `--http1.1 -C -` 续传。

## 版本锁（catalog）
- AGP 8.7.3 / Kotlin 2.0.21 / Gradle 8.9 / Compose BOM 2024.12.01 / minSdk 23 / compileSdk+targetSdk 35 / buildTools 35.0.0。
- 图标用 `material-icons-extended`（core 只有 49 个图标，没有"书"类）。

## 进度台账（2026-09-13 核对 registry）
- **DONE 4**：IRM-002 / 004 / 010 / 011。**VERIFY 2**：IRM-001、003（真机启动与 androidTest 从未执行）。**PENDING 1**：IRM-015（依赖已满足，可立即开工）。**BLOCKED 18**。
- 单测 45 个全绿（domain 31 + app 2 + text-processing 7 + test-fixtures 5），最近一次 2026-09-12 03:01。
- 两大阻塞：① **无真机**（IRM-005 go/no-go 级联阻塞 006~009/013/014/016/017/019~025）；② **词典许可未确认**（IRM-018/019）。
- AVD 不可用原因：`Sdk\system-images\android-34\google_apis_playstore\x86_64\` 是空壳（仅 .installer），需补 1.5~2GB 镜像；且 IRM-005 按规格必须真机，模拟器过不了关口。
- IRM-010/011 有意偏离依赖顺序：纯 JVM NLP 内核自底向上先行，与 IRM-009 的集成推迟到 IRM-013。
- IRM-011 指标（独立 gold 语料 366 条、难例 44.3%）：precision 98.6% / recall 99.5%（门槛 97%/95%）；难例子集 precision 96.9%，根因无 POS 消歧，属规格 Non-Scope。
