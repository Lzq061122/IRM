package com.irm.irm.data.events

import com.irm.domain.events.LearningEventFactory
import com.irm.domain.model.Clock
import com.irm.domain.model.DedupeKey
import com.irm.domain.model.EncounterConfirmedPayload
import com.irm.domain.model.EncounterTrigger
import com.irm.domain.model.EvidenceQualityTier
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LearningEvent
import com.irm.domain.model.BookId
import com.irm.domain.model.ChapterId
import com.irm.domain.model.SessionId
import com.irm.domain.model.LearningEventType
import com.irm.domain.model.NewLearningEvent
import com.irm.domain.model.OccurrenceId
import com.irm.domain.model.RecordResult
import com.irm.domain.model.VocabularyEntryId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IRM-015 幂等记录器的纯 JVM 单测。
 *
 * 用**假** [EventLocalSource] 替换 Room 实现——`app/src/test` 没有 Android 运行时，
 * 跑不了真 Room（Room.inMemoryDatabaseBuilder 需要 Context，那属于 androidTest）。
 * 假实现按 `dedupeKey` 收口，天然"每个键一行"，正好断言幂等契约的三件事：
 * 1. 同事件重复投递 → 只产生一行；
 * 2. 第二次返回既有的那一行（existingEventId 与首次一致）；
 * 3. 全程不抛异常。
 *
 * 真 Room 层的"ABORT 插入 + 捕获 SQLiteConstraintException → Duplicate"沿用 IRM-003 已落地的
 * `EventDao.insert`（唯一索引）机制，该机制在 `androidTest/IrmDatabaseTest` 已用设备验证；
 * 本测试覆盖的是记录器在上述存储契约之上的编排语义。
 */
class RoomEventRecorderTest {

    private val clock = Clock { IrmInstant(1_700_000_000_000L) }
    private val factory = LearningEventFactory(clock)

    private fun newEncounter(
        dedupeKey: String,
        occurrenceId: String = "a".repeat(64),
        vocabularyEntryId: VocabularyEntryId = VocabularyEntryId.random(),
    ) = NewLearningEvent(
        type = LearningEventType.ENCOUNTER_CONFIRMED,
        occurredAt = IrmInstant(1_000L),
        sessionId = SessionId.random(),
        bookId = BookId.random(),
        chapterId = ChapterId.random(),
        vocabularyEntryId = vocabularyEntryId,
        occurrenceId = OccurrenceId(occurrenceId),
        dedupeKey = DedupeKey(dedupeKey),
        payload = EncounterConfirmedPayload(
            evidenceQuality = 0.8,
            qualityTier = EvidenceQualityTier.HIGH,
            visibilityRatio = 1.0,
            dwellMillis = 1500,
            trigger = EncounterTrigger.DWELL,
        ),
    )

    private fun recorderWith(local: EventLocalSource) = RoomEventRecorder(local, factory)

    @Test
    fun record_firstTime_returnsInserted() = runTest {
        val local = FakeEventLocalSource()
        val result = recorderWith(local).record(newEncounter("enc-1"))

        assertTrue(result is RecordResult.Inserted)
        assertEquals(1, local.stored.size)
    }

    @Test
    fun record_duplicate_returnsExistingRowAndStoresOnlyOne() = runTest {
        val local = FakeEventLocalSource()
        val recorder = recorderWith(local)
        val first = recorder.record(newEncounter("enc-1"))
        val second = recorder.record(newEncounter("enc-1")) // 同一个 dedupeKey 重复投递

        // 1) 第二次不抛异常，且返回 Duplicate。
        assertTrue("第二次应返回 Duplicate，实际 $second", second is RecordResult.Duplicate)
        // 2) 返回的是第一条既有的 id（不是新生成的）。
        assertEquals(
            (first as RecordResult.Inserted).eventId,
            (second as RecordResult.Duplicate).existingEventId,
        )
        // 3) 库里只产生一行——这是规格 IRM-015 的题眼。
        assertEquals("同事件重复投递必须只产生一行", 1, local.stored.size)
    }

    @Test
    fun record_differentKeys_bothInserted() = runTest {
        val local = FakeEventLocalSource()
        val recorder = recorderWith(local)
        val a = recorder.record(newEncounter("enc-a"))
        val b = recorder.record(newEncounter("enc-b"))

        assertTrue(a is RecordResult.Inserted)
        assertTrue(b is RecordResult.Inserted)
        assertEquals(2, local.stored.size)
    }

