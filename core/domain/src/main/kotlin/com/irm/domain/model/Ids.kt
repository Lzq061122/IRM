package com.irm.domain.model

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * 所有 ID 统一为 UUID v4 文本（ADR-0004）。
 *
 * 用 value class 而不是 typealias，目的是让"把 ChapterId 传给需要 BookId 的参数"
 * 在编译期就失败；这是 IRM 多 ID 场景最容易犯的错误。
 */

internal object UuidFormat {
    private val REGEX =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    fun isValid(value: String): Boolean = REGEX.matches(value)

    fun random(): String = UUID.randomUUID().toString()
}

private fun requireUuid(value: String, name: String) {
    require(UuidFormat.isValid(value)) { "非法 $name: $value（必须是 UUID 文本）" }
}

@Serializable
@JvmInline
value class BookId(val value: String) {
    init { requireUuid(value, "BookId") }
    companion object {
        fun random(): BookId = BookId(UuidFormat.random())
        fun parseOrNull(value: String): BookId? = if (UuidFormat.isValid(value)) BookId(value) else null
    }
}

@Serializable
@JvmInline
value class ChapterId(val value: String) {
    init { requireUuid(value, "ChapterId") }
    companion object {
        fun random(): ChapterId = ChapterId(UuidFormat.random())
        fun parseOrNull(value: String): ChapterId? = if (UuidFormat.isValid(value)) ChapterId(value) else null
    }
}

@Serializable
@JvmInline
value class SessionId(val value: String) {
    init { requireUuid(value, "SessionId") }
    companion object {
        fun random(): SessionId = SessionId(UuidFormat.random())
        fun parseOrNull(value: String): SessionId? = if (UuidFormat.isValid(value)) SessionId(value) else null
    }
}

@Serializable
@JvmInline
value class VocabularyEntryId(val value: String) {
    init { requireUuid(value, "VocabularyEntryId") }
    companion object {
        fun random(): VocabularyEntryId = VocabularyEntryId(UuidFormat.random())
        fun parseOrNull(value: String): VocabularyEntryId? =
            if (UuidFormat.isValid(value)) VocabularyEntryId(value) else null
    }
}

@Serializable
@JvmInline
value class ListId(val value: String) {
    init { requireUuid(value, "ListId") }
    companion object {
        fun random(): ListId = ListId(UuidFormat.random())
        fun parseOrNull(value: String): ListId? = if (UuidFormat.isValid(value)) ListId(value) else null
    }
}

@Serializable
@JvmInline
value class RevisionId(val value: String) {
    init { requireUuid(value, "RevisionId") }
    companion object {
        fun random(): RevisionId = RevisionId(UuidFormat.random())
        fun parseOrNull(value: String): RevisionId? = if (UuidFormat.isValid(value)) RevisionId(value) else null
    }
}

/**
 * occurrence 与 token 的 ID 是**确定性**的（ADR-0004）：
 * 由内容 hash + 位置 + 词形派生，因此重复处理同一章节不会产生重复行。
 */
@Serializable
@JvmInline
value class OccurrenceId(val value: String) {
    init { require(value.length == 64 && value.all { it.isDigit() || it in 'a'..'f' }) { "非法 OccurrenceId: $value" } }
}

/** token 的确定性 ID（ADR-0004），用于把 DOM 中的词映射回抽取文本。 */
@Serializable
@JvmInline
value class TokenId(val value: String) {
    init { require(value.length == 64 && value.all { it.isDigit() || it in 'a'..'f' }) { "非法 TokenId: $value" } }
}

@Serializable
@JvmInline
value class EventId(val value: String) {
    init { requireUuid(value, "EventId") }
    companion object {
        fun random(): EventId = EventId(UuidFormat.random())
        fun parseOrNull(value: String): EventId? = if (UuidFormat.isValid(value)) EventId(value) else null
    }
}

@Serializable
@JvmInline
value class PreviewId(val value: String) {
    init { requireUuid(value, "PreviewId") }
    companion object {
        fun random(): PreviewId = PreviewId(UuidFormat.random())
    }
}

@Serializable
@JvmInline
value class DictionaryEntryId(val value: String) {
    init { requireUuid(value, "DictionaryEntryId") }
    companion object {
        fun random(): DictionaryEntryId = DictionaryEntryId(UuidFormat.random())
    }
}
