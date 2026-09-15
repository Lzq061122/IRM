package com.irm.textprocessing.extraction

import com.irm.domain.model.BookId
import com.irm.domain.model.ChapterId
import com.irm.domain.model.ChapterText
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.ProcessingDiagnostic
import com.irm.domain.model.ResourceHref

/**
 * 纯 Kotlin 入参：XHTML 由 reader / Readium 层读成字符串后传入。
 * 提取器不持有任何 Readium / Android 类型（ADR-0002 / iron-rules §二 纯度红线）。
 */
data class XhtmlInput(
    val bookId: BookId,
    val chapterId: ChapterId,
    val resourceHref: ResourceHref,
    val language: LanguageCode,
    val xhtml: String,
)

/**
 * 一次提取的产物。
 * - [chapterText]：交给下游 DefaultTextProcessor（IRM-010）的纯文本块表示；
 * - [diagnostics]：结构性诊断（仅偏移 / 节点名，不含正文原文，规格 P）；
 * - [status]：是否走了降级路径（损坏 XHTML）。
 */
data class ExtractionResult(
    val chapterText: ChapterText,
    val diagnostics: List<ProcessingDiagnostic>,
    val status: ExtractionStatus,
)

enum class ExtractionStatus {
    /** 正常 DOM 解析提取。 */
    OK,

    /** XHTML 损坏，走了正则降级（仍产出可用纯文本，但块级结构丢失）。 */
    DEGRADED,
}
