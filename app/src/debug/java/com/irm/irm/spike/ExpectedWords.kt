package com.irm.irm.spike

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * IRM-005 的真值表模型与解析。
 *
 * 设计约束：
 * - 本文件必须是**纯 JVM**（不引用 android.* / androidx.* / Readium），
 *   否则本机 unit test 无法验证解析与统计口径。
 * - 解析只用 kotlinx.serialization 的 JSON 树 API（已经在 app 的编译期 classpath 上，
 *   经 core/domain 的 api(kotlinx-serialization-json) 传递而来），不引入新依赖。
 *
 * 字段口径与 `spikes/readium-word-interaction/corpus/` 下 expected-words 系列 json 的
 * `meta.fieldDefinitions` 完全一致。
 *
 * （注意：Kotlin 的块注释是**可嵌套**的，所以注释正文里绝对不能出现"斜杠星号"字面量，
 *  例如 glob 写法 corpus/星号.json 会把后面的代码全吞成注释，最后只报一句 Unclosed comment。）
 */
data class ExpectedWord(
    val id: String,
    val bookId: String,
    val href: String,
    val ordinalInHref: Int,
    val surface: String,
    val before: String,
    val highlight: String,
    val after: String,
    val crossesInlineTag: Boolean,
    val riskCategory: String,
    val expectedToFail: Boolean,
)

/**
 * 一张真值表。
 *
 * 统计口径（与派单 §4 A1 对齐）：
 * - `denominator` = `expectedToFail == false` 的条目：这些才进 tap 准确率的分母。
 * - `expectedFailures` = `expectedToFail == true` 的条目（crossBlockFalseMatch 越界探针），
 *   判据取反：**定位不到才算通过**，定位到 = 越界误匹配缺陷。
 */
class ExpectedWordsTable(val words: List<ExpectedWord>) {

    val totalCount: Int get() = words.size

    val denominator: List<ExpectedWord> get() = words.filter { !it.expectedToFail }

    val expectedFailures: List<ExpectedWord> get() = words.filter { it.expectedToFail }

    fun byId(id: String): ExpectedWord? = words.firstOrNull { it.id == id }

    fun riskCategoryCounts(): Map<String, Int> = words.groupingBy { it.riskCategory }.eachCount()

    fun hrefs(): Set<String> = words.mapTo(mutableSetOf()) { it.href }
}

/** 解析失败时抛出，附带出错的 JSON 路径，便于定位。 */
class ExpectedWordsParseException(message: String, cause: Throwable? = null) :
    IllegalArgumentException(message, cause)

object ExpectedWordsParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String): ExpectedWordsTable {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }
            .getOrElse { throw ExpectedWordsParseException("根节点不是 JSON object", it) }

        val array = root.optArray("words")
            ?: throw ExpectedWordsParseException("缺少 words 数组")

        val parsed = ArrayList<ExpectedWord>(array.size)
        array.forEachIndexed { index, element ->
            parsed += parseWord(index, element)
        }
        return ExpectedWordsTable(parsed)
    }

    private fun parseWord(index: Int, element: JsonElement): ExpectedWord {
        val obj = runCatching { element.jsonObject }
            .getOrElse { throw ExpectedWordsParseException("words[$index] 不是 object", it) }
        return try {
            ExpectedWord(
                id = obj.reqString("id", index),
                bookId = obj.reqString("bookId", index),
                href = obj.reqString("href", index),
                ordinalInHref = obj.optInt("ordinalInHref") ?: 0,
                surface = obj.reqString("surface", index),
                before = obj.optString("before") ?: "",
                highlight = obj.reqString("highlight", index),
                after = obj.optString("after") ?: "",
                crossesInlineTag = obj.optBoolean("crossesInlineTag") ?: false,
                riskCategory = obj.optString("riskCategory") ?: "baseline",
                expectedToFail = obj.optBoolean("expectedToFail") ?: false,
            )
        } catch (e: IllegalStateException) {
            throw ExpectedWordsParseException("words[$index] 字段缺失或非标量：$e", e)
        }
    }

    private fun JsonObject.reqString(key: String, index: Int): String =
        (optString(key) ?: throw IllegalStateException(key))
            .also { if (key == "id" && it.isBlank()) error("words[$index].id 为空") }

    private fun JsonObject.optString(key: String): String? {
        val value = this[key] ?: return null
        if (value !is JsonPrimitive) return null
        return value.jsonPrimitive.content
    }

    private fun JsonObject.optInt(key: String): Int? =
        optString(key)?.trim()?.takeIf { it.isNotEmpty() }?.toIntOrNull()

    private fun JsonObject.optBoolean(key: String): Boolean? =
        optString(key)?.trim()?.takeIf { it.isNotEmpty() }?.toBooleanStrictOrNull()

    private fun JsonObject.optArray(key: String) =
        (this[key] as? JsonElement)?.let { runCatching { it.jsonArray }.getOrNull() }
}
