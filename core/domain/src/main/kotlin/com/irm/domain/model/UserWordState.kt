package com.irm.domain.model

import kotlinx.serialization.Serializable

/** 熟悉度估计值。null 表示"没有可用于计分的证据"，不是 0 分（ADR-0003）。 */
@Serializable
@JvmInline
value class FamiliarityScore(val value: Double) {
    init { require(value in 0.0..1.0) { "score 必须在 0..1: $value" } }
}

/** 证据置信度：有多少独立、分散、质量合格的证据。 */
@Serializable
@JvmInline
value class Confidence(val value: Double) {
    init { require(value in 0.0..1.0) { "confidence 必须在 0..1: $value" } }
}

/**
 * 词汇画像投影（可重建，不是事件真相，规格 G2/K1）。
 *
 * 三条硬约束：
 * 1. `score == null && confidence == 0` 表示 UNOBSERVED，绝不能写成 score = 0；
 * 2. `manualOverride` 优先于算法投影，但不删除事件，清除后可按事件重建；
 * 3. 任何字段都能由事件重放得到，重放结果必须与增量结果一致。
 */
@Serializable
data class UserWordState(
    val vocabularyEntryId: VocabularyEntryId,
    val score: FamiliarityScore? = null,
    val confidence: Confidence = Confidence(0.0),
    val systemState: FamiliarityState = FamiliarityState.UNOBSERVED,
    val manualOverride: ManualOverride? = null,
    val encounterCount: Int = 0,
    val lookupCount: Int = 0,
    val qualifiedNoLookupCount: Int = 0,
    val firstEncounterAt: IrmInstant? = null,
    val lastEncounterAt: IrmInstant? = null,
    val lastLookupAt: IrmInstant? = null,
    val lastEvidenceAt: IrmInstant? = null,
    val algorithmVersion: AlgorithmVersion = IrmVersions.FAMILIARITY_V0,
    val projectionVersion: ProjectionVersion = IrmVersions.PROJECTION_V0,
    val updatedAt: IrmInstant = IrmInstant.EPOCH,
) {
    init {
        require(encounterCount >= 0 && lookupCount >= 0 && qualifiedNoLookupCount >= 0) {
            "计数不能为负"
        }
        if (systemState == FamiliarityState.UNOBSERVED) {
            require(score == null) { "UNOBSERVED 不能携带 score（未观察到证据 ≠ 0 分）" }
            require(confidence == Confidence(0.0)) { "UNOBSERVED confidence 必须为 0" }
            require(encounterCount == 0 && lookupCount == 0 && qualifiedNoLookupCount == 0) {
                "UNOBSERVED 不能携带计数证据"
            }
            require(firstEncounterAt == null && lastEncounterAt == null && lastLookupAt == null && lastEvidenceAt == null) {
                "UNOBSERVED 不能携带证据时间"
            }
        }
    }

    /** 供 UI 直接使用的状态：人工纠正优先（规格 E4/K4）。 */
    val effectiveState: FamiliarityState
        get() = when (manualOverride) {
            ManualOverride.KNOWN -> FamiliarityState.FAMILIAR
            ManualOverride.LEARNING -> FamiliarityState.LEARNING
            null -> systemState
        }

    val hasAnyEvidence: Boolean
        get() = encounterCount > 0 || lookupCount > 0

    companion object {
        fun unobserved(
            vocabularyEntryId: VocabularyEntryId,
            updatedAt: IrmInstant = IrmInstant.EPOCH,
        ): UserWordState = UserWordState(
            vocabularyEntryId = vocabularyEntryId,
            score = null,
            confidence = Confidence(0.0),
            systemState = FamiliarityState.UNOBSERVED,
            updatedAt = updatedAt,
        )
    }
}
