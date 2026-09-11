package com.irm.domain

import com.irm.domain.model.Confidence
import com.irm.domain.model.FamiliarityScore
import com.irm.domain.model.FamiliarityState
import com.irm.domain.model.ManualOverride
import com.irm.domain.model.UserWordState
import com.irm.domain.model.VocabularyEntryId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.irm.domain.model.IrmInstant

class UserWordStateTest {

    @Test
    fun `未观察到证据时 score 为 null 而不是 0`() {
        val state = UserWordState.unobserved(VocabularyEntryId.random())
        assertNull(state.score)
        assertEquals(Confidence(0.0), state.confidence)
        assertEquals(FamiliarityState.UNOBSERVED, state.systemState)
        assertEquals(FamiliarityState.UNOBSERVED, state.effectiveState)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `UNOBSERVED 不允许携带 score`() {
        UserWordState(
            vocabularyEntryId = VocabularyEntryId.random(),
            score = FamiliarityScore(0.0),
            systemState = FamiliarityState.UNOBSERVED,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `UNOBSERVED 不允许携带 encounter 计数`() {
        UserWordState(vocabularyEntryId = VocabularyEntryId.random(), encounterCount = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `UNOBSERVED 不允许携带 lookup 计数`() {
        UserWordState(vocabularyEntryId = VocabularyEntryId.random(), lookupCount = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `UNOBSERVED 不允许携带 confidence`() {
        UserWordState(vocabularyEntryId = VocabularyEntryId.random(), confidence = Confidence(0.1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `UNOBSERVED 不允许携带证据时间`() {
        UserWordState(vocabularyEntryId = VocabularyEntryId.random(), lastEvidenceAt = IrmInstant(1L))
    }

    @Test
    fun `ENCOUNTERED 可以暂时没有 score`() {
        val state = UserWordState(
            vocabularyEntryId = VocabularyEntryId.random(),
            systemState = FamiliarityState.ENCOUNTERED,
            encounterCount = 1,
        )
        assertNull(state.score)
    }

    @Test
    fun `人工标记认识优先于系统投影但不删事件字段`() {
        val state = UserWordState(
            vocabularyEntryId = VocabularyEntryId.random(),
            score = FamiliarityScore(0.30),
            confidence = Confidence(0.50),
            systemState = FamiliarityState.LEARNING,
            manualOverride = ManualOverride.KNOWN,
            encounterCount = 3,
        )
        assertEquals(FamiliarityState.FAMILIAR, state.effectiveState)
        assertEquals(FamiliarityState.LEARNING, state.systemState)
        assertEquals(3, state.encounterCount)
    }

    @Test
    fun `score 必须在 0 到 1 之间`() {
        try {
            FamiliarityScore(1.5)
            org.junit.Assert.fail("越界 score 应当被拒绝")
        } catch (e: IllegalArgumentException) {
            org.junit.Assert.assertTrue(e.message!!.contains("0..1"))
        }
    }
}
