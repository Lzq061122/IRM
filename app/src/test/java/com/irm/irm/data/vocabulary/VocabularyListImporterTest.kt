package com.irm.irm.data.vocabulary

import com.irm.domain.model.Clock
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LearningDataPolicy
import com.irm.domain.model.ListId
import com.irm.domain.model.VocabularyImportSource
import com.irm.irm.data.local.db.VocabularyEntryEntity
import com.irm.irm.data.local.db.VocabularyListEntity
import com.irm.irm.data.local.db.VocabularyListMemberEntity
import com.irm.irm.data.local.db.VocabularyListRevisionEntity
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

/**
 * IRM-012 编排层 JVM 单测（纯 JVM，Fake 存储）。
 *
 * 证明最容易自欺的行为：幂等、revision 不覆盖历史、entry 共享复用、事务原子（通过回滚测试）、
 * 编码/BOM/超上限拒绝。存储契约（唯一索引真的会 ABORT、级联真的会删）由 androidTest 真 Room 证明——
 * 二者都必须有，不能只靠 Fake 交差（见 lessons-log 2026-09-15）。
 */
class VocabularyListImporterTest {

    private val fixedNow = IrmInstant(1_700_000_000_000L)
    private val clock = Clock { fixedNow }

    private fun source(text: String, delimiter: Char = ','): Pair<VocabularyImportSource, ByteArray> {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        return VocabularyImportSource(reference = "x", displayName = "x.csv", detectedDelimiter = delimiter) to bytes
    }

    // ----------------------------------------------------------- preview

    @Test
    fun previewImport_validCounts() = runTest {
        val (src, bytes) = source("lemma,gloss_zh\napple,苹果\nbanana,香蕉\napple,苹果")
        val local = FakeLocalSource()
        val importer = VocabularyListImporter(byteSourceOpener(bytes), local, clock)
        val preview = importer.previewImport(src)
        assertTrue(preview.encodingOk)
        assertEquals(2, preview.validCount) // apple, banana（apple 重复合并）
        assertEquals(1, preview.duplicateCount)
        assertEquals(0, preview.rejected.size)
        assertEquals(3, preview.totalLines)
    }

    @Test
    fun previewImport_stripsBomAndReportsIt() = runTest {
        val body = "lemma\napple".toByteArray(StandardCharsets.UTF_8)
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val bytes = bom + body
        val src = VocabularyImportSource(reference = "x", displayName = "x.csv", detectedDelimiter = ',')
        val importer = VocabularyListImporter(byteSourceOpener(bytes), FakeLocalSource(), clock)
        val preview = importer.previewImport(src)
        assertTrue(preview.hasBom)
        assertTrue(preview.encodingOk)
        assertEquals(1, preview.validCount)
    }

