# IRM 项目长期记忆

## 项目定位
Android-first、本地优先的英文 EPUB 阅读器，从真实阅读行为积累**可解释**词汇证据。不是 AI 阅读器，不是背词软件。规格基线：`Immersive Reading Mentor（IRM）— Implementation Specification v0.1.md`。开发按 IRM-001～025 派单推进，Phase 0 = 001~005。

## 工程约定
- 技术栈：Kotlin + Compose + Readium Kotlin Toolkit + Room；minSdk 23 / target 35 / JDK 17 / Gradle 8.9；依赖只在 `gradle/libs.versions.toml` 锁版本。
- 模块只有两个：`:app`（Android）与 `:core:domain`（纯 Kotlin JVM）。domain **禁止**引用 android/androidx/readium/com.irm.irm，由 `DomainPurityTest` 强制。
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

## 进度台账
- IRM-001、002、003 已完成；45 个单测全绿；androidTest 尚未执行过（需设备）。下一步是 IRM-004 语料与 IRM-005 Readium 交互 go/no-go（**必须真机**）。
