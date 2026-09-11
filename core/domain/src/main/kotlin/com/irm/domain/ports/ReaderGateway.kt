package com.irm.domain.ports

import com.irm.domain.model.NavigationResult
import com.irm.domain.model.PublicationLocator
import com.irm.domain.model.ReaderPreferences
import com.irm.domain.model.VisibilityObservation
import com.irm.domain.model.WordTap
import kotlinx.coroutines.flow.Flow

/**
 * Reader 门面：只输出 domain 观察 DTO，不写 Room（规格 H2）。
 *
 * 这里发出的 Flow 是"观测"，不是"学习事件"：
 * 是否计 encounter、是否计分，由 ConfirmEncounterUseCase / LearnerModel 决定。
 */
interface ReaderGateway {

    fun observeLocator(): Flow<PublicationLocator>

    /** 批量可视观测；快速翻页时会出现大量短 dwell 的观测，由用例过滤。 */
    fun observeVisibleOccurrences(): Flow<VisibilityObservation>

    fun observeWordTaps(): Flow<WordTap>

    suspend fun goTo(locator: PublicationLocator): NavigationResult

    suspend fun applyPreferences(preferences: ReaderPreferences)
}
