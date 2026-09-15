package com.irm.irm.data.chapter

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.irm.domain.model.Book
import com.irm.domain.model.BookId
import com.irm.domain.model.Chapter
import com.irm.domain.model.ChapterId
import com.irm.domain.model.ContentHash
import com.irm.domain.model.DrmStatus
import com.irm.domain.model.ImportStatus
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.LayoutType
import com.irm.domain.model.ResourceHref
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

/**
 * IRM-009 的 **Readium 读取路径**验收（插桩测试）。
 *
 * JVM 侧已用 Fake reader 证明编排语义（[ChapterTextExtractorTest] / [ChapterExtractionCorpusTest]），
 * 但"Readium 真的能按 href 取到 spine 资源字节"这件事只有真设备/模拟器能证明——
 * 本用例就是补这一格，否则 `ReadiumChapterResourceReader` 可能编译得过、跑起来却恒返回 null。
 *
 * 用真语料（`test-fixtures/epub` 已挂成 debug assets）：真 Readium 打开 + 真字节抽取，
 * 只把"书从哪来"换成 assets 复制。
 */
@RunWith(AndroidJUnit4::class)
class ReadiumChapterExtractionTest {

    @Test
    fun 真_Readium_能按_href_取到章节字节并抽出文本() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val file = copyAssetToFiles(context, "epub3-reflowable.epub")

        val publication = runBlocking { openPublication(context, file) }
        try {
            val extractor = DefaultChapterTextExtractor(ReadiumChapterResourceReader(publication))
            val chapter = Chapter(
                id = ChapterId.parseOrNull("00000000-0000-0000-0000-000000000001")!!,
                bookId = BOOK_ID,
                spineIndex = 0,
                resourceHref = ResourceHref("OEBPS/chapter1.xhtml"),
                mediaType = "application/xhtml+xml",
            )

            val outcome = runBlocking { extractor.extract(chapter, book()) }

            assertEquals("Readium 必须取到资源字节：${outcome.diagnostics}", ChapterExtractionStatus.OK, outcome.status)
            val blocks = requireNotNull(outcome.chapterText).blocks
            assertEquals(3, blocks.size)
            assertEquals("The Lighthouse on Driftwood Point", blocks[0].text)
            assertTrue(
                blocks[1].text.startsWith("The keeper climbed the narrow stair before the sun."),
            )
        } finally {
            runCatching { publication.close() }
            file.delete()
        }
    }

    @Test
    fun 取不到的_href_返回_FAILED_MISSING_RESOURCE_而不是崩溃() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val file = copyAssetToFiles(context, "epub3-reflowable.epub")
        val publication = runBlocking { openPublication(context, file) }
        try {
            val extractor = DefaultChapterTextExtractor(ReadiumChapterResourceReader(publication))
            val chapter = Chapter(
                id = ChapterId.parseOrNull("00000000-0000-0000-0000-000000000002")!!,
                bookId = BOOK_ID,
                spineIndex = 0,
                resourceHref = ResourceHref("OEBPS/does-not-exist.xhtml"),
                mediaType = "application/xhtml+xml",
            )

            val outcome = runBlocking { extractor.extract(chapter, book()) }

            assertEquals(ChapterExtractionStatus.FAILED_MISSING_RESOURCE, outcome.status)
        } finally {
            runCatching { publication.close() }
            file.delete()
        }
    }

    // ---- 辅助 ----

    private fun copyAssetToFiles(context: Context, assetName: String): File {
        val target = File(context.filesDir, assetName)
        context.assets.open(assetName).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    /**
     * 与 ReadiumPublicationInspector 同一套 3.0.0 现行入口（`Streamer` / `FileAsset` 已 ERROR 级废弃）。
     * `retrieve` / `open` 都是 suspend，因此本函数也是 suspend。
     */
    private suspend fun openPublication(context: Context, file: File): Publication {
        val httpClient = DefaultHttpClient()
        val assetRetriever = AssetRetriever(context.contentResolver, httpClient)
        val asset = assetRetriever.retrieve(file).getOrNull()
            ?: error("测试语料无法被 Readium 识别：${file.name}")
        val parser = DefaultPublicationParser(context, httpClient, assetRetriever, null)
        return PublicationOpener(parser).open(asset, null, false).getOrNull()
            ?: error("Readium 打不开测试语料：${file.name}")
    }

    private fun book(): Book = Book(
        id = BOOK_ID,
        contentHash = ContentHash("c".repeat(64)),
        title = "Corpus",
        authors = emptyList(),
        language = LanguageCode.ENGLISH,
        sourceFileName = "epub3-reflowable.epub",
        localUri = "file:///epub3-reflowable.epub",
        layoutType = LayoutType.REFLOWABLE,
        drmStatus = DrmStatus.NONE,
        importStatus = ImportStatus.READY,
        createdAt = IrmInstant(0L),
        updatedAt = IrmInstant(0L),
    )

    private companion object {
        val BOOK_ID = BookId.parseOrNull("00000000-0000-0000-0000-000000000000")!!
    }
}
