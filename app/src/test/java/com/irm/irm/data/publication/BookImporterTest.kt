package com.irm.irm.data.publication

import com.irm.domain.model.Book
import com.irm.domain.model.BookId
import com.irm.domain.model.BookSummary
import com.irm.domain.model.Chapter
import com.irm.domain.model.Clock
import com.irm.domain.model.ContentHash
import com.irm.domain.model.DrmStatus
import com.irm.domain.model.ImportErrorCode
import com.irm.domain.model.ImportResult
import com.irm.domain.model.ImportSource
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.LayoutType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * IRM-006 导入管线的 JVM 单测。
 *
 * 三个端口全部用假实现，因此**不需要真机也不需要 Robolectric**：
 * 原子性、去重、失败补偿是"最容易自欺"的行为——真机上点一遍看着对，
 * 但"临时文件到底删没删""第二份副本到底有没有复制"这种事必须能断言。
 */
class BookImporterTest {

    private val fixedNow = IrmInstant(1_700_000_000_000L)
    private val clock = Clock { fixedNow }

    // ---------------------------------------------------------------- 用例

    @Test
    fun import_validBook_persistsBookChaptersAndFile() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource()
        val importer = importerWith(storage, local, inspector = okInspector())

        val result = importer.import(source("book-a.epub", CONTENT_A))

        val imported = assertImported(result)
        assertEquals("A Field Guide", imported.title)
        assertEquals(listOf("Jane Doe"), imported.authors)
        assertEquals(LanguageCode.ENGLISH, imported.language)
        assertEquals(LayoutType.REFLOWABLE, imported.layoutType)
        assertEquals(DrmStatus.NONE, imported.drmStatus)

