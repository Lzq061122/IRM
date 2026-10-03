package com.irm.irm.feature.reader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.irm.irm.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 规格 §IRM-007 的 **Compose state**：阅读态浮层真的画出来了，而且**能操作**。
 *
 * ⚠️ 断言口径（2026-09-15 在 emulator-5554 / API 35 逐条实测，照 `AppSmokeTest`）：
 *   1. `substring = false` —— 默认非精确匹配会命中多个节点；
 *   2. `useUnmergedTree = true` ——  bar 上的 Icon 会被宿主合并掉，合并树里找不到。
 *
 * ⚠️ 这些 Button 都是 IconButton，`text` 语义是空的，只能靠 contentDescription 找。
 *
 * 本类用的是**带真实书籍**的 Intent：`ActivityScenarioRule` 支持传 Intent，
 * Compose 1.7.6 没有 `createAndroidIntentComposeRule`，见 [ReaderTestFixture.composeRule]。
 */
class ReaderReadyComposeTest {

    private val corpusIntent = ReaderTestFixture.readerIntent(ReaderTestFixture.importCorpus())

    @get:Rule
    val composeRule: AndroidComposeTestRule<ActivityScenarioRule<ReaderActivity>, ReaderActivity> =
        ReaderTestFixture.composeRule(corpusIntent)

    @Test
    fun readyState_showsBars() {
        val ready = awaitReady()

        assertTrue("阅读态应有 non-null currentHref，实际是 ${ready.currentHref}", ready.currentHref != null)
        composeRule.onNodeWithContentDescription(tocLabel, substring = false, useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            ReaderTestFixture.stringOf(R.string.reader_action_next),
            substring = false,
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            ReaderTestFixture.stringOf(R.string.reader_action_previous),
            substring = false,
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }

    /** 目录抽屉：从顶栏按钮进（边缘手势已关，不会跟翻页抢手势）。 */
    @Test
    fun tocDrawer_opensAndListsChapters() {
        val ready = awaitReady()

        composeRule.onNodeWithContentDescription(tocLabel, substring = false, useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(tocTitle, substring = false, useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText(ready.toc.first().title, substring = false, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    /**
     * **IRM-007 吞触摸缺陷的防回归闸门**。
     *
     * 原实现用 `ModalNavigationDrawer`：它的 scrim 在 closed 态仍然是铺满整屏且
     * 参与 Compose 命中测试的节点，把翻页手势全吃掉了（真机实测 `scrollX` 恒 0、
     * WebView 侧 touch 计数恒 0）。现实现改成 `TocOverlay` **按需叠加**，
     * 抽屉关着时它根本不在组合树里，中间区域才是真空的。
     *
     * 判据：抽屉关着时，目录标题**不该**存在于语义树。
     * 若有人改回 `ModalNavigationDrawer`，closed 态也会渲染 drawerContent，
     * 这条断言即失败 —— 它锁的是"语义树里有没有常驻抽屉节点"，
     * 而不是"抽屉看不看得见"。
     */
    @Test
    fun readyState_tocOverlayNotComposedWhileClosed() {
        awaitReady()

        // 直接查语义节点集合：抽屉关着时必须是空的。
        // fetchSemanticsNodes() 是 SemanticsNodeInteractionCollection 的成员方法（不是扩展函数），
        // 不能 import；且本版本没有 assertDoesNotExist，故用集合判空。
        val nodes = composeRule
            .onAllNodesWithText(tocTitle, substring = false, useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue(
            "抽屉关着时组合树里不该有目录标题（实测 ${nodes.size} 个）。" +
                "若这里 >0，多半是改回了 ModalNavigationDrawer，翻页手势会被它的 scrim 吞掉。",
            nodes.isEmpty(),
        )
    }

    /**
     * **S1 的头号未知项**（交接件 §4-B）：Compose 浮层盖在 navigator Fragment 上，
     * 编译期只能推理它没有吞掉点击，设备上的判据写死成：
     *
     * - 点下一章后 `currentHref` 必须变化 —— 没变说明这一下没有到达 `navigator.go()`；
     * - 变化了但顶栏章节标题没跟着变 → 导航成功、UI 没跟上，按失败处理并明确报出是哪一种。
     *
     * WebView 能不能滑动（浮层是否吃掉触摸）自动化断言不了，仍待人工 smoke。
     */
    @Test
    fun nextChapter_navigatesAndUpdatesChapterTitle() {
        // 必须等到 currentHref 真的有值再点：否则"点击后 href 变了"可以由
        // navigator 的首个 locator 自然到达导出 —— 那就是一条自我实现的假绿。
        val before = composeRule.awaitState {
            it is ReaderState.Ready && it.currentHref != null
        } as ReaderState.Ready

        composeRule.onNodeWithContentDescription(
            ReaderTestFixture.stringOf(R.string.reader_action_next),
            substring = false,
            useUnmergedTree = true,
        ).performClick()

        val after = composeRule.awaitState {
            it is ReaderState.Ready && it.currentHref != before.currentHref
        } as ReaderState.Ready

        val order = composeRule.runOnIdle {
            ReaderTestFixture.readingOrderHrefs(composeRule.activity)
        }
        val beforeIndex = order.indexOf(before.currentHref)
        val afterIndex = order.indexOf(after.currentHref)
        assertTrue(
            "下一章必须是 readingOrder 的紧后一项（before=$beforeIndex, after=$afterIndex, order=$order）",
            beforeIndex >= 0 && afterIndex == beforeIndex + 1,
        )

        val beforeTitle = before.chapterTitle
        val afterTitle = after.chapterTitle
        if (beforeTitle != null && afterTitle != null) {
            assertTrue(
                "移动到下一章后顶栏章节标题必须变化（$before.currentHref -> $after.currentHref，" +
                    "标题却仍是「$afterTitle」）",
                beforeTitle != afterTitle,
            )
        }
    }

    private fun awaitReady(): ReaderState.Ready =
        composeRule.awaitState { it is ReaderState.Ready } as ReaderState.Ready

    private val tocLabel: String
        get() = ReaderTestFixture.stringOf(R.string.reader_action_toc)

    private val tocTitle: String
        get() = ReaderTestFixture.stringOf(R.string.reader_toc_title)
}
