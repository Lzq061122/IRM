package com.irm.irm.feature.reader

import com.irm.domain.model.BookId
import com.irm.domain.model.ChapterId
import com.irm.domain.model.ChapterText
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.ResourceHref
import com.irm.domain.model.TextBlock
import com.irm.domain.model.TextOffset
import com.irm.irm.reader.readium.navigator.RawWordInteraction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `DefaultWordPositionResolver` 的 **JVM 单测**（RWI-11 第二切片）。
 *
 * 用固定的 [ChapterText] fixture 直接验证真实块定位与真实句切分，
 * 不依赖设备，也不依赖 Readium。这里断言的是**解析器自身**的行为，
 * 不是设备点击覆盖（点击链由设备用例覆盖）。
 */
class WordPositionResolverTest {

    private fun chapter(blocks: List<TextBlock>) = ChapterText(
        bookId = BookId.random(),
        chapterId = ChapterId.random(),
        resourceHref = ResourceHref("OEBPS/chapter.xhtml"),
        language = LanguageCode.ENGLISH,
        blocks = blocks,
    )

    private fun tap(
        offset: Int,
        href: String = "OEBPS/chapter.xhtml",
        blockPath: String = "html[1]/body[1]/p[1]",
        surface: String = "man",
        blockIndex: Int? = null,
    ) = RawWordInteraction(
        surface = surface,
        resourceHref = href,
        blockPath = blockPath,
        blockTextOffset = offset,
        contextBefore = "The ",
        contextAfter = " saw",
        blockIndex = blockIndex,
    )

    /** 正常路径：块内偏移落到真实块，句切分给出包含该词的句子区间。 */
    @Test fun resolvesBlockAndSentenceFromRealChapterText() = runBlocking {
        val text = "The man saw the saw. Then he left."
        val resolver = DefaultWordPositionResolver(
            ChapterTextProvider { chapter(listOf(TextBlock(text = text, startOffset = TextOffset(0)))) },
        )
        val result = resolver.resolve(tap(offset = 4)) // "man" 在 4..7
        assertTrue("应解析成功，实际=$result", result is PositionResolution.Resolved)
        val resolved = result as PositionResolution.Resolved
        assertEquals(0, resolved.blockIndex)
        // 第一句 "The man saw the saw." 的块内区间
        assertEquals(0, resolved.sentenceStart)
        assertEquals(20, resolved.sentenceEnd)
    }

    /** 第二个句子里的词应定位到第二句，而不是永远返回第一句。 */
    @Test fun locatesTheSentenceThatActuallyContainsTheWord() = runBlocking {
        val text = "The man saw the saw. Then he left."
        val resolver = DefaultWordPositionResolver(
            ChapterTextProvider { chapter(listOf(TextBlock(text = text, startOffset = TextOffset(0)))) },
        )
        val result = resolver.resolve(tap(offset = 24)) // "he" 在第二句
        assertTrue(result is PositionResolution.Resolved)
        val resolved = result as PositionResolution.Resolved
        assertEquals("应定位到第二句起点", 21, resolved.sentenceStart)
    }

    /**
     * 生产路径：显式 `blockIndex` 为主标识（JS 按抽取器同一规则算出），不依赖 blockPath 猜块。
     * 判别性：同一 blockPath、不同 blockIndex 必须落到不同块。
     */
    @Test fun explicitBlockIndexSelectsTheBlock() = runBlocking {
        val blocks = listOf(
            TextBlock(text = "First one.", startOffset = TextOffset(0)),
            TextBlock(text = "Second block here.", startOffset = TextOffset(10)),
        )
        val resolver = DefaultWordPositionResolver(ChapterTextProvider { chapter(blocks) })
        val via0 = resolver.resolve(tap(offset = 0, surface = "First", blockIndex = 0))
        val via1 = resolver.resolve(tap(offset = 0, surface = "Second", blockIndex = 1))
        assertEquals(0, (via0 as PositionResolution.Resolved).blockIndex)
        assertEquals(1, (via1 as PositionResolution.Resolved).blockIndex)
    }

    /** 显式 blockIndex 越界 → LOCATOR 失败，不就近取块。 */
    @Test fun blockIndexOutOfRangeFailsLocator() = runBlocking {
        val resolver = DefaultWordPositionResolver(
            ChapterTextProvider { chapter(listOf(TextBlock(text = "Only block.", startOffset = TextOffset(0)))) },
        )
        val result = resolver.resolve(tap(offset = 0, surface = "Only", blockIndex = 9))
        assertTrue(result is PositionResolution.Failed)
        assertEquals(
            com.irm.domain.model.ResolutionFailureStage.LOCATOR,
            (result as PositionResolution.Failed).stage,
        )
    }

