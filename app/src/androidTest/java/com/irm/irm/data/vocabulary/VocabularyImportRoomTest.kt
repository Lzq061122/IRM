package com.irm.irm.data.vocabulary

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.irm.domain.model.Clock
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.ImportSummary
import com.irm.domain.model.VocabularyImportSource
import com.irm.irm.data.local.db.IrmDatabase
import com.irm.irm.data.local.db.inTransaction
import com.irm.irm.data.local.db.VocabularyEntryEntity
import com.irm.irm.data.local.db.VocabularyListEntity
import com.irm.irm.data.local.db.VocabularyListMemberEntity
import com.irm.irm.data.local.db.VocabularyListRevisionEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * IRM-012 存储契约测试（真 Room，in-memory）。
 *
 * Fake 存储只能证明编排语义，证明不了存储契约——唯一索引真的会 ABORT、事务真的会回滚、
 * 级联真的会删（且不删共享 entry）。这些必须走真 Room（lessons-log 2026-09-15 明确点名）。
 * 幂等 / revision 递增 / 共享 entry 复用则用真实的 [VocabularyListImporter] + 真 Room 端到端验证。
 */
class VocabularyImportRoomTest {

    private lateinit var database: IrmDatabase
    private lateinit var local: RoomVocabularyLocalSource
    private lateinit var clock: Clock

    private val fixedNow = IrmInstant(1_700_000_000_000L)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            IrmDatabase::class.java,
        ).allowMainThreadQueries().build()
        local = RoomVocabularyLocalSource(database)
        clock = Clock { fixedNow }
    }

    @After
    fun tearDown() = database.close()

    // ----------------------------------------------------------- 存储契约（直接 DAO）

    @Test
    fun uniqueEntryIndex_rejectsDuplicate() {
        runBlocking { database.vocabularyDao().insertEntry(entry("entry-1", "word")) }
        assertFails { database.vocabularyDao().insertEntry(entry("entry-2", "word")) } // 同 (en, word, SINGLE_WORD)
    }

    @Test
    fun uniqueRevisionHashIndex_rejectsDuplicateForSameList() {
        runBlocking {
            database.vocabularyDao().insertList(list("list-1"))
            database.vocabularyDao().insertRevision(revision("rev-1", "list-1", "src-1"))
        }
        assertFails {
            database.vocabularyDao().insertRevision(revision("rev-2", "list-1", "src-1")) // 同 (list_id, source_hash)
        }
    }

    @Test
    fun transaction_rollsBackAllWritesOnFailure() {
        assertFails {
            database.inTransaction {
                database.vocabularyDao().insertList(list("list-1"))
                database.vocabularyDao().insertRevision(revision("rev-1", "list-1", "src-1"))
                throw IllegalStateException("模拟导入中断")
            }
        }
        runBlocking { assertNull(database.vocabularyDao().findList("list-1")) }
    }

    @Test
    fun deleteList_cascadesMembersAndRevisions_butKeepsSharedEntry() = runBlocking {
        database.vocabularyDao().insertEntry(entry("entry-1", "word"))
        database.vocabularyDao().insertList(list("list-1"))
        database.vocabularyDao().insertRevision(revision("rev-1", "list-1", "src-1"))
        database.vocabularyDao().insertMember(member("rev-1", "entry-1"))

        database.vocabularyDao().deleteList("list-1")

        assertEquals(0, database.vocabularyDao().memberCount("rev-1"))
        assertNull(database.vocabularyDao().findList("list-1"))
        assertEquals(1, database.vocabularyDao().entryCount("entry-1")) // 共享 entry 不被删
    }

    // ----------------------------------------------------------- 端到端（真实 importer + 真 Room）

    private fun importOnce(text: String, name: String): ImportSummary {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val src = VocabularyImportSource(reference = "x", displayName = "x.csv", detectedDelimiter = ',')
        val imp = VocabularyListImporter(byteSourceOpener(bytes), local, clock)
        return runBlocking {
            val preview = imp.previewImport(src)
            require(preview.encodingOk) { "preview 应编码正常：rejected=${preview.rejected}" }
            imp.commitImport(preview.previewId, name)
        }
    }

    @Test
    fun commitImport_idempotent_doesNotCreateSecondRevision() = runBlocking {
        val summary1 = importOnce("lemma\napple\nbanana", "L")
        val summary2 = importOnce("lemma\napple\nbanana", "L") // 同内容同名单

        assertTrue(summary2.idempotent)
        assertEquals(summary1.listId, summary2.listId)
        assertEquals(1, local.revisionsForList(summary1.listId.value).size)
    }

    @Test
    fun commitImport_updatedSourceSameName_addsRevision_keepsOld() = runBlocking {
        val r1 = importOnce("lemma\napple\nbanana", "L")
        val r2 = importOnce("lemma\napple\ncherry", "L") // 不同内容

        assertEquals(2, r2.revisionNumber)
        assertEquals(r1.listId, r2.listId)
        val revs = local.revisionsForList(r1.listId.value)
        assertEquals(2, revs.size) // 旧 revision 仍在
        assertEquals(r2.revisionId.value, local.findList(r1.listId.value)?.activeRevisionId)
    }

    @Test
    fun commitImport_sharedEntryNotDuplicatedAcrossLists() = runBlocking {
        importOnce("lemma\napple\nbanana", "A")
        importOnce("lemma\napple\ncherry", "B")
        // apple 在两份里都应复用同一 entry：总共 3 个 entry
        assertEquals(3, database.vocabularyDao().countAllEntries())
    }

    @Test
    fun previewImport_invalidUtf8_rejectsWholeFile_realRoom() = runBlocking {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 'a'.code.toByte(), 'p'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte())
        val src = VocabularyImportSource(reference = "x", displayName = "x.csv", detectedDelimiter = ',')
        val imp = VocabularyListImporter(byteSourceOpener(bytes), local, clock)
        val preview = imp.previewImport(src)
        assertFalse(preview.encodingOk)
        assertEquals(0, preview.validCount)
    }

    // ----------------------------------------------------------- 辅助

    private fun assertFails(block: suspend () -> Unit) {
        var failed = false
        try {
            runBlocking { block() }
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("expected SQLite constraint/transaction failure", failed)
    }

    private fun entry(id: String = "entry-1", lemma: String = "word") =
        VocabularyEntryEntity(id, lemma, lemma, "en", "SINGLE_WORD", createdAt = 1)

    private fun list(id: String = "list-1") =
        VocabularyListEntity(id, "List", "USER_IMPORT", enabled = true, createdAt = 1, updatedAt = 1)

    private fun revision(id: String = "rev-1", listId: String = "list-1", sourceHash: String = "src-1") =
        VocabularyListRevisionEntity(id, listId, 1, sourceHash, 1, 1, 0)

    private fun member(revisionId: String = "rev-1", entryId: String = "entry-1") =
        VocabularyListMemberEntity(revisionId, entryId, "word")
}
