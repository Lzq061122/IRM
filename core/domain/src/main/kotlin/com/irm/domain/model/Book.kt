package com.irm.domain.model

import kotlinx.serialization.Serializable

/**
 * 书籍（规格 G2）。
 *
 * Invariant：活跃行 contentHash 唯一（重复导入 = 同一本书，不复制第二份）。
 */
@Serializable
data class Book(
    val id: BookId,
    val contentHash: ContentHash,
    val title: String,
    val authors: List<String>,
    val language: LanguageCode,
    val sourceFileName: String,
    val localUri: String,
    val coverPath: String? = null,
    val layoutType: LayoutType,
    val drmStatus: DrmStatus,
    val importStatus: ImportStatus,
    val importErrorCode: ImportErrorCode? = null,
    val createdAt: IrmInstant,
    val updatedAt: IrmInstant,
    val lastOpenedAt: IrmInstant? = null,
) {
    init {
        require(title.isNotBlank()) { "书名不能为空" }
        require(updatedAt.epochMillis >= createdAt.epochMillis) { "updatedAt 不能早于 createdAt" }
    }

    val isReadable: Boolean
        get() = importStatus == ImportStatus.READY &&
            layoutType == LayoutType.REFLOWABLE &&
            drmStatus != DrmStatus.DETECTED
}

/** spine 中的一章；只描述结构，文本内容由 IRM-009 抽取消。 */
@Serializable
data class Chapter(
    val id: ChapterId,
    val bookId: BookId,
    val spineIndex: Int,
    val resourceHref: ResourceHref,
    val title: String? = null,
    val mediaType: String,
    val linear: Boolean = true,
    val textHash: String? = null,
    val processingStatus: ProcessingStatus = ProcessingStatus.PENDING,
    val processorVersion: ProcessorVersion? = null,
    val tokenCount: Int? = null,
) {
    init {
        require(spineIndex >= 0) { "spineIndex 不能为负" }
        require(tokenCount == null || tokenCount >= 0) { "tokenCount 不能为负" }
    }
}

/** 书架列表用的一行摘要，避免把整本书和正文带进 UI。 */
@Serializable
data class BookSummary(
    val bookId: BookId,
    val title: String,
    val authors: List<String>,
    val coverPath: String? = null,
    val totalProgression: Double? = null,
    val importStatus: ImportStatus,
    val lastOpenedAt: IrmInstant? = null,
)
