package com.irm.irm.data.publication

import com.irm.domain.model.Book
import com.irm.domain.model.BookId
import com.irm.domain.model.Chapter
import com.irm.domain.model.ChapterId
import com.irm.domain.model.Clock
import com.irm.domain.model.ContentHash
import com.irm.domain.model.DeleteBookResult
import com.irm.domain.model.DrmStatus
import com.irm.domain.model.ImportErrorCode
import com.irm.domain.model.ImportRejection
import com.irm.domain.model.ImportResult
import com.irm.domain.model.ImportSource
import com.irm.domain.model.ImportStatus
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.LayoutType
import com.irm.domain.model.ResourceHref
import java.io.File
import java.security.DigestInputStream
import java.security.MessageDigest

/**
 * IRM-006 导入管线的编排（规格 F2：导入必须原子，失败不留半本书）。
 *
 * 五个阶段，任一阶段失败都必须回到"这本书从来没来过"的状态：
 *
 * ```
 * ① 流式复制 → 临时文件（与正式文件同目录）+ 同时算 SHA-256（单次读，不读两遍）
 * ② 按 contentHash 查重 —— 命中就删临时文件直接返回，不产生第二份副本
 * ③ 校验 + 抽取（对临时文件做，不碰馆藏）
 * ④ 原子晋升临时文件 → 正式路径，写封面
 * ⑤ 事务落库 book + chapters；落库失败要补偿删除已晋升的文件与封面
 * ```
 *
 * 所有 Android 依赖都被关在 [BookFileStorage] / [PublicationInspector] / [BookLocalSource]
 * 三个端口后面，因此本类可在 JVM 上用假实现单测（见 `BookImporterTest`）。
 */
