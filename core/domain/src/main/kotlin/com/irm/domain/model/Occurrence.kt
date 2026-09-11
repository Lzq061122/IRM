package com.irm.domain.model

import kotlinx.serialization.Serializable

/**
 * 文本中的一次出现（occurrence）——**文本事实**，不代表用户看过（规格 E1）。
 *
 * 与 encounter 的边界：
 * - TextOccurrence：预处理时就能算出来，用户没打开书也存在；
 * - LearningEvent(ENCOUNTER_CONFIRMED)：进入可视区域并满足 dwell/点击后才产生。
 *
 * 预处理、预加载、快速翻页都**不能**制造 encounter。
 */
@Serializable
data class TextOccurrence(
    /** 由 contentHash + href + offset + lemma 派生的确定性 ID（ADR-0004）。 */
    val id: OccurrenceId,
    val bookId: BookId,
    val chapterId: ChapterId,
    val vocabularyEntryId: VocabularyEntryId?,
    val surface: Surface,
    val normalized: NormalizedToken,
    val lemma: Lemma,
    val sentenceText: SentenceText,
    val sentenceHash: SentenceHash,
    val resourceHref: ResourceHref,
    val textStart: TextOffset,
    val textEnd: TextOffset,
    val locator: PublicationLocator,
    val locatorHash: LocatorHash,
    val processorVersion: ProcessorVersion,
) {
    init {
        require(textEnd.value > textStart.value) { "textEnd 必须大于 textStart" }
    }

    companion object {
        fun create(
            bookId: BookId,
            contentHash: ContentHash,
            chapterId: ChapterId,
            vocabularyEntryId: VocabularyEntryId?,
            surface: Surface,
            normalized: NormalizedToken,
            lemma: Lemma,
            sentenceText: SentenceText,
            resourceHref: ResourceHref,
            textStart: TextOffset,
            textEnd: TextOffset,
            locator: PublicationLocator,
            processorVersion: ProcessorVersion,
        ): TextOccurrence {
            val locatorHash = locator.hash()
            return TextOccurrence(
                id = IrmIds.occurrenceId(contentHash, resourceHref, textStart, lemma),
                bookId = bookId,
                chapterId = chapterId,
                vocabularyEntryId = vocabularyEntryId,
                surface = surface,
                normalized = normalized,
                lemma = lemma,
                sentenceText = sentenceText,
                sentenceHash = IrmHashes.sentenceHash(sentenceText),
                resourceHref = resourceHref,
                textStart = textStart,
                textEnd = textEnd,
                locator = locator,
                locatorHash = locatorHash,
                processorVersion = processorVersion,
            )
        }
    }
}
