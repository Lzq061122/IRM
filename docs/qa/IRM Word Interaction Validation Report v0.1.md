# IRM Word Interaction Validation Report v0.1

日期：2026-09-24  
对象：`E:\IRM` 当前工作树 `master` / `2692a0ea24d91fefc9f06ea9d0d99a2a06b8965d`。工作树在本轮开始前已含大量未提交修改；结果只对应当时安装到模拟器的当前工作树产物，不归因于该 Git commit 单独包含全部改动。

## Result

**CONDITIONAL PASS（设备薄片范围）**。当前 Reader 的普通词点击、raw surface/位置、查词面板和 `LOOKUP_OPENED` 落库链路，在指定模拟器及 fixture 上连续两轮通过，每轮 8/8。这个结论不代表工作单整体完成：故障注入、自然横屏遮挡、更多排版/EPUB、真机及已有 `VocabularyEntry` 场景仍未验证。

## Environment and reproducible commands

| 项 | 记录 |
|---|---|
| Git branch / commit | `master` / `2692a0ea24d91fefc9f06ea9d0d99a2a06b8965d` |
| 工作树 | 开工前已有未提交修改 |
| 设备 | `emulator-5554`，`sdk_gphone64_x86_64`，Android API 35，x86_64 |
| 已安装产物 | `app-debug.apk` 与 `app-debug-androidTest.apk`；复跑前未重建。APK 时间戳见工作树 `app/build/outputs/apk/{debug,androidTest/debug}` |
| Reader 测试 | `ReaderWordInteractionTest`，Instrumentation runner `androidx.test.runner.AndroidJUnitRunner` |

构建基线由本工作单同一工作树执行：

```powershell
scripts/gradle-windows.ps1 :core:domain:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --no-daemon --offline
```

**[VERIFIED]** 结果 `BUILD SUCCESSFUL in 1m 5s`。JVM raw lookup contract 单测 **4 tests green**。本报告中的设备复跑不重新构建，直接使用已安装的上述 APK；需要重现安装和两轮仪器测试时：

```powershell
$adb = 'D:\dev\Android\Sdk\platform-tools\adb.exe'
& $adb -s emulator-5554 install -r 'E:\IRM\app\build\outputs\apk\debug\app-debug.apk'
& $adb -s emulator-5554 install -r 'E:\IRM\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk'
1..2 | ForEach-Object {
  & $adb -s emulator-5554 shell am instrument -w -e class com.irm.irm.feature.reader.qa.ReaderWordInteractionTest com.irm.irm.debug.test/androidx.test.runner.AndroidJUnitRunner
  if ($LASTEXITCODE -ne 0) { throw "instrumentation failed: $LASTEXITCODE" }
}
```

本轮独立归档的**完整 instrumentation stdout**：

- [round-1.txt](reader-word-interaction/evidence/round-1.txt)：`Time: 13.784`，`OK (8 tests)`；adb/instrument 命令退出码 0。
- [round-2.txt](reader-word-interaction/evidence/round-2.txt)：`Time: 13.598`，`OK (8 tests)`；adb/instrument 命令退出码 0。

这里的 `-e class` 限定该 8 项设备测试，不是全工程测试总数。QA 本轮按手写 oracle 中的块与字符 offset，在页面 DOM 中创建 `Range` 并读取其屏幕矩形，以矩形中心作为真实输入注入坐标；随后将 Room payload 中的 block path、offset、surface 和上下文与人工源文本 oracle 对照。自动化测试还用 `caretRangeFromPoint` 检查触点下方的 DOM 块及 offset，但这不是独立于 DOM Range 的屏幕目标 oracle。本轮未归档截图；因此证据支持的是指定 fixture 与手工标注目标上的自动化输入和 payload 对照，不证明任意内容的完整 occurrence 映射正确。

## Thin Slice

**[VERIFIED]** 在上述设备/fixture 下实测到：真实点击普通非目标词 `man`，按源文 offset 命中；保存原始 surface、href、块路径、块内 offset、短上下文及 reading session；即使测试词典无结果仍打开“暂无释义”面板并落一条 `LOOKUP_OPENED`。entry/occurrence 保持 null，lexical/occurrence resolution 为 `UNRESOLVED`。另验证两个同形 `saw` 有不同源 offset、关闭后重新查词新增事件、面板打开时再次点不增加事件、不点正文没有 lookup，以及跨 `<p>` 的 `green` 与 `house` 不合成为 `greenhouse`。

