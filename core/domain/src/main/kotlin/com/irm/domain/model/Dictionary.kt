package com.irm.domain.model

import kotlinx.serialization.Serializable

@Serializable
@JvmInline
value class DictionaryVersion(val value: String) {
    init { require(value.isNotBlank()) { "DictionaryVersion 不能为空" } }
}

@Serializable
@JvmInline
value class LocaleTag(val value: String) {
    init { require(value.isNotBlank()) { "LocaleTag 不能为空" } }
    companion object {
        val ZH_CN = LocaleTag("zh-CN")
        val EN = LocaleTag("en")
    }
}

/** 一个义项。MVP 不承诺"当前语境最可能义"，只给候选（规格 C/E6）。 */
@Serializable
data class DictionarySense(
    val pos: String? = null,
    val glossZh: String,
    val glossEn: String? = null,
    val example: String? = null,
)

@Serializable
data class DictionaryEntry(
    val id: DictionaryEntryId,
    val normalizedLemma: Lemma,
    val locale: LocaleTag,
    val pos: String? = null,
    val senses: List<DictionarySense>,
    val version: DictionaryVersion,
) {
    init { require(senses.isNotEmpty()) { "DictionaryEntry 至少需要一个义项" } }
}

@Serializable
data class LookupQuery(
    val lemma: Lemma,
    val locale: LocaleTag = LocaleTag.ZH_CN,
    val surface: Surface? = null,
    val preferredPos: String? = null,
)

/**
 * 词典结果必须是可区分的 typed result（规格 M）：
 * NotFound ≠ Unavailable ≠ InvalidQuery，UI 不能把它们都显示成"查不到"。
 */
@Serializable
sealed interface DictionaryResult {
    @Serializable
    data class Found(val entry: DictionaryEntry) : DictionaryResult

    @Serializable
    data class NotFound(val lemma: Lemma, val version: DictionaryVersion) : DictionaryResult

    @Serializable
    data class Unavailable(val reason: String) : DictionaryResult

    @Serializable
    data class InvalidQuery(val reason: String) : DictionaryResult
}
