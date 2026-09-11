package com.irm.irm

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.irm.irm.ui.IrmApp
import com.irm.irm.ui.theme.IrmTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * IRM-001 验收项：空壳 app 可启动，且底部导航可切换。
 */
@RunWith(AndroidJUnit4::class)
class AppSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun app_launches_and_switchesTabs() {
        composeRule.setContent {
            IrmTheme {
                IrmApp()
            }
        }

        composeRule.onNodeWithText("目标页面：书架").assertIsDisplayed()
        composeRule.onNodeWithText("领域契约：IRM-002/2026-09-07").assertIsDisplayed()

        composeRule.onNodeWithText("词汇").performClick()
        composeRule.onNodeWithText("目标页面：词汇").assertIsDisplayed()

        composeRule.onNodeWithText("设置").performClick()
        composeRule.onNodeWithText("目标页面：设置").assertIsDisplayed()
    }
}
