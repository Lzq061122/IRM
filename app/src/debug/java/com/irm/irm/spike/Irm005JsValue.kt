package com.irm.irm.spike

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive

/**
 * Readium 的 `evaluateJavascript` 走 Android WebView 的同名 API，
 * 返回值是 **JSON 编码**的：JS 返回字符串时，拿到的是带引号并转义过的字符串。
 * 这个规一化函数两种形态都吃（读 Readium 源码未能确认它是否已经解了一层，
 * 所以这里不猜、两边兼容）。
 *
 * 纯 JVM，便于本机 unit test 验证。
 */
object JsResultNormalizer {

    fun normalize(raw: String?): String? {
        val value = raw?.trim() ?: return null
        if (value == "null" || value.isEmpty()) return null
        if (value.length >= 2 && value.startsWith('"') && value.endsWith('"')) {
            return runCatching { Json.parseToJsonElement(value).jsonPrimitive.content }.getOrNull()
                ?: value.trim('"')
        }
        return value
    }
}
