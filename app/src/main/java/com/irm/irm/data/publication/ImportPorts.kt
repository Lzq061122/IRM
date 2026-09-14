package com.irm.irm.data.publication

import com.irm.domain.model.Book
import com.irm.domain.model.BookId
import com.irm.domain.model.BookSummary
import com.irm.domain.model.Chapter
import com.irm.domain.model.ContentHash
import com.irm.domain.model.DrmStatus
import com.irm.domain.model.ImportRejection
import com.irm.domain.model.ImportSource
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LayoutType
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.io.InputStream

/**
 * IRM-006 导入管线的端口集合（ADR-0002：data 层实现 domain 抽象）。
 *
 * 刻意全部用 `java.io.File` / `InputStream` / domain 模型表达，**不含任何 Android 类型**，
 * 因此 [BookImporter] 的编排逻辑可以在 `app/src/test` 里用纯 JVM 假实现跑通：
 * 原子性、去重、失败补偿这类"最容易自欺"的行为必须能被单测证明，不能只靠真机点一遍。
 */

/** 校验器抽出的章节草稿。此时还没有 ChapterId——bookId 由导入方生成后才能派生。 */
data class ChapterDraft(
    val spineIndex: Int,
    val resourceHref: String,
    val title: String?,
    val mediaType: String,
)

/** 封面草稿：原始字节 + 由 media type 推导的扩展名。 */
data class CoverDraft(
    val bytes: ByteArray,
    val extension: String,
)

/** 校验器的抽取结果。只描述"这本书是什么"，不含任何落库决策。 */
data class PublicationInspection(
    val title: String,
    val authors: List<String>,
    val language: String,
    val layout: LayoutType,
    val drm: DrmStatus,
    val chapters: List<ChapterDraft>,
    val cover: CoverDraft? = null,
)

sealed interface InspectionOutcome {
    data class Ok(val inspection: PublicationInspection) : InspectionOutcome
    data class Failed(val rejection: ImportRejection) : InspectionOutcome
}

/**
 * 打开来源流。
 *
 * 返回的流由 [BookImporter] 用 `use {}` 包住，调用方不需关心关闭——
 * 导入失败时泄露一个指向 SAF URI 的 fd，比导入失败本身更难排查。
 */
fun interface ImportSourceOpener {
    fun open(source: ImportSource): InputStream
}

/** EPUB 校验与元数据抽取。实现见 `reader/readium/importer`。 */
interface PublicationInspector {
    suspend fun inspect(file: File): InspectionOutcome
}

/**
 * 书籍文件的物理存放。
 *
 * 目录约定：临时文件与最终文件**同目录**（`filesDir/books/`），
 * 这样 `promote` 是一次同文件系统的 rename，才是真正原子的。
 */
interface BookFileStorage {
    fun createTempBookFile(): File
    fun writeFrom(target: File, source: InputStream)
    fun promote(temp: File, bookId: BookId): File
    fun bookFile(bookId: BookId): File
    fun deleteTemp(temp: File)
    fun deleteBookFile(bookId: BookId): Boolean
    fun writeCover(bookId: BookId, cover: CoverDraft): String?
    fun deleteCover(coverPath: String?)
}

/** 书籍本地数据源（Room 实现）。落库与删除都必须带事务语义。 */
interface BookLocalSource {
    suspend fun findByContentHash(hash: ContentHash): Book?
    suspend fun findById(bookId: BookId): Book?
    suspend fun insertBookWithChapters(book: Book, chapters: List<Chapter>)
    suspend fun markLastOpened(bookId: BookId, at: IrmInstant)
    suspend fun countEventsForBook(bookId: BookId): Int

    /**
     * 把事件与这本书解绑（book/chapter/session 置 NULL）后返回受影响行数。
     *
     * 目的：schema v1 里 `learning_events.book_id` 的外键是 `ON DELETE CASCADE`，
     * 想"删书但保留学习历史"，唯一办法是先让外键列变 NULL——
     * NULL 不参与外键约束，删书时就不会级联掉事件。
     */
    suspend fun detachEventsFromBook(bookId: BookId): Int

    suspend fun deleteBook(bookId: BookId): Int
    fun observeSummaries(): Flow<List<BookSummary>>
}
