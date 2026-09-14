package com.irm.irm.data.publication

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.irm.domain.model.BookId
import com.irm.domain.model.Clock
import com.irm.domain.model.ImportErrorCode
import com.irm.domain.model.ImportResult
import com.irm.domain.model.ImportSource
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.OpenPublicationResult
import com.irm.domain.ports.PublicationRepository
import com.irm.irm.data.local.db.IrmDatabase
import com.irm.irm.reader.readium.importer.ReadiumPublicationInspector
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * IRM-006 语料导入矩阵（用 IRM-004 的固定 EPUB 语料）。
 *
 * 真机门禁之外的部分全部是真实现：真 Readium 校验、真 Room、真文件系统，
 * 只把"来源流"换成 assets（插桩测试里造不出 SAF content URI，
 * SAF 选择那一段只能真机手测，见派单书"未覆盖"）。
 *
 * 期望值对照 `test-fixtures/README.md` 的"预期行为"列。
 */
@RunWith(AndroidJUnit4::class)
class BookImportMatrixTest {

    private lateinit var context: Context
    private lateinit var database: IrmDatabase
    private lateinit var storage: BookFileStorage
    private lateinit var repository: PublicationRepository

    private val importedBooks = mutableListOf<BookId>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, IrmDatabase::class.java).build()
        storage = BookFileStorageImpl(context)
        val local = RoomBookLocalSource(database)
        val importer = BookImporter(
            sourceOpener = assetOpener(),
            storage = storage,
            inspector = ReadiumPublicationInspector(context),
            books = local,
            clock = Clock { IrmInstant(FIXED_NOW) },
        )
        repository = PublicationRepositoryImpl(importer, local, storage, Clock { IrmInstant(FIXED_NOW) })
    }

    @After
    fun tearDown() {
        runBlocking { importedBooks.forEach { repository.delete(it, deleteLearningData = true) } }
        database.close()
    }

    @Test
    fun validEpubs_importAsReadyAndCanBeOpened() = runBlocking {
        val valid = listOf("epub3-reflowable.epub", "epub2-reflowable.epub", "complex-markup.epub")
        val failures = mutableListOf<String>()

        valid.forEach { name ->
            val result = repository.importFrom(source(name))
            when (result) {
                is ImportResult.Imported -> {
                    importedBooks += result.book.id
                    if (database.chapterDao().countForBook(result.book.id.value) <= 0) {
                        failures += "$name: 章节数为 0"
                    }
                    if (!storage.bookFile(result.book.id).exists()) failures += "$name: 正式文件不存在"
                    val opened = repository.open(result.book.id)
                    if (opened !is OpenPublicationResult.Opened) {
                        failures += "$name: open() 失败 -> ${(opened as OpenPublicationResult.Failed).message}"
                    }
                }
                is ImportResult.Duplicate -> failures += "$name: 被误判为重复"
                is ImportResult.Rejected -> failures += "$name: 被拒绝 -> ${result.rejection.code} / ${result.rejection.message}"
            }
        }

        assertTrue("合法书应全部 READY：\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    @Test
    fun fixedLayout_isRejectedWithLayoutCode() = runBlocking {
        val result = repository.importFrom(source("fixed-layout.epub"))
        val rejection = (result as? ImportResult.Rejected)?.rejection
            ?: throw AssertionError("预分页书应被拒绝，实际是 $result")
        assertEquals(ImportErrorCode.LAYOUT_UNSUPPORTED, rejection.code)
    }

    @Test
    fun corruptedSamples_areRejectedWithSpecificCodes() = runBlocking {
        val expectations = listOf(
            "corrupt-mimetype-wrong.epub" to ImportErrorCode.CONTAINER,
            "corrupt-mimetype-not-first.epub" to ImportErrorCode.CONTAINER,
            "corrupt-missing-container.epub" to ImportErrorCode.CONTAINER,
            "corrupt-opf-broken.epub" to ImportErrorCode.PACKAGE,
            "corrupt-spine-missing.epub" to ImportErrorCode.RESOURCE,
        )
        val mismatches = mutableListOf<String>()

        expectations.forEach { (name, expected) ->
            val result = repository.importFrom(source(name))
            val actual = (result as? ImportResult.Rejected)?.rejection?.code
            if (actual != expected) {
                mismatches += "$name: 期望 $expected，实际 $actual（" +
                    "${(result as? ImportResult.Rejected)?.rejection?.message}）"
            } else if (database.bookDao().countAll() != 0) {
                mismatches += "$name: 被拒绝了却仍在库里留了行"
            }
        }

        assertTrue(
            "损坏样本的拒绝码应与语料说明一致：\n${mismatches.joinToString("\n")}",
            mismatches.isEmpty(),
        )
    }

    @Test
    fun duplicateImport_doesNotCreateSecondRowOrFile() = runBlocking {
        val first = repository.importFrom(source("epub3-reflowable.epub"))
        val firstBook = (first as? ImportResult.Imported)?.book
            ?: throw AssertionError("首次导入应成功，实际是 $first")
        importedBooks += firstBook.id

        val second = repository.importFrom(source("epub3-reflowable.epub"))
        val duplicate = second as? ImportResult.Duplicate
            ?: throw AssertionError("第二次导入应识别为重复，实际是 $second")
        assertEquals(firstBook.id, duplicate.existingBookId)

        assertEquals("重复导入不该产生第二行", 1, database.bookDao().countAll())
        assertTrue(storage.bookFile(firstBook.id).exists())
    }

    @Test
    fun delete_removesRowFileAndChapters() = runBlocking {
        val book = (repository.importFrom(source("epub3-reflowable.epub")) as ImportResult.Imported).book
        assertTrue(database.chapterDao().countForBook(book.id.value) > 0)

        val result = repository.delete(book.id, deleteLearningData = true)
        importedBooks.clear() // 已删除，@After 不再重复删

        assertTrue("文件应被删除", result.fileRemoved)
        assertEquals(null, database.bookDao().findById(book.id.value))
        assertEquals(0, database.chapterDao().countForBook(book.id.value))
        assertTrue(!storage.bookFile(book.id).exists())
    }

    // ------------------------------------------------------------------ 辅助

    private fun source(assetName: String) = ImportSource(
        reference = assetName,
        displayName = assetName,
    )

    /** 把"来源"换成 assets：插桩测试里没有 SAF content URI 可用。 */
    private fun assetOpener() = ImportSourceOpener { src -> context.assets.open(src.reference) }

    private companion object {
        const val FIXED_NOW = 1_700_000_000_000L
    }
}
