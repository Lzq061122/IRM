# IRM Current Build Baseline v0.1

日期：2026-09-24。对象：`E:\IRM` 当前工作树，`master` / `2692a0ea24d91fefc9f06ea9d0d99a2a06b8965d`。开工时工作树已有大量未提交文件及 Reader 改动；本报告的运行结论只对应本机当前工作树，不代表该提交本身。

## 原始失败与定位

- 未设置修复参数时，`gradlew.bat help --no-daemon --stacktrace` 在执行任务前失败：`Unable to establish loopback connection` → `PipeImpl` → `UnixDomainSockets.connect0` → `Invalid argument: connect`。
- 独立 JDK 探针在 Microsoft OpenJDK 17.0.20.1 上复现：TCP `127.0.0.1` 监听成功，`Pipe.open()` 与 `Selector.open()` 均失败。因此失败不来自 IRM 的源码或 Gradle 任务；`--no-daemon` 仍可能启动 single-use daemon，见 [Gradle 官方说明](https://docs.gradle.org/current/userguide/gradle_daemon.html)。
- 默认 `java.io.tmpdir=C:\Users\ADMINI~1\AppData\Local\Temp\` 时失败；仅设置 `java.io.tmpdir=D:\dev` 仍失败；将 `jdk.net.unixdomain.tmpdir` 设为 `D:\dev` 或 `E:\IRM\.gradle` 时，两个 JDK 探针均成功。该专用属性的用途见 [Oracle Java 17 网络文档](https://docs.oracle.com/en/java/javase/17/core/java-networking.html)。已定位到默认临时目录下的 JDK Unix domain socket 路径；该目录为何被系统拒绝仍未确定，未归因于防火墙或安全软件。

## 修复方式与修改内容

新增 `scripts/gradle-windows.ps1`：在调用仓库 Gradle wrapper 时，仅为该进程及子进程设置 `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=E:\IRM\.gradle`，退出时恢复原环境变量。未改业务代码、全局系统设置或 Gradle 版本。`scripts/gradle-windows.ps1 help --no-daemon --offline` 实测 `BUILD SUCCESSFUL in 11s`。

## 当前构建与测试状态

| 项 | 本轮实测结果 |
|---|---|
| Git branch / commit / working tree | `master` / `2692a0e` / 开工前已非干净状态 |
| 工程 | `E:\IRM`，`settings.gradle.kts` 的 `rootProject.name = "IRM"` |
| JDK | Microsoft OpenJDK `17.0.20.1`，`D:\dev\jdk17` |
| Gradle wrapper | `8.9` |
| Android Gradle Plugin | `8.7.3` |
| Android SDK | `D:\dev\Android\Sdk`，compile SDK 35 |
| Build / test / lint / APK command | 设上述 JDK socket 属性后运行 `gradlew.bat :core:domain:test :core:text-processing:test :test-fixtures:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon --rerun-tasks` |
| 结果 | `BUILD SUCCESSFUL in 3m 54s`，68 个任务均实际执行 |
| JVM tests | app debug 113、domain 46、text-processing 26、fixtures 5，合计 190；0 failure / 0 error / 0 skipped；XML 修改时间同一运行窗口 00:45:05–00:45:36 |
| lint | `lintDebug` 实际执行；33 warning、0 error；HTML 报告生成于 00:48:41 |
| APK | `app/build/outputs/apk/debug/app-debug.apk`，31,623,971 字节，00:45:37 生成；模拟器 `adb install -r` 返回 `Success` |
| App 启动 | AVD `IrmApi35`，Android 35 / x86_64；`am start -W` 返回 `Status: ok`、`LaunchState: COLD`、`TotalTime: 1459` ms，`topResumedActivity` 为 `MainActivity` |
| Reader 启动 | 同一 AVD 上运行已有 `ReaderInstrumentationTest`：`OK (3 tests)` / `Time: 3.163`；该组覆盖 EPUB 打开及错误/空状态，不覆盖新词点击 |

## 尚未验证

- 真机安装和 Reader 操作；本轮基线启动证据来自 AVD。
- 默认用户临时目录为何拒绝 JDK Unix domain socket；当前 wrapper 对 `E:\IRM\.gradle` 已验证有效。
- 新词点击链路的设备级行为列入单独的 Word Interaction Validation Report；上述 190 个 JVM 用例是薄片改动前的基线统计，不替代最终回归。
