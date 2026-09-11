package com.irm.domain.policy

import com.irm.domain.model.PolicyVersion
import kotlinx.serialization.Serializable

/**
 * confirmed encounter 的门槛参数（规格 E1）。
 *
 * 这些数字是"行为近似"的门槛，不是"用户真的读到了"的证明：
 * 满足条件的事件仍要带 evidenceQuality，研究分析不得把它当成 ground truth。
 * 任何调整都必须改 [version]，不得静默生效。
 */
@Serializable
data class EncounterPolicy(
    val version: PolicyVersion,
    /** 目标词至少这么大比例可见才算曝光。 */
    val minVisibilityRatio: Double = 0.50,
    /** 连续可见毫秒数。 */
    val minDwellMillis: Long = 1_500L,
    /** 跨会话产生新计分 encounter 的最小间隔。 */
    val crossSessionMinGapMillis: Long = 30 * 60 * 1_000L,
    /** 同一 session 内相同 (book, locator, lemma) 只计一次。 */
    val dedupeWithinSession: Boolean = true,
    /** 小于该时长的可见视为快速翻页，直接丢弃。 */
    val fastFlipDwellMillis: Long = 300L,
    /** 应用进入后台后未结算的曝光直接取消。 */
    val cancelOnBackground: Boolean = true,
) {
    init {
        require(minVisibilityRatio in 0.0..1.0) { "minVisibilityRatio 必须在 0..1" }
        require(minDwellMillis >= 0L) { "minDwellMillis 不能为负" }
        require(fastFlipDwellMillis < minDwellMillis) { "fastFlipDwellMillis 必须小于 minDwellMillis" }
    }

    companion object {
        val V0: EncounterPolicy = EncounterPolicy(
            version = PolicyVersion("encounter-2026.09.v1"),
        )
    }
}
