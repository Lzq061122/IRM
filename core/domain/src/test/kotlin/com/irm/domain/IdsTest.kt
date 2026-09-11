package com.irm.domain

import com.irm.domain.model.BookId
import com.irm.domain.model.ChapterId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdsTest {

    @Test
    fun `生成的 ID 合法且唯一`() {
        val a = BookId.random()
        val b = BookId.random()
        assertNotEquals(a.value, b.value)
        assertTrue(a.value.length == 36)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `非法 UUID 直接失败`() {
        BookId("not-a-uuid")
    }

    @Test
    fun `parseOrNull 对非法输入返回 null`() {
        assertNull(BookId.parseOrNull(""))
        assertNull(BookId.parseOrNull("123"))
        assertEquals(BookId.parseOrNull(BookId.random().value) != null, true)
    }

    @Test
    fun `同值的不同 ID 类型不相等`() {
        val raw = BookId.random().value
        assertNotEquals(BookId(raw), ChapterId(raw))
    }
}
