package com.irm.irm.data.chapter

import com.irm.domain.model.Book
import com.irm.domain.model.BookId
import com.irm.domain.model.Chapter
import com.irm.domain.model.ChapterId
import com.irm.domain.model.DrmStatus
import com.irm.domain.model.ImportStatus
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.LayoutType
import com.irm.domain.model.ContentHash
import com.irm.domain.model.ResourceHref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

/**
 * IRM-009 `data/chapter` 适配层的编排自测（纯 JVM，无 Readium）。
 *
 * 覆盖的是**最容易自欺**的那几件事：资源缺失/损坏/非文本条目是否给出可解释状态、
 * 同一输入是否幂等、编码声明是否会被正确尊重。
 */
class ChapterTextExtractorTest {

    // ---- 用例 ----

    @Test
    fun `正常 XHTML-块文本与偏移与人工预期一致`() {
        val xhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <body>
            <h1>Chapter One</h1>
            <p>The keeper climbed the narrow stair.</p>
            </body>
            </html>
        """.trimIndent()
        val out = extract(xhtml)

        assertEquals(ChapterExtractionStatus.OK, out.status)
        val blocks = requireNotNull(out.chapterText).blocks
        assertEquals(2, blocks.size)
        assertEquals("Chapter One", blocks[0].text)
        assertEquals(com.irm.domain.model.BlockKind.HEADING, blocks[0].kind)
        assertEquals("The keeper climbed the narrow stair.", blocks[1].text)
        // 块间 +1 分隔符空隙（ADR-0009）：第二块起点 = 第一块长度 + 1
        assertEquals(blocks[0].endOffset.value + 1, blocks[1].startOffset.value)
        assertTrue(out.isUsable)
    }

    @Test
    fun `同一输入两次抽取结果完全相同-幂等`() {
        val xhtml = "<html><body><p>Same input, same output.</p></body></html>"
        val bytes = xhtml.toByteArray(StandardCharsets.UTF_8)
        val extractor = DefaultChapterTextExtractor(FakeReader(mapOf("c.xhtml" to bytes)))
        val chapter = mkChapter()

        val first = runBlocking { extractor.extract(chapter, mkBook()) }
        val second = runBlocking { extractor.extract(chapter, mkBook()) }

        assertEquals(first.status, second.status)
        assertEquals(first.chapterText, second.chapterText)
        assertEquals(first.diagnostics, second.diagnostics)
    }

    @Test
    fun `损坏 XHTML 走降级且仍产出可用文本`() {
        val out = extract("<html><body><p>unclosed paragraph<div>broken")

        assertEquals(ChapterExtractionStatus.DEGRADED, out.status)
        assertTrue("降级路径也必须给出可用文本，否则整章静默消失", out.isUsable)
    }

    @Test
    fun `非 XHTML 资源跳过且不读取字节`() {
        var reads = 0
        val extractor = DefaultChapterTextExtractor(
            FakeReader(mapOf("cover.png" to ByteArray(1))) { reads++ },
        )
        val chapter = mkChapter(href = "cover.png", mediaType = "image/png")

        val out = runBlocking { extractor.extract(chapter, mkBook()) }

        assertEquals(ChapterExtractionStatus.SKIPPED_NOT_XHTML, out.status)
        assertNull(out.chapterText)
        assertEquals(0, reads)
        assertEquals("NOT_XHTML", out.diagnostics.single().code)
    }

    @Test
    fun `资源缺失返回可解释状态而不是空文本`() {
        val extractor = DefaultChapterTextExtractor(FakeReader(emptyMap()))
        val out = runBlocking { extractor.extract(mkChapter(), mkBook()) }

        assertEquals(ChapterExtractionStatus.FAILED_MISSING_RESOURCE, out.status)
        assertNull(out.chapterText)
        assertEquals("RESOURCE_MISSING", out.diagnostics.single().code)
        assertEquals("c.xhtml", out.diagnostics.single().context)
    }

    @Test
    fun `读取抛异常时降级为 FAILED_UNREADABLE-诊断只记异常类型`() {
        val extractor = DefaultChapterTextExtractor(
            object : ChapterResourceReader {
                override suspend fun read(spineIndex: Int, resourceHref: String): ByteArray? =
                    throw IllegalStateException("secret body text should not leak")
            },
        )
        val out = runBlocking { extractor.extract(mkChapter(), mkBook()) }

        assertEquals(ChapterExtractionStatus.FAILED_UNREADABLE, out.status)
        assertNull(out.chapterText)
        val diagnostic = out.diagnostics.single()
        assertEquals("RESOURCE_UNREADABLE", diagnostic.code)
        assertTrue(diagnostic.message.contains("IllegalStateException"))
        assertTrue("诊断不得带走异常 message", !diagnostic.message.contains("secret body text"))
    }

    @Test
    fun `无 BOM 的 UTF-16 靠端序判定-不会解成乱码`() {
        val xhtml = "<?xml version=\"1.0\" encoding=\"UTF-16\"?><html><body><p>Hello keeper.</p></body></html>"
        val out = extract(xhtml, charset = StandardCharsets.UTF_16LE)

        assertEquals(ChapterExtractionStatus.OK, out.status)
        assertEquals("Hello keeper.", requireNotNull(out.chapterText).blocks.single().text)
    }

    @Test
    fun `extractAll 逐章产出且顺序与输入一致`() {
        val extractor = DefaultChapterTextExtractor(
            FakeReader(
                mapOf(
                    "c1.xhtml" to body("First chapter."),
                    "c2.xhtml" to body("Second chapter."),
                ),
            ),
        )
        val chapters = listOf(mkChapter(href = "c1.xhtml"), mkChapter(href = "c2.xhtml", index = 1))

        val outcomes = kotlinx.coroutines.runBlocking { extractor.extractAll(mkBook(), chapters) }

        assertEquals(2, outcomes.size)
        assertEquals(chapters[0].id, outcomes[0].chapterId)
        assertEquals(chapters[1].id, outcomes[1].chapterId)
        assertEquals("First chapter.", requireNotNull(outcomes[0].chapterText).blocks.single().text)
        assertEquals("Second chapter.", requireNotNull(outcomes[1].chapterText).blocks.single().text)
    }

    // ---- 辅助 ----

    private fun extract(xhtml: String, charset: java.nio.charset.Charset = StandardCharsets.UTF_8): ChapterExtractionOutcome {
        val bytes = xhtml.toByteArray(charset)
        val extractor = DefaultChapterTextExtractor(FakeReader(mapOf("c.xhtml" to bytes)))
        return runBlocking { extractor.extract(mkChapter(), mkBook()) }
    }

    private fun body(text: String): ByteArray =
        "<html><body><p>$text</p></body></html>".toByteArray(StandardCharsets.UTF_8)

    private fun runBlocking(block: suspend () -> ChapterExtractionOutcome): ChapterExtractionOutcome =
        kotlinx.coroutines.runBlocking { block() }

    private fun mkChapter(
        href: String = "c.xhtml",
        index: Int = 0,
        mediaType: String = "application/xhtml+xml",
    ): Chapter = Chapter(
        id = CHAPTER_ID,
        bookId = BOOK_ID,
        spineIndex = index,
        resourceHref = ResourceHref(href),
        mediaType = mediaType,
    )

    private fun mkBook(): Book = Book(
        id = BOOK_ID,
        contentHash = ContentHash("a".repeat(64)),
        title = "Test Book",
        authors = emptyList(),
        language = LanguageCode.ENGLISH,
        sourceFileName = "test.epub",
        localUri = "file:///test.epub",
        layoutType = LayoutType.REFLOWABLE,
        drmStatus = DrmStatus.NONE,
        importStatus = ImportStatus.READY,
        createdAt = IrmInstant(0L),
        updatedAt = IrmInstant(0L),
    )

    private class FakeReader(
        private val resources: Map<String, ByteArray>,
        private val onRead: () -> Unit = {},
    ) : ChapterResourceReader {
        override suspend fun read(spineIndex: Int, resourceHref: String): ByteArray? {
            onRead()
            return resources[resourceHref]
        }
    }

    private companion object {
        val BOOK_ID = BookId.parseOrNull("00000000-0000-0000-0000-000000000000")!!
        val CHAPTER_ID = ChapterId.parseOrNull("00000000-0000-0000-0000-000000000001")!!
    }
}