形态样本 `running / went / saw / better` 保留 raw surface 并落事件；点击不是 target/decorated word 的 `man` 也成功。设备测试使用生产 Reader 入口、生产 Room event recorder 和当前小型 `ReaderLookupFixture`；QA 的 `dictionary.json` 并未注入生产查词实现，所以无商业词典或其释义质量结论。

## Original failure and correction

**[FAILED → 修正后通过]** 横屏测试第一次未触发生产 word tap handler：目标字形落在 Compose 顶栏覆盖的屏幕区域，诊断观察到 WebView click 计数为 0。这个失败说明测试触点没有进入 WebView，不能据此判断词点击处理逻辑失败。

测试在旋转重建后确认新的 tap nonce 已更新，并仅给 fixture 的 `repeat` 段增加 **120 px 上边距**，将目标移到顶栏下方可见区域。随后目标进入 WebView，生产 handler 与事件断言通过；之后对修正后的测试连续复跑两轮，均为 8/8。**这项修正绕开了遮挡来验证重排后的点击链，不等同于修复自然横屏布局，也不证明顶栏遮挡区域能点到正文。**

## Validation matrix

| 能力 / 用例 | 结果 | 证据与边界 |
|---|---|---|
| 普通非目标 `man` → 面板 → raw event | **[VERIFIED]** | 两轮通过；独立 oracle `[4,7)`，raw surface/href/block offset/context 对应，entry/occurrence null |
| 两个 `saw` 的位置分别保留 | **[VERIFIED]** | `[8,11)` 与 `[16,19)` 的人工源区间；不将同 surface 合并为同 occurrence |
| `running`、`went`、`saw`、`better` 保留原词形 | **[VERIFIED]** | 每项新增真实 lookup event，解析状态 unresolved |
| `quartzlet` 无查词结果 | **[VERIFIED]** | 面板明确无结果且仍落 lookup event；只测当前 fixture dictionary |
| 无正文点按 | **[VERIFIED]** | 打开阅读器并打开目录的这条不点词路径，lookup event 增量为 0；不覆盖所有滚动/翻页/生命周期组合 |
| 打开面板期间重复点；关闭再打开 | **[VERIFIED]** | 结果为新增 1、0、再新增 1 条事件 |
| 跨块 `green` / `house` | **[VERIFIED]** | 两块各自点击落正确词与位置；无 `greenhouse` event。块间空白点按未覆盖 |
| 字号变化后点击 | **[VERIFIED]** | `repeat` 字号改为 32px 后同一 source offset 点击通过；未测行距变化、行首行末抽样矩阵 |
| 旋转后 nonce 变化与点击 | **[VERIFIED，有限条件]** | nonce 变化且 handler 在目标不受遮挡时工作；fixture 特设 120px 上边距。自然横屏目标落在顶栏覆盖区时不可达的问题仍在 |
| locator/tokenizer 故障注入（RWI-11） | **[BLOCKED / 未执行]** | 尚无可控测试 seam 或稳定真实故障步骤；不能据正常路径推断失败分支行为 |
| `Apple`、`river`、`the`、已有 VocabularyEntry | **[未执行]** | 本轮 8 个 instrumentation case 未点这些目标；已有 entry 关联能力无结论 |
| 真机、任意 EPUB、真实商业词典、完整 sentence/occurrence 映射 | **[未验证]** | 本轮仅 emulator API 35 和单一自制 fixture；生产事件明确不写 sentence/occurrence |

## Remaining Risks

1. 横屏顶栏覆盖区域会挡住 EPUB 字形触点；当前旋转用例通过给 fixture 加上边距避开该问题。自然布局的可点击可见性仍需独立缺陷/验收。
2. RWI-11 故障注入未跑，不能证明 locator、tokenizer 或句子映射失败路径。
3. occurrence、完整句子与 chapter 映射保持 `UNRESOLVED`/null；此次只验证可复核的 DOM block path 与 offset。
4. 只验证一个 CC0 EPUB fixture 和内置小词典；任意 EPUB、真机与商业词典未覆盖。
5. 未跑 Apple/river/the/已有 VocabularyEntry 等计划目标；全量计划未完成。

## Next Recommended Work Order

下一张派单：**Reader Word Interaction Hardening**，集中修复并验证自然横屏下 Compose 顶栏对正文触点的遮挡，并为 locator/tokenizer 失败路径提供可控注入、完成 RWI-11 验收。本报告不建议并行或预先启动后续 projection 派单。
