package com.irm.domain.model

import kotlinx.serialization.Serializable
import java.text.Normalizer
import java.util.Locale

/**
 * 文本相关 value object。
 *
 * 约定（规格 J2）：
 * - 统一 NFC；
 * - 匹配用 `Locale.ROOT` 小写，不用系统默认 locale（避免 Turkish-I 一类问题）；
 * - surface 永远保留原文，不做破坏性改写。
 */

internal fun nfc(input: String): String = Normalizer.normalize(input, Normalizer.Form.NFC)

internal fun foldCase(input: String): String = nfc(input).lowercase(Locale.ROOT)

/** 原文形态，如 `Children's`。 */
@Serializable
@JvmInline
value class Surface(val value: String) {
    init { require(value.isNotBlank()) { "Surface 不能为空" } }
}

/** 去大小写/去标点后的 token 文本，如 `children's`。 */
@Serializable
@JvmInline
value class NormalizedToken(val value: String) {
    init { require(value.isNotBlank()) { "NormalizedToken 不能为空" } }
    companion object {
        fun of(raw: String): NormalizedToken = NormalizedToken(foldCase(raw))
    }
}

/** 词元。构造即规范化，保证跨来源可比。 */
@Serializable
@JvmInline
value class Lemma(val value: String) {
    init { require(value.isNotBlank()) { "Lemma 不能为空" } }
    companion object {
        fun of(raw: String): Lemma = Lemma(foldCase(raw))
    }
}

/**
 * occurrence 所在句。规格 L/N：句子是版权敏感内容，长度上限 500 字符，
 * 且不进遥测默认出口。
 */
@Serializable
@JvmInline
value class SentenceText(val value: String) {
    init {
        require(value.length <= MAX_LENGTH) { "句子超过 ${MAX_LENGTH} 字符上限（实际 ${value.length}）" }
    }
    companion object {
        const val MAX_LENGTH = 500

        /** 超限时不抛异常，按上限截断并记录诊断，由调用方决定是否跳过。 */
        fun truncate(raw: String): SentenceText = SentenceText(nfc(raw).take(MAX_LENGTH))
    }
}

/** EPUB 资源内相对路径，作为"稳定位置"的一部分（ADR-0003 不使用屏幕页码）。 */
@Serializable
@JvmInline
value class ResourceHref(val value: String) {
    init { require(value.isNotBlank()) { "ResourceHref 不能为空" } }
}

/** 章节纯文本内的字符偏移，必须能回指到抽取文本。 */
@Serializable
@JvmInline
value class TextOffset(val value: Int) {
    init { require(value >= 0) { "TextOffset 不能为负: $value" } }
}

@Serializable
@JvmInline
value class LanguageCode(val value: String) {
    init {
        require(REGEX.matches(value)) { "非法 LanguageCode: $value" }
    }
    val primarySubtag: String get() = value.substringBefore('-').lowercase(Locale.ROOT)

    companion object {
        private val REGEX = Regex("^[a-zA-Z]{2,3}(-[a-zA-Z0-9]{2,8})*$")
        val ENGLISH = LanguageCode("en")
        val CHINESE = LanguageCode("zh")
    }
}

/** 书籍内容 SHA-256，用于去重与确定性 ID 派生。 */
@Serializable
@JvmInline
value class ContentHash(val value: String) {
    init {
        require(value.length == 64 && value.all { it.isDigit() || it in 'a'..'f' }) {
            "ContentHash 必须是 64 位小写 hex: $value"
        }
    }
}

/** Locator 的稳定哈希，用于幂等与去重（ADR-0003）。 */
@Serializable
@JvmInline
value class LocatorHash(val value: String) {
    init { require(value.isNotBlank()) { "LocatorHash 不能为空" } }
}

/** 句子哈希，用于例句去重与隐私导出时的替换键。 */
@Serializable
@JvmInline
value class SentenceHash(val value: String) {
    init { require(value.isNotBlank()) { "SentenceHash 不能为空" } }
}

/**
 * 事件幂等键。规则集中在 [IrmDedupeKeys]，不允许调用方自由拼接（ADR-0005）。
 */
@Serializable
@JvmInline
value class DedupeKey(val value: String) {
    init { require(value.isNotBlank()) { "DedupeKey 不能为空" } }
}
