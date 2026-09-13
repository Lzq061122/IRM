package com.irm.irm.spike

import android.webkit.JavascriptInterface

/**
 * R3 的 JS bridge：接收 WebView 侧 `IntersectionObserver` 的**批量**可见上报。
 *
 * 回调跑在 WebView 线程（不是 main），所以这里只做一件事：把原始 JSON 交给
 * [Irm005ProbeState]（内部已同步）。任何异常都被记账而不是吞掉 —— 尖刺里
 * "没报错"和"真的没发生"必须能区分。
 */
class Irm005VisibilityBridge internal constructor(
    private val state: Irm005ProbeState,
) {

    /**
     * JS 侧：[multiple words] -> JSON。
     * `{"v":1,"href":"...","t":<ms>,"items":[{"id":"w001","ratio":1.0}, ...]}`
     */
    @JavascriptInterface
    fun onVisibleBatch(json: String) {
        try {
            state.recordRawBatch(json)
        } catch (t: Throwable) {
            state.note("onVisibleBatch 记账失败: ${t.javaClass.simpleName}: ${t.message}")
        }
    }
}
