package com.irm.irm.feature.reader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.irm.irm.R
import org.junit.Rule
import org.junit.Test

/**
 * 四态之一 **Empty**（"没指定书"）。
 *
 * Empty 与 Error 是两个不同的通道，不许混：
 * Empty = 根本没拿到要读哪本书；Error = 拿到了，但打开过程失败（见 [ReaderErrorComposeTest]）。
 * 这里构造的是 **Intent 里连 extra 都没有** 的情形，走 `ViewModel.load(null)`。
 */
class ReaderEmptyComposeTest {

    @get:Rule
    val composeRule: AndroidComposeTestRule<ActivityScenarioRule<ReaderActivity>, ReaderActivity> =
        ReaderTestFixture.composeRule(ReaderTestFixture.readerIntent(null))

    @Test
    fun noBookSpecified_showsEmptyState() {
        composeRule.awaitState { it is ReaderState.Empty }

        composeRule.onNodeWithText(
            ReaderTestFixture.stringOf(R.string.reader_state_empty),
            substring = false,
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }
}
