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
            val lookup = payload as LookupOpenedPayload
            if (lookup.rawSurface == null) {
                requirePresent(vocabularyEntryId, "vocabularyEntryId or rawSurface")
            } else {
                requirePresent(sessionId, "sessionId")
                requirePresent(bookId, "bookId")
                require(lookup.rawSurface.isNotBlank()) { "rawSurface 不能为空" }
                require(!lookup.resourceHref.isNullOrBlank()) { "raw lookup 缺少 resourceHref" }
                require(!lookup.blockPath.isNullOrBlank()) { "raw lookup 缺少 blockPath" }
                require(lookup.blockTextOffset != null && lookup.blockTextOffset >= 0) {
                    "raw lookup 缺少块内偏移"
                }
                require(lookup.contextBefore.orEmpty().length <= 64 && lookup.contextAfter.orEmpty().length <= 64) {
                    "raw lookup 上下文超出隐私上限"
                }
                require((lookup.occurrenceResolution == ResolutionStatus.RESOLVED) == (occurrenceId != null)) {
                    "occurrence 解析状态与 occurrenceId 不一致"
                }
                // 裁决：当前 payload 不保存 lemma，不能仅凭函数返回候选词就标记词法 RESOLVED。
                // 在没有可核验 lemma 事实之前，词法一律不得写 RESOLVED/AMBIGUOUS。
                require(lookup.lexicalResolution == ResolutionStatus.UNRESOLVED) {
                    "payload 尚无 lemma 字段，词法解析不得标记为 ${lookup.lexicalResolution}"
                }
                require(lookup.resolutionFailureStage != ResolutionFailureStage.LEXICAL ||
                    lookup.lexicalResolution == ResolutionStatus.UNRESOLVED) {
                    "词法失败阶段与词法解析状态矛盾"
                }
            }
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
enum class ResolutionStatus { RESOLVED, AMBIGUOUS, UNRESOLVED }

/**
 * 解析失败的**阶段**。受控枚举，不含原文/异常消息/任意字符串（验收裁决 2026-09-25 第 1 条）。
 *
 * 语义（裁决 2026-09-25 第 3 条）：`resolutionFailureStage == null` **只能表示没有记录失败**，
 * 不代表"未尝试"。区分"未尝试"与"尝试成功但未持久化 lemma"需要**显式的尝试事实字段**，
 * 不能给 `null` 偷加语义 —— 本字段不承担该含义。
 *
 * 值非空 = **确已尝试且失败**，值指出失败阶段。
 *
 * `UNRESOLVED` 只表示"尚无可靠解析结果"，不含"尝试过并失败"的含义 —— 后者必须靠本码表达。
 */
@Serializable
enum class ResolutionFailureStage {
    /** 分词 / 词形还原阶段失败。 */
    LEXICAL,
    /** 定位器（locator）解析阶段失败。 */
    LOCATOR,
    /** 句子切分阶段失败。 */
    SENTENCE,
    /** occurrence 映射阶段失败。 */
    OCCURRENCE,
}

@Serializable
data class LookupOpenedPayload(
    val trigger: LookupTrigger,
    val dictionaryVersion: String? = null,
    /** 是否命中本地词典。NotFound 不能计为"用户学会了"。 */
    val dictionaryHit: Boolean = false,
    /** 以下是原始点击证据；旧版按 entryId 记录的事件仍可反序列化。 */
    val rawSurface: String? = null,
    val resourceHref: String? = null,
    val blockPath: String? = null,
    val blockTextOffset: Int? = null,
    val contextBefore: String? = null,
    val contextAfter: String? = null,
    val lexicalResolution: ResolutionStatus = ResolutionStatus.UNRESOLVED,
    val occurrenceResolution: ResolutionStatus = ResolutionStatus.UNRESOLVED,
    /** 解析失败阶段；`null` = **没有记录失败**（不代表"未尝试"，见 [ResolutionFailureStage]）。 */
    val resolutionFailureStage: ResolutionFailureStage? = null,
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
        if (type == LearningEventType.LOOKUP_OPENED && (payload as LookupOpenedPayload).rawSurface != null) {
            require(schemaVersion.value >= 2) { "raw lookup 需要事件 schema v2" }
        }
        if (type == LearningEventType.LOOKUP_OPENED &&
            (payload as LookupOpenedPayload).resolutionFailureStage != null
        ) {
            require(schemaVersion.value >= 3) {
                "带解析失败阶段的事件需要 schema v3，实际为 ${schemaVersion.value}"
            }
        }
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
        if (type == LearningEventType.LOOKUP_OPENED && (payload as LookupOpenedPayload).rawSurface != null) {
            require(schemaVersion.value >= 2) { "raw lookup 需要事件 schema v2" }
        }
        if (type == LearningEventType.LOOKUP_OPENED &&
            (payload as LookupOpenedPayload).resolutionFailureStage != null
        ) {
            require(schemaVersion.value >= 3) {
                "带解析失败阶段的事件需要 schema v3，实际为 ${schemaVersion.value}"
            }
        }
    }
}
