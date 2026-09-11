package com.irm.domain.model

import kotlinx.serialization.Serializable

/** 统计范围。目标词统计使用"当前启用词表"的 revision（规格 IRM-022）。 */
@Serializable
sealed interface AnalyticsScope {
    @Serializable
    data object Global : AnalyticsScope

    @Serializable
    data class ForBook(val bookId: BookId) : AnalyticsScope

    @Serializable
    data class Between(val from: IrmInstant, val to: IrmInstant) : AnalyticsScope
}

/**
 * MVP 六项基础统计（规格 D/MUST、IRM-022）。
 *
 * 不展示"词汇量""掌握率"这类科学断言；每个指标都有明确定义与局限。
 */
@Serializable
data class DashboardMetrics(
    val scope: AnalyticsScope,
    /** 1. 阅读进度（全书 totalProgression）。 */
    val readingProgress: Double?,
    /** 2. 有效阅读时间：只计前台且有阅读活动的 active time。 */
    val activeReadingMillis: Long,
    /** 3. 已遇见的唯一目标词数。 */
    val uniqueTargetWordsEncountered: Int,
    /** 4. Discovery 展示次数。 */
    val discoveryShownCount: Int,
    /** 5. 查词次数。 */
    val lookupCount: Int,
    /** 6. 状态分布（UNOBSERVED 表示"未观察到"，不是"不认识"）。 */
    val stateDistribution: Map<FamiliarityState, Int>,
    val generatedAt: IrmInstant,
) {
    init {
        require(readingProgress == null || readingProgress in 0.0..1.0) { "进度必须在 0..1" }
        require(activeReadingMillis >= 0L) { "有效阅读时长不能为负" }
    }

    companion object {
        fun empty(scope: AnalyticsScope, generatedAt: IrmInstant): DashboardMetrics =
            DashboardMetrics(
                scope = scope,
                readingProgress = null,
                activeReadingMillis = 0L,
                uniqueTargetWordsEncountered = 0,
                discoveryShownCount = 0,
                lookupCount = 0,
                stateDistribution = emptyMap(),
                generatedAt = generatedAt,
            )
    }
}
