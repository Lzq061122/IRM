package com.irm.domain.ports

import com.irm.domain.model.DeleteListResult
import com.irm.domain.model.ImportPreview
import com.irm.domain.model.ImportSummary
import com.irm.domain.model.LearningDataPolicy
import com.irm.domain.model.ListId
import com.irm.domain.model.PreviewId
import com.irm.domain.model.VocabularyImportSource

/**
 * 词表导入与版本管理（规格 E5/IRM-012）。
 *
 * 修改词表 = 新建 revision，不原地覆盖；历史事件不改写。
 */
interface VocabularyListRepository {

    suspend fun previewImport(source: VocabularyImportSource): ImportPreview

    suspend fun commitImport(previewId: PreviewId, name: String): ImportSummary

    suspend fun setEnabled(listId: ListId, enabled: Boolean)

    /** 默认保留历史事件，可选清除相关学习记录（规格 E5）。 */
    suspend fun delete(listId: ListId, learningDataPolicy: LearningDataPolicy): DeleteListResult
}
