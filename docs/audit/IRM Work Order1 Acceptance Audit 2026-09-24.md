# IRM Work Order1 验收审计（2026-09-24）

对象：`prompt/IRM Work Order1：Build Baseline Recovery + Reader Word Interaction Thin Slice.md`。审计的是 `E:\IRM` 当前工作树（`master` / `2692a0e`，相关实现仍未提交），不是该提交单独包含的内容。结论：**Track A 通过；Track B 已证明指定样本的主链，但 Work Order1 尚未满足原派单的全部完成判据，不予整体 PASS。**

## 本轮独立复核

- 通过 `scripts/gradle-windows.ps1` 对当前工作树执行 `:core:domain:test :core:text-processing:test :test-fixtures:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --rerun-tasks --no-daemon --offline`：`BUILD SUCCESSFUL in 1m 9s`，94 个可执行任务均执行。四组 JVM 测试依次为 50、26、5、113，合计 **194**，failure/error/skipped 均为 **0**；lint **0 error、10 warning**。两个 APK 重新生成。
- `emulator-5554`（Android API 35）安装当前构建产物后，独立运行 QA `ReaderWordInteractionTest`：`OK (8 tests)` / 17.688s；运行 DEV `ReaderWordTapSelfCheckTest`：`OK (7 tests)` / 10.804s。当前 APK 的 `MainActivity` 冷启动返回 `Status: ok`、`TotalTime: 1533` ms，并成为 `topResumedActivity`。
- 这些设备结果只覆盖该模拟器和自制 EPUB。已有词点击事件通过生产 Reader、Room 记录器落库；QA 已验证普通非目标词、两个 `saw` 的不同偏移、无词典结果、跨块 `green`/`house`、字号与自然横屏下的点击。

## 未通过整体验收的原因

1. **派单 Test 7 的翻页与滚动均未被有效施测。** 原翻页用例使用 `useUnmergedTree = true` 命中没有 `OnClick` 的 `Icon`，`performClick()` 未发出导航动作；开发组的临时探针已证明此点。该 EPUB 的 `content.opf` 也只有一个 spine 项，使“下一章/上一章”在合并语义树中处于禁用状态。因此该用例连“点击禁用按钮不产生日志”也未证明。即使换成多章节 EPUB 使按钮可用，按钮验证的是切章；派单所说的页内翻页仍须单独验证阅读位置确实变化且 lookup 增量为 0。2026-09-25 DEV 给原滚动用例加动作正控后发现 progression 仍为 0.0，原“滚动零事件”绿灯也不予采信；两条自测已改成记录短样本不可验证，待 QA 用有实际溢出的样本重测。
2. **原派单的故障与映射验收仍未完成。** 派单第 543-565、631-643 行要求检查 occurrence mapping 及 locator／sentence／tokenizer 失败语义；QA `testplan.md` 的 RWI-11 仍为 `[BLOCKED]`。当前生产 `ReaderLookupStore.kt:88-89` 固定写 `UNRESOLVED`，尚无这些解析调用，不能用“默认未解析”冒充“尝试解析且失败”的测试。后续裁决决定保留原验收范围，见 `docs/qa/reader-word-interaction/arbitration.md`。
3. **普通词覆盖存在可预见缺口。** `RawWordInteraction.kt:62,95-101` 用 `[A-Za-z]` 扩展点击词边界，内部撇号会截断；而同文件第 38 行的 bridge 校验和既有 tokenizer 都接受内部撇号。因此 `don't` 一类正文词无法按完整 surface 进入事件。此项为源码检查结论，尚未做设备复现；后续裁决要求补独立样本并回流 DEV 修复，不收窄普通词范围。
4. **最终 QA 口径未更新。** `docs/qa/reader-word-interaction/testplan.md` 仍把 Apple、river、the、已有 VocabularyEntry 标为未执行，把横屏记为依赖测试侧 120px 边距；`docs/qa/IRM Word Interaction Validation Report v0.1.md` 仍作同样的旧结论。开发自测覆盖了前四项，另有横屏复测报告，但不能替代 QA 对原计划逐项更新和出具最终结论。

## 状态与最小下一步

- **Track A：PASS。** loopback 问题已有当前构建可用的局部修复，编译、JVM、lint、APK、安装与最小启动在本轮得到实测。
- **Track B：PARTIAL。** 指定语料上的主路径可用；不以本次绿灯推断全部普通词、真实翻页或故障分支通过。Q1 的失败事实持久恢复已裁决归 IRM-024，Q2 的 bridge 拒绝诊断为非阻塞后续项，这两点不在此处重新扩大范围。
- **整体 Work Order1：NO PASS / 待补验。** QA 补独立 fixture，分别验证实际切章、页内翻页和滚动后的阅读位置变化、无 lookup 增量；再用含撇号普通词的手算 oracle 做设备复现。开发组修复复现的取词缺陷，并为 RWI-11 提供真实解析失败路径与可验证的失败语义；QA 独立回归并更新测试计划及 Validation Report。行距／换行也须实测或如实列为未覆盖。完成这些之前不启动 `UserWordState` 投影。具体归属与判据见 `docs/qa/reader-word-interaction/arbitration.md`。
- `workorders/registry.json` 没有这份新 Charter Work Order1 的独立条目；其中 `IRM-001` 是另一张旧派单，已为 `DONE`。本审计不改登记表状态，也不把 Work Order1 当作 `IRM-014` 已完成。
