package com.irm.domain.model

import kotlinx.serialization.Serializable

/**
 * 事件载荷白名单。
 *
 * payload 只装"事件特有、低查询频率"的字段；
 * 用于筛选/关联的字段必须正规化成列（规格 L）。
 * 这里用 sealed 结构而不是自由 JSON，是为了让隐私检查可以静态枚举。
 */
@Serializable
sealed interface LearningEventPayload

private fun requireEventContract(
    type: LearningEventType,
    payload: LearningEventPayload,
    sessionId: SessionId?,
    bookId: BookId?,
    chapterId: ChapterId?,
    vocabularyEntryId: VocabularyEntryId?,
    occurrenceId: OccurrenceId?,
) {
    fun requirePayload(expected: Class<*>) {
        require(expected.isInstance(payload)) {
            "$type 必须使用 ${expected.simpleName}，实际为 ${payload::class.simpleName}"
        }
    }
    fun requirePresent(value: Any?, name: String) = require(value != null) { "$type 缺少必需字段 $name" }
    when (type) {
        LearningEventType.ENCOUNTER_CONFIRMED -> {
            requirePayload(EncounterConfirmedPayload::class.java)
            requirePresent(sessionId, "sessionId")
            requirePresent(bookId, "bookId")
            requirePresent(chapterId, "chapterId")
            requirePresent(vocabularyEntryId, "vocabularyEntryId")
            requirePresent(occurrenceId, "occurrenceId")
        }
        LearningEventType.LOOKUP_OPENED -> {
            requirePayload(LookupOpenedPayload::class.java)
            requirePresent(vocabularyEntryId, "vocabularyEntryId")
        }
        LearningEventType.DISCOVERY_SHOWN -> {
            requirePayload(DiscoveryShownPayload::class.java)
            requirePresent(vocabularyEntryId, "vocabularyEntryId")
        }
        LearningEventType.DISCOVERY_SUPPRESSED -> {
            requirePayload(DiscoverySuppressedPayload::class.java)
            requirePresent(vocabularyEntryId, "vocabularyEntryId")
        }
        LearningEventType.USER_WORD_OVERRIDE -> {
            requirePayload(UserWordOverridePayload::class.java)
            requirePresent(vocabularyEntryId, "vocabularyEntryId")
        }
        LearningEventType.REVIEW_RESULT -> {
            requirePayload(ReviewResultPayload::class.java)
            requirePresent(vocabularyEntryId, "vocabularyEntryId")
        }
        LearningEventType.ASSISTANCE_SHOWN -> {
            requirePayload(AssistanceShownPayload::class.java)
            requirePresent(vocabularyEntryId, "vocabularyEntryId")
        }
    }
}

@Serializable
data class EncounterConfirmedPayload(
    val evidenceQuality: Double,
    val qualityTier: EvidenceQualityTier,
    val visibilityRatio: Double,
    val dwellMillis: Long,
    val trigger: EncounterTrigger,
) : LearningEventPayload {
    init {
        require(evidenceQuality in 0.0..1.0) { "evidenceQuality 必须在 0..1" }
        require(visibilityRatio in 0.0..1.0) { "visibilityRatio 必须在 0..1" }
        require(dwellMillis >= 0L) { "dwellMillis 不能为负" }
    }
}

@Serializable
data class LookupOpenedPayload(
    val trigger: LookupTrigger,
    val dictionaryVersion: String? = null,
    /** 是否命中本地词典。NotFound 不能计为"用户学会了"。 */
    val dictionaryHit: Boolean = false,
) : LearningEventPayload

@Serializable
data class DiscoveryShownPayload(
    val policyVersion: String,
    /** 同屏/同批中被折叠的目标词数量。 */
    val batchSize: Int = 1,
    /** 是否自动展示了中文义（MVP 默认 false，见规格 E3）。 */
    val meaningShown: Boolean = false,
) : LearningEventPayload

@Serializable
data class DiscoverySuppressedPayload(
    val policyVersion: String,
    val reason: SuppressionReason,
    val batchSize: Int = 0,
) : LearningEventPayload

@Serializable
data class UserWordOverridePayload(
    val from: ManualOverride? = null,
    val to: ManualOverride? = null,
) : LearningEventPayload

/** 预留（IRM 无 Review UI）。 */
@Serializable
data class ReviewResultPayload(
    val quality: Int,
) : LearningEventPayload

/** 预留（Progressive Assistance）。 */
@Serializable
data class AssistanceShownPayload(
    val kind: String,
    val policyVersion: String,
) : LearningEventPayload

/**
 * 已落库的学习事件（append-only，规格 G2）。
 *
 * 隐私删除允许物理删除；删除后必须重建投影，不允许留下半投影。
 */
@Serializable
data class LearningEvent(
    val id: EventId,
    val type: LearningEventType,
    val schemaVersion: SchemaVersion,
    val occurredAt: IrmInstant,
    val recordedAt: IrmInstant,
    val sessionId: SessionId? = null,
    val bookId: BookId? = null,
    val chapterId: ChapterId? = null,
    val vocabularyEntryId: VocabularyEntryId? = null,
    val occurrenceId: OccurrenceId? = null,
    val dedupeKey: DedupeKey,
    val payload: LearningEventPayload,
    val algorithmVersion: AlgorithmVersion? = null,
) {
    init {
        require(recordedAt.epochMillis >= 0L) { "recordedAt 非法" }
        requireEventContract(type, payload, sessionId, bookId, chapterId, vocabularyEntryId, occurrenceId)
    }
}

/**
 * 待写入事件。id/recordedAt 由 EventRecorder 分配，保证测试可注入。
 */
@Serializable
data class NewLearningEvent(
    val type: LearningEventType,
    val occurredAt: IrmInstant,
    val sessionId: SessionId? = null,
    val bookId: BookId? = null,
    val chapterId: ChapterId? = null,
    val vocabularyEntryId: VocabularyEntryId? = null,
    val occurrenceId: OccurrenceId? = null,
    val dedupeKey: DedupeKey,
    val payload: LearningEventPayload,
    val algorithmVersion: AlgorithmVersion? = null,
    val schemaVersion: SchemaVersion = IrmVersions.EVENT_SCHEMA,
) {
    init {
        requireEventContract(type, payload, sessionId, bookId, chapterId, vocabularyEntryId, occurrenceId)
    }
}
