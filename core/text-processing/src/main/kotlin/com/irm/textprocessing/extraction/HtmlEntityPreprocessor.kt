package com.irm.textprocessing.extraction

/**
 * 在交给 DOM 解析前，把 XHTML 的**非 XML 标准**命名实体转成字符。
 *
 * 只转 HTML 专有的（如 `&nbsp;` / `&copy;`），**不**碰 XML 原生五个
 *（`&amp; &lt; &gt; &quot; &apos;`）——它们留给 DOM 解析器按 XML 规则处理，
 * 避免把 `&amp;T` 误变成 `&T` 导致解析失败。
 *
 * 覆盖 IRM-004 测试语料与常见 EPUB 用到的实体即可；未收录的命名实体
 * 原样保留，若因此导致 DOM 解析失败，会走到 [BrokenXhtmlFallback] 降级。
 */
internal object HtmlEntityPreprocessor {

    private val MAP = mapOf(
        "nbsp" to "\u00A0", "copy" to "\u00A9", "reg" to "\u00AE", "trade" to "\u2122",
        "hellip" to "\u2026", "mdash" to "\u2014", "ndash" to "\u2013",
        "lsquo" to "\u2018", "rsquo" to "\u2019", "ldquo" to "\u201C", "rdquo" to "\u201D",
        "laquo" to "\u00AB", "raquo" to "\u00BB", "middot" to "\u00B7", "bull" to "\u2022",
        "sect" to "\u00A7", "para" to "\u00B6", "shy" to "\u00AD",
        "eacute" to "\u00E9", "egrave" to "\u00E8", "euml" to "\u00EB", "aacute" to "\u00E1",
        "ocirc" to "\u00F4", "ccedil" to "\u00E7", "ugrave" to "\u00F9", "ouml" to "\u00F6",
        "iuml" to "\u00EF", "ntilde" to "\u00F1", "szlig" to "\u00DF",
        "thinsp" to "\u2009", "ensp" to "\u2002", "emsp" to "\u2003",
        "larr" to "\u2190", "rarr" to "\u2192", "times" to "\u00D7", "divide" to "\u00F7",
        "alpha" to "\u03B1", "beta" to "\u03B2", "gamma" to "\u03B3", "delta" to "\u03B4",
        "euro" to "\u20AC", "pound" to "\u00A3", "yen" to "\u00A5",
    )

    fun preprocess(xhtml: String): String =
        xhtml.replace(Regex("&([a-zA-Z][a-zA-Z0-9]*);")) { m ->
            MAP[m.groupValues[1]] ?: m.value
        }
}
