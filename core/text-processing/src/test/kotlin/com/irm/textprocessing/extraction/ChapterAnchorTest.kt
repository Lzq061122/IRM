package com.irm.textprocessing.extraction

import com.irm.domain.model.BlockKind
import com.irm.domain.model.ChapterText
import com.irm.textprocessing.mkExtractionInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * IRM-009 §3-B / ADR-0009：锚点按块索引建模，绝不跨块。
 * 验证偏移↔锚点的确定性往返，以及"不跨块"的可验证保证。
 */
class ChapterAnchorTest {

    /** 两块的章节：block0 "green"(0..5)，block1 "house"(6..11)，中间偏移 5 为块间空隙。 */
    private fun twoBlockChapter(): ChapterText {
        val res = XhtmlChapterExtractor.extract(mkExtractionInput("<body><p>green</p><p>house</p></body>"))
        assertEquals(2, res.chapterText.blocks.size)
        return res.chapterText
    }

    @Test
    fun `anchorAt-命中本块-返回正确块内偏移`() {
        val ct = twoBlockChapter()
        val a0 = ct.anchorAt(0)
        assertNotNull(a0)
        assertEquals(0, a0!!.blockIndex)
        assertEquals(0, a0.inBlockOffset)
        assertEquals(BlockKind.PARAGRAPH, a0.blockKind)

        val a2 = ct.anchorAt(2)
        assertNotNull(a2)
        assertEquals(0, a2!!.blockIndex)
        assertEquals(2, a2.inBlockOffset)

        val a6 = ct.anchorAt(6)
        assertNotNull(a6)
        assertEquals(1, a6!!.blockIndex)
        assertEquals(0, a6.inBlockOffset)
    }

    @Test
    fun `anchorAt-落在块间空隙返回null`() {
        val ct = twoBlockChapter()
        // 偏移 5 是 block0(end=5) 与 block1(start=6) 之间的空格
        assertNull(ct.anchorAt(5))
        // 负偏移也返回 null
        assertNull(ct.anchorAt(-1))
    }

    @Test
    fun `resolveAnchor-往返一致且仅回同一块`() {
        val ct = twoBlockChapter()
        val a = ct.anchorAt(2)!!
        val resolved = ct.resolveAnchor(a)
        assertNotNull(resolved)
        assertEquals(2, resolved!!.value)
        // 再次 anchorAt 回去应得同一锚点
        val back = ct.anchorAt(resolved.value)!!
        assertEquals(a.blockIndex, back.blockIndex)
        assertEquals(a.inBlockOffset, back.inBlockOffset)
    }

    @Test
    fun `resolveAnchor-类型不符越界返回null`() {
        val ct = twoBlockChapter()
        // 块索引越界
        assertNull(ct.resolveAnchor(ChapterAnchor(ct.resourceHref, 9, 0, 1, BlockKind.PARAGRAPH)))
        // 块类型不符
        assertNull(ct.resolveAnchor(ChapterAnchor(ct.resourceHref, 0, 0, 1, BlockKind.HEADING)))
        // 块内偏移越界
        assertNull(ct.resolveAnchor(ChapterAnchor(ct.resourceHref, 0, 100, 1, BlockKind.PARAGRAPH)))
        // 越出块内文本末尾
        assertNull(ct.resolveAnchor(ChapterAnchor(ct.resourceHref, 0, 5, 1, BlockKind.PARAGRAPH)))
    }
}
