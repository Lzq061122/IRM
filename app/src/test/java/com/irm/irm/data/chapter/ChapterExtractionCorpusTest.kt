package com.irm.irm.data.chapter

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
import com.irm.textprocessing.extraction.anchorAt
import com.irm.textprocessing.extraction.resolveAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

/**
 * IRM-009 真实语料抽取验收（纯 JVM，不经 Readium）。
 *
 * 语料是 IRM-004 的自制固定语料（`test-fixtures/epub`），字节直接从 epub 包里读，
 * 因此验证的是**生产同一条抽取链路**（字节 → 解码 → [com.irm.textprocessing.extraction.XhtmlChapterExtractor]），
 * 只有"取字节"这一步被 Fake 顶替。
 *
 * 预期均为**人工核对**过语料原文后手写，不是从实现输出抄回来的。
 */
class ChapterExtractionCorpusTest {

    @Test
    fun `epub3 首章-块文本与人工预期一致`() {
        val outcome = extractChapter("epub3-reflowable.epub", "OEBPS/chapter1.xhtml")

        assertEquals(ChapterExtractionStatus.OK, outcome.status)
        val blocks = requireNotNull(outcome.chapterText).blocks
        assertEquals(3, blocks.size)
        assertEquals("The Lighthouse on Driftwood Point", blocks[0].text)
        assertEquals(
            "The keeper climbed the narrow stair before the sun. A cold wind carried salt across the rocks, and the lamp above him turned slow circles in the dark.",
            blocks[1].text,
        )
        assertEquals(
            "He noted each passing ship in a thick book. Some nights were quiet; some brought storms that shook the glass and left the shore in foam.",
            blocks[2].text,
        )
    }

    @Test
    fun `epub2 首章-带外部 DTD 的 XHTML 也能抽取`() {
        val outcome = extractChapter("epub2-reflowable.epub", "OEBPS/chapter1.xhtml")

        assertEquals(ChapterExtractionStatus.OK, outcome.status)
        val blocks = requireNotNull(outcome.chapterText).blocks
        assertEquals(3, blocks.size)
        assertEquals("Notes on Common Birds", blocks[0].text)
        assertTrue(
            blocks[1].text.startsWith("The robin returns when the frost leaves the ground."),
        )
    }

    @Test
    fun `complex-markup-内联标签合并-脚注 aside 单列一块`() {
        val outcome = extractChapter("complex-markup.epub", "OEBPS/chapter1.xhtml")

        assertEquals(ChapterExtractionStatus.OK, outcome.status)
        val blocks = requireNotNull(outcome.chapterText).blocks
        assertEquals(4, blocks.size)
        // <em>/<strong>/<span> 全部内联，合并进所属段落，不另起块。
        assertEquals("The quick fox jumped over the lazy dog asleep by the wall.", blocks[1].text)
        assertEquals("She whispered a quiet note no one heard.", blocks[2].text)
        assertEquals(com.irm.domain.model.BlockKind.FOOTNOTE, blocks[3].kind)
        assertEquals(
            "Footnote: the note points back to the marked word in the text.",
            blocks[3].text,
        )
    }

    @Test
    fun `块间空隙不是词-相邻块不会被拼成一个词`() {
        val chapterText = requireNotNull(
            extractChapter("epub3-reflowable.epub", "OEBPS/chapter1.xhtml").chapterText,
        )

        // 块间 +1 空隙（ADR-0009）：按偏移落位后，块与块之间必然隔一个空格。
        val maxEnd = chapterText.blocks.maxOf { it.endOffset.value }
        val buffer = CharArray(maxEnd) { ' ' }
        chapterText.blocks.forEach { block ->
            block.text.forEachIndexed { i, c -> buffer[block.startOffset.value + i] = c }
        }
        val plain = String(buffer)
        assertTrue("块间必须留空隙，否则会拼出 PointThe 这类假词", !plain.contains("PointThe"))
        assertTrue(plain.contains("Point The"))
    }

    @Test
    fun `锚点往返-块内偏移可回到同一字符`() {
        val chapterText = requireNotNull(
            extractChapter("complex-markup.epub", "OEBPS/chapter1.xhtml").chapterText,
        )

        chapterText.blocks.forEachIndexed { index, block ->
            val anchor = chapterText.anchorAt(block.startOffset.value)
            assertNotNull("块 $index 的起始偏移必须能定位到锚点", anchor)
            assertEquals(index, anchor!!.blockIndex)
            assertEquals(block.startOffset, chapterText.resolveAnchor(anchor))
        }

        // 落在块间空隙上不允许定位（跨块级是硬词边界，IRM-005 的 greenhouse 假词就出在这）。
        val gap = chapterText.blocks[0].endOffset.value
        assertNull(chapterText.anchorAt(gap))
    }

    // ---- 辅助 ----

    private fun extractChapter(epubName: String, entry: String): ChapterExtractionOutcome {
        val href = entry
        val bytes = readEntry(corpusFile(epubName), entry)
        val extractor = DefaultChapterTextExtractor(
            object : ChapterResourceReader {
                override suspend fun read(spineIndex: Int, resourceHref: String): ByteArray? =
                    bytes.takeIf { resourceHref == href }
            },
        )
        val chapter = Chapter(
            id = ChapterId.parseOrNull("00000000-0000-0000-0000-000000000001")!!,
            bookId = BookId.parseOrNull("00000000-0000-0000-0000-000000000000")!!,
            spineIndex = 0,
            resourceHref = ResourceHref(href),
            mediaType = "application/xhtml+xml",
        )
        return kotlinx.coroutines.runBlocking { extractor.extract(chapter, book()) }
    }

    private fun book(): Book = Book(
        id = BookId.parseOrNull("00000000-0000-0000-0000-000000000000")!!,
        contentHash = ContentHash("b".repeat(64)),
        title = "Corpus",
        authors = emptyList(),
        language = LanguageCode.ENGLISH,
        sourceFileName = "corpus.epub",
        localUri = "file:///corpus.epub",
        layoutType = LayoutType.REFLOWABLE,
        drmStatus = DrmStatus.NONE,
        importStatus = ImportStatus.READY,
        createdAt = IrmInstant(0L),
        updatedAt = IrmInstant(0L),
    )

    /** JVM 单测的工作目录是 `app/`，向上找 `test-fixtures/epub`。 */
    private fun corpusFile(name: String): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(5) {
            val candidate = File(dir, "test-fixtures/epub/$name")
            if (candidate.isFile) return candidate
            dir = dir.parentFile
                ?: error("找不到语料目录 test-fixtures/epub（user.dir=" + (System.getProperty("user.dir") ?: "") + "）")
        }
        error("找不到语料 $name")
    }

    private fun readEntry(epub: File, entry: String): ByteArray = ZipFile(epub).use { zip ->
        val zipEntry = zip.getEntry(entry)
            ?: error("语料 ${epub.name} 缺少条目 $entry")
        zip.getInputStream(zipEntry).use { it.readBytes() }
    }
}
