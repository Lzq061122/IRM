package com.irm.domain.policy

import com.irm.domain.model.PolicyVersion
import kotlinx.serialization.Serializable

/**
 * Discovery 限频策略（规格 E3）。
 *
 * 目标：提供可控正反馈，但绝不接管阅读。
 * 默认只展示"发现目标词 · lemma"，不自动展示中文义；
 * 若产品坚持自动释义，必须落 DISCOVERY 事件并标记 meaningShown，
 * 且 learner model 不得把它当作用户主动查询。
 */
@Serializable
data class InterventionPolicy(
    val version: PolicyVersion,
    /** 两次展示之间的最小间隔。 */
    val minIntervalMillis: Long = 10_000L,
    /** 每会话最多展示条数。 */
    val maxPerSession: Int = 5,
    /** 单句最多展示条数，其余计入 batch。 */
    val maxPerSentence: Int = 1,
    /** 达到该数量后改为一条非阻塞汇总"本段发现 N 个目标词"。 */
    val batchThreshold: Int = 2,
    val showMeaningAutomatically: Boolean = false,
    val animationMaxMillis: Long = 1_200L,
) {
    init {
        require(minIntervalMillis > 0L) { "minIntervalMillis 必须为正" }
        require(maxPerSession >= 0) { "maxPerSession 不能为负" }
        require(maxPerSentence >= 0) { "maxPerSentence 不能为负" }
    }

    companion object {
        val V0: InterventionPolicy = InterventionPolicy(
            version = PolicyVersion("discovery-2026.09.v1"),
        )
    }
}
