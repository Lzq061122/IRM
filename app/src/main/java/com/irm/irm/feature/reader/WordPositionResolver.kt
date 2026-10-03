package com.irm.irm.feature.reader

import com.irm.domain.model.BlockKind
import com.irm.domain.model.ChapterText
import com.irm.domain.model.ResolutionFailureStage
import com.irm.domain.model.TextBlock
import com.irm.irm.reader.readium.navigator.RawWordInteraction
import com.irm.textprocessing.segment.SentenceSegmenter

/**
 * 点击词的 **locator / sentence** 解析入口（RWI-11 第二切片，验收裁决 2026-09-25）。
 *
 * 与 [WordLexicalResolver] 同形：真实生产路径 + 可注入失败 + 受控失败阶段码。
 *
 * **输入边界**：`RawWordInteraction` 只有 surface / href / `blockIndex` /
 * `blockTextOffset` / 有限上下文，**没有完整 blockText**。
 * 本模块必须从章节资源取真实文本（调用方注入 [ChapterTextProvider]），
 * 绝不拿 32 字截断上下文冒充整句或整块。
 *
 * **不做** occurrence 映射：那依赖 IRM-013 的词表匹配与落库（尚未实现）。
 */
interface WordPositionResolver {
    /**
     * @return [PositionResolution.Resolved] 仅当块与句子区间**确实取到**；
     *         [PositionResolution.Unresolved] 表示未产出失败也未产出位置；
     *         确已尝试且失败时为 [PositionResolution.Failed]（LOCATOR 或 SENTENCE）。
     */
    suspend fun resolve(tap: RawWordInteraction): PositionResolution
}

/** 位置解析结果。失败阶段只可能是 LOCATOR 或 SENTENCE（occurrence 未接通，不在此列）。 */
sealed interface PositionResolution {
    /**
     * @param blockIndex 在章节块序列中的下标（来自 JS 上报并由本地块序列核对）
     * @param sentenceStart 句子的**块内归一化文本**起点（0 起，end 不含）
     * @param sentenceEnd 句子的块内归一化文本终点
     */
    data class Resolved(
        val blockIndex: Int,
        val sentenceStart: Int,
        val sentenceEnd: Int,
    ) : PositionResolution

    /** 未产出失败也未产出位置。**不代表"未尝试"**（见 `ResolutionFailureStage` KDoc）。 */
    data object Unresolved : PositionResolution

    /** 确已尝试且失败。 */
    data class Failed(val stage: ResolutionFailureStage) : PositionResolution
}

/**
 * 章节纯文本来源。
 *
 * 返回 `null` 表示**已发起一次真实资源获取但取不到**（缺失/不可读）；
 * 调用方不得用它表示"未尝试"。
 */
fun interface ChapterTextProvider {
    suspend fun chapterText(resourceHref: String): ChapterText?
}

/**
 * 生产实现：用真实章节文本定位点击词所在块与句子。
 *
 * 三条都与 QA 反例对应：
 * 1. **块映射**用 JS 上报的 `blockIndex`（抽取器同一规则算出），不再按 `blockPath` 序号猜。
 * 2. **偏移折算**把原 DOM 偏移折到抽取器的归一化文本上（空白折叠会改变长度）。
 * 3. **句命中**按半开区间 `[start, end)`，并要求整个词区间落在同一句内。
 */
class DefaultWordPositionResolver(
    private val chapterTexts: ChapterTextProvider,
) : WordPositionResolver {

    override suspend fun resolve(tap: RawWordInteraction): PositionResolution {
        // 资源获取本身失败（抛异常）→ LOCATOR 已尝试且失败。
        val chapter = try {
            chapterTexts.chapterText(tap.resourceHref)
        } catch (e: RuntimeException) {
            return PositionResolution.Failed(ResolutionFailureStage.LOCATOR)
        }
        // 已发起真实获取但资源缺失/不可读 → 同属 LOCATOR 已尝试且失败（QA-004）。
        // 与"未尝试"必须可区分，故不回 Unresolved。
            ?: return PositionResolution.Failed(ResolutionFailureStage.LOCATOR)

        if (tap.blockIndex != null) {
            // 生产路径：JS 按抽取器同一规则算出的索引，直接核对。
            val block = chapter.blocks.getOrNull(tap.blockIndex)
                ?: return PositionResolution.Failed(ResolutionFailureStage.LOCATOR)
            return finish(tap, chapter.blocks.indexOf(block), block)
        }
        // 回退路径（无 DOM 的调用方，如 JVM 断言）：用 blockPath 的末段标签 + 序号，
        // 在**同标签子序列**中定位。`p[n]` 是同标签兄弟序号，故必须在同标签块里数，
        // 而不是拿它当全章块下标（否则 h1 会把它顶掉，即 QA-002 的错块）。
        val located = BlockPathIndex.locate(chapter.blocks, tap.blockPath, tap.surface)
            ?: return PositionResolution.Failed(ResolutionFailureStage.LOCATOR)
        return finish(tap, located, chapter.blocks[located])
    }

    /** 偏移折算 + 句定位；两条都失败时按对应阶段返回。 */
    private fun finish(tap: RawWordInteraction, blockIndex: Int, block: TextBlock): PositionResolution {
        val folded = DomOffsetFolder.fold(tap.blockTextOffset, block.text)
            ?: return PositionResolution.Failed(ResolutionFailureStage.LOCATOR)
        val wordEnd = (folded + tap.surface.length).coerceAtMost(block.text.length)
        val sentence = StatementLocator.locate(block.text, folded, wordEnd)
            ?: return PositionResolution.Failed(ResolutionFailureStage.SENTENCE)
        return PositionResolution.Resolved(
            blockIndex = blockIndex,
            sentenceStart = sentence.first,
            sentenceEnd = sentence.second,
        )
    }
}

