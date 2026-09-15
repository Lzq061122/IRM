package com.irm.irm.data.chapter

import com.irm.domain.model.Book
import com.irm.domain.model.Chapter
import com.irm.domain.model.ChapterId
import com.irm.domain.model.ChapterText
import com.irm.domain.model.ProcessingDiagnostic

/**
 * IRM-009 章节抽取的端口集合（data 层，ADR-0002：data 实现 domain 抽象）。
 *
 * 与 [com.irm.irm.data.publication.ImportPorts] 同构：**Android/Readium 类型止步于实现类**，
 * 编排逻辑可以纯 JVM 单测——"抽取是否幂等 / 资源缺失时是否给出可解释状态"这类
 * 最容易自欺的行为，必须能被单测证明，不能只靠设备上点一遍。
 *
 * ⚠️ 语义铁律（iron-rules §一.2）：本层只产出**文本事实** [ChapterText]，
 * **绝不产生** `ENCOUNTER_CONFIRMED`。预处理/预抽取不算"读者看到了这个词"。
 */

/**
 * 读取 spine 资源的字节。
 *
 * 返回 `null` 表示资源不存在或不可读（而不是抛异常），让调用方把"为什么没文本"
 * 落成可解释的状态而不是一句笼统的失败。
 */
interface ChapterResourceReader {
    suspend fun read(spineIndex: Int, resourceHref: String): ByteArray?
}

/** 章节抽取状态。与 [com.irm.textprocessing.extraction.ExtractionStatus] 的关系见 [DefaultChapterTextExtractor]。 */
enum class ChapterExtractionStatus {
    /** 正常 DOM 解析抽取。 */
    OK,

    /** XHTML 损坏，走了正则降级：仍有可用文本，但块级结构不可信。 */
    DEGRADED,

    /** spine 条目不是 XHTML（图片/字体等），不参与正文抽取。 */
    SKIPPED_NOT_XHTML,

    /** 资源读不到（spine 指向容器内不存在的文件）。 */
    FAILED_MISSING_RESOURCE,

    /** 读取抛异常（容器损坏 / 解压失败）。 */
    FAILED_UNREADABLE,
}

/**
 * 一章的抽取结果。
 *
 * [diagnostics] 只含结构性信息（偏移、节点名、media type），
 * **不得含正文原文**（规格 P 隐私红线）。
 */
data class ChapterExtractionOutcome(
    val chapterId: ChapterId,
    val status: ChapterExtractionStatus,
    val chapterText: ChapterText?,
    val diagnostics: List<ProcessingDiagnostic> = emptyList(),
) {
    /** 是否有可交给下游 IRM-010 处理的文本。降级文本也算可用。 */
    val isUsable: Boolean get() = chapterText != null && chapterText.blocks.isNotEmpty()
}

/**
 * 章节文本抽取器（IRM-009 的对外能力）。
 *
 * 输入是 domain 的 [Book] / [Chapter]（落库结构），输出纯文本块表示 [ChapterText]，
 * 全程不出现 Readium 类型。
 */
interface ChapterTextExtractor {
    suspend fun extract(chapter: Chapter, book: Book): ChapterExtractionOutcome

    suspend fun extractAll(book: Book, chapters: List<Chapter>): List<ChapterExtractionOutcome>
}
