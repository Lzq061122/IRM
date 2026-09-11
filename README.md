# IRM — Immersive Reading Mentor

> 一个"能从真实英文阅读行为中积累可解释词汇证据的本地优先 EPUB 阅读器"。
> 规格基线：`Immersive Reading Mentor（IRM）— Implementation Specification v0.1.md`
> 架构决策：[`docs/adr`](docs/adr/README.md)

---

## 1. 当前进度

| 派单 | 标题 | 状态 |
|---|---|---|
| IRM-001 | Android Project Bootstrap & Quality Gate | ✅ 完成（待真机构建验证） |
| IRM-002 | Domain Vocabulary and Architecture Contracts | ✅ 完成（待真机构建验证） |
| IRM-003 | Room Schema v1 and Migration Harness | ⬜ 下一个 |
| IRM-004 | Fixed EPUB and NLP Test Corpus | ⬜ |
| IRM-005 | Readium Word Interaction Feasibility Spike | ⬜ go/no-go 关口 |

---

## 2. 环境要求

| 项 | 版本 | 说明 |
|---|---|---|
| JDK | **17**（Temurin/Adoptium 建议） | Gradle 与 AGP 8.7 的要求，设好 `JAVA_HOME` |
| Android SDK | compileSdk **35**，build-tools 随 SDK Manager 默认安装 | `local.properties` 里指向 SDK 目录（该文件不入库） |
| Gradle | **8.9**（已随 wrapper 提供） | 首次执行会自动下载 distribution |
| Kotlin | 2.0.21（AGP 8.7.3 / Compose BOM 2024.12.01） | 见 `gradle/libs.versions.toml` |
| 真机 | Android 6.0（API 23）及以上 | 验收只认真机 release build，不认 emulator 数字 |

`local.properties` 示例（不要提交）：

```properties
sdk.dir=C\:\\Users\\<你>\\AppData\\Local\\Android\\Sdk
```

---

## 3. 一键验证（质量门禁）

Windows（PowerShell 5.1，不支持 `&&`，逐条执行）：

```powershell
cd E:\lzq的文件\IRM
.\scripts\verify.ps1
```

等价的手动命令：

```powershell
.\gradlew.bat :core:domain:test        # IRM-002 领域契约单测 + domain 纯度检查
.\gradlew.bat testDebugUnitTest        # app 单元测试
.\gradlew.bat lintDebug                # 静态检查
.\gradlew.bat assembleDebug            # 打包
```

新增 instrumentation 测试后：

```powershell
.\gradlew.bat connectedDebugAndroidTest   # 需要连接真机/模拟器
```

CI 见 `.github/workflows/ci.yml`（JDK 17 + 上述四条命令；instrumentation 不在 CI 跑）。

---

## 4. 工程结构

```text
app/                  Android 壳：Compose UI、主题、底部导航占位（IRM-001）
core/domain/          纯 Kotlin JVM：领域语义、value object、policy、ports（IRM-002）
docs/adr/             架构决策记录
scripts/              verify.ps1（一键验证）、tools/（占位图标生成脚本）
gradle/libs.versions.toml   版本目录，所有依赖锁版本
lint.xml              静态检查配置
```

依赖方向：`app → core:domain`。`core:domain` **不得**依赖 Android/Compose/Room/Readium，
该约束由 `core:domain` 的 `DomainPurityTest` 自动检查（ADR-0002）。

---

## 5. IRM-001 交付内容

- Gradle 8.9 wrapper + version catalog，minSdk 23 / target 35 / JDK 17；
- Compose（Material3）空壳 app：五个一级入口 + 占位页；
- `lint.xml` 质量门禁、proguard 规则（release 去日志、保留行号）；
- 单元测试 `IrmDestinationTest` + Compose smoke test `AppSmokeTest`；
- 隐私基线：不声明任何权限、`allowBackup=false`、无密钥入库、`.gitignore` 屏蔽 keystore；
- CI workflow 与 Windows 一键验证脚本。

**未做**：Hilt/DI、多 module 大拆分、真实业务 UI（按规格 I2 推迟）。

---

## 6. IRM-002 交付内容

- **ID 值对象**：`BookId/ChapterId/SessionId/VocabularyEntryId/...`，全部校验 UUID 格式；
- **确定性 ID**：`OccurrenceId`、`TokenId` 由内容 hash + 位置 + 词形派生；
- **文本值对象**：`Surface / NormalizedToken / Lemma / SentenceText(≤500) / ResourceHref / TextOffset / ContentHash / LanguageCode`；
- **稳定位置**：`PublicationLocator`，`LocatorHash` 不含 progression（ADR-0003）；
- **领域实体**：`Book / Chapter / ReadingPosition / ReadingSession / Vocabulary* / TextOccurrence / LearningEvent / UserWordState / DictionaryEntry`；
- **语义边界**：`TextOccurrence`（文本事实）与 `ENCOUNTER_CONFIRMED`（行为近似）分离；`UNOBSERVED` 只能是 `score == null`，代码里用 `require` 强制；
- **typed results**：`ImportResult / OpenPublicationResult / RecordResult / InterventionDecision / DictionaryResult / ...`；
- **policy 参数**：`EncounterPolicy` / `FamiliarityPolicy` / `InterventionPolicy`（只定义参数，公式在 IRM-020）；
- **ports**：`PublicationRepository`、`ReaderGateway`、`TextProcessor`、`Lemmatizer`、`VocabularyMatcher`、`VocabularyListRepository`、`EventRecorder`、`LearnerModel`、`InterventionEngine`、`DictionaryService`、`AnalyticsRepository`、`PrivacyRepository`；
- **测试**：值对象校验、locator hash 稳定性、幂等键、UNOBSERVED 不变式、序列化往返、规格阈值钉死、domain 纯度。

两处与规格 M 的**有意差异**（见 ADR-0002）：

1. `import(uri: Uri)` → `importFrom(source: ImportSource)`（domain 不引用 Android `Uri`）；
2. 端口显式接收 `Clock` / policy / ID，不在接口内部取当前时间或随机 UUID。

---

## 7. 下一步

1. 在本机安装 JDK 17 + Android SDK，跑通 `.\scripts\verify.ps1`；
2. 真机安装 debug 包，确认空壳 app 可启动（IRM-001 验收项）；
3. 派发 **IRM-003**（Room schema v1 + migration harness），
   字段与删除语义直接对齐本仓 `core/domain` 已固化的模型。
