package com.irm.irm.feature.reader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.irm.domain.model.BookId
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 四态之一 **Error**：指定了书，但这本书已经不在书架里。
 *
 * 期望文案来自 `PublicationRepositoryImpl.open()` 的失败分支
 * （"这本书已不在书架中"），这里只按子串断言，不把整句话抄进测试。
 */
class ReaderErrorComposeTest {

    @get:Rule
    val composeRule: AndroidComposeTestRule<ActivityScenarioRule<ReaderActivity>, ReaderActivity> =
        ReaderTestFixture.composeRule(ReaderTestFixture.readerIntent(BookId.random()))

    @Test
    fun unknownBook_showsErrorState() {
        val state = composeRule.awaitState { it is ReaderState.Error } as ReaderState.Error
        assertTrue("错误文案应能看出是「书不在书架」，实际是：${state.message}", state.message.contains("不在书架"))

        composeRule.onNodeWithText("不在书架", substring = true, useUnmergedTree = true)
            .assertIsDisplayed()
    }
}
