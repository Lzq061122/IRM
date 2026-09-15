package com.irm.textprocessing.extraction

import com.irm.domain.model.BlockKind
import com.irm.domain.model.ChapterText
import com.irm.domain.model.ResourceHref
import com.irm.domain.model.TextOffset

/**
 * 章节内稳定锚点（IRM-009 §3-B / ADR-0009）。
 *
 * 锚点按 (resourceHref, blockIndex, inBlockOffset) 建模，**绝不允许跨块级**：
 * 一个词永远落在单一 TextBlock 内。这直接封堵 IRM-005 实测的 Readium
 * `Locator.Text` 跨 `<p>` 拼接（green + house → greenhouse）假词问题——
 * 否则会把读者没看过的"词"计入证据，违反语义铁律（iron-rules §一.1）。
 *
 * 注意：本锚点只提供"章节内偏移 ↔ 块内坐标"的确定性映射。
 * 最终落到 Readium Locator（CFI / progression）属于 reader 适配层（IRM-013/014），
 * 不在此处声称已实现（iron-rules §三.1 验收红线）。
 */
data class ChapterAnchor(
    val resourceHref: ResourceHref,
    val blockIndex: Int,
    val inBlockOffset: Int,
    val length: Int,
    val blockKind: BlockKind,
) {
    init {
        require(blockIndex >= 0) { "blockIndex 不能为负" }
        require(inBlockOffset >= 0) { "inBlockOffset 不能为负" }
        require(length > 0) { "length 必须为正" }
    }
}

/**
 * 章节绝对字符偏移 → 锚点（定位到所属块）。
 * 越界、或落在块间分隔符（块之间的空格）上返回 null。
 */
fun ChapterText.anchorAt(absOffset: Int): ChapterAnchor? {
    if (absOffset < 0) return null
    blocks.forEachIndexed { i, b ->
        val start = b.startOffset.value
        val end = start + b.text.length
        if (absOffset in start until end) {
            return ChapterAnchor(
                resourceHref = resourceHref,
                blockIndex = i,
                inBlockOffset = absOffset - start,
                length = 1,
                blockKind = b.kind,
            )
        }
    }
    return null
}

/**
 * 锚点 → 章节绝对偏移。若锚点与当前块结构不一致
 * （块索引越界 / 类型不符 / 偏移越出块内文本）返回 null。
 * 这是"锚点不跨块"的可验证保证：resolve 必须回到同一块的同一字符。
 */
fun ChapterText.resolveAnchor(anchor: ChapterAnchor): TextOffset? {
    if (anchor.blockIndex !in blocks.indices) return null
    val b = blocks[anchor.blockIndex]
    if (b.kind != anchor.blockKind) return null
    if (anchor.inBlockOffset < 0 || anchor.inBlockOffset + anchor.length > b.text.length) return null
    return TextOffset(b.startOffset.value + anchor.inBlockOffset)
}
