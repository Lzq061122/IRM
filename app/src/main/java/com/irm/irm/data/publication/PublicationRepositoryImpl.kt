package com.irm.irm.data.publication

import com.irm.domain.model.Book
import com.irm.domain.model.BookId
import com.irm.domain.model.BookSummary
import com.irm.domain.model.Clock
import com.irm.domain.model.ContentHash
import com.irm.domain.model.DeleteBookResult
import com.irm.domain.model.ImportErrorCode
import com.irm.domain.model.ImportResult
import com.irm.domain.model.ImportSource
import com.irm.domain.model.OpenPublicationResult
import com.irm.domain.ports.PublicationRepository
import kotlinx.coroutines.flow.Flow

/**
 * [PublicationRepository] 的实现（IRM-006）。
 *
 * `importFrom` / `delete` 的编排全在 [BookImporter] 里，本类只做两件事：
 * 把 Android 侧的来源解析接上，以及 `open()` 的打开前体检。
 */
class PublicationRepositoryImpl(
    private val importer: BookImporter,
    private val books: BookLocalSource,
    private val storage: BookFileStorage,
    private val clock: Clock,
) : PublicationRepository {

    override suspend fun importFrom(source: ImportSource): ImportResult = importer.import(source)

    /**
     * 打开前的体检：文件还在不在、这本书是不是可读。
     *
     * 位置恢复（`locator` 非空）属于 IRM-008，这里恒返回 null——
     * 不返回一个"看起来对"的进度来假装已实现。
     */
    override suspend fun open(bookId: BookId): OpenPublicationResult {
        val book = books.findById(bookId)
            ?: return OpenPublicationResult.Failed(ImportErrorCode.IO, "这本书已不在书架中")

        if (!storage.bookFile(bookId).exists()) {
            return OpenPublicationResult.Failed(
                ImportErrorCode.IO,
                "书籍文件缺失（可能被清理软件删除），请重新导入：${book.title}",
            )
        }
        if (book.drmStatus == com.irm.domain.model.DrmStatus.DETECTED) {
            return OpenPublicationResult.Failed(ImportErrorCode.DRM, "这本书受 DRM 保护，无法打开")
        }
        if (book.layoutType != com.irm.domain.model.LayoutType.REFLOWABLE) {
            return OpenPublicationResult.Failed(
                ImportErrorCode.LAYOUT_UNSUPPORTED,
                "仅支持重排版式，这本书是预分页版式：${book.title}",
            )
        }

        books.markLastOpened(bookId, clock.now())
        return OpenPublicationResult.Opened(book, locator = null)
    }

    override suspend fun delete(bookId: BookId, deleteLearningData: Boolean): DeleteBookResult =
        importer.delete(bookId, deleteLearningData)

    override fun observeBooks(): Flow<List<BookSummary>> = books.observeSummaries()

    override suspend fun findByContentHashOrNull(contentHash: ContentHash): Book? =
        books.findByContentHash(contentHash)
}
