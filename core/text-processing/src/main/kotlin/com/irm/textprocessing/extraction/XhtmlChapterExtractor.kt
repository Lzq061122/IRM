package com.irm.textprocessing.extraction

import com.irm.domain.model.BlockKind
import com.irm.domain.model.ChapterText
import com.irm.domain.model.ProcessingDiagnostic
import com.irm.domain.model.TextBlock
import com.irm.domain.model.TextOffset
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * 章节 XHTML → [ChapterText] 纯 Kotlin 提取器（IRM-009）。
 *
 * 设计红线（iron-rules §二 / ADR-0002）：本类**不引用** `org.readium.*`、
 * `android.*` / `androidx.*` / `com.irm.irm.*`。XHTML 以 [XhtmlInput.xhtml] 字符串传入，
 * 由 reader 层（[com.irm.irm.data.chapter]）负责从 Readium 取字节后调用本类。
 *
 * 块边界与 §3-B 决策（ADR-0009）：
 * 相邻块在章节纯文本中以**至少一个分隔符（空格）**隔开（[TextBlock.startOffset]
 * 设为前一块 end + 1）。下游 DefaultTextProcessor 用空格填充块间空隙，于是块边界
 * 对分词器是硬词边界——一个词永远落在单一块内，杜绝跨块级假词。
 */
object XhtmlChapterExtractor {

    fun extract(input: XhtmlInput): ExtractionResult {
        val preprocessed = HtmlEntityPreprocessor.preprocess(input.xhtml)
        val doc = try {
            parse(preprocessed)
        } catch (_: Exception) {
            return BrokenXhtmlFallback.extract(input)
        }

        val start = doc.getElementsByTagName("body").item(0) as? Element ?: doc.documentElement
        val blocks = mutableListOf<TextBlock>()
        val ctx = OffsetCtx(0)
        emitBlocks(start, blocks, ctx)

        if (blocks.isEmpty()) {
            return ExtractionResult(
                chapterText = ChapterText(
                    bookId = input.bookId,
                    chapterId = input.chapterId,
                    resourceHref = input.resourceHref,
                    language = input.language,
                    blocks = emptyList(),
                ),
                diagnostics = listOf(
                    ProcessingDiagnostic(
                        code = "NO_VISIBLE_TEXT",
                        message = "未提取到可见文本（可能整章为图片/仅隐藏节点）",
                        context = input.resourceHref.value,
                    ),
                ),
                status = ExtractionStatus.DEGRADED,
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
            diagnostics = emptyList(),
            status = ExtractionStatus.OK,
        )
    }

    // ---- 内部实现 ----

    private class OffsetCtx(var running: Int)

    private fun parse(xhtml: String): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        factory.isValidating = false
        // 关掉外部实体/DTD 加载，避免网络访问与实体注入；各实现可能不支持这些 feature，忽略异常。
        runCatching { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        factory.isExpandEntityReferences = false
        val builder = factory.newDocumentBuilder()
        return builder.parse(InputSource(StringReader(xhtml)))
    }

    /**
     * 递归发射块：先发射本节点自身的"直接内联文本"块（若有），
     * 再对**块级**子节点递归（内联子节点已被父块的内联收集覆盖，不再单独处理）。
     * 隐藏节点整棵跳过（不发射、不下降）。
     */
    private fun emitBlocks(node: Element, out: MutableList<TextBlock>, ctx: OffsetCtx) {
        if (isHidden(node)) return
        val own = gatherInlineText(node)
        if (own.isNotEmpty()) {
            val start = ctx.running
            out += TextBlock(text = own, startOffset = TextOffset(start), kind = kindOf(node))
            ctx.running = start + own.length + 1 // +1 = 块间分隔符空隙（DefaultTextProcessor 填空格）
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            val c = children.item(i)
            if (c !is Element) continue
            if (isIgnorable(c)) continue
            if (isBlockLevel(c)) emitBlocks(c, out, ctx)
            // 内联子节点：文本已由祖先的 gatherInlineText 收集，跳过避免重复
        }
    }

    /** 收集本节点下、且不在任何块级后代内的内联文本（块间/换行补一个空格）。 */
    private fun gatherInlineText(el: Element): String {
        val sb = StringBuilder()
        val nodes = el.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            when {
                n.nodeType == Node.TEXT_NODE -> sb.append(n.nodeValue)
                n is Element -> {
                    if (isHidden(n) || isIgnorable(n)) continue
                    when {
                        isLineBreak(n) -> {
                            if (sb.isNotEmpty() && !sb.endsWith(' ')) sb.append(' ')
                            // <br> 视作换行/词边界：补空格，不入子树
                        }
                        isBlockLevel(n) -> {
                            if (sb.isNotEmpty() && !sb.endsWith(' ')) sb.append(' ')
                            // 不下降：块级子节点由 emitBlocks 单独成块
                        }
                        else -> sb.append(gatherInlineText(n))
                    }
                }
            }
        }
        return normalizeWhitespace(sb.toString())
    }

    private fun isHidden(el: Element): Boolean {
        if (el.hasAttribute("hidden")) return true
        if (el.getAttribute("aria-hidden").equals("true", ignoreCase = true)) return true
        val style = el.getAttribute("style").lowercase()
        if (style.contains("display:none") || style.contains("display: none")) return true
        if (style.contains("visibility:hidden")) return true
        return false
    }

    private fun kindOf(el: Element): BlockKind = when (el.tagName.lowercase()) {
        in HEADINGS -> BlockKind.HEADING
        "li" -> BlockKind.LIST_ITEM
        "blockquote" -> BlockKind.QUOTE
        "aside" -> BlockKind.FOOTNOTE
        "nav" -> BlockKind.NAVIGATION
        else -> BlockKind.PARAGRAPH
    }

    private val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")

    private val BLOCK_LEVEL = setOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6",
        "li", "blockquote", "pre", "figure", "figcaption",
        "dd", "dt", "td", "th", "caption", "aside", "nav",
        "div", "section", "article", "header", "footer", "address",
        "ul", "ol", "dl", "tr", "table",
    )

    private val LINE_BREAK = setOf("br")

    private val IGNORABLE = setOf(
        "script", "style", "head", "meta", "link", "title", "template", "noscript",
    )

    private fun isBlockLevel(el: Element): Boolean = el.tagName.lowercase() in BLOCK_LEVEL
    private fun isLineBreak(el: Element): Boolean = el.tagName.lowercase() in LINE_BREAK
    private fun isIgnorable(el: Element): Boolean = el.tagName.lowercase() in IGNORABLE

    internal fun normalizeWhitespace(s: String): String =
        s.replace(Regex("[\\s\u00A0]+"), " ").trim()
}
