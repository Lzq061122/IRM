package com.irm.irm.data.publication

import android.content.Context
import com.irm.domain.model.BookId
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * 书籍文件的物理存放（IRM-006）。
 *
 * 两个刻意的决定：
 *
 * 1. **临时文件与正式文件同目录**（`filesDir/books/`）。
 *    跨目录 rename 在 Android 上通常也原子，但同目录才是能保证的；
 *    [promote] 的原子性是"失败不留半本书"的地基。
 * 2. 临时文件以 `.import-` 开头。真机上进程被杀会留下残留，
 *    统一前缀让 IRM-024 的启动清扫能一眼认出它们。
 */
class BookFileStorageImpl(context: Context) : BookFileStorage {

    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }

    override fun createTempBookFile(): File =
        File(booksDir, ".import-${UUID.randomUUID()}.tmp")

    override fun writeFrom(target: File, source: InputStream) {
        source.use { input ->
            target.outputStream().buffered().use { output ->
                input.copyTo(output, BUFFER_BYTES)
                output.flush()
            }
        }
    }

    override fun promote(temp: File, bookId: BookId): File {
        val target = bookFile(bookId)
        if (!temp.renameTo(target)) {
            // 不降级成"复制一份再删临时文件"：那不是原子的，半途失败会留下半截书。
            throw IOException("无法把临时文件晋升为正式文件: ${temp.name} -> ${target.name}")
        }
        return target
    }

    override fun bookFile(bookId: BookId): File = File(booksDir, "${bookId.value}.epub")

    override fun deleteTemp(temp: File) {
        temp.delete()
    }

    override fun deleteBookFile(bookId: BookId): Boolean = bookFile(bookId).delete()

    override fun writeCover(bookId: BookId, cover: CoverDraft): String? {
        if (cover.bytes.isEmpty()) return null
        val target = File(coversDir, "${bookId.value}.${cover.extension}")
        return try {
            target.writeBytes(cover.bytes)
            target.absolutePath
        } catch (t: Throwable) {
            target.delete()
            null
        }
    }

    override fun deleteCover(coverPath: String?) {
        if (coverPath == null) return
        File(coverPath).delete()
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
    }
}
