# IRM Agent Context（状态快照）

> 状态类信息以 `workorders/registry.json` 为唯一权威；本文件只提供"现在站在哪"的导航。
> 更新：2026-09-12

## 工程落点

**唯一真源：`E:\IRM`**（纯 ASCII 路径）。历史上有过 `E:\lzq的文件\IRM`（中文路径，已弃）与 `E:\IRM_ascii`（已删）。
中文路径会导致 Gradle 测试 worker 的 classpath 被 URL 编码 → 全部 `ClassNotFoundException`，已实测确认，**不要搬回中文路径**。

## 环境（已就绪）

| 项 | 值 |
|---|---|
| JDK | `D:\dev\jdk17`（Microsoft OpenJDK 17.0.20.1） |
| Android SDK | `D:\dev\Android\Sdk`（android-35 / build-tools 35.0.0 / platform-tools 37.0.1） |
| Gradle | 8.9（wrapper） |
| Gradle 缓存 | 默认 `C:\Users\Administrator\.gradle`；**不要设 GRADLE_USER_HOME**（D 盘目录曾反复"拒绝访问"） |
| 设备 | **无真机连接；AVD 亦不可用**——`Sdk\emulator` 1.1G 已装，但 `Sdk\system-images\android-34\...\` 是空壳（仅 `.installer`，1.0K），需补下 1.5~2GB 系统镜像 |
| cmdline-tools | 已复制一份到 `D:\dev\Android\Sdk\cmdline-tools\latest`（原 `D:\dev\Android\cmdline-tools` 保留）；avdmanager 会从 toolsdir 的父目录推 SDK 根，放错位置会导致"inconsistent location" |

构建前需导出（PowerShell 5.1，不支持 `&&`）：
```powershell
$env:JAVA_HOME = "D:\dev\jdk17"
$env:ANDROID_HOME = "D:\dev\Android\Sdk"
.\gradlew.bat :core:domain:test testDebugUnitTest lintDebug assembleDebug
```

## 模块结构

- `:app` — Android 壳与业务（data / feature 包）
- `:core:domain` — 纯 Kotlin JVM：model / policy / ports（`DomainPurityTest` 守纯度）
- `:core:text-processing` — 纯 Kotlin JVM：文本处理（IRM-009~011，待建）

## 已完成

- IRM-001 / 002 / 003；45 个单测全绿；debug APK 与 androidTest APK 已能产出。
- 6 份 ADR 在 `docs/adr/`。

## 卡点（决定推进顺序）

1. **IRM-005 是 go/no-go 关口**，需真机 + Readium；未 GO 前 IRM-014 及以后不得声称完成。
2. **IRM-018 词典许可是阻塞项**，未确认前只能用自制测试小词典。
3. androidTest **从未执行过**（无设备），`build/test-results/` 只有 `testDebugUnitTest`。

## 立即可开工（依赖已满足）

- **IRM-004** 固定语料（自制 EPUB + NLP golden，不依赖设备）
- **IRM-015** 幂等事件记录器（依赖 IRM-002/003 已 DONE）
- **IRM-010/011** 分词与词形还原的纯 Kotlin 内核（golden 需 IRM-004，但可先搭骨架）
