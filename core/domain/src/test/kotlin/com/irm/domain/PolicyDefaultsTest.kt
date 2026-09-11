package com.irm.domain

import com.irm.domain.policy.EncounterPolicy
import com.irm.domain.policy.FamiliarityPolicy
import com.irm.domain.policy.InterventionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 把规格 E1 / E3 / K2/K4 里的数字钉死在测试里：
 * 阈值是产品参数，改动必须是显式、可评审的。
 */
class PolicyDefaultsTest {

    @Test
    fun `encounter 默认门槛与规格一致`() {
        val p = EncounterPolicy.V0
        assertEquals(0.50, p.minVisibilityRatio, 0.0)
        assertEquals(1_500L, p.minDwellMillis)
        assertEquals(30 * 60 * 1000L, p.crossSessionMinGapMillis)
        assertTrue(p.dedupeWithinSession)
    }

    @Test
    fun `familiarity 默认权重与规格一致`() {
        val p = FamiliarityPolicy.V0
        assertEquals(0.00, p.firstEncounterDelta, 0.0)
        assertEquals(-0.55, p.lookupDelta, 0.0)
        assertEquals(-0.05, p.discoveryMeaningDelta, 0.0)
        assertEquals(0.10, p.qualifiedNoLookupDelta, 0.0)
        assertEquals(0.06, p.crossDayBonusDelta, 0.0)
        assertEquals(8_000L, p.noLookupObservationWindowMillis)
        assertEquals(2, p.maxQualifiedNoLookupPerDay)
    }

    @Test
    fun `投影阈值与 mastered 护栏与规格一致`() {
        val p = FamiliarityPolicy.V0
        assertEquals(0.20, p.minConfidenceForScored, 0.0)
        assertEquals(0.65, p.learningBelow, 0.0)
        assertEquals(0.85, p.familiarBelow, 0.0)
        assertEquals(0.70, p.minConfidenceForMastered, 0.0)
        assertEquals(8, p.guardrails.minEncounters)
        assertEquals(3, p.guardrails.minDistinctDays)
        assertEquals(14, p.guardrails.minSpanDays)
        assertEquals(1, p.guardrails.maxLookupsInLastEncounters)
    }

    @Test
    fun `discovery 默认限频与不自动释义`() {
        val p = InterventionPolicy.V0
        assertEquals(10_000L, p.minIntervalMillis)
        assertEquals(5, p.maxPerSession)
        assertEquals(1, p.maxPerSentence)
        assertEquals(false, p.showMeaningAutomatically)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `快速翻页阈值必须小于 dwell 阈值`() {
        EncounterPolicy(
            version = com.irm.domain.model.PolicyVersion("test"),
            minDwellMillis = 500L,
            fastFlipDwellMillis = 900L,
        )
    }
}
