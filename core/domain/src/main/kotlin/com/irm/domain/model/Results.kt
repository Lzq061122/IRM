package com.irm.domain.model

import kotlinx.serialization.Serializable

/**
 * 契约要求（规格 M）：所有写方法返回 typed result，不用 Boolean 吞错误。
 * 以下 sealed/数据类即为全应用统一的返回形状。
 */

@Serializable
data class ImportRejection(val code: ImportErrorCode, val message: String)

@Serializable
sealed interface ImportResult {
    @Serializable
    data class Imported(val book: Book) : ImportResult

    /** 同 content hash 已存在：不复制第二份，直接打开（规格 F2）。 */
    @Serializable
    data class Duplicate(val existingBookId: BookId, val book: Book) : ImportResult

    @Serializable
    data class Rejected(val rejection: ImportRejection) : ImportResult
}

@Serializable
sealed interface OpenPublicationResult {
    @Serializable
    data class Opened(val book: Book, val locator: PublicationLocator?) : OpenPublicationResult

    @Serializable
    data class Failed(val code: ImportErrorCode, val message: String) : OpenPublicationResult
}

/** 删书：默认级联删除该书产生的事件并重建受影响词状态（规格 E5）。 */
@Serializable
data class DeleteBookResult(
    val bookId: BookId,
    val deletedEvents: Int,
    val rebuiltWordStates: Int,
    val fileRemoved: Boolean,
)

@Serializable
sealed interface NavigationResult {
    @Serializable
    data object Applied : NavigationResult

    @Serializable
    data class Failed(val message: String) : NavigationResult
}

@Serializable
sealed interface RecordResult {
    @Serializable
    data class Inserted(val eventId: EventId) : RecordResult

    /** 幂等命中：重试不应产生第二条事件（规格 IRM-015）。 */
    @Serializable
    data class Duplicate(val existingEventId: EventId) : RecordResult

    @Serializable
    data class Rejected(val reason: String) : RecordResult
}

@Serializable
data class BatchRecordResult(
    val inserted: List<EventId>,
    val duplicates: Int,
    val rejected: List<RejectedEvent>,
) {
    @Serializable
    data class RejectedEvent(val index: Int, val reason: String)
}

@Serializable
data class ProjectionResult(
    val state: UserWordState,
    val changed: Boolean,
    /** 事件是否被计分（例如 REVIEW_RESULT 在 MVP 不参与计分）。 */
    val applied: Boolean,
    val reason: String? = null,
)

@Serializable
sealed interface InterventionDecision {
    @Serializable
    data class Show(
        val vocabularyEntryId: VocabularyEntryId,
        val displayLemma: Lemma,
        val policyVersion: String,
    ) : InterventionDecision

    /** 同屏多个目标词时折叠为一条汇总，避免连续弹窗（规格 E3）。 */
    @Serializable
    data class Batch(
        val count: Int,
        val policyVersion: String,
    ) : InterventionDecision

    @Serializable
    data class Suppress(
        val reason: SuppressionReason,
        val policyVersion: String,
    ) : InterventionDecision
}

@Serializable
data class RejectedRow(val lineNumber: Int, val raw: String, val reason: String)

@Serializable
data class ImportPreview(
    val previewId: PreviewId,
    val totalLines: Int,
    val validCount: Int,
    val duplicateCount: Int,
    val rejected: List<RejectedRow>,
    val hasBom: Boolean,
    /** 只支持 UTF-8；编码异常必须让用户可见（规格 IRM-012）。 */
    val encodingOk: Boolean,
)

@Serializable
data class ImportSummary(
    val listId: ListId,
    val revisionId: RevisionId,
    val revisionNumber: Int,
    val validCount: Int,
    val rejectedCount: Int,
    /** 同 source hash 重复导入幂等（规格 G2）。 */
    val idempotent: Boolean,
)

@Serializable
data class DeleteListResult(
    val listId: ListId,
    val deletedMembers: Int,
    val deletedLearningEvents: Int,
)

@Serializable
data class ClearResult(
    val deletedEvents: Int,
    val rebuiltWordStates: Int,
    val clearedOccurrences: Int = 0,
)

@Serializable
data class ExportOptions(
    /** 导出默认去掉原句与书名（规格 P）。 */
    val includeSentences: Boolean = false,
    val includeBookTitles: Boolean = false,
    val pseudonymizeIds: Boolean = true,
)

@Serializable
data class ExportResult(
    val files: List<String>,
    val eventCount: Int,
    val options: ExportOptions,
)
