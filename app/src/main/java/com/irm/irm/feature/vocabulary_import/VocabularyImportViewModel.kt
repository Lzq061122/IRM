package com.irm.irm.feature.vocabulary_import

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.irm.domain.model.LearningDataPolicy
import com.irm.domain.model.ListId
import com.irm.domain.model.VocabularyImportSource
import com.irm.domain.model.VocabularyList
import com.irm.irm.R
import com.irm.irm.data.vocabulary.VocabularyListImporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 词表导入页（IRM-012）。
 *
 * 流程：选文件/模板 → previewImport → 预览（行级错误可见）→ 提交 → 列表可见；
 * 列表项可启用/停用/删除。所有失败原因都从 [ImportSummary]/异常取真实值，不自己编。
 *
 * 继承 [AndroidViewModel] 只为拿 Application 的 `getString`：文案走 string 资源，不硬编码。
 */
class VocabularyImportViewModel(
    private val application: Application,
    private val repository: VocabularyListImporter,
) : AndroidViewModel(application) {

    val lists: StateFlow<List<VocabularyList>> = repository.observeLists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _preview = MutableStateFlow<com.irm.domain.model.ImportPreview?>(null)
    val preview: StateFlow<com.irm.domain.model.ImportPreview?> = _preview.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<VocabMessage?>(null)
    val message: StateFlow<VocabMessage?> = _message.asStateFlow()

    fun preview(source: VocabularyImportSource) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repository.previewImport(source) }
                .onSuccess { _preview.value = it }
                .onFailure { publishError(text(R.string.vocab_msg_rejected, it.textReason())) }
            _busy.value = false
        }
    }

    fun commit(name: String) {
        val p = _preview.value ?: return
        if (!p.encodingOk || p.validCount == 0) {
            publishError(text(R.string.vocab_commit_blocked))
            return
        }
        viewModelScope.launch {
            _busy.value = true
            runCatching { repository.commitImport(p.previewId, name) }
                .onSuccess { summary ->
                    _preview.value = null
                    if (summary.idempotent) {
                        publishInfo(text(R.string.vocab_msg_idempotent))
                    } else {
                        publishSuccess(text(R.string.vocab_msg_imported, name.trim().ifBlank { "未命名词表" }, summary.validCount))
                    }
                }
                .onFailure { publishError(text(R.string.vocab_msg_rejected, it.textReason())) }
            _busy.value = false
        }
    }

    fun toggleEnabled(list: VocabularyList) {
        viewModelScope.launch {
            runCatching { repository.setEnabled(list.id, !list.enabled) }
                .onFailure { publishError(text(R.string.vocab_msg_rejected, it.textReason())) }
        }
    }

    fun deleteList(list: VocabularyList) {
        viewModelScope.launch {
            runCatching { repository.delete(list.id, LearningDataPolicy.KEEP_HISTORY) }
                .onSuccess { publishInfo(text(R.string.vocab_msg_deleted, it.deletedMembers)) }
                .onFailure { publishError(text(R.string.vocab_msg_delete_failed, it.textReason())) }
        }
    }

    fun loadTemplate() {
        preview(VocabularyImportSource(reference = "asset:vocabulary_template.csv", displayName = "示例模板.csv", detectedDelimiter = ','))
    }

    fun clearPreview() {
        _preview.value = null
    }

    fun consumeMessage() {
        _message.value = null
    }

    private fun publish(message: VocabMessage) {
        _message.value = message
    }

    private fun publishSuccess(text: String) = publish(VocabMessage(text, VocabMessageKind.SUCCESS))
    private fun publishInfo(text: String) = publish(VocabMessage(text, VocabMessageKind.INFO))
    private fun publishError(text: String) = publish(VocabMessage(text, VocabMessageKind.ERROR))

    private fun text(resId: Int, vararg args: Any?): String = application.getString(resId, *args)

    private fun Throwable.textReason(): String = message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName
}

data class VocabMessage(val text: String, val kind: VocabMessageKind)

enum class VocabMessageKind { INFO, SUCCESS, ERROR }
