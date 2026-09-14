package com.irm.irm

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

/**
 * IRM-001 验收项：空壳 app 可启动，且底部导航可切换。
 *
 * 实现说明（真机适配）：
 * 这里刻意使用 createAndroidComposeRule<MainActivity>() 而非 createComposeRule()。
 * 后者会让 Compose 测试框架自行创建一个匿名宿主 Activity；在 MIUI（小米平板5 /
 * Android 13）上，instrumentation 进程启动 Activity 会被系统拦截，宿主 Activity
 * 永远到不了 RESUMED，导致测试无限等待 idle（实测卡死，且 UTP 超时被设为一年，
 * 不会自行失败）。createAndroidComposeRule 复用真实 MainActivity，而 MainActivity
 * 由 instrumentation 启动时是放行的（已单独验证：am start -W 冷启动 832ms）。
 *
 * ⚠️ 断言口径（2026-09-15 在 emulator-5554 / API 35 上逐条实测得出，别凭直觉改）：
 *
 * 1. **必须用 `useUnmergedNode = true`**，否则稳定失败。
 *    合并后的语义树里**找不到**"导入 EPUB"这个节点，Compose 的原话是
 *    "the unmerged tree contains '1' node that matches. Are you missing
 *    `useUnmergedNode = true`?" —— 该 Text 被 Scaffold 的 FAB 宿主合并掉了。
 *    这不是 UI 有问题（截图确认 FAB 正常显示），只是查找方式不对。
 *
 * 2. **必须 `substring = false`**。默认是非精确匹配，会把空状态正文
 *    "导入一本 EPUB 开始阅读…" 也算进来，命中多个节点。
 *
 * 3. 底部导航的文字同时是 Tab 的 `label` 与 `Icon` 的 `contentDescription`，
 *    同样要 `substring = false`，避免点到不可点的那一支。
 *
 * 注：早先一版曾推断失败原因是"FAB 祖先链里有 0×0 插槽节点"，
 * 据此把 `assertIsDisplayed` 换成了 `assertIsEnabled` —— **该推断是错的**，
 * 真因是上面的第 1 条。保留这段以免有人再走一遍弯路。
 */
class AppSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun app_launches_and_switchesTabs() {
        // 首屏是 IRM-006 之后的真实书架页：靠"导入 EPUB"这个按钮认，
        // 而不靠空状态文案——后者会因为设备上已经导入过书而消失。
        composeRule.onNodeWithText(importLabel, substring = false, useUnmergedTree = true)
            .assertIsDisplayed()

        composeRule.onNodeWithText("词汇", substring = false, useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("目标页面：词汇", substring = false, useUnmergedTree = true)
            .assertIsDisplayed()

        composeRule.onNodeWithText("设置", substring = false, useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("目标页面：设置", substring = false, useUnmergedTree = true)
            .assertIsDisplayed()

        // 回到书架页：Room + domain 仍在工作（ViewModel 能重新挂上）。
        composeRule.onNodeWithText("书架", substring = false, useUnmergedTree = true).performClick()
        composeRule.onNodeWithText(importLabel, substring = false, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    /**
     * 从资源读 FAB 文案，避免测试里再抄一份字面量（改文案时测试不跟着腐烂）。
     * 注意用**被测 app** 的 Context —— 测试 APK 与被测 APK 的资源是分开的。
     */
    private val importLabel: String
        get() = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
            .getString(R.string.library_action_import)
}