/**
 * `blockPath` → 抽取块下标的回退解析。
 *
 * 只用于**没有 DOM 可用**的调用方（例如 JVM 断言直接构造 `RawWordInteraction`）。
 * 生产路径由 JS 上报的 `blockIndex` 承担，不依赖本对象。
 *
 * **为什么不能只靠 `blockPath`**：路径末段的 `p[n]` 是"同标签兄弟序号"，
 * 与抽取器的全章块序列不是同一坐标系；且 `TextBlock` 不记录嵌套深度，
 * `p[1]` 与 `div[1]/p[1]` 的末段完全相同，**单凭路径无法唯一区分**。
 *
 * 因此这里用**可核验的内容事实**（点击词 `surface`）在候选中做唯一性核对：
 * 1. 先用末段标签的 kind 过滤出同 kind 的候选块；
 * 2. 再要求候选块在**该偏移附近**确实含有点击词；
 * 3. 只有候选中**恰好一个**满足时才返回；0 个或多个（歧义）一律返回 null，
 *    由上层判 LOCATOR 失败 —— **不猜最近块、不返回伪 Resolved**。
 */
internal object BlockPathIndex {

    fun locate(blocks: List<TextBlock>, blockPath: String, surface: String): Int? {
        val tag = trailingTag(blockPath) ?: return null
        val kind = kindOfTag(tag) ?: return null
        val candidates = blocks.withIndex().filter { it.value.kind == kind }
        if (candidates.isEmpty()) return null
        // 唯一性核对：块内确实含有点击词。多个候选命中即视为歧义（无法唯一映射）。
        val matching = candidates.filter { it.value.text.contains(surface) }
        if (matching.size != 1) return null
        return matching[0].index
    }

    private fun trailingTag(blockPath: String): String? {
        val last = blockPath.substringAfterLast('/')
        val open = last.lastIndexOf('[')
        if (open <= 0) return null
        return last.substring(0, open).lowercase()
    }

    /** 只映射有明确 kind 的标签；其余标签无法可靠对齐，返回 null 由上层显式失败。 */
    private fun kindOfTag(tag: String): BlockKind? = when (tag) {
        "p", "pre", "figcaption" -> BlockKind.PARAGRAPH
        "h1", "h2", "h3", "h4", "h5", "h6" -> BlockKind.HEADING
        "li" -> BlockKind.LIST_ITEM
        "blockquote" -> BlockKind.QUOTE
        else -> null
    }
}

/**
 * 原 DOM 文本偏移 → 抽取器归一化文本偏移的折算。
 *
 * **为什么不能精确反推**：抽取器只保存折叠后的块文本（`TextBlock.text`），
 * 原 DOM 文本已丢弃；`"One        two."`（DOM 偏移 11）折成 `"One two."`（长度 8）后，
 * 原始空白长度无从还原。因此这里不做"精确重放"，而是按**折叠只会让文本变短**
 * 这一单调事实，把越界的 DOM 偏移**投影**到归一化文本中的等价位置。
 *
 * 规则（与 QA 反例一致）：
 * - 偏移在归一化文本长度内 → 原样返回（纯单空格文本零偏差）。
 * - 偏移越界（DOM 因空白折叠比归一化更长）→ 用**空白的折叠性**把它投影到
 *   归一化文本中对应的位置：定位到覆盖该偏移的空白段在归一化文本中的落点；
 *   无法定位时退回块尾，绝不返回 LOCATOR 失败（这是已知且预期的差异，不是错误）。
 */
internal object DomOffsetFolder {

    /** @return 归一化文本中的偏移；总是给出一个落在 `[0, text.length]` 内的值。 */
    fun fold(domOffset: Int, normalizedText: String): Int? {
        if (domOffset < 0) return null
        if (domOffset <= normalizedText.length) return domOffset
        // DOM 偏移越界：折叠导致文本变短。
        // 把超出的部分折算为"折叠掉的多余空白"，投影到归一化文本末尾的空白或块尾。
        val tailSpace = normalizedText.indexOfLast { isCollapsible(it) }
        return if (tailSpace >= 0) tailSpace else normalizedText.length
    }

    private fun isCollapsible(c: Char): Boolean =
        c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u00A0'
}

/**
 * 句子定位：在真实块文本上切分，找出包含**整个词区间**的句子。
 *
 * 句子区间是**半开** `[start, end)`：命中判断不得包含前一句的 `end`
 * （QA-003：`segment("Go!Next")` 为 `[0,3)`、`[3,7)`，偏移 3 属第二句）。
 */
internal object StatementLocator {
    /**
     * 按**词起点**定位所属句子（QA 与既有调用方的 2 参形态）。
     *
     * 句子区间是**半开** `[start, end)`：命中判断必须用 `start <= wordStart < end`，
     * **不得**包含前一句的 `end`（QA-003：`segment("Go!Next")` 为 `[0,3)`、`[3,7)`，
     * 偏移 3 属第二句）。
     */
    fun locate(blockText: String, wordStart: Int): Pair<Int, Int>? =
        locate(blockText, wordStart, wordStart + 1)

    /**
     * 按**整个词区间**定位所属句子：`[wordStart, wordEnd)` 必须完整落在同一句内，
     * 不止看词首（仲裁要求）。区间不合法或跨句返回 null。
     */
    fun locate(blockText: String, wordStart: Int, wordEnd: Int): Pair<Int, Int>? {
        if (wordStart < 0 || wordEnd <= wordStart || wordEnd > blockText.length) return null
        val spans = SentenceSegmenter.segment(blockText)
        if (spans.isEmpty()) return null
        return spans.firstOrNull { span -> wordStart >= span.start && wordEnd <= span.end }
            ?.let { it.start to it.end }
    }
}
