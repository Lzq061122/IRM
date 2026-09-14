package com.irm.domain.events

import com.irm.domain.model.Clock
import com.irm.domain.model.EventId
import com.irm.domain.model.LearningEvent
import com.irm.domain.model.NewLearningEvent

/**
 * 学习事件工厂（IRM-015 / 规格 M）。
 *
 * 调用方只能构造 [NewLearningEvent]——它没有 id 也没有 recordedAt，因为这两件事属于
 * "被系统记录下来的那一刻"，应统一在此处收口，而不是让每个调用方各自去取墙钟。
 *
 * 为什么 recordedAt 不进 [NewLearningEvent]：
 * - 行为发生时刻（occurredAt）由阅读行为决定，必须可注入以复现；
 * - "被记录时刻"是基础设施关心的，归拢到工厂，避免散落各处取当前时间
 *   （规格硬约束：接口内部禁止取当前时间，时钟必须注入）。
 *
 * 设计约定：本工厂**不做** schema/契约校验——[NewLearningEvent] 构造时已经跑过
 * `requireEventContract`（见 Events.kt）。重复校验只会让规则在两处漂移、互相打架。
 */
class LearningEventFactory(private val clock: Clock) {

    /**
     * 把待写入事件装配成可落库事件：分配一个全新的 [EventId]，并盖上注入时钟给出的
     * recordedAt。occurredAt 与业务字段原样透传。
     *
     * 两次对同一个 [NewLearningEvent] 调用会得到不同 id（UUID 随机）、相同 recordedAt
     * （同一时钟）——这正是幂等的前提：去重靠 [NewLearningEvent.dedupeKey]，不靠 id。
     */
    fun create(newEvent: NewLearningEvent): LearningEvent = LearningEvent(
        id = EventId.random(),
        type = newEvent.type,
        schemaVersion = newEvent.schemaVersion,
        occurredAt = newEvent.occurredAt,
        recordedAt = clock.now(),
        sessionId = newEvent.sessionId,
        bookId = newEvent.bookId,
        chapterId = newEvent.chapterId,
        vocabularyEntryId = newEvent.vocabularyEntryId,
        occurrenceId = newEvent.occurrenceId,
        dedupeKey = newEvent.dedupeKey,
        payload = newEvent.payload,
        algorithmVersion = newEvent.algorithmVersion,
    )
}
