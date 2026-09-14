package com.irm.domain.events

import com.irm.domain.model.BookId
import com.irm.domain.model.ChapterId
import com.irm.domain.model.Clock
import com.irm.domain.model.DedupeKey
import com.irm.domain.model.EncounterConfirmedPayload
import com.irm.domain.model.EncounterTrigger
import com.irm.domain.model.EvidenceQualityTier
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LearningEvent
import com.irm.domain.model.LearningEventType
import com.irm.domain.model.NewLearningEvent
import com.irm.domain.model.OccurrenceId
import com.irm.domain.model.SessionId
import com.irm.domain.model.VocabularyEntryId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 纯 JVM 单测：事件工厂只在"记录时刻"分配 id 与 recordedAt，
 * 业务字段原样透传，且 recordedAt 来自注入的时钟（保证可复现）。
 */
class LearningEventFactoryTest {

    private val fixedNow = IrmInstant(1_700_000_000_000L)
    private val clock = Clock { fixedNow }

    private fun newEncounter(dedupeKey: String = "enc-1") = NewLearningEvent(
        type = LearningEventType.ENCOUNTER_CONFIRMED,
        occurredAt = IrmInstant(1_000L),
        sessionId = SessionId.random(),
        bookId = BookId.random(),
        chapterId = ChapterId.random(),
        vocabularyEntryId = VocabularyEntryId.random(),
        occurrenceId = OccurrenceId("a".repeat(64)),
        dedupeKey = DedupeKey(dedupeKey),
        payload = EncounterConfirmedPayload(
            evidenceQuality = 0.8,
            qualityTier = EvidenceQualityTier.HIGH,
            visibilityRatio = 1.0,
            dwellMillis = 1500,
            trigger = EncounterTrigger.DWELL,
        ),
    )

    @Test
    fun create_assignsFreshIdAndInjectedRecordedAt() {
        val factory = LearningEventFactory(clock)
        val event: LearningEvent = factory.create(newEncounter())

        // recordedAt 必须来自注入的时钟，而不是墙钟。
        assertEquals(fixedNow, event.recordedAt)
        // 业务字段原样透传。
        assertEquals(LearningEventType.ENCOUNTER_CONFIRMED, event.type)
        assertEquals(IrmInstant(1_000L), event.occurredAt)
        assertEquals(DedupeKey("enc-1"), event.dedupeKey)
    }

    @Test
    fun create_twice_sameInput_differentId_sameRecordedAt() {
        val factory = LearningEventFactory(clock)
        val a = factory.create(newEncounter())
        val b = factory.create(newEncounter())

        // 幂等靠 dedupeKey，不靠 id：两次必须拿到不同 id。
        assertNotEquals(a.id, b.id)
        // 同一时钟下 recordedAt 必须一致，否则两次投递的"记录时刻"会漂移。
        assertEquals(a.recordedAt, b.recordedAt)
    }

    @Test
    fun create_usesDifferentClockValue() {
        val later = Clock { IrmInstant(2_000L) }
        val event = LearningEventFactory(later).create(newEncounter())
        assertEquals(IrmInstant(2_000L), event.recordedAt)
    }

    @Test
    fun create_doesNotMutateInput() {
        val input = newEncounter()
        val event = LearningEventFactory(clock).create(input)
        // NewLearningEvent 是不可变 data class，工厂不持有它、也不改写任何字段；
        // 输出的 dedupeKey 必须与输入一致（透传语义）。
        assertEquals(input.dedupeKey, event.dedupeKey)
        assertEquals(input.type, event.type)
    }
}
