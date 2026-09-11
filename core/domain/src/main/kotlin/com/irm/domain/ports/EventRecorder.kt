package com.irm.domain.ports

import com.irm.domain.model.BatchRecordResult
import com.irm.domain.model.DedupeKey
import com.irm.domain.model.LearningEvent
import com.irm.domain.model.NewLearningEvent
import com.irm.domain.model.RecordResult
import com.irm.domain.model.VocabularyEntryId

/**
 * 学习事件的唯一入口（规格 IRM-015 / H3）。
 *
 * 规则：
 * - append-only（隐私删除除外）；
 * - 幂等：重试返回 Duplicate，不产生第二条；
 * - 批量写入在一个事务内完成，不允许出现半投影；
 * - 所有后续行为只能走这里，UI 禁止直接改词状态表。
 */
interface EventRecorder {

    suspend fun record(event: NewLearningEvent): RecordResult

    /** 建议单次 ≤ 50 条或 ≤ 500ms flush（规格 O1）。 */
    suspend fun recordBatch(events: List<NewLearningEvent>): BatchRecordResult

    /** 开发诊断用：按词读取最近事件，验证"一次动作对应预期事件"。 */
    suspend fun recentEventsForWord(
        vocabularyEntryId: VocabularyEntryId,
        limit: Int = 20,
    ): List<LearningEvent>

    suspend fun findByDedupeKeyOrNull(dedupeKey: DedupeKey): LearningEvent?
}
