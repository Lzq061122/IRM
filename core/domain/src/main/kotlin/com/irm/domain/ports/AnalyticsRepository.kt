package com.irm.domain.ports

import com.irm.domain.model.AnalyticsScope
import com.irm.domain.model.DashboardMetrics
import kotlinx.coroutines.flow.Flow

/**
 * 只读聚合（规格 H2）：Analytics 不得反向修改事件或词状态。
 */
interface AnalyticsRepository {
    fun observeDashboard(scope: AnalyticsScope): Flow<DashboardMetrics>
}
