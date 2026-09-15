package com.irm.irm.data.chapter

import com.irm.domain.model.Book
import com.irm.domain.model.Chapter
import com.irm.domain.model.ProcessingDiagnostic
import com.irm.textprocessing.extraction.ExtractionStatus
import com.irm.textprocessing.extraction.XhtmlChapterExtractor
import com.irm.textprocessing.extraction.XhtmlInput
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * IRM-009 的抽取编排：Readium 字节 → XHTML 字符串 → 纯 Kotlin 内核 [XhtmlChapterExtractor]。
 *
 * 本类**不含** Readium / Android 类型：读字节走 [ChapterResourceReader]，
 * 抽取走 `core:text-processing`。因此可以用假 reader 在纯 JVM 下测编排语义。
 *
 * 范围边界（写清楚，避免"看起来实现了"）：
 * - 产出 [ChapterText] 与 [ChapterExtractionStatus] / 诊断，**不落库**；
 *   `chapters.processing_status` / `text_hash` / `token_count` 的写入语义
 *   （hash 对什么算、tokenCount 指抽取 token 还是 occurrence）归 IRM-013 的章节缓存一次定清，
 *   此处不预先写一个没有消费者的口径。
 * - 不产生任何 encounter 事件（iron-rules §一.2）。
 */
class DefaultChapterTextExtractor(
    private val reader: ChapterResourceReader,
) : ChapterTextExtractor {

    override suspend fun extract(chapter: Chapter, book: Book): ChapterExtractionOutcome {
        if (!isXhtml(chapter.mediaType)) {
            return ChapterExtractionOutcome(
                chapterId = chapter.id,
                status = ChapterExtractionStatus.SKIPPED_NOT_XHTML,
                chapterText = null,
                diagnostics = listOf(
                    ProcessingDiagnostic(
                        code = "NOT_XHTML",
                        message = "spine 条目不是 XHTML，跳过文本抽取",
                        context = chapter.mediaType,
                    ),
                ),
            )
        }

        val bytes = try {
            reader.read(chapter.spineIndex, chapter.resourceHref.value)
        } catch (t: Throwable) {
            return failed(chapter, ChapterExtractionStatus.FAILED_UNREADABLE, t)
        }
        if (bytes == null) {
            return ChapterExtractionOutcome(
                chapterId = chapter.id,
                status = ChapterExtractionStatus.FAILED_MISSING_RESOURCE,
                chapterText = null,
                diagnostics = listOf(
                    ProcessingDiagnostic(
                        code = "RESOURCE_MISSING",
                        // context 只放 href（结构性信息），不放正文。
                        message = "spine 引用的资源读不到（可能在容器里不存在）",
                        context = chapter.resourceHref.value,
                    ),
                ),
            )
        }

        val result = XhtmlChapterExtractor.extract(
            XhtmlInput(
                bookId = book.id,
                chapterId = chapter.id,
                resourceHref = chapter.resourceHref,
                language = book.language,
                xhtml = decodeXhtml(bytes),
            ),
        )

        return ChapterExtractionOutcome(
            chapterId = chapter.id,
            status = when (result.status) {
                ExtractionStatus.OK -> ChapterExtractionStatus.OK
                ExtractionStatus.DEGRADED -> ChapterExtractionStatus.DEGRADED
            },
            chapterText = result.chapterText,
            diagnostics = result.diagnostics,
        )
    }

    override suspend fun extractAll(
        book: Book,
        chapters: List<Chapter>,
    ): List<ChapterExtractionOutcome> = chapters.map { extract(it, book) }

    private fun failed(
        chapter: Chapter,
        status: ChapterExtractionStatus,
        cause: Throwable,
    ): ChapterExtractionOutcome = ChapterExtractionOutcome(
        chapterId = chapter.id,
        status = status,
        chapterText = null,
        diagnostics = listOf(
            ProcessingDiagnostic(
                code = "RESOURCE_UNREADABLE",
                message = "读取 spine 资源时出错：${cause.javaClass.simpleName}",
                // 只记异常类型，不记 message —— 避免把容器内路径/正文带进诊断。
                context = chapter.resourceHref.value,
            ),
        ),
    )

    /** spine 里只有文本资源参与抽取；图片/字体/CSS 一律跳过。 */
    internal fun isXhtml(mediaType: String): Boolean {
        val value = mediaType.substringBefore(';').trim().lowercase()
        return value == "application/xhtml+xml" || value == "text/html" || value == "application/html"
    }

    /**
     * 字节 → 字符串：先看 BOM，再看 XML 声明里的 encoding，最后回落 UTF-8。
     *
     * EPUB 规范允许 UTF-8/UTF-16，现实语料里还混着只写 GBK 声明的野文件；
     * 直接按 UTF-8 硬解会把整章变成乱码，且不会报错（最坏的一类失败）。
     */
    internal fun decodeXhtml(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8).trimBom()
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, StandardCharsets.UTF_16LE).trimBom()
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, StandardCharsets.UTF_16BE).trimBom()
            }
            // 无 BOM 的 UTF-16：XML 声明首字符必为 '<'，据此判端序（否则会被当成 UTF-8 解成乱码）。
            if (bytes[0] == '<'.code.toByte() && bytes[1] == 0x00.toByte()) {
                return String(bytes, StandardCharsets.UTF_16LE).trimBom()
            }
            if (bytes[0] == 0x00.toByte() && bytes[1] == '<'.code.toByte()) {
                return String(bytes, StandardCharsets.UTF_16BE).trimBom()
            }
        }
        val head = String(bytes, 0, minOf(256, bytes.size), StandardCharsets.UTF_8)
        val declared = ENCODING_DECL.find(head)?.groupValues?.getOrNull(1)
        val charset = declared
            ?.let { runCatching { Charset.forName(it) }.getOrNull() }
            ?: StandardCharsets.UTF_8
        return String(bytes, charset).trimBom()
    }

    private fun String.trimBom(): String = removePrefix(BOM)

    private companion object {
        const val BOM = "\uFEFF"
        val ENCODING_DECL = Regex("""encoding\s*=\s*["']([A-Za-z0-9_.\-]+)["']""")
    }
}
