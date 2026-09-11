package com.irm.irm.data.local.db

import androidx.room.Room
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** IRM-003 contract tests against an actual SQLite database, not mocked DAOs. */
@RunWith(AndroidJUnit4::class)
class IrmDatabaseTest {
    private lateinit var database: IrmDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            IrmDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun foreignKeysRejectOrphanRows() {
        assertFails {
            database.chapterDao().insert(chapter(bookId = "missing-book"))
        }
        assertFails {
            database.vocabularyDao().insertMember(member(revisionId = "missing-revision"))
        }
    }

    @Test
    fun uniqueBookHashAndEventDedupeKeyRejectDuplicates() {
        runBlocking {
            database.bookDao().insert(book())
        }
        assertFails { database.bookDao().insert(book(id = "second-book")) }

        runBlocking {
        database.vocabularyDao().insertEntry(entry())
        database.eventDao().insert(event())
        }
        assertFails { database.eventDao().insert(event(id = "event-2")) }
        runBlocking {
            assertEquals("event-1", database.eventDao().findByDedupeKey("dedupe-1")?.eventId)
        }
    }

    @Test
    fun transactionRollsBackAllWritesOnFailure() {
        assertFails {
            database.inTransaction {
                database.bookDao().insert(book())
                throw IllegalStateException("simulate interrupted import")
            }
        }
        runBlocking { assertNull(database.bookDao().findById("book-1")) }
    }

    @Test
    fun bookDeletionCascadesOwnedRowsAndOccurrenceDeletionRetainsEvent() = runBlocking {
        database.bookDao().insert(book())
        database.chapterDao().insert(chapter())
        database.readingDao().insertSession(session())
        database.vocabularyDao().insertEntry(entry())
        database.occurrenceDao().insert(occurrence())
        database.eventDao().insert(event(occurrenceId = "occurrence-1", sessionId = "session-1", bookId = "book-1", chapterId = "chapter-1"))

        database.occurrenceDao().delete(occurrence())
        assertNull(database.eventDao().occurrenceIdFor("event-1"))
        assertEquals(1, database.eventDao().countForBook("book-1"))

        database.bookDao().deleteById("book-1")
        assertEquals(0, database.chapterDao().countForBook("book-1"))
        assertEquals(0, database.readingDao().sessionCountForBook("book-1"))
        assertEquals(0, database.eventDao().countForBook("book-1"))
    }

    @Test
    fun listDeletionCascadesRevisionsAndMembersButNotSharedEntry() = runBlocking {
        database.vocabularyDao().insertEntry(entry())
        database.vocabularyDao().insertList(list())
        database.vocabularyDao().insertRevision(revision())
        database.vocabularyDao().insertMember(member())

        database.vocabularyDao().deleteList("list-1")
        assertEquals(0, database.vocabularyDao().memberCount("revision-1"))
        assertEquals(1, database.vocabularyDao().entryCount("entry-1"))
    }

    @Test
    fun requiredIndexesArePresentInSchema() {
        val expected = setOf(
            "index_chapters_book_id_spine_index",
            "index_text_occurrences_chapter_id_text_start",
            "index_text_occurrences_vocabulary_entry_id_book_id",
            "index_learning_events_vocabulary_entry_id_occurred_at",
            "index_learning_events_book_id_occurred_at",
            "index_learning_events_session_id_occurred_at",
            "index_learning_events_event_type_occurred_at",
            "index_vocabulary_list_members_vocabulary_entry_id",
            "index_user_word_states_system_state_updated_at",
            "index_dictionary_entries_normalized_lemma_locale",
        )
        val actual = database.openHelper.writableDatabase.query(
            SimpleSQLiteQuery("SELECT name FROM sqlite_master WHERE type = 'index'"),
        ).use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) } }
        assertTrue("missing indexes: ${expected - actual}", actual.containsAll(expected))
    }

    private fun assertFails(block: suspend () -> Unit) {
        var failed = false
        try {
            runBlocking { block() }
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("expected SQLite constraint/transaction failure", failed)
    }

    private fun book(id: String = "book-1") = BookEntity(
        bookId = id, contentHash = "hash-1", title = "Test", authorsJson = "[]", language = "en",
        sourceFileName = "test.epub", localUri = "file:///test.epub", layoutType = "REFLOWABLE",
        drmStatus = "NONE", importStatus = "READY", createdAt = 1, updatedAt = 1,
    )

    private fun chapter(bookId: String = "book-1") = ChapterEntity(
        chapterId = "chapter-1", bookId = bookId, spineIndex = 0, resourceHref = "chapter.xhtml",
        mediaType = "application/xhtml+xml", linear = true, processingStatus = "PENDING",
    )

    private fun entry() = VocabularyEntryEntity("entry-1", "word", "word", "en", "SINGLE_WORD", createdAt = 1)
    private fun list() = VocabularyListEntity("list-1", "List", "USER_IMPORT", enabled = true, createdAt = 1, updatedAt = 1)
    private fun revision() = VocabularyListRevisionEntity("revision-1", "list-1", 1, "source-1", 1, 1, 0)
    private fun member(revisionId: String = "revision-1") = VocabularyListMemberEntity(revisionId, "entry-1", "word")
    private fun session() = ReadingSessionEntity("session-1", "book-1", 1, 1, state = "ACTIVE", activeDurationMs = 0)
    private fun occurrence() = TextOccurrenceEntity(
        occurrenceId = "occurrence-1", bookId = "book-1", chapterId = "chapter-1", vocabularyEntryId = "entry-1",
        surface = "word", normalized = "word", lemma = "word", sentenceText = "A word.", sentenceHash = "sentence-1",
        resourceHref = "chapter.xhtml", textStart = 0, textEnd = 4, locatorJson = "{}", locatorHash = "locator-1", processorVersion = "processor-v1",
    )
    private fun event(
        id: String = "event-1", occurrenceId: String? = null, sessionId: String? = null,
        bookId: String? = null, chapterId: String? = null,
    ) = LearningEventEntity(
        eventId = id, eventType = "LOOKUP_OPENED", schemaVersion = 1, occurredAt = 1, recordedAt = 1,
        sessionId = sessionId, bookId = bookId, chapterId = chapterId, vocabularyEntryId = "entry-1",
        occurrenceId = occurrenceId, dedupeKey = "dedupe-1", payloadJson = "{}",
    )
}
