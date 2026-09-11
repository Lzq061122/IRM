package com.irm.domain

import com.irm.domain.model.AnalyticsScope
import com.irm.domain.model.Book
import com.irm.domain.model.BookId
import com.irm.domain.model.Chapter
import com.irm.domain.model.ChapterId
import com.irm.domain.model.ContentHash
import com.irm.domain.model.DashboardMetrics
import com.irm.domain.model.DedupeKey
import com.irm.domain.model.EncounterConfirmedPayload
import com.irm.domain.model.EncounterTrigger
import com.irm.domain.model.EventId
import com.irm.domain.model.EvidenceQualityTier
import com.irm.domain.model.FamiliarityState
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.IrmVersions
import com.irm.domain.model.LayoutType
import com.irm.domain.model.Lemma
import com.irm.domain.model.LearningEvent
import com.irm.domain.model.LearningEventType
import com.irm.domain.model.LocatorText
import com.irm.domain.model.NormalizedToken
import com.irm.domain.model.ProcessingStatus
import com.irm.domain.model.ProcessorVersion
import com.irm.domain.model.PublicationLocator
import com.irm.domain.model.ResourceHref
import com.irm.domain.model.SentenceText
import com.irm.domain.model.Surface
import com.irm.domain.model.TextOccurrence
import com.irm.domain.model.TextOffset
import com.irm.domain.model.DrmStatus
import com.irm.domain.model.ImportStatus
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.VocabularyEntryId
import com.irm.domain.model.SessionId
import com.irm.domain.model.OccurrenceId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class SerializationRoundTripTest {

    private val json = Json { prettyPrint = false }

    private val book = Book(
        id = BookId.random(),
        contentHash = ContentHash("a".repeat(64)),
        title = "Sample",
        authors = listOf("Anonymous"),
        language = LanguageCode.ENGLISH,
        sourceFileName = "sample.epub",
        localUri = "file:///books/sample.epub",
        layoutType = LayoutType.REFLOWABLE,
        drmStatus = DrmStatus.NONE,
        importStatus = ImportStatus.READY,
        createdAt = IrmInstant(1_700_000_000_000L),
        updatedAt = IrmInstant(1_700_000_000_000L),
    )

    private val chapter = Chapter(
        id = ChapterId.random(),
        bookId = book.id,
        spineIndex = 3,
        resourceHref = ResourceHref("OEBPS/ch3.xhtml"),
        mediaType = "application/xhtml+xml",
        processingStatus = ProcessingStatus.READY,
    )

    private val locator = PublicationLocator(
        href = chapter.resourceHref,
        mediaType = chapter.mediaType,
        text = LocatorText(before = "a ", highlight = "peculiar", after = " man"),
    )

    @Test
    fun `book 往返一致`() {
        assertEquals(book, json.decodeFromString<Book>(json.encodeToString(book)))
    }

    @Test
    fun `chapter 往返一致`() {
        assertEquals(chapter, json.decodeFromString<Chapter>(json.encodeToString(chapter)))
    }

    @Test
    fun `occurrence 往返一致`() {
        val occurrence = TextOccurrence.create(
            bookId = book.id,
            contentHash = book.contentHash,
            chapterId = chapter.id,
            vocabularyEntryId = VocabularyEntryId.random(),
            surface = Surface("peculiar"),
            normalized = NormalizedToken.of("peculiar"),
            lemma = Lemma.of("peculiar"),
            sentenceText = SentenceText("He was a peculiar man."),
            resourceHref = chapter.resourceHref,
            textStart = TextOffset(10),
            textEnd = TextOffset(18),
            locator = locator,
            processorVersion = ProcessorVersion("textproc-2026.09.v1"),
        )
        assertEquals(occurrence, json.decodeFromString<TextOccurrence>(json.encodeToString(occurrence)))
    }

    @Test
    fun `learning event 与多态 payload 往返一致`() {
        val event = LearningEvent(
            id = EventId.random(),
            type = LearningEventType.ENCOUNTER_CONFIRMED,
            schemaVersion = IrmVersions.EVENT_SCHEMA,
            occurredAt = IrmInstant(1_700_000_000_000L),
            recordedAt = IrmInstant(1_700_000_000_100L),
            sessionId = SessionId.random(),
            bookId = book.id,
            chapterId = chapter.id,
            vocabularyEntryId = VocabularyEntryId.random(),
            occurrenceId = OccurrenceId("a".repeat(64)),
            dedupeKey = DedupeKey("encounter-1"),
            payload = EncounterConfirmedPayload(
                evidenceQuality = 0.8,
                qualityTier = EvidenceQualityTier.HIGH,
                visibilityRatio = 1.0,
                dwellMillis = 2_000L,
                trigger = EncounterTrigger.DWELL,
            ),
        )
        assertEquals(event, json.decodeFromString<LearningEvent>(json.encodeToString(event)))
    }

    @Test
    fun `dashboard metrics 往返一致`() {
        val metrics = DashboardMetrics(
            scope = AnalyticsScope.ForBook(book.id),
            readingProgress = 0.42,
            activeReadingMillis = 60_000L,
            uniqueTargetWordsEncountered = 12,
            discoveryShownCount = 3,
            lookupCount = 7,
            stateDistribution = mapOf(
                FamiliarityState.UNOBSERVED to 100,
                FamiliarityState.LEARNING to 5,
            ),
            generatedAt = IrmInstant(1_700_000_000_000L),
        )
        assertEquals(metrics, json.decodeFromString<DashboardMetrics>(json.encodeToString(metrics)))
    }
}
