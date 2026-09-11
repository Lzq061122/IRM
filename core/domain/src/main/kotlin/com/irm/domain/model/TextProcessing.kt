package com.irm.domain.model

import kotlinx.serialization.Serializable

/** 抽取后的一个文本块（段落/标题/列表项），保留可回定位的偏移。 */
@Serializable
data class TextBlock(
    val text: String,
    val startOffset: TextOffset,
    /** 块类型：隐藏节点、目录、版权页等默认不参与 encounter（规格 N）。 */
    val kind: BlockKind = BlockKind.PARAGRAPH,
) {
    val endOffset: TextOffset get() = TextOffset(startOffset.value + text.length)
}

@Serializable
enum class BlockKind {
    PARAGRAPH,
    HEADING,
    LIST_ITEM,
    QUOTE,
    /** 脚注：默认不计入 encounter。 */
    FOOTNOTE,
    /** 目录/导航：默认不计入 encounter。 */
    NAVIGATION,
    /** aria-hidden / display:none 等不可见节点。 */
    HIDDEN,
    UNKNOWN,
}

/** TextProcessor 的输入：不含 Readium/Android 类型（ADR-0002）。 */
@Serializable
data class ChapterText(
    val bookId: BookId,
    val chapterId: ChapterId,
    val resourceHref: ResourceHref,
    val language: LanguageCode,
    val blocks: List<TextBlock>,
)

@Serializable
data class ProcessorConfig(
    val processorVersion: ProcessorVersion,
    val language: LanguageCode = LanguageCode.ENGLISH,
    val maxSentenceChars: Int = SentenceText.MAX_LENGTH,
    val keepHyphenatedAsOne: Boolean = true,
    val allowProperNounCandidates: Boolean = false,
)

/** 一个 token 及其在章节纯文本中的偏移。 */
@Serializable
data class Token(
    val index: Int,
    val surface: Surface,
    val normalized: NormalizedToken,
    val sentenceIndex: Int,
    val textStart: TextOffset,
    val textEnd: TextOffset,
    val flags: Set<TokenFlag> = emptySet(),
) {
    init {
        require(index >= 0 && sentenceIndex >= 0) { "索引不能为负" }
        require(textEnd.value > textStart.value) { "textEnd 必须大于 textStart" }
    }
}

@Serializable
data class ProcessedSentence(
    val index: Int,
    val text: SentenceText,
    val textStart: TextOffset,
    val textEnd: TextOffset,
)

/** 词形还原候选。保守策略：宁可漏配，不可大量误配（规格 IRM-011）。 */
@Serializable
data class LemmaCandidate(
    val lemma: Lemma,
    val reason: LemmaReason,
    val confidence: Double,
) {
    init { require(confidence in 0.0..1.0) { "confidence 必须在 0..1" } }
}

@Serializable
data class VocabularyMatch(
    val tokenIndex: Int,
    val vocabularyEntryId: VocabularyEntryId,
    val lemma: Lemma,
    val matchedBy: LemmaReason,
)

@Serializable
data class ProcessingDiagnostic(
    val code: String,
    val message: String,
    /** 只记录结构性信息（偏移、节点名），不得含正文原文（规格 P）。 */
    val context: String? = null,
)

/** TextProcessor 的纯函数输出。不知道数据库与 UI（规格 H2）。 */
@Serializable
data class ProcessedChapter(
    val chapterId: ChapterId,
    val processorVersion: ProcessorVersion,
    val sentences: List<ProcessedSentence>,
    val tokens: List<Token>,
    val diagnostics: List<ProcessingDiagnostic> = emptyList(),
)
