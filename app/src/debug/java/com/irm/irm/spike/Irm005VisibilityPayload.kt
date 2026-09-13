package com.irm.irm.spike

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * IRM-005 R3：WebView 侧可见曝光的**批量**上报协议。
 *
 * 也是纯 JVM（不引用 android.*），便于在本机 unit test 上验证解析与统计。
 *
 * 线格式（由 `app/src/debug/assets/irm005/irm005-visibility.js` 产出）：
 * ```json
 * {"v":1,"href":"OEBPS/chapter1.xhtml","t":1700000000000,
 *  "items":[{"id":"w001","ratio":1.0},{"id":"w002","ratio":0.34}]}
 * ```
 * 一次 [VisibleBatch] = JS 侧 `IntersectionObserver` 的一次回调里聚合的所有词。
 */
data class VisibleItem(
    /** ExpectedWord.id */
    val id: String,
    /** IntersectionObserver 的 intersectionRatio；JS 未给出时为 null。 */
    val ratio: Double?,
)

data class VisibleBatch(
    val protocolVersion: Int,
    /** 产生批次时 JS 认为的当前资源 href（JS 侧只是辅助信息，判定以 Kotlin 侧为准）。 */
    val href: String?,
    val timestampMs: Long?,
    val items: List<VisibleItem>,
)

object VisibleBatchProtocol {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 解析一批上报。返回 null 表示格式非法（调用方应记为解析错误而不是静默丢弃）。
     */
    fun parse(raw: String): VisibleBatch? {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val rawItems = runCatching { root["items"]?.jsonArray }.getOrNull() ?: return null
        val items = ArrayList<VisibleItem>(rawItems.size)
        rawItems.forEach { element ->
            val obj = runCatching { element.jsonObject }.getOrNull() ?: return null
            val id = obj.optString("id") ?: return null
            items += VisibleItem(id = id, ratio = obj.optDouble("ratio"))
        }
        return VisibleBatch(
            protocolVersion = root.optInt("v") ?: 1,
            href = root.optString("href"),
            timestampMs = root.optLong("t"),
            items = items,
        )
    }

    private fun JsonObject.opt(key: String): JsonPrimitive? =
        (this[key] as? JsonPrimitive)

    private fun JsonObject.optString(key: String): String? = opt(key)?.jsonPrimitive?.content

    private fun JsonObject.optInt(key: String): Int? = optString(key)?.toIntOrNull()

    private fun JsonObject.optLong(key: String): Long? = optString(key)?.toLongOrNull()

    private fun JsonObject.optDouble(key: String): Double? = optString(key)?.toDoubleOrNull()
}
