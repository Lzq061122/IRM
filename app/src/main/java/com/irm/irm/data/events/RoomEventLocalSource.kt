package com.irm.irm.data.events

import com.irm.domain.model.BatchRecordResult
import com.irm.domain.model.DedupeKey
import com.irm.domain.model.EventId
import com.irm.domain.model.LearningEvent
import com.irm.domain.model.RecordResult
import com.irm.domain.model.VocabularyEntryId
import com.irm.irm.data.local.db.IrmDatabase
import com.irm.irm.data.local.db.inTransaction

/**
 * [EventLocalSource] 的 Room 实现（IRM-015）。
 *
 * 幂等机制：依赖 `learning_events.dedupe_key` 上的唯一索引（IRM-003 已建）。
 * `EventDao.insert` 用的是 `OnConflictStrategy.ABORT`——故意不用 IGNORE，因为 ABORT
 * 能让"去重违规"显式可见，由这里翻译成类型化的 [RecordResult.Duplicate]，而不是静默吞掉。
 *
 * 关键取舍（避免半投影 / 误吞真实事件）：先查再插。
 * 1. 先 `findByDedupeKey`：命中即返回既存行的 Duplicate，**不**再尝试插入；
 * 2. 仅在确实没有时才插入；极小概率并发插入抢先触发 ABORT，捕获后再次回查，
 *    仍返回 Duplicate。
 * 这样常见路径（无冲突）根本不会走"插入失败"，也就不依赖事务对单条失败语句的回滚语义，
 * 批量事务内其它条目不会被误伤（规格 IRM-015 风险：dedupe 太宽吞掉真实事件）。
 */
class RoomEventLocalSource(
    private val database: IrmDatabase,
) : EventLocalSource {

    private val eventDao get() = database.eventDao()

    override suspend fun insertEvent(event: LearningEvent): RecordResult =
        database.inTransaction { insertOne(event) }

    override suspend fun insertEventsInTransaction(events: List<LearningEvent>): BatchRecordResult =
        database.inTransaction {
            val inserted = mutableListOf<com.irm.domain.model.EventId>()
            var duplicates = 0
            val rejected = mutableListOf<BatchRecordResult.RejectedEvent>()
            events.forEachIndexed { index, event ->
                when (val result = insertOne(event)) {
                    is RecordResult.Inserted -> inserted.add(result.eventId)
                    is RecordResult.Duplicate -> duplicates++
                    is RecordResult.Rejected -> rejected.add(BatchRecordResult.RejectedEvent(index, result.reason))
                }
            }
            BatchRecordResult(inserted, duplicates, rejected)
        }

    override suspend fun findByDedupeKey(dedupeKey: DedupeKey): LearningEvent? =
        eventDao.findByDedupeKey(dedupeKey.value)?.toDomain()

    override suspend fun recentEventsForWord(
        vocabularyEntryId: VocabularyEntryId,
        limit: Int,
    ): List<LearningEvent> =
        eventDao.recentEventsForWord(vocabularyEntryId.value, limit).map { it.toDomain() }

    /**
     * 单条写入的"查-插-兜底"逻辑。返回 Inserted / Duplicate / Rejected。
     *
     * 幂等机制（IRM-003 唯一索引）：先 `findByDedupeKey`，命中即返回既有行的 Duplicate，
     * 不尝试插入；仅确实无行时才插入。这样常见（无冲突）路径根本不会走"插入失败"，
     * 也就不依赖事务对单条失败语句的回滚语义，批量事务内其它条目不会被误伤
     * （规格 IRM-015 风险：dedupe 太宽吞掉真实事件）。
     *
     * 极小概率的并发抢先（查时无线、插入瞬间被别人插了同键）会让 `insert` 失败。
     * 此处不绑定具体 SQLite 异常类型——任何插入失败都先回查：若同键已有行，
     * 仍是 Duplicate；否则按真实结构错误如实上报（`RecordResult.Rejected`），
     * 不吞掉磁盘/IO 这类不该伪装成"已记录"的故障。
     *
     * 注意异常必须在事务 lambda 内部捕获：一旦泄漏出去，Room 的 `@Transaction` 会判定
     * 整段失败并回滚；内部捕获则不影响同批其它条目。
     */
    private suspend fun insertOne(event: LearningEvent): RecordResult {
        val existing = eventDao.findByDedupeKey(event.dedupeKey.value)
        if (existing != null) {
            // 幂等命中：返回既有行的 id，让调用方知道"这条已经记过了"。
            return RecordResult.Duplicate(EventId(existing.eventId))
        }
        return try {
            eventDao.insert(event.toEntity()) // ABORT：唯一索引冲突会让 insert 失败
            RecordResult.Inserted(event.id)
        } catch (e: RuntimeException) {
            // 插入失败：回查同键是否已被建立。
            val raced = eventDao.findByDedupeKey(event.dedupeKey.value)
            if (raced != null) {
                RecordResult.Duplicate(EventId(raced.eventId))
            } else {
                // 插入失败却查不到既存行：不是去重冲突，是不该发生的结构错误，如实上报。
                RecordResult.Rejected("事件插入失败且查不到既存行：${e.message}")
            }
        }
    }
}
