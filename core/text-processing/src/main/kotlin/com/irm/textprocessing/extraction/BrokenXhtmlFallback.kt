package com.irm.textprocessing.extraction

import com.irm.domain.model.BlockKind
import com.irm.domain.model.ChapterText
import com.irm.domain.model.ProcessingDiagnostic
import com.irm.domain.model.TextBlock
import com.irm.domain.model.TextOffset

/**
 * 损坏 XHTML 的降级提取器（IRM-009 验收"broken XHTML fallback"测试路径）。
 *
 * 触发条件：[XhtmlChapterExtractor] 的 DOM 解析抛异常（畸形标签、未闭合、非法实体等）。
 * 策略：跳过结构解析，整体去标签后产出**单一段落块**，块级结构丢失，因此状态为
 * [ExtractionStatus.DEGRADED] 并附一条诊断。仍保证输出可用纯文本（下游 DefaultTextProcessor
 * 可继续跑），符合"真实数据 ≥ 声称"——宁可降级也不丢章节。
 *
 * 不引用任何 Readium / Android 类型（iron-rules §二）。
 */
internal object BrokenXhtmlFallback {

    fun extract(input: XhtmlInput): ExtractionResult {
        val decoded = HtmlEntityPreprocessor.preprocess(input.xhtml)
        val plain = stripTags(decoded)
        val status = if (plain.isBlank()) ExtractionStatus.DEGRADED else ExtractionStatus.DEGRADED

        val blocks = if (plain.isBlank()) {
            emptyList()
        } else {
            listOf(
                TextBlock(
                    text = plain,
                    startOffset = TextOffset(0),
                    kind = BlockKind.PARAGRAPH,
                ),
            )
        }

        return ExtractionResult(
            chapterText = ChapterText(
                bookId = input.bookId,
                chapterId = input.chapterId,
                resourceHref = input.resourceHref,
                language = input.language,
                blocks = blocks,
            ),
            diagnostics = listOf(
                ProcessingDiagnostic(
                    code = "BROKEN_XHTML_FALLBACK",
                    message = "XHTML 解析失败，已走去标签降级路径（块级结构丢失）",
                    context = input.resourceHref.value,
                ),
            ),
            status = status,
        )
    }

    /** 去除所有 XML/HTML 标签，保留标签间文本；脚本/样式内容也一并去掉。 */
    private fun stripTags(xhtml: String): String {
        // 先整段挖掉 script/style 内容（标签间可能含 "<" 被误判文本）
        val noScript = xhtml.replace(Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1>"), " ")
        val noTags = noScript.replace(Regex("<[^>]+>"), " ")
        return XhtmlChapterExtractor.normalizeWhitespace(noTags)
    }
}
