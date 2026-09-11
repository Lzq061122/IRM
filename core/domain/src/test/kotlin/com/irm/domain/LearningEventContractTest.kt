package com.irm.domain

import com.irm.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Test

class LearningEventContractTest {
    private val sessionId = SessionId.random()
    private val bookId = BookId.random()
    private val chapterId = ChapterId.random()
    private val vocabularyEntryId = VocabularyEntryId.random()
    private val occurrenceId = OccurrenceId("a".repeat(64))
    private val encounterPayload = EncounterConfirmedPayload(0.8, EvidenceQualityTier.HIGH, 1.0, 1000, EncounterTrigger.DWELL)

    private fun newEvent(type: LearningEventType, payload: LearningEventPayload) = NewLearningEvent(
        type = type, occurredAt = IrmInstant(1), sessionId = sessionId, bookId = bookId, chapterId = chapterId,
        vocabularyEntryId = vocabularyEntryId, occurrenceId = occurrenceId,
        dedupeKey = DedupeKey("event-${type.name}"), payload = payload,
    )

    private fun payloadFor(type: LearningEventType): LearningEventPayload = when (type) {
        LearningEventType.ENCOUNTER_CONFIRMED -> encounterPayload
        LearningEventType.LOOKUP_OPENED -> LookupOpenedPayload(LookupTrigger.WORD_TAP)
        LearningEventType.DISCOVERY_SHOWN -> DiscoveryShownPayload("policy")
        LearningEventType.DISCOVERY_SUPPRESSED -> DiscoverySuppressedPayload("policy", SuppressionReason.ALREADY_SHOWN)
        LearningEventType.USER_WORD_OVERRIDE -> UserWordOverridePayload(to = ManualOverride.KNOWN)
        LearningEventType.REVIEW_RESULT -> ReviewResultPayload(quality = 3)
        LearningEventType.ASSISTANCE_SHOWN -> AssistanceShownPayload("hint", "policy")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `event type and payload mismatch is rejected`() {
        NewLearningEvent(
            type = LearningEventType.LOOKUP_OPENED,
            occurredAt = IrmInstant(1),
            vocabularyEntryId = vocabularyEntryId,
            dedupeKey = DedupeKey("lookup"),
            payload = encounterPayload,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `encounter requires all relational ids`() {
        NewLearningEvent(
            type = LearningEventType.ENCOUNTER_CONFIRMED,
            occurredAt = IrmInstant(1),
            dedupeKey = DedupeKey("encounter"),
            payload = encounterPayload,
        )
    }

    @Test
    fun `valid encounter is accepted`() {
        val event = NewLearningEvent(
            type = LearningEventType.ENCOUNTER_CONFIRMED,
            occurredAt = IrmInstant(1), sessionId = sessionId, bookId = bookId, chapterId = chapterId,
            vocabularyEntryId = vocabularyEntryId, occurrenceId = occurrenceId,
            dedupeKey = DedupeKey("encounter"), payload = encounterPayload,
        )
        assertEquals(LearningEventType.ENCOUNTER_CONFIRMED, event.type)
    }

    @Test
    fun `all event types accept matching payload`() {
        LearningEventType.entries.forEach { type ->
            assertEquals(type, newEvent(type, payloadFor(type)).type)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `persisted LearningEvent also validates contract`() {
        LearningEvent(
            id = EventId.random(), type = LearningEventType.LOOKUP_OPENED,
            schemaVersion = IrmVersions.EVENT_SCHEMA, occurredAt = IrmInstant(1), recordedAt = IrmInstant(2),
            vocabularyEntryId = vocabularyEntryId, dedupeKey = DedupeKey("lookup"), payload = encounterPayload,
        )
    }

    @Test
    fun `every event type rejects mismatched payload`() {
        LearningEventType.entries.forEach { type ->
            val other = LearningEventType.entries.first { it != type }
            try {
                newEvent(type, payloadFor(other))
                org.junit.Assert.fail("$type 应拒绝 ${other} payload")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }
}
