package com.irm.domain

import com.irm.domain.model.ContentHash
import com.irm.domain.model.IrmDedupeKeys
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.Lemma
import com.irm.domain.model.LocatorLocations
import com.irm.domain.model.LocatorText
import com.irm.domain.model.OccurrenceId
import com.irm.domain.model.PublicationLocator
import com.irm.domain.model.ResourceHref
import com.irm.domain.model.SessionId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LocatorAndDedupeTest {

    private val href = ResourceHref("OEBPS/chapter01.xhtml")

    private fun locator(progression: Double?) = PublicationLocator(
        href = href,
        mediaType = "application/xhtml+xml",
        locations = LocatorLocations(progression = progression),
        text = LocatorText(before = "He was a ", highlight = "peculiar", after = " man."),
    )

    @Test
    fun `locator hash 不随 progression 变化`() {
        // 字号/主题/设备会改变分页；hash 若含 progression，同一个词会被重复计分。
        assertEquals(locator(0.10).hash(), locator(0.42).hash())
    }

    @Test
    fun `locator hash 随文本上下文变化`() {
        val other = PublicationLocator(
            href = href,
            mediaType = "application/xhtml+xml",
            text = LocatorText(before = "She was a ", highlight = "peculiar", after = " woman."),
        )
        assertNotEquals(locator(0.10).hash(), other.hash())
    }

    @Test
    fun `encounter 去重键在同一 session 内稳定，跨 session 不同`() {
        val occurrence1 = OccurrenceId("a".repeat(64))
        val occurrence2 = OccurrenceId("b".repeat(64))
        val s1 = SessionId.random()
        val s2 = SessionId.random()

        val a = IrmDedupeKeys.encounter(s1, occurrence1)
        val b = IrmDedupeKeys.encounter(s1, occurrence1)
        val c = IrmDedupeKeys.encounter(s2, occurrence1)
        val d = IrmDedupeKeys.encounter(s1, occurrence2)

        assertEquals(a, b)
        assertNotEquals(a, c)
        assertNotEquals(a, d)
    }

    @Test
    fun `lookup 去重键包含打开时刻`() {
        val sessionId = SessionId.random()
        val occurrenceId = OccurrenceId("a".repeat(64))
        val t0 = IrmInstant(1_000L)
        assertEquals(
            IrmDedupeKeys.lookup(sessionId, occurrenceId, t0),
            IrmDedupeKeys.lookup(sessionId, occurrenceId, IrmInstant(1_000L)),
        )
        assertNotEquals(
            IrmDedupeKeys.lookup(sessionId, occurrenceId, t0),
            IrmDedupeKeys.lookup(sessionId, occurrenceId, IrmInstant(2_000L)),
        )
    }

    @Test
    fun `occurrence id 由内容位置与词形派生`() {
        val contentHash = ContentHash("b".repeat(64))
        val id = com.irm.domain.model.IrmIds.occurrenceId(
            contentHash = contentHash,
            resourceHref = href,
            textStart = com.irm.domain.model.TextOffset(120),
            lemma = Lemma.of("peculiar"),
        )
        val again = com.irm.domain.model.IrmIds.occurrenceId(
            contentHash = contentHash,
            resourceHref = href,
            textStart = com.irm.domain.model.TextOffset(120),
            lemma = Lemma.of("peculiar"),
        )
        assertEquals(id, again)
    }
}
