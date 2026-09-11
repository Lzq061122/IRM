package com.irm.domain.policy

import com.irm.domain.model.PolicyVersion
import kotlinx.serialization.Serializable

/** MASTERED 的护栏：任一不满足则最高只能到 FAMILIAR（规格 K4）。 */
@Serializable
data class MasteredGuardrails(
    val minEncounters: Int = 8,
    val minDistinctDays: Int = 3,
    val minSpanDays: Int = 14,
    val maxLookupsInLastEncounters: Int = 1,
    val lastEncountersWindow: Int = 5,
)

/**
 * familiarity v0 的阈值参数（规格 K2/K3/K4）。
 *
 * 注意：**本文件只定义参数，不实现公式**。
 * 公式、log-odds 累积、时间衰减与 rebuild 属于 IRM-020。
 * 参数必须是数据，才能在 IRM-020 用 fake clock 做确定性重放。
 */
@Serializable
data class FamiliarityPolicy(
    val version: PolicyVersion,
    // --- 证据权重（log-odds base delta）---
    val firstEncounterDelta: Double = 0.00,
    val lookupDelta: Double = -0.55,
    val discoveryMeaningDelta: Double = -0.05,
    val qualifiedNoLookupDelta: Double = 0.10,
    val crossDayBonusDelta: Double = 0.06,
    // --- 合格"未查词"的约束 ---
    val noLookupObservationWindowMillis: Long = 8_000L,
    val maxQualifiedNoLookupPerDay: Int = 2,
    val minSessionStayMillis: Long = 3_000L,
    // --- 衰减与边界 ---
    val prior: Double = 0.50,
    val decayHalfLifeDays: Double = 90.0,
    val logitClamp: Double = 4.0,
    val scoreClampMin: Double = 0.02,
    val scoreClampMax: Double = 0.98,
    // --- 投影阈值 ---
    val minConfidenceForScored: Double = 0.20,
    val learningBelow: Double = 0.65,
    val familiarBelow: Double = 0.85,
    val minConfidenceForMastered: Double = 0.70,
    val unobservedConfidencePerEncounter: Double = 0.08,
    val unobservedConfidenceCap: Double = 0.20,
    val guardrails: MasteredGuardrails = MasteredGuardrails(),
) {
    init {
        require(prior in 0.0..1.0) { "prior 必须在 0..1" }
        require(scoreClampMin < scoreClampMax) { "score clamp 区间非法" }
        require(learningBelow < familiarBelow) { "阈值顺序非法" }
    }

    companion object {
        val V0: FamiliarityPolicy = FamiliarityPolicy(
            version = PolicyVersion("familiarity-2026.09.v1"),
        )
    }
}
