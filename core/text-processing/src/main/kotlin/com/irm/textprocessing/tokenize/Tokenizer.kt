package com.irm.textprocessing.tokenize

import com.irm.domain.model.NormalizedToken
import com.irm.domain.model.ProcessorConfig
import com.irm.domain.model.Surface
import com.irm.domain.model.TextOffset
import com.irm.domain.model.Token
import com.irm.domain.model.TokenFlag
import java.text.Normalizer
import java.util.Locale

/**
 * 确定性分词与归一化（IRM-010）。
 *
 * 规则：
 * - Unicode 字母、数字构成词干；内部撇号（直/弯）与连字符（当 keepHyphenatedAsOne）作为连接符。
 * - 词首/词尾的撇号、连字符视作分隔符（如 "James'" → 词 "James"）。
 * - 归一化：NFC + ROOT 区域小写 + 弯撇转直撇（surface 永远保留原文）。
 * - 生成 TokenFlag：SENTENCE_START / TITLE_CASE / ALL_CAPS / PROPER_NOUN_CANDIDATE /
 *   CONTAINS_INTERNAL_APOSTROPHE / CONTAINS_HYPHEN / DIGITS。
 */
object Tokenizer {

    /** 本模块内部归一化（domain 的 foldCase 是 internal，跨模块不可见，故在此等价实现）。 */
    private fun foldCase(input: String): String =
        Normalizer.normalize(input, Normalizer.Form.NFC).lowercase(Locale.ROOT)

    fun tokenize(
        text: String,
        regionStart: Int,
        regionEnd: Int,
        sentenceIndex: Int,
        config: ProcessorConfig,
        startIndex: Int,
    ): List<Token> {
        val out = mutableListOf<Token>()
        var i = regionStart
        var idx = startIndex
        while (i < regionEnd) {
            val c = text[i]
            if (c.isLetter() || c.isDigit()) {
                val start = i
                var j = i
                while (j < regionEnd) {
                    val d = text[j]
                    when {
                        d.isLetter() || d.isDigit() -> j++
                        // 内部撇号（直 ' 或弯 ’），前后均为字母/数字
                        (d == '\'' || d == '\u2019') && j > start && j + 1 < regionEnd && isWordChar(text[j + 1]) -> j++
                        // 内部连字符（仅在 keepHyphenatedAsOne 时）
                        d == '-' && config.keepHyphenatedAsOne && j > start && j + 1 < regionEnd && isWordChar(text[j + 1]) -> j++
                        else -> break
                    }
                }
                val surfaceStr = text.substring(start, j)
                out += buildToken(surfaceStr, start, j, sentenceIndex, idx++, config)
                i = j
                continue
            }
            i++
        }
        return out
    }

    private fun isWordChar(c: Char): Boolean = c.isLetter() || c.isDigit()

    private fun buildToken(
        surfaceStr: String,
        start: Int,
        end: Int,
        sentenceIndex: Int,
        index: Int,
        config: ProcessorConfig,
    ): Token {
        val surface = Surface(surfaceStr)
        val normalizedStr = foldCase(surfaceStr).replace('\u2019', '\'').replace('\u2018', '\'')
        val normalized = NormalizedToken(normalizedStr)
        val flags = mutableSetOf<TokenFlag>()

        if (surfaceStr.any { it.isDigit() }) flags += TokenFlag.DIGITS
        if (normalizedStr.contains('\'')) flags += TokenFlag.CONTAINS_INTERNAL_APOSTROPHE
        if (surfaceStr.contains('-')) flags += TokenFlag.CONTAINS_HYPHEN

        val letters = surfaceStr.filter { it.isLetter() }
        if (letters.isNotEmpty()) {
            val allUpper = letters.all { it.isUpperCase() }
            val firstUpper = letters.first().isUpperCase()
            if (allUpper) {
                flags += TokenFlag.ALL_CAPS
            } else if (firstUpper && letters.length > 1) {
                flags += TokenFlag.TITLE_CASE
            }
            // 专有名词候选：仅当配置开启，且为 Title Case（保守，默认关闭）
            if (config.allowProperNounCandidates && flags.contains(TokenFlag.TITLE_CASE)) {
                flags += TokenFlag.PROPER_NOUN_CANDIDATE
            }
        }

        return Token(
            index = index,
            surface = surface,
            normalized = normalized,
            sentenceIndex = sentenceIndex,
            textStart = TextOffset(start),
            textEnd = TextOffset(end),
            flags = flags,
        )
    }
}