class BookImporter(
    private val sourceOpener: ImportSourceOpener,
    private val storage: BookFileStorage,
    private val inspector: PublicationInspector,
    private val books: BookLocalSource,
    private val clock: Clock,
    private val idFactory: () -> BookId = BookId::random,
) {

    suspend fun import(source: ImportSource): ImportResult {
        // ① 复制 + 哈希（同一次读）
        val temp = storage.createTempBookFile()
        val contentHash: ContentHash = try {
            val digest = MessageDigest.getInstance("SHA-256")
            sourceOpener.open(source).use { stream ->
                storage.writeFrom(temp, DigestInputStream(stream, digest))
            }
            ContentHash(digest.digest().toHex())
        } catch (t: Throwable) {
            storage.deleteTemp(temp)
            return ImportResult.Rejected(ioRejection("读取文件失败", t))
        }

        // ② 去重：在落库之前查，命中即走，不复制第二份
        val existing = books.findByContentHash(contentHash)
        if (existing != null) {
            storage.deleteTemp(temp)
            return ImportResult.Duplicate(existing.id, existing)
        }

        // ③ 校验 + 抽取（失败只影响临时文件）
        val inspection = when (val outcome = inspector.inspect(temp)) {
            is InspectionOutcome.Failed -> {
                storage.deleteTemp(temp)
                return ImportResult.Rejected(outcome.rejection)
            }

            is InspectionOutcome.Ok -> outcome.inspection
        }

        val policyRejection = policyRejectionOf(inspection)
        if (policyRejection != null) {
            storage.deleteTemp(temp)
            return ImportResult.Rejected(policyRejection)
        }

        // ④ 原子晋升 + 封面
        val bookId = idFactory()
        val bookFile: File = try {
            storage.promote(temp, bookId)
        } catch (t: Throwable) {
            storage.deleteTemp(temp)
            return ImportResult.Rejected(ioRejection("保存书籍文件失败", t))
        }
        // 封面缺失不算失败：少一张封面不该让整本书导不进来。
        val coverPath = inspection.cover?.let { runCatching { storage.writeCover(bookId, it) }.getOrNull() }

        // ⑤ 事务落库
        val now = clock.now()
        val book = Book(
            id = bookId,
            contentHash = contentHash,
            title = inspection.title.ifBlank { source.displayName },
            // 作者名里混进空白串会在书架上画出一个空的"、"，这里统一滤掉。
            authors = inspection.authors.map { it.trim() }.filter { it.isNotBlank() },
            language = LanguageCode(inspection.language),
            sourceFileName = source.displayName,
            localUri = bookFile.toURI().toString(),
            coverPath = coverPath,
            layoutType = inspection.layout,
            drmStatus = inspection.drm,
            importStatus = ImportStatus.READY,
            createdAt = now,
            updatedAt = now,
        )
        val chapters = inspection.chapters.map { draft ->
            Chapter(
                id = ChapterId.random(),
                bookId = bookId,
                spineIndex = draft.spineIndex,
                resourceHref = ResourceHref(draft.resourceHref),
                title = draft.title,
                mediaType = draft.mediaType,
            )
        }

        return try {
            books.insertBookWithChapters(book, chapters)
            ImportResult.Imported(book)
        } catch (t: Throwable) {
            // 补偿：文件已经晋升了，必须删掉，否则留下永远查不到的孤儿文件。
            storage.deleteBookFile(bookId)
            storage.deleteCover(coverPath)
            // 并发导入同一本书时，对方可能刚抢先落库——那就不是失败，是重复。
            val raced = books.findByContentHash(contentHash)
            if (raced != null) {
                ImportResult.Duplicate(raced.id, raced)
            } else {
                ImportResult.Rejected(ioRejection("写入书籍信息失败", t))
            }
        }
    }

    /**
     * 删除：先动数据库（级联），再删文件。
     *
     * 顺序是刻意的——先删文件再删库，中途失败会留下**指向不存在文件的书**，
     * 那是一条打不开也删不掉的脏数据；反过来最坏只是残留一个可被 IRM-024 清扫的文件，
     * 且会通过 [DeleteBookResult.fileRemoved] 如实上报。
     */
    suspend fun delete(
        bookId: BookId,
        deleteLearningData: Boolean,
    ): DeleteBookResult {
        val book = books.findById(bookId)
            ?: return DeleteBookResult(bookId, deletedEvents = 0, rebuiltWordStates = 0, fileRemoved = true)

        val deletedEvents = if (deleteLearningData) {
            books.countEventsForBook(bookId)
        } else {
            // 解绑后外键列变 NULL，删书时不会再级联掉事件（历史得以保留）。
            books.detachEventsFromBook(bookId)
            0
        }

        books.deleteBook(bookId)
        val fileRemoved = storage.deleteBookFile(bookId)
        storage.deleteCover(book.coverPath)

        // rebuiltWordStates 恒为 0：熟悉度投影属于 IRM-020，MVP 没有可重建的状态。
        // 这里刻意不拿"受影响的词数"来冒充重建过——数字必须对应真实发生的动作。
        return DeleteBookResult(
            bookId = bookId,
            deletedEvents = deletedEvents,
            rebuiltWordStates = 0,
            fileRemoved = fileRemoved,
        )
    }

    private fun policyRejectionOf(inspection: PublicationInspection): ImportRejection? = when {
        inspection.drm == DrmStatus.DETECTED ->
            ImportRejection(ImportErrorCode.DRM, "这本书受 DRM 保护，IRM 无法打开")

        inspection.layout != LayoutType.REFLOWABLE ->
            ImportRejection(
                ImportErrorCode.LAYOUT_UNSUPPORTED,
                "仅支持重排（reflowable）版式，这本书是预分页（fixed-layout）",
            )

        inspection.chapters.isEmpty() ->
            ImportRejection(ImportErrorCode.SPINE, "这本书的 spine 为空，没有可阅读的章节")

        else -> null
    }

    private fun ioRejection(action: String, cause: Throwable): ImportRejection =
        ImportRejection(ImportErrorCode.IO, "$action：${cause.readableMessage()}")
}

private fun Throwable.readableMessage(): String =
    message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
