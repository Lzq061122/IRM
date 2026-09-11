package com.irm.domain.model

import kotlinx.serialization.Serializable

/**
 * InterventionEngine 的输入。
 *
 * 引擎只做决策，不显示 UI、不写库（规格 H2）：
 * "展示成功"这件事由调用方在事务后补写 DISCOVERY_SHOWN 事件。
 */
@Serializable
data class InterventionContext(
    val vocabularyEntryId: VocabularyEntryId,
    val displayLemma: Lemma,
    val state: UserWordState,
    val sessionId: SessionId,
    val now: IrmInstant,
    val lastShownAt: IrmInstant? = null,
    val shownThisSession: Int = 0,
    /** 同屏/同批已折叠的目标词数量。 */
    val pendingBatchSize: Int = 1,
    val discoveryEnabled: Boolean = true,
    val sessionPausedUntil: IrmInstant? = null,
    /** 本次 encounter 是否是该词首次 confirmed encounter（规格 E3 eligible）。 */
    val isFirstConfirmedEncounter: Boolean = true,
)
