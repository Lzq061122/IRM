package com.irm.irm.feature.reader

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.irm.domain.model.BookId
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 规格 §IRM-007 的验收项之一 **Reader instrumentation**：阅读态真的拿到了内容。
 *
 * 这里刻意不看 UI——它的职责是证明"设备上真的跑起来了 Readium"这条链路：
 *
 * - [Publication] 被打开且被 ViewModel 持有（不是 Error 态假装成功）；
 * - `currentHref` 非空：它**只有**在 `navigator.currentLocator` 上报之后才会被赋值，
 *   所以这是"navigator 真的产出了位置"的存在性证据，不需要额外的 logcat 断言；
 * - TOC 与上下章能力来自真实的 readingOrder / tableOfContents，不是写死的期望值。
 *
 * ⚠️ 边界：本派单不碰 IRM-014 的行为语义，这里没有 encounter / 查词 / 高亮。
 */
@RunWith(AndroidJUnit4::class)
class ReaderInstrumentationTest {

    private var scenario: ActivityScenario<ReaderActivity>? = null

    @After
    fun tearDown() {
        runCatching { scenario?.close() }
    }

    @Test
    fun validBook_reachesReadyWithLocatorAndToc() {
        val bookId = ReaderTestFixture.importCorpus()
        scenario = ActivityScenario.launch(ReaderTestFixture.readerIntent(bookId))

        val ready = scenario!!.awaitState { it is ReaderState.Ready } as ReaderState.Ready

        assertNotNull(
            "currentHref 只能由 navigator 上报 locator 后赋值，为 null 说明 navigator 没产出位置",
            ready.currentHref,
        )
        assertTrue("目录不该为空：这本书有真实 tableOfContents", ready.toc.isNotEmpty())
        assertTrue("多章节书应能翻到下一章", ready.canGoNext)

        var readingOrderSize = 0
        scenario!!.onActivity { activity ->
            val publication = ReaderTestFixture.readerViewModel(activity).publication
            assertNotNull("阅读态必须持有 Publication，否则 navigator 无从构造", publication)
            readingOrderSize = requireNotNull(publication).readingOrder.size
        }
        assertTrue("readingOrder 至少要两项，上一/下一章才有意义（实际 $readingOrderSize）", readingOrderSize >= 2)
    }

    /**
     * 不存在的书 → Error，且**不许**被降级成 Empty 或 Ready。
     * 这是 IRM-009 的教训：身份匹配失败时不要拿"位置的相近解"来兜底。
     */
    @Test
    fun unknownBookId_endsInError() {
        scenario = ActivityScenario.launch(ReaderTestFixture.readerIntent(BookId.random()))

        val state = scenario!!.awaitState { it is ReaderState.Error } as ReaderState.Error
        assertTrue(
            "错误文案应能看出是「书不在书架」，实际是：${state.message}",
            state.message.contains("不在书架"),
        )
    }

    /** 没指定书 → Empty（`intent` 里根本没有 extra），与"打不开"是两回事。 */
    @Test
    fun noBookId_endsInEmpty() {
        scenario = ActivityScenario.launch(ReaderTestFixture.readerIntent(null))

        val state = scenario!!.awaitState { it is ReaderState.Empty }
        assertTrue("没指定书应当是 Empty 态，实际是 ${state::class.simpleName}", state is ReaderState.Empty)
    }
}