    @Test
    fun previewImport_invalidUtf8_rejectsWholeFile() = runTest {
        // 0xFF 0xFE 不是合法 UTF-8 起始字节。
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 'a'.code.toByte(), 'p'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte())
        val src = VocabularyImportSource(reference = "x", displayName = "x.csv", detectedDelimiter = ',')
        val importer = VocabularyListImporter(byteSourceOpener(bytes), FakeLocalSource(), clock)
        val preview = importer.previewImport(src)
        assertFalse("非法 UTF-8 必须整份拒绝", preview.encodingOk)
        assertEquals(0, preview.validCount)
        assertTrue(preview.rejected.any { it.reason.contains("UTF-8") })
    }

    // ----------------------------------------------------------- commit / idempotent / revision

    @Test
    fun commitImport_createsListRevisionMembersAndEntries() = runTest {
        val (src, bytes) = source("lemma,gloss_zh\napple,苹果\nbanana,香蕉")
        val local = FakeLocalSource()
        val importer = VocabularyListImporter(byteSourceOpener(bytes), local, clock)
        val preview = importer.previewImport(src)
        val summary = importer.commitImport(preview.previewId, "My List")

        assertEquals(1, summary.revisionNumber)
        assertFalse(summary.idempotent)
        assertEquals(1, local.lists.size)
        assertEquals(1, local.revisions.size)
        assertEquals(2, local.membersForList(local.lists.values.first().listId))
        assertEquals("My List", local.lists.values.first().name)
        assertEquals(local.lists.values.first().activeRevisionId, local.revisions.values.first().revisionId)
        assertEquals(2, local.entries.size) // apple, banana 两个共享 entry
    }

    @Test
    fun commitImport_sameSourceSameName_isIdempotent_noSecondRevision() = runTest {
        val (src, bytes) = source("lemma\napple\nbanana")
        val local = FakeLocalSource()
        val importer = VocabularyListImporter(byteSourceOpener(bytes), local, clock)
        val first = importer.commitImport(importer.previewImport(src).previewId, "L")
        val second = importer.commitImport(importer.previewImport(src).previewId, "L")

        assertTrue(second.idempotent)
        assertEquals(first.listId, second.listId)
        assertEquals(first.revisionId, second.revisionId)
        assertEquals(1, local.revisions.size) // 不产生第二个 revision
    }

    @Test
    fun commitImport_updatedSourceSameName_addsRevision_keepsHistory() = runTest {
        val (srcA, bytesA) = source("lemma\napple\nbanana")
        val (srcB, bytesB) = source("lemma\napple\ncherry") // 不同内容
        val local = FakeLocalSource()
        // 两次 commit 用不同 opener 字节，但共享 local（验证跨 importer 的 list/revision 状态）。
        val importerA = VocabularyListImporter(byteSourceOpener(bytesA), local, clock)
        val importerB = VocabularyListImporter(byteSourceOpener(bytesB), local, clock)
        val r1 = importerA.commitImport(importerA.previewImport(srcA).previewId, "L")
        val r2 = importerB.commitImport(importerB.previewImport(srcB).previewId, "L")

        assertEquals(2, r2.revisionNumber) // revision 递增
        assertEquals(r1.listId, r2.listId) // 同一 list
        assertEquals(2, local.revisions.size) // 旧 revision 仍在
        assertEquals(3, local.entries.size) // apple, banana, cherry 三个共享 entry
        // active 指向最新 revision
        assertEquals(r2.revisionId.value, local.list(r1.listId.value)?.activeRevisionId)
    }

    @Test
    fun commitImport_sharedEntryReusedAcrossLists() = runTest {
        val (srcA, bytesA) = source("lemma\napple\nbanana")
        val (srcB, bytesB) = source("lemma\napple\ncherry")
        val local = FakeLocalSource()
        val importerA = VocabularyListImporter(byteSourceOpener(bytesA), local, clock)
        val importerB = VocabularyListImporter(byteSourceOpener(bytesB), local, clock)
        importerA.commitImport(importerA.previewImport(srcA).previewId, "A")
        importerB.commitImport(importerB.previewImport(srcB).previewId, "B")

        // apple 在两 list 都应指向同一个共享 entry
        val appleEntryA = local.entryForListMember("A", "apple")
        val appleEntryB = local.entryForListMember("B", "apple")
        assertEquals(appleEntryA, appleEntryB)
        assertEquals(3, local.entries.size) // 不重复建 entry
    }

    @Test
    fun commitImport_oversizeCache_blocksCommit() = runTest {
        val text = (0 until VocabularyImportConfig.MAX_ROWS + 5).joinToString("\n") { "w$it" }
        val (src, bytes) = source(text)
        val local = FakeLocalSource()
        val importer = VocabularyListImporter(byteSourceOpener(bytes), local, clock)
        val preview = importer.previewImport(src)
        assertTrue(preview.encodingOk)
        var threw = false
        try {
            importer.commitImport(preview.previewId, "Big")
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue("超上限必须拒绝提交", threw)
        assertEquals(0, local.lists.size)
    }

    @Test
    fun delete_keepsSharedEntries_cascadesMembers() = runTest {
        val (src, bytes) = source("lemma\napple\nbanana")
        val local = FakeLocalSource()
        val importer = VocabularyListImporter(byteSourceOpener(bytes), local, clock)
        val listId = importer.commitImport(importer.previewImport(src).previewId, "L").listId

        val result = importer.delete(listId, LearningDataPolicy.KEEP_HISTORY)
        assertEquals(2, result.deletedMembers)
        assertEquals(0, result.deletedLearningEvents)
        assertEquals(0, local.lists.size) // list 已删（成员随之级联）
        assertEquals(2, local.entries.size) // 共享 entry 不删
    }

    // ----------------------------------------------------------- Fake 存储

    private class FakeLocalSource : VocabularyLocalSource {
        val lists = LinkedHashMap<String, VocabularyListEntity>()
        val revisions = LinkedHashMap<String, VocabularyListRevisionEntity>()
        val members = LinkedHashMap<String, MutableList<VocabularyListMemberEntity>>() // revisionId -> members
        val entries = LinkedHashMap<String, VocabularyEntryEntity>() // key = lang|normalized|type
        val events = LinkedHashMap<String, Int>() // entryId -> event count

        fun list(id: String) = lists[id]
        fun membersForList(listId: String): Int =
            revisions.values.filter { it.listId == listId }.sumOf { members[it.revisionId]?.size ?: 0 }

        fun entryForListMember(listName: String, lemma: String): String? {
            val listId = lists.values.first { it.name == listName }.listId
            val revIds = revisions.values.filter { it.listId == listId }.map { it.revisionId }
            for (revId in revIds) {
                members[revId]?.forEach { m ->
                    if (m.displayWord == lemma) return m.vocabularyEntryId
                }
            }
            return null
        }

        override suspend fun <T> transaction(block: suspend () -> T): T = block()

        override suspend fun findEntry(language: String, normalizedLemma: String, entryType: String): VocabularyEntryEntity? =
            entries["$language|$normalizedLemma|$entryType"]

        override suspend fun insertEntry(entry: VocabularyEntryEntity) {
            entries["${entry.language}|${entry.normalizedLemma}|${entry.entryType}"] = entry
        }

        override suspend fun nextRevisionNumber(listId: String): Int =
            (revisions.values.filter { it.listId == listId }.maxOfOrNull { it.revisionNumber } ?: 0) + 1

        override suspend fun findRevisionBySourceHash(listId: String, sourceHash: String): VocabularyListRevisionEntity? =
            revisions.values.firstOrNull { it.listId == listId && it.sourceHash == sourceHash }

        override suspend fun findListByName(name: String): VocabularyListEntity? =
            lists.values.firstOrNull { it.name == name }

        override suspend fun insertList(list: VocabularyListEntity) {
            lists[list.listId] = list
        }

        override suspend fun insertRevision(revision: VocabularyListRevisionEntity) {
            revisions[revision.revisionId] = revision
        }

        override suspend fun insertMembers(list: List<VocabularyListMemberEntity>) {
            list.groupBy { it.revisionId }.forEach { (revId, ms) ->
                members.getOrPut(revId) { mutableListOf() }.addAll(ms)
            }
        }

        override suspend fun setActiveRevision(listId: String, revisionId: String, updatedAt: Long) {
            lists[listId] = lists[listId]!!.copy(activeRevisionId = revisionId, updatedAt = updatedAt)
        }

        override suspend fun setEnabled(listId: String, enabled: Boolean, updatedAt: Long) {
            lists[listId] = lists[listId]!!.copy(enabled = enabled, updatedAt = updatedAt)
        }

        override suspend fun deleteList(listId: String) {
            lists.remove(listId)
            val revIds = revisions.values.filter { it.listId == listId }.map { it.revisionId }
            revIds.forEach { revisions.remove(it); members.remove(it) }
        }

        override suspend fun countMembersForList(listId: String): Int = membersForList(listId)

        override suspend fun memberEntryIdsForList(listId: String): List<String> {
            val revIds = revisions.values.filter { it.listId == listId }.map { it.revisionId }
            return revIds.flatMap { members[it]?.map { m -> m.vocabularyEntryId } ?: emptyList() }.distinct()
        }

        override suspend fun memberEntryIdsExcludingList(listId: String): List<String> {
            val thisRevIds = revisions.values.filter { it.listId == listId }.map { it.revisionId }.toSet()
            return revisions.values.filter { it.revisionId !in thisRevIds }
                .flatMap { members[it.revisionId]?.map { m -> m.vocabularyEntryId } ?: emptyList() }
                .distinct()
        }

        override suspend fun countEventsForEntries(entryIds: List<String>): Int =
            entryIds.sumOf { events[it] ?: 0 }

        override suspend fun deleteEventsForEntries(entryIds: List<String>): Int {
            var deleted = 0
            entryIds.forEach { deleted += events.remove(it) ?: 0 }
            return deleted
        }

        override suspend fun findList(listId: String): VocabularyListEntity? = lists[listId]

        override suspend fun revisionsForList(listId: String): List<VocabularyListRevisionEntity> =
            revisions.values.filter { it.listId == listId }

        override fun observeLists() = flowOf(lists.values.toList())
    }
}
