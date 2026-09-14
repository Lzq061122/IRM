package com.irm.irm.feature.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.irm.domain.model.Book
import com.irm.domain.model.BookId
import com.irm.domain.model.BookSummary
import com.irm.domain.model.DeleteBookResult
import com.irm.domain.model.ImportResult
import com.irm.domain.model.ImportSource
import com.irm.domain.model.OpenPublicationResult
import com.irm.domain.ports.PublicationRepository
import com.irm.irm.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 一次性提示。用 data class 而不是 String，好让 UI 区分"成功/失败"配色。 */
data class LibraryMessage(
    val text: String,
    val kind: LibraryMessageKind,
)

enum class LibraryMessageKind { INFO, SUCCESS, ERROR }

/**
 * 书架（IRM-006）。
 *
 * 只做三件事：观察书架、导入、删除。
 * 所有失败原因都从 [ImportResult] / [DeleteBookResult] / [OpenPublicationResult.Failed]
 * 里取真实值，不自己编——"损坏书给具体错误"是验收项。
 *
 * 继承 [AndroidViewModel] 只为拿 Application 的 `getString`：文案必须走 string 资源，
 * 不能硬编码在 ViewModel 里。持有的是 application context，不会泄漏 Activity。
 */
class LibraryViewModel(
    private val application: Application,
    private val repository: PublicationRepository,
) : AndroidViewModel(application) {

    val books: StateFlow<List<BookSummary>> = repository.observeBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    private val _message = MutableStateFlow<LibraryMessage?>(null)
    val message: StateFlow<LibraryMessage?> = _message.asStateFlow()

    fun import(source: ImportSource) {
        viewModelScope.launch {
            _importing.value = true
            val result = runCatching { repository.importFrom(source) }
                .onFailure { publishError(text(R.string.library_msg_rejected, it.textReason())) }
                .getOrNull()
            _importing.value = false
            when (result) {
                is ImportResult.Imported ->
                    publish(LibraryMessage(text(R.string.library_msg_imported, result.book.title), LibraryMessageKind.SUCCESS))

                is ImportResult.Duplicate ->
                    publish(LibraryMessage(text(R.string.library_msg_duplicate, result.book.title), LibraryMessageKind.INFO))

                is ImportResult.Rejected ->
                    publishError(text(R.string.library_msg_rejected, result.rejection.message))

                null -> Unit // 异常已在 onFailure 里报告
            }
        }
    }

    fun delete(book: BookSummary) {
        viewModelScope.launch {
            val result = runCatching { repository.delete(book.bookId) }
                .onFailure { publishError(text(R.string.library_msg_rejected, it.textReason())) }
                .getOrNull() ?: return@launch
            if (result.fileRemoved) {
                publish(
                    LibraryMessage(
                        text(R.string.library_msg_deleted, book.title, result.deletedEvents),
                        LibraryMessageKind.INFO,
                    ),
                )
            } else {
                publishError(text(R.string.library_msg_delete_file_left, book.title))
            }
        }
    }

    /**
     * 打开入口。阅读界面是 IRM-007，这里只负责调用契约并如实回报失败原因。
     *
     * 成功时把 Book 交给调用方（而不是只给 id）：省得调用方再查一次库。
     */
    fun open(bookId: BookId, onOpened: (Book) -> Unit) {
        viewModelScope.launch {
            when (val result = runCatching { repository.open(bookId) }.getOrNull()) {
                is OpenPublicationResult.Opened -> onOpened(result.book)
                is OpenPublicationResult.Failed -> publishError(result.message)
                null -> publishError(text(R.string.library_msg_rejected, "无法访问这本书"))
            }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    private fun publish(message: LibraryMessage) {
        _message.value = message
    }

    private fun publishError(message: String) {
        _message.value = LibraryMessage(message, LibraryMessageKind.ERROR)
    }

    private fun text(resId: Int, vararg args: Any?): String = application.getString(resId, *args)

    private fun Throwable.textReason(): String = message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName
}
