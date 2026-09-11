# ADR-0001 技术栈：原生 Android/Kotlin + Compose + Readium + Room

- 状态：Accepted（2026-09-07）
- 关联：规格 I 节、IRM-001

## 背景

IRM 的核心技术风险是"在真实 EPUB 渲染内容里稳定定位、点击、观察单词"。
Flutter 与 React Native 的 EPUB 深度交互生态不稳定，需要自建或桥接原生能力，
token locator、文本选择、分页等风险全部落在团队身上。

## 决策

- 语言/UI：Kotlin + Jetpack Compose；Reader 页面用 `AndroidView/FragmentContainerView`
  承载 Readium `EpubNavigatorFragment`（IRM-005/007）。
- EPUB：Readium Kotlin Toolkit（shared / streamer / navigator），锁定一个已发布版本；
  **升级单独派单，不与业务混做**。
- 持久化：Room + SQLite；小设置用 DataStore。
- 异步：Coroutines / Flow；长任务用 WorkManager。
- 依赖注入：先构造函数注入；出现多实现/装配痛点后再引入 Hilt（IRM-001 不引入）。
- 序列化：kotlinx.serialization；时间统一 UTC epoch ms。
- minSdk 23，compile/target 35，JDK 17。

## 后果

- 优点：EPUB 渲染与 locator 能力直接可用；Room/Compose/协程测试链完整。
- 代价：iOS 需另做；Compose 与 Fragment 互操作需要小心生命周期（IRM-007 风险项）。
- 约束：MVP 不启动 KMP。`domain` 与 `text-processing` 必须保持 Android-free，
  才能在 Android 闭环验证后再评估共享（见 ADR-0002）。
