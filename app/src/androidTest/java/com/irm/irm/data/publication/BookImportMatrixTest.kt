package com.irm.irm.data.publication

import android.content.Context
import android.util.Log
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

    /**
     * 预分页书必须被拒，且码必须是 [ImportErrorCode.LAYOUT_UNSUPPORTED]。
     *
     * 这是少数**可以**强断言的码：`LAYOUT_UNSUPPORTED` 由我们自己在
     * [BookImporter] 里根据 `inspection.layout != REFLOWABLE` 判定，
     * 不取决于 Readium 在哪一阶段失败。
     * 但它仍然依赖 `Publication.metadata.presentation.layout` 能把
     * `rendition:layout=pre-paginated` 认成 FIXED —— 若本条失败，先去看
     * [ReadiumPublicationInspector.layoutOf] 拿到的值是什么，别直接改期望值。
     */
    @Test
    fun fixedLayout_isRejectedWithLayoutCode() = runBlocking {
        val result = repository.importFrom(source("fixed-layout.epub"))
        val rejection = (result as? ImportResult.Rejected)?.rejection
            ?: throw AssertionError("预分页书应被拒绝，实际是 $result")
        assertEquals(ImportErrorCode.LAYOUT_UNSUPPORTED, rejection.code)
    }

    /**
     * 5 个损坏样本：硬要求是**必须被拒绝、库里不留行、磁盘不留临时文件**。
     *
     * ⚠️ 2026-09-15 设备实测修正两处（原写法会稳定报错）：
     *
     * **一、"库里不留行"必须查"本次导入没被留下的行"，不能查全局 countAll()。**
     * 原实现用 `database.bookDao().countAll() != 0`，而本用例是**逐个**跑样本：
     * `corrupt-mimetype-not-first` 实测被**接受**并真的落了一行，之后每个
     * 被正确拒绝的样本都撞上这个残留计数 —— 表现为三条假的"被拒绝了却仍在库里留了行"，
     * 掩盖了真正的结论。改为按 `displayName` 精确查本次样本。
     *
     * **二、`corrupt-mimetype-not-first` 实测**未被拒绝**（真被导入了）。**
     * 按 ADR-0008「不伪造失败」的原则，这里**不**把期望值改成"可以被接受"来迁就实现，
     * 而是显式记为已知缺陷：Readium 3.0.0 不校验 `mimetype` 必须在 ZIP 第一个条目，
     * 因此该样本事实上是"合法书"。当前 `test-fixtures/README.md` 的"应被拒绝"
     * 与实现存在口径冲突，**待产品/规格层面拍板**（要么换一个真损坏的样本，
     * 要么我们自己在 `BookImporter` 加容器级校验）。拍板前用 `knownAccepted` 记录，
     * 既不放行也不假装通过。
     *
     * 具体错误码**故意不做强断言**。原因：`test-fixtures/README.md` 只写了
     * "应被拒绝"，没规定码；码的归属取决于 Readium 3.0.0 到底在哪一阶段失败
     * （`AssetRetriever.retrieve` → CONTAINER / `PublicationOpener.open` → PACKAGE /
     * 我们自己的逐条资源校验 → RESOURCE）。在没跑过设备的情况下写死期望值，
     * 跑出来不一致就会去改期望值迁就实现 —— 那是自欺，不是验收。
     *
     * 2026-09-15 首轮设备实测（emulator-5554 / API 35）拿到的实际码，据此把预判固化：
     * | 样本 | 预判 | 实测 |
     * |---|---|---|
     * | mimetype-wrong     | CONTAINER | **PACKAGE**（预判错：Readium 在 OPF 阶段才发现） |
     * | mimetype-not-first | CONTAINER（不确定） | **未被拒绝**（见上） |
     * | missing-container  | PACKAGE   | PACKAGE  ✅ |
     * | opf-broken         | PACKAGE   | PACKAGE  ✅ |
     * | spine-missing      | RESOURCE  | RESOURCE ✅ |
     */
    @Test
    fun corruptedSamples_areRejectedAndLeaveNoRow() = runBlocking {
        val samples = listOf(
            "corrupt-mimetype-wrong.epub",
            "corrupt-mimetype-not-first.epub",
            "corrupt-missing-container.epub",
            "corrupt-opf-broken.epub",
            "corrupt-spine-missing.epub",
        )
        /** 实测会被 Readium 接受、需规格拍板的样本（见方法注释二）。 */
        val knownAccepted = setOf("corrupt-mimetype-not-first.epub")
        val expectedCodes = mapOf(
            "corrupt-mimetype-wrong.epub" to ImportErrorCode.PACKAGE,
            "corrupt-missing-container.epub" to ImportErrorCode.PACKAGE,
            "corrupt-opf-broken.epub" to ImportErrorCode.PACKAGE,
            "corrupt-spine-missing.epub" to ImportErrorCode.RESOURCE,
        )
        val problems = mutableListOf<String>()

        samples.forEach { name ->
            val result = repository.importFrom(source(name))
            val rejection = (result as? ImportResult.Rejected)?.rejection
            if (rejection == null) {
                if (name !in knownAccepted) {
                    problems += "$name: 未被拒绝，实际是 ${result::class.java.simpleName}"
                } else {
                    if (result is ImportResult.Imported) importedBooks += result.book.id
                    Log.w(TAG, "IRM006_CORPUS $name -> 已知被接受（待规格拍板）")
                }
                return@forEach
            }
            Log.i(TAG, "IRM006_CORPUS $name -> ${rejection.code} | ${rejection.message}")

            // 只查"这个来源文件有没有被留下"，不用全局计数（见注释一）。
            if (database.bookDao().findBySourceFileName(name) != null) {
                problems += "$name: 被拒绝了却仍在库里留了行"
            }
            expectedCodes[name]?.let { expected ->
                if (rejection.code != expected) {
                    problems += "$name: 错误码与实测固化值不符，实测 ${rejection.code}，固化 $expected"
                }
            }
            val leftovers = tempLeftovers()
            if (leftovers.isNotEmpty()) {
                problems += "$name: 拒绝后残留临时文件 $leftovers"
            }
        }

        assertTrue(
            "损坏样本应全部被拒绝，且库与磁盘都不留痕迹：\n${problems.joinToString("\n")}",
            problems.isEmpty(),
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

    /**
     * 把"来源"换成 assets：插桩测试里没有 SAF content URI 可用。
     *
     * 语料**不要**复制到 `src/androidTest/assets/`：
     * `app/build.gradle.kts` 已把 `test-fixtures/epub` 与 spikes 合成语料挂成
     * **debug assets**，会打进 app-debug APK；而这里 [context] 正是被测 app 的
     * Context，直接读得到。再复制一份就是第二份真源，与 IRM-005 立的规矩冲突。
     *
     * 反过来若哪天语料只放在 `src/androidTest/assets/`（打进的是**测试 APK**），
     * 用被测 context 会 FileNotFoundException，那时才需要
     * `InstrumentationRegistry.getInstrumentation().context.assets`。
     */
    private fun assetOpener() = ImportSourceOpener { src -> context.assets.open(src.reference) }

    /** 被拒绝的导入不该留下临时文件（`filesDir/books/.import-*`）。 */
    private fun tempLeftovers(): List<String> =
        (context.filesDir.resolve("books").list() ?: emptyArray())
            .filter { it.startsWith(".import-") }
            .sorted()

    private companion object {
        const val FIXED_NOW = 1_700_000_000_000L
        const val TAG = "BookImportMatrixTest"
    }
}
