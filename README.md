# IRM — Immersive Reading Mentor

> 一个"能从真实英文阅读行为中积累可解释词汇证据的本地优先 EPUB 阅读器"。
> 规格基线：`Immersive Reading Mentor（IRM）— Implementation Specification v0.1.md`
> 架构决策：[`docs/adr`](docs/adr/README.md)

---

## 1. 当前进度

> **本表是 `2026-09-16` 的快照。派单状态的唯一权威是 [`workorders/registry.json`](workorders/registry.json)，
> 两者冲突时以 registry 为准。**计数类信息最容易腐烂——引用前先查 registry。

**DONE 11 / IN_PROGRESS 1 / PENDING 1 / BLOCKED 12（共 25）**

| 派单 | 标题 | 状态 |
|---|---|---|
| IRM-001 | Android Project Bootstrap & Quality Gate | ✅ 完成（真机验收过） |
| IRM-002 | Domain Vocabulary and Architecture Contracts | ✅ 完成 |
| IRM-003 | Room Schema v1 and Migration Harness | ✅ 完成（真机 7 用例） |
| IRM-004 | Fixed EPUB and NLP Test Corpus | ✅ 完成 |
| IRM-005 | Readium Word Interaction Feasibility Spike | ✅ 完成（**CONDITIONAL GO**，方案 A 装饰点击法） |
| IRM-006 | Atomic EPUB Import and Bookshelf | ✅ 完成（AVD 门禁 `OK (18 tests)` + SAF 手测） |
| IRM-007 | Reader Shell, TOC and Preferences | ⬜ 待开工（**无阻塞，下一个可开工项**） |
| IRM-008 | Reading Position and Session Tracking | 🔒 阻塞（等 IRM-007） |
| IRM-009 | Chapter Text Extraction and Stable Anchors | ✅ 完成（ADR-0009 拍板块边界为硬词边界） |
| IRM-010 | Sentence Segmentation, Tokenization and Normalization | ✅ 完成 |
| IRM-011 | Conservative English Lemmatizer v0 | ✅ 完成（precision 98.6% / recall 99.5%） |
| IRM-012 | Versioned Vocabulary List Import | ✅ 完成（AVD 门禁 `OK (29 tests)`） |
| IRM-013 | Vocabulary Matching and Chapter Cache | 🔵 **进行中**（派单书已落盘，三切片未产出） |
| IRM-014 | Production Reader Word Bridge | 🔒 阻塞（等 IRM-013） |
| IRM-015 | Idempotent Learning Event Recorder | ✅ 完成（`405ce37`） |
| IRM-016 | Confirmed Encounter Use Case | 🔒 阻塞（等 IRM-008 / 014） |
| IRM-017 | Discovery Policy and Non-blocking UI | 🔒 阻塞（等 IRM-016） |
| IRM-018 | Licensed Local Dictionary Repository | 🔒 阻塞（**词典数据源许可未确认**） |
| IRM-019 | Contextual Lookup Sheet and Lookup Event | 🔒 阻塞（等 IRM-018） |
| IRM-020 | Familiarity Model v0 and Projection Rebuild | 🔒 阻塞（等 IRM-016 / 019） |
| IRM-021 | Vocabulary Profile and Manual Correction | 🔒 阻塞（等 IRM-020） |
| IRM-022 | Basic Reading Analytics | 🔒 阻塞（等 IRM-020） |
| IRM-023 | Privacy Controls, Deletion and Research Export | 🔒 阻塞（等 IRM-022） |
| IRM-024 | Offline, Failure Recovery and Diagnostics | 🔒 阻塞（等 IRM-023） |
| IRM-025 | Performance, Accessibility and Demo Release Gate | 🔒 阻塞（等 IRM-024 + 真机验收） |

**质量门禁现状**（2026-09-16 02:04 全量重跑实测）：全模块 JVM 单测 **158 用例 / 28 类 / 0 失败**
（debug 口径；含 release 变体则为 193 / 33）；`lintDebug` Exit 0；设备插桩门禁最新 **`OK (29 tests)` / 145.98s**。
**关键路径**：`IRM-013 → 014 → 016 → 017 → 019/020 → 021/022 → 023 → 024 → 025`。

---

## 2. 环境要求

| 项 | 版本 | 说明 |
|---|---|---|
| JDK | **17**（本机 `D:\dev\jdk17`） | Gradle 与 AGP 8.7 的要求，构建前设好 `JAVA_HOME` |
| Android SDK | compileSdk **35** / build-tools **35.0.0** | `local.properties` 里指向 SDK 目录（该文件不入库） |
| Gradle | **8.9**（已随 wrapper 提供） | 首次执行会自动下载 distribution |
| Kotlin | 2.0.21（AGP 8.7.3 / Compose BOM 2024.12.01） | 见 `gradle/libs.versions.toml` |
| 真机 | 小米平板5 `2dc04571`，Android 13 / API 33 | ⚠️ 当前 USB 在 Windows 物理层不枚举（需换线/换口） |
| AVD | `IrmApi35`（API 35 / x86_64 / google_apis） | **主力验证通道**，`emulator-check accel` 显示 WHPX 可用 |

