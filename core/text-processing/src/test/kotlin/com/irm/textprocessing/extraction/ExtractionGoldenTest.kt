package com.irm.textprocessing.extraction

import com.irm.domain.model.BlockKind
import com.irm.domain.model.ChapterText
import com.irm.textprocessing.mkExtractionInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IRM-009 抽取 golden 自测。
 *
 * 预期均为**人工手算**（非来自实现自有资源表，符合验收红线）：
 * 块文本、块类型、块起始偏移均按 XhtmlChapterExtractor 的块间 +1 空隙规则推算。
 */
class ExtractionGoldenTest {

    /** 把章节纯文本按块偏移落位到空格缓冲（与 DefaultTextProcessor 同构），用于验证跨块不拼接。 */
    private fun chapterPlainText(ct: ChapterText): String {
        if (ct.blocks.isEmpty()) return ""
        val maxEnd = ct.blocks.maxOf { it.startOffset.value + it.text.length }
        val arr = CharArray(maxEnd) { ' ' }
        for (b in ct.blocks) {
            b.text.forEachIndexed { i, c -> arr[b.startOffset.value + i] = c }
        }
        return String(arr)
    }

    @Test
    fun `golden-多块-标题-加粗-偏移与人工预期一致`() {
        val xhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head><title>Ch1</title></head>
            <body>
            <p>Hello world. This is a test.</p>
            <h1>Section One</h1>
            <p>Another paragraph with <b>bold</b> words.</p>
            </body>
            </html>
        """.trimIndent()
        val res = XhtmlChapterExtractor.extract(mkExtractionInput(xhtml))
        assertEquals(ExtractionStatus.OK, res.status)
        assertEquals(3, res.chapterText.blocks.size)

        val b0 = res.chapterText.blocks[0]
        assertEquals("Hello world. This is a test.", b0.text)
        assertEquals(BlockKind.PARAGRAPH, b0.kind)
        assertEquals(0, b0.startOffset.value)

        val b1 = res.chapterText.blocks[1]
        assertEquals("Section One", b1.text)
        assertEquals(BlockKind.HEADING, b1.kind)
        assertEquals(29, b1.startOffset.value) // 0 + 28("Hello...") + 1 空隙

        val b2 = res.chapterText.blocks[2]
        assertEquals("Another paragraph with bold words.", b2.text)
        assertEquals(BlockKind.PARAGRAPH, b2.kind)
        assertEquals(41, b2.startOffset.value) // 29 + 11("Section One") + 1 空隙

        // 块间 +1 空隙断言（硬词边界的结构保证）
        assertEquals(b0.startOffset.value + b0.text.length + 1, b1.startOffset.value)
        assertEquals(b1.startOffset.value + b1.text.length + 1, b2.startOffset.value)

        // 重建纯文本：块间为单个空格
        assertEquals(
            "Hello world. This is a test. Section One Another paragraph with bold words.",
            chapterPlainText(res.chapterText),
        )
    }

    @Test
    fun `golden-body直接内联文本与块级混排`() {
        val xhtml = """
            <body>
            Some intro text.
            <p>A paragraph.</p>
            </body>
        """.trimIndent()
        val res = XhtmlChapterExtractor.extract(mkExtractionInput(xhtml))
        assertEquals(ExtractionStatus.OK, res.status)
        assertEquals(2, res.chapterText.blocks.size)
        assertEquals("Some intro text.", res.chapterText.blocks[0].text)
        assertEquals(BlockKind.PARAGRAPH, res.chapterText.blocks[0].kind)
        assertEquals(0, res.chapterText.blocks[0].startOffset.value)
        assertEquals("A paragraph.", res.chapterText.blocks[1].text)
        assertEquals(17, res.chapterText.blocks[1].startOffset.value)
    }

    @Test
    fun `golden-列表与引用类型识别`() {
        val xhtml = """
            <body>
            <ul><li>first</li><li>second</li></ul>
            <blockquote>A quoted line.</blockquote>
            </body>
        """.trimIndent()
        val res = XhtmlChapterExtractor.extract(mkExtractionInput(xhtml))
        assertEquals(ExtractionStatus.OK, res.status)
        // ul 自身无直接内联文本（仅 li 子节点），不单独成块；两个 li + 一个 blockquote
        assertEquals(3, res.chapterText.blocks.size)
        assertEquals(BlockKind.LIST_ITEM, res.chapterText.blocks[0].kind)
        assertEquals("first", res.chapterText.blocks[0].text)
        assertEquals(BlockKind.LIST_ITEM, res.chapterText.blocks[1].kind)
        assertEquals("second", res.chapterText.blocks[1].text)
        assertEquals(BlockKind.QUOTE, res.chapterText.blocks[2].kind)
        assertEquals("A quoted line.", res.chapterText.blocks[2].text)
    }

    @Test
    fun `golden-隐藏节点整棵跳过`() {
        val xhtml = """
            <body>
            <p>Keep.</p>
            <p hidden="hidden">This should be skipped.</p>
            <div aria-hidden="true">Hidden aria.</div>
            <p style="display:none">Hidden style.</p>
            <p>Keep2.</p>
            </body>
        """.trimIndent()
        val res = XhtmlChapterExtractor.extract(mkExtractionInput(xhtml))
        assertEquals(ExtractionStatus.OK, res.status)
        assertEquals(2, res.chapterText.blocks.size)
        assertEquals("Keep.", res.chapterText.blocks[0].text)
        assertEquals("Keep2.", res.chapterText.blocks[1].text)
        val all = res.chapterText.blocks.joinToString { it.text }
        assertFalse(all.contains("skipped", ignoreCase = true))
        assertFalse(all.contains("Hidden aria", ignoreCase = true))
        assertFalse(all.contains("Hidden style", ignoreCase = true))
    }

    @Test
    fun `golden-HTML命名实体转字符-XML实体交给DOM`() {
        // &nbsp; &copy; &eacute; 由预处理转字符；&amp; 留给 DOM 按 XML 规则解为 &
        val xhtml = "<body><p>&nbsp;&copy;caf&eacute; &amp; co</p></body>"
        val res = XhtmlChapterExtractor.extract(mkExtractionInput(xhtml))
        assertEquals(ExtractionStatus.OK, res.status)
        assertEquals(1, res.chapterText.blocks.size)
        assertEquals("\u00A9caf\u00E9 & co", res.chapterText.blocks[0].text)
    }

    @Test
    fun `golden-br视作词边界空格-避免误并`() {
        val xhtml = "<body><p>a<br/>b</p><p>c<br/></p><p><br/>d</p></body>"
        val res = XhtmlChapterExtractor.extract(mkExtractionInput(xhtml))
        assertEquals(ExtractionStatus.OK, res.status)
        assertEquals(3, res.chapterText.blocks.size)
        assertEquals("a b", res.chapterText.blocks[0].text)
        assertEquals("c", res.chapterText.blocks[1].text)
        assertEquals("d", res.chapterText.blocks[2].text)
    }

    /**
     * 关键验收（ADR-0009 §1 / IRM-005 4/4 跨块假词）：
     * green 与 house 分属两个 <p>，重建后必须出现 "green house"，绝不出现 "greenhouse"。
     */
    @Test
    fun `golden-跨块级字符不构成单一词-封堵IRM-005假词`() {
        val xhtml = "<body><p>green</p><p>house</p></body>"
        val res = XhtmlChapterExtractor.extract(mkExtractionInput(xhtml))
        assertEquals(ExtractionStatus.OK, res.status)
        assertEquals(2, res.chapterText.blocks.size)
        assertEquals("green", res.chapterText.blocks[0].text)
        assertEquals("house", res.chapterText.blocks[1].text)

        val plain = chapterPlainText(res.chapterText)
        assertNotNull(plain)
        assertTrue("跨块必须出现空格分隔而非拼接", plain.contains("green house"))
        assertFalse("绝不允许出现跨块拼接的假词 greenhouse", plain.contains("greenhouse"))
    }
}
