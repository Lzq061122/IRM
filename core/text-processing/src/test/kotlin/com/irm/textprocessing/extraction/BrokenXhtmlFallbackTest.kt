package com.irm.textprocessing.extraction

import com.irm.textprocessing.mkExtractionInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IRM-009 验收"broken XHTML fallback"：DOM 解析失败时走降级路径，
 * 仍产出可用纯文本（单段落块）+ DEGRADED 状态 + 诊断，不抛异常。
 */
class BrokenXhtmlFallbackTest {

    @Test
    fun `broken-未定义实体触发降级-产出可用纯文本`() {
        // 散落裸 '&'（非合法实体）会让 DOM 解析抛异常，进入 BrokenXhtmlFallback
        val xhtml = "<body><p>Hello & world</p></body>"
        val res = XhtmlChapterExtractor.extract(mkExtractionInput(xhtml))
        assertEquals(ExtractionStatus.DEGRADED, res.status)
        assertEquals(1, res.chapterText.blocks.size)
        assertEquals("Hello & world", res.chapterText.blocks[0].text)
        assertEquals("BROKEN_XHTML_FALLBACK", res.diagnostics.firstOrNull()?.code)
    }

    @Test
    fun `broken-未闭合标签降级-去标签保留文本`() {
        val xhtml = "<p>unclosed <b>bold stuff</p><div>more text</div>"
        val res = XhtmlChapterExtractor.extract(mkExtractionInput(xhtml))
        assertEquals(ExtractionStatus.DEGRADED, res.status)
        val plain = res.chapterText.blocks.joinToString(" ") { it.text }
        assertTrue(plain.contains("unclosed"))
        assertTrue(plain.contains("bold stuff"))
        assertTrue(plain.contains("more text"))
        assertFalse(plain.contains("<"))
        assertFalse(plain.contains(">"))
    }

    @Test
    fun `broken-空章节无可见文本降级但不崩`() {
        val xhtml = "<body></body>"
        val res = XhtmlChapterExtractor.extract(mkExtractionInput(xhtml))
        // 空章节：无可见文本，走 NO_VISIBLE_TEXT 降级分支，状态 DEGRADED，但绝不抛异常
        assertEquals(ExtractionStatus.DEGRADED, res.status)
        assertTrue(res.diagnostics.any { it.code == "NO_VISIBLE_TEXT" })
    }
}
