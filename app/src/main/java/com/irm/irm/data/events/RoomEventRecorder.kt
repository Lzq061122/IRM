package com.irm.irm.data.events

import com.irm.domain.events.LearningEventFactory
import com.irm.domain.model.BatchRecordResult
import com.irm.domain.model.DedupeKey
import com.irm.domain.model.LearningEvent
import com.irm.domain.model.NewLearningEvent
import com.irm.domain.model.RecordResult
import com.irm.domain.model.VocabularyEntryId
import com.irm.domain.ports.EventRecorder

/**
 * [EventRecorder] 的 Room 实现（IRM-015 / 规格 H3）。
 *
 * 这是"所有后续行为只通过 EventRecorder 写事件"的唯一入口。它只做两件事：
 * 1. 用 [LearningEventFactory] 把调用方给的 [NewLearningEvent] 装配成带 id/recordedAt 的事件；
 * 2. 把落库与幂等交给 [EventLocalSource]（Room 实现）。
 * 其余行为——事务、去重冲突翻译——都在数据层内部，UI 与用例不直接碰 Room。
 */
class RoomEventRecorder(
    private val localSource: EventLocalSource,
    private val factory: LearningEventFactory,
) : EventRecorder {

    override suspend fun record(event: NewLearningEvent): RecordResult =
        localSource.insertEvent(factory.create(event))

    override suspend fun recordBatch(events: List<NewLearningEvent>): BatchRecordResult =
        localSource.insertEventsInTransaction(events.map { factory.create(it) })

    override suspend fun recentEventsForWord(
        vocabularyEntryId: VocabularyEntryId,
        limit: Int,
    ): List<LearningEvent> = localSource.recentEventsForWord(vocabularyEntryId, limit)

    override suspend fun findByDedupeKeyOrNull(dedupeKey: DedupeKey): LearningEvent? =
        localSource.findByDedupeKey(dedupeKey)
}
