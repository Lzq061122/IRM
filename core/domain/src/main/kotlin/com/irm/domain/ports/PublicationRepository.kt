package com.irm.domain.ports

import com.irm.domain.model.Book
import com.irm.domain.model.BookId
import com.irm.domain.model.BookSummary
import com.irm.domain.model.ContentHash
import com.irm.domain.model.DeleteBookResult
import com.irm.domain.model.ImportResult
import com.irm.domain.model.ImportSource
import com.irm.domain.model.OpenPublicationResult
import kotlinx.coroutines.flow.Flow

/**
 * 出版物（EPUB）仓库。
 *
 * 只负责"书能不能被打开"，不知道词汇与熟悉度（规格 H2）。
 */
interface PublicationRepository {

    /** 导入：复制到 app storage → 校验 → 落库。必须原子，失败不留半本书（规格 F2）。 */
    suspend fun importFrom(source: ImportSource): ImportResult

    suspend fun open(bookId: BookId): OpenPublicationResult

    /** 默认删除该书产生的事件并重建受影响词状态（规格 E5）。 */
    suspend fun delete(bookId: BookId, deleteLearningData: Boolean = true): DeleteBookResult

    fun observeBooks(): Flow<List<BookSummary>>

    suspend fun findByContentHashOrNull(contentHash: ContentHash): Book?
}
