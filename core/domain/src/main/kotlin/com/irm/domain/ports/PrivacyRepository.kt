package com.irm.domain.ports

import com.irm.domain.model.BookId
import com.irm.domain.model.ClearResult
import com.irm.domain.model.ExportOptions
import com.irm.domain.model.ExportResult

/**
 * 隐私与删除（规格 P / IRM-023）。
 *
 * 删除语义：先事务标记/删除，再清文件与缓存，最后重建投影；
 * 任一步失败都不能留下"UI 显示已清除但库里还在"的状态。
 */
interface PrivacyRepository {

    /** 清除单本书的学习记录（事件 + occurrence + 受影响词状态重建）。 */
    suspend fun clearBookLearningData(bookId: BookId): ClearResult

    suspend fun clearAllLearningData(): ClearResult

    /** 仅用户主动操作触发；默认不含原句与书名。 */
    suspend fun exportResearchData(options: ExportOptions): ExportResult
}
