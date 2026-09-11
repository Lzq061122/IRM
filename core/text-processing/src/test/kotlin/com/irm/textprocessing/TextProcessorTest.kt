package com.irm.textprocessing

import com.irm.domain.model.ProcessedChapter
import com.irm.domain.model.SentenceText
import com.irm.domain.model.Token
import com.irm.domain.model.TokenFlag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IRM-010 文本处理器（断句/分词/归一化）的 golden 自测。
 *
 * 重点验证：
 * 1. 确定性断句（缩写、十进制、省略号、闭合引号）。
 * 2. 分词与归一化；surface 可拼回源文本。
 * 3. offset 不越界。
 * 4. Unicode 非 ASCII 字母被当作同一词干。
 * 5. 超长句降级：截断 + typed diagnostic，不抛异常。
 */
class TextProcessorTest {

    private val processor = DefaultTextProcessor()

    private fun run(text: String): ProcessedChapter =
        processor.processChapter(mkChapter(text), defaultConfig())

    @Test
    fun `golden-断句-基础`() {
        val out = run("Hello world. How are you? I'm fine!")
        assertEquals(3, out.sentences.size)
        assertEquals("Hello world.", out.sentences[0].text.value)
        assertEquals("How are you?", out.sentences[1].text.value)
        assertEquals("I'm fine!", out.sentences[2].text.value)
    }

    @Test
    fun `golden-断句-缩写与十进制不误断`() {
        val out = run("Dr. Smith lives in the U.S.A. He is nice.")
        assertEquals(2, out.sentences.size)
        assertEquals("Dr. Smith lives in the U.S.A.", out.sentences[0].text.value)
        assertEquals("He is nice.", out.sentences[1].text.value)

        val out2 = run("Pi is 3.14 exactly. Done.")
        assertEquals(2, out2.sentences.size)
        assertEquals("Pi is 3.14 exactly.", out2.sentences[0].text.value)
    }

    @Test
    fun `golden-断句-省略号与闭合引号`() {
        val out = run("Wait... Go. He said, \"Hi!\" She left.")
        assertEquals(4, out.sentences.size)
        assertEquals("Wait...", out.sentences[0].text.value)
        assertEquals("Go.", out.sentences[1].text.value)
        assertTrue(out.sentences[2].text.value.startsWith("He said, \"Hi!\""))
        assertEquals("She left.", out.sentences[3].text.value)

        // Unicode 省略号
        val out2 = run("The end\u2026 Then begin.")
        assertEquals(2, out2.sentences.size)
        assertEquals("The end\u2026", out2.sentences[0].text.value)
    }

    @Test
    fun `golden-分词-surface拼回源文本且offset不越界`() {
        val text = "Mr. Smith's cat sat. The U.S.A. map: 3.14, ok!"
        val out = run(text)
        val full = text // 单块，偏移从 0 起

        for (tok in out.tokens) {
            // offset 不越界
            assertTrue("textStart>=0", tok.textStart.value >= 0)
            assertTrue("textEnd<=len", tok.textEnd.value <= full.length)
            assertTrue("textStart<textEnd", tok.textStart.value < tok.textEnd.value)
            // surface 必须能拼回源文本切片
            val slice = full.substring(tok.textStart.value, tok.textEnd.value)
            assertEquals("surface 拼回失败: ${tok.surface.value}", tok.surface.value, slice)
        }

        // 句子区间同样不越界
        for (s in out.sentences) {
            assertTrue(s.textStart.value >= 0)
            assertTrue(s.textEnd.value <= full.length)
            assertTrue(s.textStart.value < s.textEnd.value)
        }

        // 验证首 token 带 SENTENCE_START，且每句一个
        val starts = out.tokens.count { TokenFlag.SENTENCE_START in it.flags }
        assertEquals(out.sentences.size, starts)
    }

    @Test
    fun `golden-分词-Unicode非ASCII字母成词干`() {
        // 使用 Unicode 转义，避免源文件编码引入 mojibake
        val text = "caf\u00E9 na\u00EFve r\u00E9sum\u00E9 fa\u00E7ade co\u00F6perate"
        val out = run(text)
        val surfaces = out.tokens.map { it.surface.value }
        assertEquals(listOf("caf\u00E9", "na\u00EFve", "r\u00E9sum\u00E9", "fa\u00E7ade", "co\u00F6perate"), surfaces)
        // 归一化后小写、保留重音
        assertEquals("caf\u00E9", out.tokens[0].normalized.value)
        // 非断空格作为分隔符，不应并入词
        val text2 = "a\u00A0b"
        val out2 = run(text2)
        assertEquals(2, out2.tokens.size)
    }

    @Test
    fun `golden-超长句-截断并产出typed诊断不崩`() {
        val long = "a".repeat(600) + "."
        val out = run(long)
        // 仅一句
        assertEquals(1, out.sentences.size)
        // 句子文本被截断到上限
        assertEquals(SentenceText.MAX_LENGTH, out.sentences[0].text.value.length)
        // 存在 SENTENCE_TRUNCATED 诊断
        assertTrue(
            "应有 SENTENCE_TRUNCATED 诊断",
            out.diagnostics.any { it.code == "SENTENCE_TRUNCATED" },
        )
        // token 偏移仍指向原文（不越界），surface 仍拼得回
        for (tok in out.tokens) {
            val slice = long.substring(tok.textStart.value, tok.textEnd.value)
            assertEquals(tok.surface.value, slice)
            assertTrue(tok.textEnd.value <= long.length)
        }
    }

    @Test
    fun `golden-确定性-同输入同输出`() {
        val text = "The cat's paw. Cats walk. Walking slowly..."
        val a = run(text)
        val b = run(text)
        assertEquals(a.tokens.map { it.surface.value }, b.tokens.map { it.surface.value })
        assertEquals(a.sentences.map { it.text.value }, b.sentences.map { it.text.value })
        // 不应有无故诊断
        assertFalse(a.diagnostics.any { it.code == "SENTENCE_TRUNCATED" })
    }
}
