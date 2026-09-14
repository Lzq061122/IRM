package com.irm.irm.data.events

import com.irm.domain.model.BatchRecordResult
import com.irm.domain.model.DedupeKey
import com.irm.domain.model.LearningEvent
import com.irm.domain.model.RecordResult
import com.irm.domain.model.VocabularyEntryId

/**
 * 事件持久化端口（IRM-015）。
 *
 * 与 IRM-006 的 [com.irm.irm.data.publication.BookLocalSource] 同构：只描述"存什么"，
 * 全部用 domain 模型表达，**不含任何 Room/Android 类型**，因此 Room 实现可以整体替换成
 * 假实现——幂等这种"最容易自欺"的行为必须能在 `app/src/test` 用纯 JVM 断言，
 * 不依赖真机或 Robolectric。
 *
 * 幂等契约由本端口定义：同名 [com.irm.domain.model.DedupeKey] 的第二次写入必须返回
 * [RecordResult.Duplicate]（带既存事件 id），且**绝不抛异常**——调用方需要知道
 * "这条已经记过了"，而不是收到一个崩溃（规格 IRM-015 验收：重试返回 Duplicate）。
 */
interface EventLocalSource {

    /** 单条写入。插入成功返回 Inserted；冲突返回 Duplicate（带既存事件 id）。 */
    suspend fun insertEvent(event: LearningEvent): RecordResult

    /**
     * 同一事务内批量写入。冲突条目计为 Duplicate 而不回滚其它条目——
     * 事件没有投影（投影是 IRM-020 的事），因此冲突不会留下"半投影"；
     * 但批量仍走事务，保证要么整批可见、要么整批失败，便于上层重试。
     */
    suspend fun insertEventsInTransaction(events: List<LearningEvent>): BatchRecordResult

    /** 按幂等键回查既存事件（幂等重试 / 开发诊断）。 */
    suspend fun findByDedupeKey(dedupeKey: DedupeKey): LearningEvent?

    /** 按词读取最近事件（规格 M 的开发诊断查询，验证"一次动作对应预期事件"）。 */
    suspend fun recentEventsForWord(vocabularyEntryId: VocabularyEntryId, limit: Int): List<LearningEvent>
}