> **验收口径**：规格里点名必须真机的**只有 IRM-001 验收 / IRM-005 go-no-go / IRM-025 性能验收**。
> 其余派单可用 AVD 推进，但必须在提交信息与 registry 里写明"用 AVD 顶替真机"这一口径变更。
> ⚠️ 工程必须放在**纯 ASCII 路径**（`E:\IRM`）：中文路径会让 Gradle 测试 worker 的 classpath
> 被 URL 编码 → 全部 `ClassNotFoundException`。

`local.properties` 示例（不要提交）：

```properties
sdk.dir=D\:\\dev\\Android\\Sdk
```

---

## 3. 一键验证（质量门禁）

Windows（PowerShell 5.1，不支持 `&&`，逐条执行）：

```powershell
cd E:\IRM
.\scripts\verify.ps1
```

等价的手动命令（与 `verify.ps1` 的六步一致）：

```powershell
.\gradlew.bat :core:domain:test                   # IRM-002 领域契约单测 + domain 纯度检查
.\gradlew.bat :core:text-processing:test          # IRM-009/010/011 抽取/断句/词形还原
.\gradlew.bat :test-fixtures:test                 # IRM-004 语料完整性
.\gradlew.bat :app:testDebugUnitTest              # app 单元测试（debug 变体）
.\gradlew.bat lintDebug                           # 静态检查
.\gradlew.bat assembleDebug                       # 打包
```

> ⚠️ **不要用聚合任务 `.\gradlew.bat test` / `check`**（历史上会因 release 变体编译失败而炸，见 HANDOFF 坑 17）；
> 说"单测全绿"前先问一句**跑的是哪个变体**。
> 强制重跑用 `--rerun`（例：`.\gradlew.bat :app:testDebugUnitTest --rerun`），不要 `rm -rf build/test-results`（会触发安全闸）。
> ⚠️ 判"绿"看的是 `build/test-results/**/TEST-*.xml` 的 mtime 是否落在同一运行窗口（Gradle 增量会拼出假绿，见 HANDOFF 坑 21）；
> `verify.ps1` 现覆盖六个任务（domain / text-processing / test-fixtures / app debug / lint / assemble）——
> 引用"门禁覆盖范围"前先读脚本本身，别引用备忘里的旧缺口（坑 22）。

设备插桩测试（**不要直接跑 `connectedDebugAndroidTest`**，MIUI 上会因 appops 被重置而静默挂死）：

```powershell
powershell -ExecutionPolicy Bypass -File E:\IRM\scripts\device-prep.ps1
```

```bash
bash scripts/run-instrumented-tests.sh    # 编译 → 装 APK → 设 appops → am instrument
```

CI 见 `.github/workflows/ci.yml`（JDK 17 + 上述四条命令；instrumentation 不在 CI 跑）。

---

## 4. 工程结构

```text
app/                  Android 壳与业务
  .../data/           publication（导入）/ chapter（抽取适配）/ vocabulary（词表）/ events / local（Room）
  .../feature/        library（书架）/ vocabulary_import（词表导入）
  .../reader/readium/ Readium 适配（全工程唯一出现 org.readium.* 的地方）
  src/debug/          IRM-005 尖刺代码（不进 release）
  src/androidTest/    设备插桩测试
core/domain/          纯 Kotlin JVM：领域语义、value object、policy、ports（IRM-002）
core/text-processing/ 纯 Kotlin JVM：extraction / segment / tokenize / lemma（IRM-009~011）
test-fixtures/        固定 EPUB 语料 + NLP golden（IRM-004）
spikes/               IRM-005 尖刺与真值表
docs/adr/             架构决策记录（ADR-0001 ~ 0009）
docs/qa/              派单书与 QA 资产（按派单号分目录）
docs/spikes/          尖刺结论文档
_shared/              共享知识层：铁律 / 设备门禁 / 并行规程 / 踩坑流水账
workorders/           registry.json —— 派单状态唯一权威
scripts/              verify.ps1、device-prep.ps1、run-instrumented-tests.sh
gradle/libs.versions.toml   版本目录，所有依赖锁版本
```

依赖方向：`app → core:domain`、`app → core:text-processing`。后两者**不得**依赖 Android/Compose/Room/Readium，
该约束由各自的 `DomainPurityTest` 自动检查（ADR-0002）。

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

**接手顺序：`HANDOFF.md` → `_shared/` 六件套 → `workorders/registry.json` → 再动手。**

1. **推进 IRM-013**（进行中，最高杠杆）：切片划分与已冻结的 domain 契约清单见 `docs/qa/IRM-013/dev-workorder.md`。
   013 一动即解锁 `014 → 016 → 017` 整条链。
2. **IRM-007**（无阻塞，可直接开工）：Reader Shell / TOC / 偏好。
3. **两条外部阻塞未解**：① 词典数据源许可（IRM-018/019）；② 真机 USB 物理层不枚举（IRM-025 需要用）。
4. **三处已知缺口未掩盖**：IRM-005 的 A5 无有效证据 / A7 缺内存增量；IRM-015 缺真 Room 的 concurrency 与 rollback 断言；
   IRM-006 的封面取字节未断言。
