package com.irm.irm.spike

import org.readium.r2.navigator.Decoration
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication

/**
 * 把真值表里的词条翻译成 Readium `Decoration`。
 *
 * 纯 JVM 的部分（href 映射）单独抽出，便于本机 unit test 验证；
 * 依赖 [Publication] 的那部分只能在设备上验证。
 */

data class DecorationPlan(
    val decorations: List<Decoration>,
    /** 真值表里有、但 Readium readingOrder 里找不到对应资源的词条。不得静默丢弃。 */
    val unresolvedWords: List<ExpectedWord>,
    /** 真值表 href -> Readium readingOrder 里实际使用的 href 字符串。 */
    val resolvedHrefs: Map<String, String>,
)

object ExpectedWordHrefResolver {

    /**
     * 真值表的 href 是 EPUB 内的相对路径（如 `OEBPS/chapter1.xhtml`），
     * 而 Readium 的 `Link.href` 可能被解析成别的形式（可能带 base 或前导 `/`）。
     *
     * 依次尝试：完全相等 -> 去掉前导 `/` 后相等 -> 以 `/<truth>` 结尾。
     * 全部失败返回 null（调用方必须把它记为 unresolved）。
     */
    fun resolve(truthHref: String, readingOrderHrefs: List<String>): String? {
        val normalized = truthHref.trim().trimStart('/')
        return readingOrderHrefs.firstOrNull { it == truthHref }
            ?: readingOrderHrefs.firstOrNull { it == normalized }
            ?: readingOrderHrefs.firstOrNull { it.endsWith("/$normalized") }
    }
}

object Irm005Decorations {

    /**
     * 构建 [Decoration] 列表。
     *
     * locator 的三个文本片段直接来自真值表的 before/highlight/after，
     * **不做任何视觉规范化**（NBSP / 软连字符 / 撇号原样下发）——
     * 这本来就是高风险类别要测的东西。
     */
    fun plan(words: List<ExpectedWord>, publication: Publication): DecorationPlan {
        val readingOrder = publication.readingOrder
        val readingOrderHrefs = readingOrder.map { it.href.toString() }

        val decorations = ArrayList<Decoration>(words.size)
        val unresolved = ArrayList<ExpectedWord>()
        val resolvedHrefs = LinkedHashMap<String, String>()

        words.forEach { word ->
            val actualHref = ExpectedWordHrefResolver.resolve(word.href, readingOrderHrefs)
            if (actualHref == null) {
                unresolved += word
                return@forEach
            }
            resolvedHrefs[word.href] = actualHref
            val link = readingOrder.first { it.href.toString() == actualHref }
            // locatorFromLink 返回可空类型（javap 确认），拿不到 locator 的词必须记为 unresolved，
            // 不能因为这次没值就被静默丢掉。
            val base = publication.locatorFromLink(link)
            if (base == null) {
                unresolved += word
                resolvedHrefs.remove(word.href)
                return@forEach
            }
            decorations += Decoration(
                id = word.id,
                locator = base.copy(
                    text = Locator.Text(
                        before = word.before,
                        highlight = word.highlight,
                        after = word.after,
                    ),
                ),
                style = IrmWordStyle(),
                extras = mapOf(
                    "irm.surface" to word.surface,
                    "irm.riskCategory" to word.riskCategory,
                    "irm.ordinalInHref" to word.ordinalInHref,
                    "irm.expectedToFail" to word.expectedToFail,
                ),
            )
        }
        return DecorationPlan(
            decorations = decorations,
            unresolvedWords = unresolved,
            resolvedHrefs = resolvedHrefs,
        )
    }
}
