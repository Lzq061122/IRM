# ADR-0002 模块边界与 domain 纯度

- 状态：Accepted（2026-09-07）
- 关联：规格 H 节、IRM-001、IRM-002

## 背景

IRM-001 建议"单 Gradle app + package 边界，不拆分十几个 module"，
但 IRM-002 的验收要求"依赖检查证明 domain 可 JVM 单测"。
靠人工自律的 package 边界无法被验证，package 边界也不能阻止 `import androidx.*`。

## 决策

1. 工程保持**两个** Gradle 模块：`:app`（Android）与 `:core:domain`（纯 Kotlin JVM）。
   这不是"多 module 大拆分"，而是把唯一需要用测试保证的约束变成编译期事实。
2. `:core:domain` 只允许依赖 `kotlinx-coroutines-core` 与 `kotlinx-serialization-json`。
3. 禁止出现在 domain 的包：`android.*`、`androidx.*`、`org.readium.*`、
   `com.irm.irm.*`、`kotlinx.coroutines.android`。
4. 约束由自动测试保证：`DomainPurityTest` 扫描源码 import 与构建脚本。
5. 依赖方向：UI → domain ports；data / reader-readium / text-processing → domain 抽象。
   `LearnerModel` 不得调用 `InterventionEngine`，二者由用例编排，避免循环。
6. Room entity、Readium class、Compose state 不穿越 domain 边界。

## 与规格 M 的一处差异

规格中 `PublicationRepository.import(uri: Uri)` / `previewImport(uri: Uri)` 使用了 Android 的 `Uri`。
domain 不能引用它，因此替换为 domain 值对象 `ImportSource(reference, displayName, ...)`
与 `VocabularyImportSource(...)`；data 层负责把真实 Uri 映射过来。
语义不变：**domain 只拿到一个不透明的引用字符串**。

## 后果

- 优点：domain 可在 JVM 上秒级单测；未来评估 KMP 时无需先拆 module。
- 代价：多一层模块配置；跨模块传递 DTO 需要显式映射（可接受，且这正是边界）。