    @Test
    fun recordBatch_mixesInsertedAndDuplicate() = runTest {
        val local = FakeEventLocalSource()
        val recorder = recorderWith(local)
        // 三条里：enc-1 新、enc-1 重复、enc-2 新。
        val batch = listOf(newEncounter("enc-1"), newEncounter("enc-1"), newEncounter("enc-2"))
        val result = recorder.recordBatch(batch)

        // 批量里冲突的条目计为 duplicate，不回滚其它条目。
        assertEquals(listOf(local.firstId("enc-1"), local.firstId("enc-2")), result.inserted)
        assertEquals(1, result.duplicates)
        assertEquals(0, result.rejected.size)
        assertEquals("批量落库后库里只能有两行", 2, local.stored.size)
    }

    @Test
    fun recordBatch_emptyList_isNoOp() = runTest {
        val local = FakeEventLocalSource()
        val result = recorderWith(local).recordBatch(emptyList())
        assertEquals(emptyList<Any>(), result.inserted)
        assertEquals(0, result.duplicates)
    }

    @Test
    fun findByDedupeKeyOrNull_returnsStoredRow() = runTest {
        val local = FakeEventLocalSource()
        val recorder = recorderWith(local)
        val first = recorder.record(newEncounter("enc-1")) as RecordResult.Inserted

        val found = recorder.findByDedupeKeyOrNull(DedupeKey("enc-1"))
        assertNotNull(found)
        assertEquals(first.eventId, found?.id)

        // 不存在的键返回 null，而不是抛异常。
        assertEquals(null, recorder.findByDedupeKeyOrNull(DedupeKey("never")))
    }

    @Test
    fun recentEventsForWord_delegatesToLocalSource() = runTest {
        val local = FakeEventLocalSource()
        val recorder = recorderWith(local)
        val word = VocabularyEntryId.random()
        recorder.record(newEncounter("enc-1", vocabularyEntryId = word))

        // recentEventsForWord 透传到 localSource；这里验证它至少不崩、能返回结果。
        val recent = recorder.recentEventsForWord(word, limit = 10)
        assertEquals(1, recent.size)
        assertFalse("payload 不应携带句子原文等隐私字段", recent.first().payload.toString().contains("sentence"))
    }

    // ---------------------------------------------------------------- 假实现

    /**
     * 按 `dedupeKey` 收口的假存储：天然"一键一行"，正好用来断言幂等。
     * 真实 Room 层靠 `learning_events.dedupe_key` 唯一索引 + ABORT 达成同一契约。
     */
    private class FakeEventLocalSource : EventLocalSource {
        private val byDedupe = LinkedHashMap<DedupeKey, LearningEvent>()
        val stored: List<LearningEvent> get() = byDedupe.values.toList()

        fun firstId(key: String): com.irm.domain.model.EventId =
            byDedupe[DedupeKey(key)]?.id
                ?: throw AssertionError("没有为 $key 落库的行")

        override suspend fun insertEvent(event: LearningEvent): RecordResult {
            val existing = byDedupe[event.dedupeKey]
            if (existing != null) return RecordResult.Duplicate(existing.id)
            byDedupe[event.dedupeKey] = event
            return RecordResult.Inserted(event.id)
        }

        override suspend fun insertEventsInTransaction(
            events: List<LearningEvent>,
        ): com.irm.domain.model.BatchRecordResult {
            val inserted = mutableListOf<com.irm.domain.model.EventId>()
            var duplicates = 0
            val rejected = mutableListOf<com.irm.domain.model.BatchRecordResult.RejectedEvent>()
            events.forEachIndexed { index, event ->
                when (val r = insertEvent(event)) {
                    is RecordResult.Inserted -> inserted.add(r.eventId)
                    is RecordResult.Duplicate -> duplicates++
                    is RecordResult.Rejected -> rejected.add(
                        com.irm.domain.model.BatchRecordResult.RejectedEvent(index, r.reason),
                    )
                }
            }
            return com.irm.domain.model.BatchRecordResult(inserted, duplicates, rejected)
        }

        override suspend fun findByDedupeKey(dedupeKey: DedupeKey): LearningEvent? =
            byDedupe[dedupeKey]

        override suspend fun recentEventsForWord(
            vocabularyEntryId: VocabularyEntryId,
            limit: Int,
        ): List<LearningEvent> =
            stored.filter { it.vocabularyEntryId == vocabularyEntryId }.take(limit)
    }
}
