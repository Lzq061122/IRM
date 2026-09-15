package com.irm.textprocessing.extraction

import com.irm.textprocessing.mkExtractionInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * IRM-009 验收"重复处理幂等"：同输入两次抽取，块结构（文本/类型/起始偏移）与诊断必须一致。
 */
class ExtractionIdempotencyTest {

    @Test
    fun `idempotent-同输入同输出`() {
        val xhtml = """
            <body>
            <h1>Title</h1>
            <p>First paragraph with <b>bold</b> text.</p>
            <p>Second &amp; final.</p>
            </body>
        """.trimIndent()
        val input = mkExtractionInput(xhtml)

        val a = XhtmlChapterExtractor.extract(input)
        val b = XhtmlChapterExtractor.extract(input)

        assertEquals(a.status, b.status)
        assertEquals(a.diagnostics, b.diagnostics)
        assertEquals(a.chapterText.blocks.size, b.chapterText.blocks.size)
        a.chapterText.blocks.zip(b.chapterText.blocks).forEach { (x, y) ->
            assertEquals(x.text, y.text)
            assertEquals(x.kind, y.kind)
            assertEquals(x.startOffset, y.startOffset)
        }
    }

    @Test
    fun `idempotent-降级路径也幂等`() {
        val xhtml = "<p>broken & more</p>"
        val input = mkExtractionInput(xhtml)
        val a = XhtmlChapterExtractor.extract(input)
        val b = XhtmlChapterExtractor.extract(input)
        assertEquals(a.status, b.status)
        assertEquals(a.chapterText.blocks.map { it.text }, b.chapterText.blocks.map { it.text })
        assertEquals(a.diagnostics, b.diagnostics)
    }
}
