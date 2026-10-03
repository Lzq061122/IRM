package com.irm.irm.feature.reader.qa

import com.irm.domain.model.BookId
import com.irm.domain.model.ChapterId
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.ResourceHref
import com.irm.domain.model.ResolutionFailureStage
import com.irm.irm.feature.reader.ChapterTextProvider
import com.irm.irm.feature.reader.DefaultWordPositionResolver
import com.irm.irm.feature.reader.PositionResolution
import com.irm.irm.feature.reader.StatementLocator
import com.irm.irm.reader.readium.navigator.RawWordInteraction
import com.irm.textprocessing.extraction.XhtmlChapterExtractor
import com.irm.textprocessing.extraction.XhtmlInput
import com.irm.textprocessing.segment.SentenceSegmenter
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA 手算 DOM 块路径和原始 textContent 偏移，检验与实际抽取结果的映射。 */
class WordPositionMappingQaTest {
    private val chapter by lazy {
        val source = File("../test-fixtures/reader-word-interaction/position-mapping.xhtml").readText()
        XhtmlChapterExtractor.extract(XhtmlInput(
            BookId.random(), ChapterId.random(), ResourceHref("OEBPS/position-mapping.xhtml"),
            LanguageCode.ENGLISH, source,
        )).chapterText
    }
    private val resolver by lazy { DefaultWordPositionResolver(ChapterTextProvider { chapter }) }

    private fun tap(surface: String, path: String, offset: Int) = RawWordInteraction(
        surface, "OEBPS/position-mapping.xhtml", path, offset, "", "",
    )

    @Test fun pOrdinalAfterHeadingMustFindParagraph() = runBlocking {
        assertEquals(listOf("Heading.", "Alpha waits.", "One two.", "Go!Next"),
            chapter.blocks.map { it.text })
        val result = resolver.resolve(tap("Alpha", "html[1]/body[1]/p[1]", 0))
        assertTrue("p[1] is the second extracted block; actual=$result",
            result is PositionResolution.Resolved && result.blockIndex == 1)
    }

    @Test fun nestedPPathMustFindNestedParagraph() = runBlocking {
        val result = resolver.resolve(tap("One", "html[1]/body[1]/div[1]/p[1]", 0))
        assertTrue("nested p[1] is the third extracted block; actual=$result",
            result is PositionResolution.Resolved && result.blockIndex == 2)
    }

    @Test fun domOffsetMustSurviveWhitespaceNormalization() = runBlocking {
        // In original DOM textContent "One        two.", "two" starts at UTF-16 offset 11.
        assertEquals("One two.", chapter.blocks[2].text)
        val result = resolver.resolve(tap("two", "html[1]/body[1]/div[1]/p[1]", 11))
        assertTrue("valid DOM offset 11 must not be reported as LOCATOR failure; actual=$result",
            result !is PositionResolution.Failed || result.stage != ResolutionFailureStage.LOCATOR)
    }

    @Test fun whitespaceMismatchAloneMustNotLoseValidDomWord() = runBlocking {
        val isolated = XhtmlChapterExtractor.extract(XhtmlInput(
            BookId.random(), ChapterId.random(), ResourceHref("OEBPS/position-mapping.xhtml"),
            LanguageCode.ENGLISH, "<html><body><p>One        two.</p></body></html>",
        )).chapterText
        assertEquals(listOf("One two."), isolated.blocks.map { it.text })
        val isolatedResolver = DefaultWordPositionResolver(ChapterTextProvider { isolated })
        val result = isolatedResolver.resolve(tap("two", "html[1]/body[1]/p[1]", 11))
        assertTrue("one valid DOM block still loses offset after normalization; actual=$result",
            result is PositionResolution.Resolved)
    }

    @Test fun missingHrefAfterAttemptRecordsLocatorFailure() = runBlocking {
        val missing = DefaultWordPositionResolver(ChapterTextProvider { null })
        assertEquals(PositionResolution.Failed(ResolutionFailureStage.LOCATOR),
            missing.resolve(tap("Alpha", "html[1]/body[1]/p[1]", 0)))
    }

    @Test fun sentenceStartIsExcludedFromPreviousHalfOpenSpan() {
        val spans = SentenceSegmenter.segment("Go!Next")
        assertEquals(listOf(0 to 3, 3 to 7), spans.map { it.start to it.end })
        assertEquals(3 to 7, StatementLocator.locate("Go!Next", 3))
    }
}
