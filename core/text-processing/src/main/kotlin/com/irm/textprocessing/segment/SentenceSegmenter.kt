package com.irm.textprocessing.segment

import java.util.Locale

/**
 * 确定性英文断句器（IRM-010）。
 *
 * 设计原则：
 * - 纯函数、同样输入必得同样输出（含 offset），保证 occurrence ID 稳定。
 * - 句末缩写（Mr.、e.g.、U.S.A.）不误断句。
 * - 十进制数字（3.14）不误断句。
 * - 省略号（...）与 Unicode 终止符（…）处理。
 * - 句末的闭合引号/括号并入当前句。
 *
 * 不做 POS 消歧，不依赖外部词典；这是保守 v0。
 */
object SentenceSegmenter {

    /** 句末缩写词表（不含末尾句点）。含点号缩写以保留内部点，例如 "e.g"、"u.s"。 */
    private val ABBREVIATIONS = setOf(
        "mr", "mrs", "ms", "dr", "prof", "st", "vs", "etc", "e.g", "i.e", "jr", "sr",
        "capt", "gen", "col", "sgt", "lt", "rev", "hon", "inc", "ltd", "corp", "co",
        "fig", "al", "esp", "approx", "dept", "est", "vol", "no", "ph", "ph.d",
        "mt", "ft", "ave", "blvd", "rd", "u.s", "u.s.a", "u.k", "a.m", "p.m",
    )

    /**
     * 荣誉称谓缩写：其后通常紧跟专有名词（如 "Dr. Smith"、"St. Louis"），
     * 无论下一个词是否大写，都**不**当作句子边界（避免把人名/地名拆断）。
     */
    private val HONORIFICS = setOf(
        "mr", "mrs", "ms", "dr", "prof", "st", "capt", "gen", "col", "sgt", "lt", "rev", "hon", "fr",
    )

    /** 终止符后允许并入句末的闭合符号。 */
    private val CLOSERS = setOf('"', '”', '’', '\'', '`', ')', ']', '}', '!', '?')

    /** Unicode 空格（含 NBSP 等），用于跳过与裁剪。 */
    private fun isSpace(c: Char): Boolean = when (c) {
        ' ', '\t', '\n', '\r', '\u00A0', '\u2007', '\u202F' -> true
        else -> false
    }

    /** 句子在全文中的字符区间 [start, end)。 */
    data class SentenceSpan(val start: Int, val end: Int)

    fun segment(text: String): List<SentenceSpan> {
        val n = text.length
        val spans = mutableListOf<SentenceSpan>()
        var start = 0
        var i = 0
        while (i < n) {
            val c = text[i]
            if ((c == '.' || c == '!' || c == '?' || c == '\u2026') && isBoundary(text, i)) {
                var end = i + 1
                while (end < n && text[end] in CLOSERS) end++
                var sEnd = end
                while (sEnd > start && isSpace(text[sEnd - 1])) sEnd--
                if (sEnd > start) spans += SentenceSpan(start, sEnd)
                var j = end
                while (j < n && isSpace(text[j])) j++
                start = j
                i = j
                continue
            }
            i++
        }
        if (start < n) {
            var sEnd = n
            while (sEnd > start && isSpace(text[sEnd - 1])) sEnd--
            if (sEnd > start) spans += SentenceSpan(start, sEnd)
        }
        return spans
    }

    /** 判断位于 i 的终止符是否构成真正的句子边界。 */
    private fun isBoundary(text: String, i: Int): Boolean {
        val c = text[i]
        if (c == '\u2026') return true // 省略号（单字符）结束句子
        if (c == '.') {
            // 省略号（多个点）不当作边界
            if (i + 1 < text.length && text[i + 1] == '.') return false
            // 缩写/首字母缩略词内部：句点夹在两个字母之间（如 U.S.A.、e.g. 的中间点）不当作边界
            val before = if (i - 1 >= 0) text[i - 1] else ' '
            val after = if (i + 1 < text.length) text[i + 1] else ' '
            if (before.isLetter() && after.isLetter()) return false
            // 缩写处理：荣誉称谓后永不切断；其余缩写仅当后接句首（大写/数字/文末）才切断
            val word = abbrevWordBefore(text, i)
            if (word != null) {
                if (word in HONORIFICS) return false
                return followedBySentenceStart(text, i)
            }
            // 十进制小数点不当作边界
            if (isDecimalPoint(text, i)) return false
        }
        return true
    }

    /** i 之前、紧贴句点的“词”（字母/数字/点）若是缩写则返回小写词，否则返回 null。 */
    private fun abbrevWordBefore(text: String, i: Int): String? {
        if (i == 0) return null
        var k = i - 1
        while (k >= 0 && (text[k].isLetterOrDigit() || text[k] == '.')) k--
        val word = text.substring(k + 1, i).lowercase(Locale.ROOT)
        if (word in ABBREVIATIONS) return word
        return null
    }

    /** 句点之后（跳过空格/闭合符号）是否紧接新句首（大写字母、数字或文末）。 */
    private fun followedBySentenceStart(text: String, dotIndex: Int): Boolean {
        var j = dotIndex + 1
        while (j < text.length && (isSpace(text[j]) || text[j] in CLOSERS)) j++
        if (j >= text.length) return true
        val c = text[j]
        return c.isUpperCase() || c.isDigit()
    }

    /** '.' 前后都是数字 → 小数点，不是边界。 */
    private fun isDecimalPoint(text: String, i: Int): Boolean {
        val before = i - 1
        val after = i + 1
        val bDigit = before >= 0 && text[before].isDigit()
        val aDigit = after < text.length && text[after].isDigit()
        return bDigit && aDigit
    }
}
