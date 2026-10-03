# QA 复测报告：Reader Word Interaction Hardening（移除测试布局修饰后的自然横屏）

日期：2026-09-24
验证方：**QA 组（独立复测）**
被测对象：`E:\IRM` 当前工作树；本报告**不采用开发侧探针结果作为验收依据**。

## 结论

**PASS。** 移除 `ReaderWordInteractionTest.kt` 中的 `marginTop='120px'` 测试布局修饰后，
在**自然横屏布局**（无任何测试侧样式注入）下，现有 8 项 QA 用例**稳定通过**：
本报告内共执行 **7 轮**（4 轮 + 3 轮），**每轮 `OK (8 tests)`，0 失败**。
另有**隔离单例复跑 3 轮**（旋转用例单独跑）全部 `OK (1 test)`。

**本切片可关闭。**

## 1. 移除的测试布局修饰

| 项 | 内容 |
|---|---|
| 位置 | `app/src/androidTest/java/com/irm/irm/feature/reader/qa/ReaderWordInteractionTest.kt` 原第 330 行 |
| 移除内容 | `eval(webView(), "document.getElementById('repeat').style.marginTop='120px'; true")` |
| 改动前 sha256 | `6556C25F39E446757C2209523785F346E2F521B5AFE42BCFBCD3251E574BA729` |
| 改动后 sha256 | `10D2BC4C4DCF3E13A6CCE2043618C69CA4C2847A0CE981C93F2CD569FAC98EBF` |
| 复核 | 源码中已无 `marginTop`（grep 确认） |

**保留未动**：第 313 行的 `style.fontSize='32px'` 属于 RWI-09 用例的**被测对象本身**
（验证字号变化后重排仍指向同一源位置），不是遮挡规避手段，故保留。
第 333 行的 `document.__rwiClicks` 计数器亦未改动（见 §5 已知限制）。

## 2. 构建产物来源可追溯到字节级（验收项 4）

关键点：**改动 androidTest 源码后必须重建**，否则会拿陈旧 APK 验收。

- 改动后 androidTest 源码 mtime：`18:34:01`
- 重建后 androidTest APK mtime：`18:34:29`（**晚于源码**）
- 该 APK sha256：`99e70b5d83410889caccb7129238c44d048c6a7bcf1b2cebcd3e8e0b6611c099`

**字节级内容核验**（解包 8 个 `classes*.dex` 做字符串检索）：

| 字符串 | 期望 | 实测 |
|---|---|---|
| `marginTop='120px'` | 不存在 | **不存在** ✅ |
| `fontSize='32px'` | 存在（未动的代码） | 存在于 `classes6.dex` ✅ |

**设备侧产物同一性**（防止"装了别的 APK"）：

```
device sha256 = 99e70b5d83410889caccb7129238c44d048c6a7bcf1b2cebcd3e8e0b6611c099
local  sha256 = 99e70b5d83410889caccb7129238c44d048c6a7bcf1b2cebcd3e8e0b6611c099
→ MATCH（安装产物 == 本次构建产物）
```

安装输出含 `Success`；`lastUpdateTime=2026-09-24 10:34:50`。

> 注：验收全程 app 侧 APK 仅发生一次重建（变异检验后恢复），
> 最终 app APK sha256 前缀 `CEC32CA8ECF4D223`；androidTest APK 全程保持 `99E70B5D83410889` 未变。

## 3. 自然横屏确已发生（非"竖屏下通过"）

用例自身通过 `requestedOrientation = SCREEN_ORIENTATION_LANDSCAPE` 旋转并**断言**方向
（原第 319–326 行），因此不依赖外部旋转命令。逐轮证据：

- `orientation=2`（`Configuration.ORIENTATION_LANDSCAPE`）出现 **11 次**
- 旋转前后 **nonce 改变**，证明 Activity 确实重建、生产 handler 重新安装
- 旋转后 WebView 尺寸为 **`2340x673`**（宽 > 高 ⇒ 横屏），出现 **10 次**
- 旋转后目标触点坐标四轮完全一致：**`(681,407)`，`caret=10`**（确定性，非偶发）

