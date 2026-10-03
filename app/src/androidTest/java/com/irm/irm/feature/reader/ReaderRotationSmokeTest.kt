package com.irm.irm.feature.reader

import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.irm.irm.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 规格 §IRM-007 的 **真机 smoke**：旋转 + 后台返回不崩溃，且**仍停在同一章**。
 *
 * 两个刻意的设计，否则这条测试会变成自我实现的恒等式：
 * 1. **先翻到非首章再旋转**。一开始就在第 1 章的话，"旋转后还在这一章"什么都证明不了
 *    （哪怕 `lastLocator` 完全没起作用、从头重来，结果也一样）。
 * 2. 断言的是**章节（href）**，不是页码/进度：旋转到横屏后重排版式的分页会变，
 *    `progression` 本来就不该稳定（`LocatorHash` 也刻意不含它）。
 *
 * 继续打个预防针：`EpubNavigatorFragment` 官方不支持状态恢复，
 * 这里依赖的是 ViewModel 跨配置变更存活 + `lastLocator` 续接；
 * **进程死亡恢复属于 IRM-008，本轮不验**。
 */
class ReaderRotationSmokeTest {

    private val corpusIntent = ReaderTestFixture.readerIntent(ReaderTestFixture.importCorpus())

    @get:Rule
    val composeRule: AndroidComposeTestRule<ActivityScenarioRule<ReaderActivity>, ReaderActivity> =
        ReaderTestFixture.composeRule(corpusIntent)

    @Test
    fun rotationAndBackgroundReturn_keepChapter() {
        val scenario = composeRule.activityRule.scenario
        // 同样要等 locator 到位：否则"翻到非首章"这一步可能没真的发生，
        // 后面的"旋转后仍在同一章"就成了 null == null 的恒等式。
        val start = composeRule.awaitState {
            it is ReaderState.Ready && it.currentHref != null
        } as ReaderState.Ready

        composeRule.onNodeWithContentDescription(
            ReaderTestFixture.stringOf(R.string.reader_action_next),
            substring = false,
            useUnmergedTree = true,
        ).performClick()
        val moved = composeRule.awaitState {
            it is ReaderState.Ready && it.currentHref != start.currentHref
        } as ReaderState.Ready
        assertTrue(
            "旋转前必须已经离开首章，否则本用例没有判定力",
            composeRule.runOnIdle { ReaderTestFixture.readingOrderHrefs(composeRule.activity) }
                .indexOf(moved.currentHref) > 0,
        )

        scenario.recreate()
        val afterRotation = composeRule.awaitState { it is ReaderState.Ready } as ReaderState.Ready
        assertEquals(
            "旋转重建后应停在旋转前那一章",
            moved.currentHref,
            afterRotation.currentHref,
        )

        // Lifecycle.State 没有 STOPPED：切到 CREATED 就是"压到后台"。
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        val afterResume = composeRule.awaitState { it is ReaderState.Ready } as ReaderState.Ready
        assertEquals(
            "后台返回后应仍在同一章",
            moved.currentHref,
            afterResume.currentHref,
        )
    }
}
