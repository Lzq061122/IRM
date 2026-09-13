package com.irm.irm.spike

import org.readium.r2.navigator.html.HtmlDecorationTemplate
import org.readium.r2.navigator.html.HtmlDecorationTemplates

/**
 * IRM-005 方案 A（装饰点击法）的 instrument 常量与模板。
 *
 * 关键事实（读 Readium 3.0.0 的 AAR 与 `assets/readium/scripts/readium-reflowable.js` 得来）：
 * 1. 内部注入的 JS 接口名是 **`Android`**（`R2BasicWebView` 注册；reflowable.js 里调用
 *    `Android.onDecorationActivated(...)` / `Android.onTap(...)`）。
 *    **我们的 bridge 必须另取名字，不能叫 Android**，否则冲突。
 * 2. 装饰节点由 JS 生成到一个 `#r2-decoration-N` 容器里，每个装饰是一棵
 *    `div[绝对定位] > <我们 element 产出的 span>`，**挂在 body 上、不进入正文流**。
 *    因此透明模板不会改变排版（验收项 A4 的结构性前提）。
 * 3. 点击不是靠 DOM click target，而是 reflowable.js 在 document 的 click 事件里
 *    按坐标对所有装饰的 `getBoundingClientRect()` 做命中测试，
 *    命中的装饰 id 回传给 Kotlin 的 `DecorableNavigator.Listener`。
 */
object Irm005Instrument {

    /** decoration group 名。 */
    const val DECORATION_GROUP = "irm-words"

    /** 注入到 WebView 的 JS interface 名。**必须不等于 "Android"**（Readium 内部占用）。 */
    const val JS_BRIDGE_NAME = "IRM005"

    /** 装饰 span 的 data 属性：携带 ExpectedWord.id。 */
    const val WORD_ID_ATTRIBUTE = "data-irm-id"

    /** 装饰 span 的 class。仅用于 JS 端度量，不承载任何视觉样式。 */
    const val WORD_CLASS = "irm-w"

    /**
     * 装饰样式表：**故意为空**。
     *
     * 任何非空规则都可能影响排版，而本尖刺的 A4 要求"instrument 前后 DOM 度量无变化"。
     * Readium 的 `registerDecorationTemplates` 在 stylesheet 为空时不会插入 `<style>` 节点，
     * 因此这里是真正的零副作用。
     */
    const val DECORATION_STYLESHEET = ""

    fun wordElementHtml(decorationId: String): String =
        """<span class="$WORD_CLASS" $WORD_ID_ATTRIBUTE="${escapeHtmlAttribute(decorationId)}"></span>"""

    fun htmlDecorationTemplate(): HtmlDecorationTemplate = HtmlDecorationTemplate(
        layout = HtmlDecorationTemplate.Layout.BOUNDS,
        width = HtmlDecorationTemplate.Width.WRAP,
        element = { decoration -> wordElementHtml(decoration.id) },
        stylesheet = DECORATION_STYLESHEET,
    )

    fun decorationTemplates(): HtmlDecorationTemplates = HtmlDecorationTemplates {
        set(IrmWordStyle::class, htmlDecorationTemplate())
    }

    /** 把字符串安全放进 HTML 双引号属性里。id 来自真值表，仍需防御。 */
    fun escapeHtmlAttribute(value: String): String = buildString {
        value.forEach { ch ->
            when (ch) {
                '"' -> append("&quot;")
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
