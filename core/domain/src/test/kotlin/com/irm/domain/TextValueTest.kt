package com.irm.domain

import com.irm.domain.model.ContentHash
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.Lemma
import com.irm.domain.model.NormalizedToken
import com.irm.domain.model.SentenceText
import com.irm.domain.model.Surface
import org.junit.Assert.assertEquals
import org.junit.Test

class TextValueTest {

    @Test
    fun `lemma 构造即折叠大小写`() {
        assertEquals(Lemma("peculiar"), Lemma.of("Peculiar"))
        assertEquals(Lemma.of("PECULIAR"), Lemma.of("peculiar"))
    }

    @Test
    fun `normalized token 使用 ROOT locale 折叠`() {
        assertEquals("children's", NormalizedToken.of("Children's").value)
    }

    @Test
    fun `surface 保留原文不改写`() {
        assertEquals("Children's", Surface("Children's").value)
    }

    @Test
    fun `句子超过 500 字符会被拒绝或截断`() {
        val long = "a".repeat(600)
        org.junit.Assert.assertTrue(SentenceText.truncate(long).value.length == SentenceText.MAX_LENGTH)
        try {
            SentenceText(long)
            org.junit.Assert.fail("超长句子应当被拒绝")
        } catch (e: IllegalArgumentException) {
            org.junit.Assert.assertTrue(e.message!!.contains("500"))
        }
    }

    @Test
    fun `language code 支持主语言与地区子标签`() {
        assertEquals("en", LanguageCode("en-US").primarySubtag)
        assertEquals("zh", LanguageCode.CHINESE.value)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `content hash 必须是 64 位小写 hex`() {
        ContentHash("ABC")
    }
}
