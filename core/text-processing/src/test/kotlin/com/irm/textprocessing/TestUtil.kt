package com.irm.textprocessing

import com.irm.domain.model.BookId
import com.irm.domain.model.ChapterId
import com.irm.domain.model.ChapterText
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.NormalizedToken
import com.irm.domain.model.ProcessorConfig
import com.irm.domain.model.ResourceHref
import com.irm.domain.model.Surface
import com.irm.domain.model.TextBlock
import com.irm.domain.model.TextOffset
import com.irm.domain.model.Token
import com.irm.domain.model.TokenFlag
import com.irm.textprocessing.extraction.XhtmlInput
import java.text.Normalizer
import java.util.Locale

/** 测试辅助：构造 IRM-009 抽取入参（固定 UUID，便于断言）。 */
fun mkExtractionInput(xhtml: String, href: String = "chapter.xhtml"): XhtmlInput =
    XhtmlInput(
        bookId = BookId.parseOrNull("00000000-0000-0000-0000-000000000000")!!,
        chapterId = ChapterId.parseOrNull("00000000-0000-0000-0000-000000000001")!!,
        resourceHref = ResourceHref(href),
        language = LanguageCode.ENGLISH,
        xhtml = xhtml,
    )

/** 测试辅助：用单块、偏移从 0 开始的章节，便于断言 offset 与 surface 拼回。 */
fun mkChapter(text: String, id: String = "00000000-0000-0000-0000-000000000001"): ChapterText {
    val chapterId = ChapterId.parseOrNull(id)
        ?: error("测试固定 chapterId 必须为合法 UUID")
    return ChapterText(
        bookId = com.irm.domain.model.BookId.parseOrNull("00000000-0000-0000-0000-000000000000")!!,
        chapterId = chapterId,
        resourceHref = ResourceHref("chapter.xhtml"),
        language = LanguageCode.ENGLISH,
        blocks = listOf(TextBlock(text, TextOffset(0), com.irm.domain.model.BlockKind.PARAGRAPH)),
    )
}

fun defaultConfig(version: String = "irm-text-test-1.0.0"): ProcessorConfig =
    ProcessorConfig(processorVersion = com.irm.domain.model.ProcessorVersion(version))

/** 由单词构造一个测试用 Token（偏移 0..len，足够 lemmatizer 使用）。 */
fun tok(word: String, index: Int = 0): Token {
    val surface = Surface(word)
    val normalized = NormalizedToken.of(word)
    val flags = mutableSetOf<TokenFlag>()
    if (word.any { it.isDigit() }) flags += TokenFlag.DIGITS
    if (word.contains('\'')) flags += TokenFlag.CONTAINS_INTERNAL_APOSTROPHE
    return Token(
        index = index,
        surface = surface,
        normalized = normalized,
        sentenceIndex = 0,
        textStart = TextOffset(0),
        textEnd = TextOffset(word.length),
        flags = flags,
    )
}

/** 模块内部归一化副本（与实现一致），供测试断言。 */
fun foldCase(input: String): String =
    Normalizer.normalize(input, Normalizer.Form.NFC).lowercase(Locale.ROOT).replace('\u2019', '\'').replace('\u2018', '\'')