    /**
     * 回退路径（无 blockIndex）：用 blockPath 末段 kind + **内容唯一性**核对。
     * 判别性：`p[2]` 与 `p[1]` 在内容不同时各自命中对应块。
     */
    @Test fun pathFallbackUsesContentUniquenessToPickBlock() = runBlocking {
        val blocks = listOf(
            TextBlock(text = "First one.", startOffset = TextOffset(0)),
            TextBlock(text = "Second block here.", startOffset = TextOffset(10)),
        )
        val resolver = DefaultWordPositionResolver(ChapterTextProvider { chapter(blocks) })
        val first = resolver.resolve(tap(offset = 0, surface = "First", blockPath = "html[1]/body[1]/p[1]"))
        val second = resolver.resolve(tap(offset = 0, surface = "Second", blockPath = "html[1]/body[1]/p[2]"))
        assertEquals(0, (first as PositionResolution.Resolved).blockIndex)
        assertEquals(1, (second as PositionResolution.Resolved).blockIndex)
    }

    /**
     * 歧义必须显式失败：同一 surface 出现在多个同 kind 块时**不得猜块**
     * （仲裁：无法可靠唯一映射时只可显式失败）。
     */
    @Test fun ambiguousSurfaceAcrossBlocksFailsLocator() = runBlocking {
        val blocks = listOf(
            TextBlock(text = "same word here.", startOffset = TextOffset(0)),
            TextBlock(text = "same word again.", startOffset = TextOffset(20)),
        )
        val resolver = DefaultWordPositionResolver(ChapterTextProvider { chapter(blocks) })
        val result = resolver.resolve(tap(offset = 0, surface = "same", blockPath = "html[1]/body[1]/p[1]"))
        assertTrue("歧义必须失败，实际=$result", result is PositionResolution.Failed)
        assertEquals(
            com.irm.domain.model.ResolutionFailureStage.LOCATOR,
            (result as PositionResolution.Failed).stage,
        )
    }

    /** blockPath 标签无法映射到任何 kind → LOCATOR 失败（不猜块）。 */
    @Test fun unmappableTagFailsLocator() = runBlocking {
        val resolver = DefaultWordPositionResolver(
            ChapterTextProvider { chapter(listOf(TextBlock(text = "Only block.", startOffset = TextOffset(0)))) },
        )
        val result = resolver.resolve(tap(offset = 0, surface = "Only", blockPath = "html[1]/body[1]/table[9]"))
        assertTrue(result is PositionResolution.Failed)
        assertEquals(
            com.irm.domain.model.ResolutionFailureStage.LOCATOR,
            (result as PositionResolution.Failed).stage,
        )
    }

    /**
     * 章节文本取不到 → **Failed(LOCATOR)**：有效点击已发起资源获取而资源缺失，
     * 属 locator 阶段已尝试且失败（QA-004 裁定）。
     */
    @Test fun missingChapterTextFailsLocator() = runBlocking {
        val resolver = DefaultWordPositionResolver(ChapterTextProvider { null })
        assertEquals(
            PositionResolution.Failed(com.irm.domain.model.ResolutionFailureStage.LOCATOR),
            resolver.resolve(tap(0)),
        )
    }

    /** 偏移超出所有块 → Failed(LOCATOR)，不猜一个"最近的块"。 */
    @Test fun offsetBeyondAllBlocksFailsLocator() = runBlocking {
        val resolver = DefaultWordPositionResolver(
            ChapterTextProvider { chapter(listOf(TextBlock(text = "short", startOffset = TextOffset(0)))) },
        )
        val result = resolver.resolve(tap(offset = 99))
        assertTrue(result is PositionResolution.Failed)
        assertEquals(
            com.irm.domain.model.ResolutionFailureStage.LOCATOR,
            (result as PositionResolution.Failed).stage,
        )
    }

    /** 取章节文本时抛异常 → Failed(LOCATOR)，不是崩溃、不是静默成功。 */
    @Test fun providerThrowingYieldsLocatorFailure() = runBlocking {
        val resolver = DefaultWordPositionResolver(ChapterTextProvider { throw IllegalStateException("boom") })
        val result = resolver.resolve(tap(0))
        assertTrue(result is PositionResolution.Failed)
        assertEquals(
            com.irm.domain.model.ResolutionFailureStage.LOCATOR,
            (result as PositionResolution.Failed).stage,
        )
    }
}
