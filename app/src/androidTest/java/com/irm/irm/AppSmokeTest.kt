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
 */
class AppSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun app_launches_and_switchesTabs() {
        // 首屏是 IRM-006 之后的真实书架页：靠"导入 EPUB"这个按钮认，
        // 而不靠空状态文案——后者会因为设备上已经导入过书而消失。
        composeRule.onNodeWithText("导入 EPUB").assertIsDisplayed()

        composeRule.onNodeWithText("词汇").performClick()
        composeRule.onNodeWithText("目标页面：词汇").assertIsDisplayed()

        composeRule.onNodeWithText("设置").performClick()
        composeRule.onNodeWithText("目标页面：设置").assertIsDisplayed()

        // 回到书架页：Room + domain 仍在工作（ViewModel 能重新挂上）。
        composeRule.onNodeWithText("书架").performClick()
        composeRule.onNodeWithText("导入 EPUB").assertIsDisplayed()
    }
}
