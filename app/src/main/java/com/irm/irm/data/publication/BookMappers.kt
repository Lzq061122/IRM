package com.irm.irm.data.publication

import com.irm.domain.model.Book
import com.irm.domain.model.BookSummary
import com.irm.domain.model.Chapter
import com.irm.domain.model.ContentHash
import com.irm.domain.model.DrmStatus
import com.irm.domain.model.ImportErrorCode
import com.irm.domain.model.ImportStatus
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.LayoutType
import com.irm.irm.data.local.db.BookEntity
import com.irm.irm.data.local.db.BookSummaryRow
import com.irm.irm.data.local.db.ChapterEntity
import org.json.JSONArray

/**
 * Room 行 ↔ domain 模型映射（ADR-0002：Room 实体不穿越 domain 边界）。
 *
 * 用 `org.json` 而不是 kotlinx.serialization：app 侧本来就依赖它（Readium 也用），
 * 为一个字符串数组引入序列化运行时不划算。
 */

private const val UNDETERMINED_LANGUAGE = "und"

/** 数据库里的语言列可能为空或非法；宁可标"未确定"，也不伪造一个 en。 */
private fun parseLanguage(raw: String): LanguageCode = runCatching { LanguageCode(raw) }
    .getOrDefault(LanguageCode(UNDETERMINED_LANGUAGE))

private fun parseEnumOrNull(raw: String?): ImportErrorCode? =
    raw?.let { runCatching { ImportErrorCode.valueOf(it) }.getOrNull() }

internal fun List<String>.toAuthorsJson(): String = JSONArray().apply { forEach { put(it) } }.toString()

internal fun String.toAuthorList(): List<String> = buildList {
    val array = runCatching { JSONArray(this@toAuthorList) }.getOrNull() ?: return@buildList
    for (i in 0 until array.length()) {
        array.optString(i)?.takeIf { it.isNotBlank() }?.let(::add)
    }
}

internal fun BookEntity.toDomain(): Book = Book(
    id = com.irm.domain.model.BookId(bookId),
    contentHash = ContentHash(contentHash),
    title = title,
    authors = authorsJson.toAuthorList(),
    language = parseLanguage(language),
    sourceFileName = sourceFileName,
    localUri = localUri,
    coverPath = coverPath,
    layoutType = runCatching { LayoutType.valueOf(layoutType) }.getOrDefault(LayoutType.UNKNOWN),
    drmStatus = runCatching { DrmStatus.valueOf(drmStatus) }.getOrDefault(DrmStatus.UNKNOWN),
    importStatus = runCatching { ImportStatus.valueOf(importStatus) }.getOrDefault(ImportStatus.FAILED),
    importErrorCode = parseEnumOrNull(importErrorCode),
    createdAt = IrmInstant(createdAt),
    updatedAt = IrmInstant(updatedAt),
    lastOpenedAt = lastOpenedAt?.let(::IrmInstant),
)

internal fun Book.toEntity(): BookEntity = BookEntity(
    bookId = id.value,
    contentHash = contentHash.value,
    title = title,
    authorsJson = authors.toAuthorsJson(),
    language = language.value,
    sourceFileName = sourceFileName,
    localUri = localUri,
    coverPath = coverPath,
    layoutType = layoutType.name,
    drmStatus = drmStatus.name,
    importStatus = importStatus.name,
    importErrorCode = importErrorCode?.name,
    createdAt = createdAt.epochMillis,
    updatedAt = updatedAt.epochMillis,
    lastOpenedAt = lastOpenedAt?.epochMillis,
)

internal fun Chapter.toEntity(): ChapterEntity = ChapterEntity(
    chapterId = id.value,
    bookId = bookId.value,
    spineIndex = spineIndex,
    resourceHref = resourceHref.value,
    title = title,
    mediaType = mediaType,
    // Readium 3.0.0 的 Link 不暴露 OPF 的 linear 属性，MVP 一律按线性处理。
    // 需要在 IRM-009 决定是否跳过 non-linear 内容时再回来补。
    linear = true,
    textHash = textHash,
    processingStatus = processingStatus.name,
    processorVersion = processorVersion?.value,
    tokenCount = tokenCount,
)

internal fun BookSummaryRow.toDomain(): BookSummary = BookSummary(
    bookId = com.irm.domain.model.BookId(bookId),
    title = title,
    authors = authorsJson.toAuthorList(),
    coverPath = coverPath,
    totalProgression = totalProgression,
    importStatus = runCatching { ImportStatus.valueOf(importStatus) }.getOrDefault(ImportStatus.FAILED),
    lastOpenedAt = lastOpenedAt?.let(::IrmInstant),
)
