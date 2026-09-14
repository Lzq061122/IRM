package com.irm.irm.data.publication

import com.irm.domain.model.Book
import com.irm.domain.model.BookId
import com.irm.domain.model.BookSummary
import com.irm.domain.model.Chapter
import com.irm.domain.model.ContentHash
import com.irm.domain.model.IrmInstant
import com.irm.irm.data.local.db.IrmDatabase
import com.irm.irm.data.local.db.inTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * [BookLocalSource] 的 Room 实现（IRM-006）。
 *
 * 落库与删除都走 `IrmDatabase.inTransaction`：
 * book + chapters 必须同生共死，否则会出现"有书无章节"的半本书。
 */
class RoomBookLocalSource(
    private val database: IrmDatabase,
) : BookLocalSource {

    private val bookDao get() = database.bookDao()
    private val chapterDao get() = database.chapterDao()
    private val eventDao get() = database.eventDao()

    override suspend fun findByContentHash(hash: ContentHash): Book? =
        bookDao.findByContentHash(hash.value)?.toDomain()

    override suspend fun findById(bookId: BookId): Book? =
        bookDao.findById(bookId.value)?.toDomain()

    override suspend fun insertBookWithChapters(book: Book, chapters: List<Chapter>) {
        database.inTransaction {
            bookDao.insert(book.toEntity())
            chapters.forEach { chapterDao.insert(it.toEntity()) }
        }
    }

    override suspend fun markLastOpened(bookId: BookId, at: IrmInstant) {
        bookDao.markLastOpened(bookId.value, at.epochMillis)
    }

    override suspend fun countEventsForBook(bookId: BookId): Int =
        eventDao.countForBook(bookId.value)

    override suspend fun detachEventsFromBook(bookId: BookId): Int =
        eventDao.detachFromBook(bookId.value)

    override suspend fun deleteBook(bookId: BookId): Int =
        bookDao.deleteById(bookId.value)

    override fun observeSummaries(): Flow<List<BookSummary>> =
        bookDao.observeSummaries().map { rows -> rows.map { it.toDomain() } }
}