        // 文件内容必须逐字节一致：hash 是从"复制的那一次读"里算的，不能另读一遍。
        val bookFile = storage.bookFile(imported.id)
        assertTrue("正式文件应存在", bookFile.exists())
        assertEquals(CONTENT_A, bookFile.readText())
        assertEquals(2, local.chaptersOf(imported.id).size)
        assertEquals(0, storage.tempCount())
        root.deleteRecursively()
    }

    @Test
    fun import_sameContentTwice_doesNotCreateSecondCopy() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource()
        val importer = importerWith(storage, local, inspector = okInspector())

        val first = importer.import(source("book-a.epub", CONTENT_A))
        val second = importer.import(source("renamed-copy.epub", CONTENT_A)) // 同一个字节流，文件名不同

        val firstBook = assertImported(first)
        val duplicate = second as? ImportResult.Duplicate
            ?: throw AssertionError("第二次导入应识别为重复，实际是 $second")
        assertEquals(firstBook.id, duplicate.existingBookId)

        // 去重必须按内容而不是文件名：书架只有一行，磁盘只有一个正式文件。
        assertEquals(1, local.bookCount())
        assertEquals(1, storage.bookFileCount())
        assertEquals(0, storage.tempCount())
        root.deleteRecursively()
    }

    @Test
    fun import_rejectedByInspector_leavesNothingBehind() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource()
        val importer = importerWith(
            storage,
            local,
            inspector = failingInspector(ImportErrorCode.PACKAGE, "EPUB 包内元数据（OPF）解析失败"),
        )

        val result = importer.import(source("broken.epub", CONTENT_BROKEN))

        val rejected = result as? ImportResult.Rejected
            ?: throw AssertionError("应被拒绝，实际是 $result")
        assertEquals(ImportErrorCode.PACKAGE, rejected.rejection.code)
        assertEquals("EPUB 包内元数据（OPF）解析失败", rejected.rejection.message)

        assertEquals(0, local.bookCount())
        assertEquals(0, storage.bookFileCount())
        assertEquals("临时文件必须被清掉", 0, storage.tempCount())
        root.deleteRecursively()
    }

    @Test
    fun import_fixedLayout_isRejectedWithSpecificCode() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource()
        val importer = importerWith(storage, local, inspector = fixedLayoutInspector())

        val result = importer.import(source("fixed.epub", CONTENT_FIXED))

        val rejected = result as? ImportResult.Rejected
            ?: throw AssertionError("预分页书应被拒绝，实际是 $result")
        assertEquals(ImportErrorCode.LAYOUT_UNSUPPORTED, rejected.rejection.code)
        assertEquals(0, local.bookCount())
        assertEquals(0, storage.bookFileCount())
        root.deleteRecursively()
    }

    @Test
    fun import_drmBook_isRejectedWithDrmCode() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource()
        val importer = importerWith(storage, local, inspector = drmInspector())

        val result = importer.import(source("protected.epub", CONTENT_DRM))

        assertEquals(
            ImportErrorCode.DRM,
            (result as? ImportResult.Rejected)?.rejection?.code,
        )
        assertEquals(0, local.bookCount())
        root.deleteRecursively()
    }

    @Test
    fun import_sourceUnreadable_reportsIoAndCleansTemp() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource()
        val importer = importerWith(storage, local, opener = ImportSourceOpener { throw IOException("ENOENT") })

        val result = importer.import(source("gone.epub", CONTENT_A))

        assertEquals(ImportErrorCode.IO, (result as? ImportResult.Rejected)?.rejection?.code)
        assertEquals(0, storage.tempCount())
        assertEquals(0, local.bookCount())
        root.deleteRecursively()
    }

    @Test
    fun import_promoteFailure_leavesNoRowAndNoFile() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root).apply { promoteFails = true }
        val local = FakeLocalSource()
        val importer = importerWith(storage, local, inspector = okInspector())

        val result = importer.import(source("book-a.epub", CONTENT_A))

        assertEquals(ImportErrorCode.IO, (result as? ImportResult.Rejected)?.rejection?.code)
        assertEquals("晋升失败后不该留下正式文件", 0, storage.bookFileCount())
        assertEquals(0, local.bookCount())
        root.deleteRecursively()
    }

    @Test
    fun import_insertFailure_compensatesFiles() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource().apply { insertFails = true }
        val importer = importerWith(storage, local, inspector = okInspector())

        val result = importer.import(source("book-a.epub", CONTENT_A))

        assertEquals(ImportErrorCode.IO, (result as? ImportResult.Rejected)?.rejection?.code)
        // 关键：文件已经晋升过了，落库失败必须把文件删掉，否则留下永远查不到的孤儿。
        assertEquals("落库失败后必须补偿删除已晋升的文件", 0, storage.bookFileCount())
        assertEquals(0, storage.coverCount())
        root.deleteRecursively()
    }

    @Test
    fun import_insertFailure_afterConcurrentImport_reportsDuplicate() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource().apply {
            insertFails = true
            // 模拟"另一个协程刚抢先落库"：插入冲突，但按 hash 已经能查到书。
            racedBook = book(
                id = BookId.random(),
                contentHash = ContentHash(shaOf(CONTENT_A)),
                title = "A Field Guide",
            )
        }
        val importer = importerWith(storage, local, inspector = okInspector())

        val result = importer.import(source("book-a.epub", CONTENT_A))

        assertTrue("并发抢先落库应识别为重复而不是失败", result is ImportResult.Duplicate)
        assertEquals("重复时也必须删掉自己的临时副本", 0, storage.bookFileCount())
        root.deleteRecursively()
    }

    @Test
    fun delete_removesRowFileAndCover_andReportsEventCount() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource()
        val importer = importerWith(storage, local, inspector = okInspector())
        val book = assertImported(importer.import(source("book-a.epub", CONTENT_A)))
        local.eventsPerBook[book.id] = 7
        // 封面由导入流程自己写（okInspector 带了一张），不手工再写一个——
        // 手工写出来的文件 book.coverPath 不认得，断言必然失败，那是假失败。
        assertEquals("导入时应写出封面", 1, storage.coverCount())

        val result = importer.delete(book.id, deleteLearningData = true)

        assertEquals(7, result.deletedEvents)
        assertTrue("文件应被删除", result.fileRemoved)
        assertEquals(0, local.bookCount())
        assertEquals(0, storage.bookFileCount())
        assertEquals(0, storage.coverCount())
        // MVP 没有熟悉度投影，这里不能拿"受影响词数"冒充重建过。
        assertEquals(0, result.rebuiltWordStates)
        root.deleteRecursively()
    }

    @Test
    fun delete_keepHistory_detachesEventsInsteadOfCascading() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource()
        val importer = importerWith(storage, local, inspector = okInspector())
        val book = assertImported(importer.import(source("book-a.epub", CONTENT_A)))
        local.eventsPerBook[book.id] = 5

        val result = importer.delete(book.id, deleteLearningData = false)

        // 保留历史：走解绑而不是级联，所以 deletedEvents 报 0。
        assertEquals(1, local.detachCalls.size)
        assertEquals(book.id, local.detachCalls.single())
        assertEquals(0, result.deletedEvents)
        assertEquals(0, local.bookCount())
        root.deleteRecursively()
    }

    @Test
    fun delete_unknownBook_reportsNoOrphanWork() = runTest {
        val root = newRoot()
        val storage = FakeStorage(root)
        val local = FakeLocalSource()
        val importer = importerWith(storage, local, inspector = okInspector())

        val result = importer.delete(BookId.random(), deleteLearningData = true)

        assertEquals(0, result.deletedEvents)
        assertTrue(result.fileRemoved)
        root.deleteRecursively()
    }

    // ---------------------------------------------------------------- 装配与假实现

    private fun importerWith(
        storage: BookFileStorage,
        local: BookLocalSource,
        inspector: PublicationInspector = okInspector(),
        opener: ImportSourceOpener = byteArrayOpener(),
    ): BookImporter = BookImporter(
        sourceOpener = opener,
        storage = storage,
        inspector = inspector,
        books = local,
        clock = clock,
    )

    private fun source(name: String, content: String) = ImportSource(
        reference = "content://fake/$name",
        displayName = name,
        sizeBytes = content.toByteArray().size.toLong(),
    )

    private fun byteArrayOpener(): ImportSourceOpener = ImportSourceOpener { src ->
        // 内容取自 displayName 的映射表，保证"同内容不同名"也能造出相同字节流。
        contentOf(src.displayName).byteInputStream()
    }

    private fun contentOf(displayName: String): String = when {
        displayName.startsWith("renamed") -> CONTENT_A
        displayName.startsWith("book-a") -> CONTENT_A
        displayName.startsWith("broken") -> CONTENT_BROKEN
        displayName.startsWith("fixed") -> CONTENT_FIXED
        displayName.startsWith("protected") -> CONTENT_DRM
        else -> CONTENT_A
    }

    private fun okInspector(): PublicationInspector = object : PublicationInspector {
        override suspend fun inspect(file: File): InspectionOutcome = InspectionOutcome.Ok(
            PublicationInspection(
                title = "A Field Guide",
                authors = listOf("Jane Doe", " "),
                language = "en",
                layout = LayoutType.REFLOWABLE,
                drm = DrmStatus.NONE,
                chapters = listOf(
                    ChapterDraft(0, "OEBPS/ch1.xhtml", "Chapter 1", "application/xhtml+xml"),
                    ChapterDraft(1, "OEBPS/ch2.xhtml", "Chapter 2", "application/xhtml+xml"),
                ),
                cover = CoverDraft(byteArrayOf(9, 9), "jpg"),
            ),
        )
    }

    private fun fixedLayoutInspector(): PublicationInspector = object : PublicationInspector {
        override suspend fun inspect(file: File): InspectionOutcome = InspectionOutcome.Ok(
            PublicationInspection(
                title = "Fixed Book",
                authors = emptyList(),
                language = "en",
                layout = LayoutType.FIXED,
                drm = DrmStatus.NONE,
                chapters = listOf(ChapterDraft(0, "OEBPS/p1.xhtml", null, "application/xhtml+xml")),
            ),
        )
    }

    private fun drmInspector(): PublicationInspector = object : PublicationInspector {
        override suspend fun inspect(file: File): InspectionOutcome = InspectionOutcome.Ok(
            PublicationInspection(
                title = "Protected",
                authors = emptyList(),
                language = "en",
                layout = LayoutType.REFLOWABLE,
                drm = DrmStatus.DETECTED,
                chapters = listOf(ChapterDraft(0, "OEBPS/ch1.xhtml", null, "application/xhtml+xml")),
            ),
        )
    }

    private fun failingInspector(code: ImportErrorCode, message: String): PublicationInspector =
        object : PublicationInspector {
            override suspend fun inspect(file: File): InspectionOutcome =
                InspectionOutcome.Failed(com.irm.domain.model.ImportRejection(code, message))
        }

    /** 真文件系统上的假存储：要断言"文件到底在不在"，就不能把文件也假掉。 */
    private class FakeStorage(private val root: File) : BookFileStorage {
        var promoteFails = false

        override fun createTempBookFile(): File = File(root, ".import-${UUID.randomUUID()}.tmp")

        override fun writeFrom(target: File, source: InputStream) {
            source.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        }

        override fun promote(temp: File, bookId: BookId): File {
            if (promoteFails) throw IOException("磁盘已满")
            val target = bookFile(bookId)
            if (!temp.renameTo(target)) throw IOException("rename 失败")
            return target
        }

        override fun bookFile(bookId: BookId): File = File(root, "${bookId.value}.epub")

        override fun deleteTemp(temp: File) {
            temp.delete()
        }

        override fun deleteBookFile(bookId: BookId): Boolean = bookFile(bookId).delete()

        override fun writeCover(bookId: BookId, cover: CoverDraft): String? {
            val target = File(root, "${bookId.value}.${cover.extension}")
            target.writeBytes(cover.bytes)
            return target.absolutePath
        }

        override fun deleteCover(coverPath: String?) {
            coverPath?.let { File(it).delete() }
        }

        fun tempCount(): Int = root.listFiles().orEmpty().count { it.name.startsWith(".import-") }
        fun bookFileCount(): Int = root.listFiles().orEmpty().count { it.name.endsWith(".epub") }
        fun coverCount(): Int = root.listFiles().orEmpty().count { it.name.endsWith(".jpg") || it.name.endsWith(".png") }
    }

    private class FakeLocalSource : BookLocalSource {
        private val books = LinkedHashMap<String, Book>()
        private val chapters = LinkedHashMap<String, MutableList<Chapter>>()
        val eventsPerBook = LinkedHashMap<BookId, Int>()
        val detachCalls = mutableListOf<BookId>()
        var insertFails = false
        var racedBook: Book? = null

        override suspend fun findByContentHash(hash: ContentHash): Book? =
            books.values.firstOrNull { it.contentHash == hash } ?: racedBook?.takeIf { it.contentHash == hash }

        override suspend fun findById(bookId: BookId): Book? = books[bookId.value]

        override suspend fun insertBookWithChapters(book: Book, chapters: List<Chapter>) {
            if (insertFails) throw IOException("UNIQUE constraint failed: books.content_hash")
            books[book.id.value] = book
            this.chapters[book.id.value] = chapters.toMutableList()
        }

        override suspend fun markLastOpened(bookId: BookId, at: IrmInstant) = Unit

        override suspend fun countEventsForBook(bookId: BookId): Int = eventsPerBook[bookId] ?: 0

        override suspend fun detachEventsFromBook(bookId: BookId): Int {
            detachCalls += bookId
            return eventsPerBook[bookId] ?: 0
        }

        override suspend fun deleteBook(bookId: BookId): Int {
            val removed = books.remove(bookId.value)
            chapters.remove(bookId.value)
            return if (removed == null) 0 else 1
        }

        override fun observeSummaries(): Flow<List<BookSummary>> = flowOf(emptyList())

        fun bookCount(): Int = books.size
        fun chaptersOf(bookId: BookId): List<Chapter> = chapters[bookId.value].orEmpty()
    }

    private fun assertImported(result: ImportResult): Book =
        (result as? ImportResult.Imported)?.book
            ?: throw AssertionError("应导入成功，实际是 $result")

    private fun book(id: BookId, contentHash: ContentHash, title: String): Book = Book(
        id = id,
        contentHash = contentHash,
        title = title,
        authors = emptyList(),
        language = LanguageCode.ENGLISH,
        sourceFileName = "book-a.epub",
        localUri = "file:///tmp/${id.value}.epub",
        layoutType = LayoutType.REFLOWABLE,
        drmStatus = DrmStatus.NONE,
        importStatus = com.irm.domain.model.ImportStatus.READY,
        createdAt = fixedNow,
        updatedAt = fixedNow,
    )

    private fun newRoot(): File = createTempDir("irm006-").apply { mkdirs() }

    private fun shaOf(content: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(content.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * 内容只是"字节流"的替身：假校验器不解析它，导入管线只关心字节是否相同
     * （hash 是否一致）。因此用普通字符串即可，不必造真的 zip 头。
     */
    private companion object {
        const val CONTENT_A = "epub-bytes-a"
        const val CONTENT_BROKEN = "epub-bytes-broken-opf"
        const val CONTENT_FIXED = "epub-bytes-fixed-layout"
        const val CONTENT_DRM = "epub-bytes-drm"
    }
}