> 说明：本机 `settings put system user_rotation` / `emu rotate` 均未能改变
> `dumpsys window displays` 的 `cur=`（仍为 1080x2340），故未依赖外部旋转；
> 用例内部旋转 + 其自带断言已提供等价且**更强**的方向保证。

## 4. 逐轮结果

| 轮次 | 命令口径 | 结果 |
|---|---|---|
| 1–4 | 全 8 项 `ReaderWordInteractionTest`（每轮前 `pm clear`） | **`OK (8 tests)`** ×4 |
| 隔离 1–3 | 仅 `fontResizeAndOrientationKeepSawAtSourceOffset` | **`OK (1 test)`** ×3 |
| 恢复后 1–3 | 全 8 项（变异检验恢复后重跑） | **`OK (8 tests)`** ×3 |

合计 **7 轮全 8 项**，**0 失败**。

## 5. 变异检验（证明测试确实有判别力，而非"空绿"）

仅将生产代码 `ReaderActivity.kt` 的
`setPadding(0, topBarHeightPx(), 0, bottomBarHeightPx())` 临时改为 `setPadding(0,0,0,0)`，
重建并复跑旋转用例：

```
BUILD SUCCESSFUL  (mutant APK sha=D631130350F33AA1)
FAILURES!!!
java.lang.AssertionError: rotation lookup failed,
  beforeNonce="6e2acfce-...", afterNonce="77ee123d-...", webClicks=0
Caused by: lookup event count did not reach 3; actual=2
```

结论：**移除留白后该用例确实失败，且旋转后 WebView 侧 `webClicks=0`** —— 与原始缺陷现象一致。
这同时证明：① 测试能捕获该回归；② 移除 `marginTop` 后之所以通过，是因为留白在生产侧生效，
**不是因为边距被删而"碰巧通过"**。

变异后已**逐字节恢复**生产代码（与变异前备份 sha256 相同，`ReaderActivity.kt` 第 77 行复原）。

## 6. 未作为验收依据 / 已知限制

- **未采用**开发组 `ReaderWordTapReachabilityProbe`、`ReaderPortraitClearanceProbe` 的结果。
- 本报告未归档施测截图；坐标由用例按手写 oracle 的 DOM `Range` 屏幕矩形生成。
- 第 333 行的 `document.__rwiClicks` 计数器装在 `document` capture 相位的**后注册**位置，
  会被生产 handler 的 `stopImmediatePropagation()` 跳过，故该分支的 `webClicks` 读数
  **不能用于判断"触点是否到达 WebView"**（本轮它是 0，但该用例失败根因是事件缺失而非触点未达）。
  本次未改动该行；建议后续单独提缺陷。
- 真机、任意 EPUB、商业词典、竖屏专项矩阵未在本轮验收范围内。
- `40dp` 留白按派单口径不再因模拟器 440dpi 单独调整；真机顶栏差异列为后续兼容性验证项。

## 7. 复现命令

```powershell
$env:JAVA_HOME='D:\dev\jdk17'; $env:ANDROID_HOME='D:\dev\Android\Sdk'
.\scripts\gradle-windows.ps1 :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon --offline

$adb='D:\dev\Android\Sdk\platform-tools\adb.exe'
& $adb -s emulator-5554 install -r 'E:\IRM\app\build\outputs\apk\debug\app-debug.apk'
& $adb -s emulator-5554 install -r 'E:\IRM\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk'

1..3 | ForEach-Object {
  & $adb -s emulator-5554 shell pm clear com.irm.irm.debug
  & $adb -s emulator-5554 shell am instrument -w -e class `
    com.irm.irm.feature.reader.qa.ReaderWordInteractionTest `
    com.irm.irm.debug.test/androidx.test.runner.AndroidJUnitRunner
}
# 期望每轮：OK (8 tests)
```
