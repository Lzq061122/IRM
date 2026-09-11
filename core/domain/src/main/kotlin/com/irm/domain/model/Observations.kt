package com.irm.domain.model

import kotlinx.serialization.Serializable

/**
 * Reader 桥接层输出的观察 DTO。
 *
 * 关键边界：`VisibilityObservation` **不是** EncounterEvent。
 * "进入可视区域"只是 UI 观测，是否计 encounter 由 ConfirmEncounterUseCase
 * 按阈值决定（规格 M 契约要求 / IRM-016）。
 */
@Serializable
data class VisibilityObservation(
    val occurrenceId: OccurrenceId,
    val bookId: BookId,
    val chapterId: ChapterId,
    val vocabularyEntryId: VocabularyEntryId?,
    val locator: PublicationLocator,
    /** 可见比例 0..1，由 IntersectionObserver 上报。 */
    val visibilityRatio: Double,
    /** 连续可见时长；快速翻页时该值很小，不应触发 encounter。 */
    val dwellMillis: Long,
    val observedAt: IrmInstant,
    /** 布局是否稳定（刚 reflow / 旋转中上报的观测应丢弃）。 */
    val viewportStable: Boolean = true,
) {
    init {
        require(visibilityRatio in 0.0..1.0) { "visibilityRatio 必须在 0..1" }
        require(dwellMillis >= 0L) { "dwellMillis 不能为负" }
    }
}

@Serializable
data class WordTap(
    val occurrenceId: OccurrenceId?,
    val bookId: BookId,
    val chapterId: ChapterId,
    val surface: Surface,
    val lemma: Lemma?,
    val sentenceText: SentenceText?,
    val locator: PublicationLocator,
    val tappedAt: IrmInstant,
) {
    init {
        require(occurrenceId != null || lemma != null) {
            "WordTap 至少要有 occurrenceId 或 lemma，否则无法归属"
        }
    }
}

@Serializable
enum class ReaderTheme {
    LIGHT,
    DARK,
    SEPIA,
}

@Serializable
enum class ScrollMode {
    PAGINATED,
    SCROLLING,
}

/** 阅读器偏好：只保留有限档位，不自建复杂主题系统（规格 C）。 */
@Serializable
data class ReaderPreferences(
    val fontScale: Float = 1.0f,
    val lineHeightScale: Float = 1.4f,
    val theme: ReaderTheme = ReaderTheme.LIGHT,
    val scrollMode: ScrollMode = ScrollMode.PAGINATED,
    val publisherStyles: Boolean = true,
) {
    init {
        require(fontScale in 0.75f..2.5f) { "fontScale 超出允许区间: $fontScale" }
        require(lineHeightScale in 1.0f..2.5f) { "lineHeightScale 超出允许区间: $lineHeightScale" }
    }
}

/**
 * 导入来源。domain 不能引用 Android `Uri`，因此用不透明的引用字符串 +
 * 展示名（ADR-0002 记录的唯一一处与规格 M 签名差异）。
 */
@Serializable
data class ImportSource(
    val reference: String,
    val displayName: String,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
) {
    init {
        require(reference.isNotBlank()) { "ImportSource.reference 不能为空" }
        require(sizeBytes == null || sizeBytes >= 0L) { "sizeBytes 不能为负" }
    }
}

/** 词表导入来源（同样是 Android Uri 的 domain 替身）。 */
@Serializable
data class VocabularyImportSource(
    val reference: String,
    val displayName: String,
    val detectedDelimiter: Char? = null,
)
