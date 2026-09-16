package com.irm.irm.spike

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * IRM-005 / V01 —— **独立正文 oracle** 的模型与解析（纯 JVM）。
 *
 * 与 [ExpectedWordsTable] 的关系：真值表说"哪些词该被测"，oracle 说"这些词在正文的**哪一段
 * 字符区间**上"。oracle 由 `spikes/readium-word-interaction/corpus/build_oracle.py` 直接
 * 从 EPUB 源 XHTML 推出，**不经过 Readium 的 locator 解析器，也不读任何装饰 rect**。
 *
 * 本文件刻意不引用 android.* / androidx.* / org.readium.*，以便编排层脱离设备复核
 * "判定口径有没有放水"（iron-rules 三.5）。
 */

/** 一个目标的正文锚点。 */
data class OracleEntry(
    val id: String,
    val bookId: String,
    val href: String,
    val surface: String,
    /** `IN_BLOCK` = 正文里确实存在这一次出现；`CROSS_BLOCK_ONLY` = 只在跨块拼接后才存在。 */
    val oracleKind: String,
    /** 离线阶段的匹配方式（EXACT / FLEXIBLE / HARD_JOIN / HARD_JOIN_FLEXIBLE），留痕用。 */
    val matchedBy: String?,
    val blockIndex: Int?,
    val blockTag: String?,
    val charStart: Int?,
    val charEnd: Int?,
    val blockOccurrenceIndex: Int?,
    val documentOccurrenceIndex: Int?,
    val sourceSlice: String?,
    val contextBefore: String?,
    val contextAfter: String?,
    /** 源码 raw 文本里的上下文窗口 —— 设备侧优先用它逐字符核对。 */
    val rawContextBefore: String?,
    val rawContextAfter: String?,
    /** 仅在 `CROSS_BLOCK_ONLY` 时非空：surface 被劈开的两块。 */
    val boundaryBlocks: List<Int>?,
    val splitIndexInSurface: Int?,
) {
    val isInBlock: Boolean get() = oracleKind == "IN_BLOCK"
    val isCrossBlockOnly: Boolean get() = oracleKind == "CROSS_BLOCK_ONLY"

    /** 设备侧定位所需的载荷（喂给 `__irm005o.locate`）。 */
    fun toLocatorPayload(): String = buildString {
        append('{')
        append("\"id\":").append(jsonString(id)).append(',')
        append("\"blockIndex\":").append(blockIndex ?: "null").append(',')
        append("\"charStart\":").append(charStart ?: "null").append(',')
        append("\"charEnd\":").append(charEnd ?: "null").append(',')
        append("\"blockTag\":").append(jsonString(blockTag ?: "")).append(',')
        append("\"surface\":").append(jsonString(surface)).append(',')
        append("\"contextBefore\":").append(jsonString(contextBefore ?: "")).append(',')
        append("\"contextAfter\":").append(jsonString(contextAfter ?: "")).append(',')
        append("\"rawContextBefore\":").append(jsonString(rawContextBefore ?: "")).append(',')
        append("\"rawContextAfter\":").append(jsonString(rawContextAfter ?: ""))
        append('}')
    }

    private fun jsonString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        value.forEach { ch ->
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }
}

/** V01 的**预注册**样本集与分母。跑之前写死，跑完不得修改。 */
data class V01Plan(
    val mainSet: List<String>,
    val controlSet: List<String>,
    val reflowSet: List<String>,
    val rotationSet: List<String>,
    val chapterReturnSet: List<String>,
    val mainByBook: Map<String, Int>,
) {
    val mainDenominator: Int get() = mainSet.size
    val controlDenominator: Int get() = controlSet.size
    val reflowDenominator: Int get() = reflowSet.size
    val rotationDenominator: Int get() = rotationSet.size
    val chapterReturnDenominator: Int get() = chapterReturnSet.size
}

class OracleTable(
    val entries: List<OracleEntry>,
    val v01: V01Plan,
) {
    private val byId = entries.associateBy { it.id }
    fun byId(id: String): OracleEntry? = byId[id]
    fun forHref(href: String): List<OracleEntry> = entries.filter { it.href == href }
    fun forIds(ids: Collection<String>): List<OracleEntry> = ids.mapNotNull { byId[it] }
}

class OracleParseException(message: String, cause: Throwable? = null) :
    IllegalArgumentException(message, cause)

object OracleParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String): OracleTable {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }
            .getOrElse { throw OracleParseException("oracle 根节点不是 JSON object", it) }

        val entriesRaw = root["entries"]?.jsonArray
            ?: throw OracleParseException("oracle 缺少 entries 数组")
        val entries = entriesRaw.mapIndexed { i, e -> parseEntry(i, e) }

        val v01Raw = root["v01"]?.jsonObject
            ?: throw OracleParseException("oracle 缺少 v01 段（预注册样本集）")

        val v01 = V01Plan(
            mainSet = v01Raw.reqStringList("mainSet"),
            controlSet = v01Raw.reqStringList("controlSet"),
            reflowSet = v01Raw.reqStringList("reflowSet"),
            rotationSet = v01Raw.reqStringList("rotationSet"),
            chapterReturnSet = v01Raw.reqStringList("chapterReturnSet"),
            mainByBook = v01Raw["mainByBook"]?.jsonObject
                ?.mapValues { (_, v) -> v.jsonPrimitive.intOrNull ?: 0 }
                .orEmpty(),
        )

        // 预注册分母必须与集合自洽：不然"跑完改分母"就能悄悄发生。
        val declared = v01Raw["mainDenominator"]?.jsonPrimitive?.intOrNull
        if (declared != null && declared != v01.mainSet.size) {
            throw OracleParseException("v01.mainDenominator=$declared 与 mainSet.size=${v01.mainSet.size} 不一致")
        }
        val declaredControl = v01Raw["controlDenominator"]?.jsonPrimitive?.intOrNull
        if (declaredControl != null && declaredControl != v01.controlSet.size) {
            throw OracleParseException("v01.controlDenominator=$declaredControl 与 controlSet.size=${v01.controlSet.size} 不一致")
        }
        return OracleTable(entries, v01)
    }

    private fun parseEntry(index: Int, element: JsonElement): OracleEntry {
        val o = runCatching { element.jsonObject }
            .getOrElse { throw OracleParseException("entries[$index] 不是 object", it) }
        return OracleEntry(
            id = o.req("id", index),
            bookId = o.req("bookId", index),
            href = o.req("href", index),
            surface = o.req("surface", index),
            oracleKind = o.req("oracleKind", index),
            matchedBy = o.opt("matchedBy"),
            blockIndex = o.optInt("blockIndex"),
            blockTag = o.opt("blockTag"),
            charStart = o.optInt("charStart"),
            charEnd = o.optInt("charEnd"),
            blockOccurrenceIndex = o.optInt("blockOccurrenceIndex"),
            documentOccurrenceIndex = o.optInt("documentOccurrenceIndex"),
            sourceSlice = o.opt("sourceSlice"),
            contextBefore = o.opt("contextBefore"),
            contextAfter = o.opt("contextAfter"),
            rawContextBefore = o.opt("rawContextBefore"),
            rawContextAfter = o.opt("rawContextAfter"),
            boundaryBlocks = o["boundaryBlocks"]?.let { arr ->
                runCatching { arr.jsonArray.map { it.jsonPrimitive.intOrNull ?: -1 } }.getOrNull()
            },
            splitIndexInSurface = o.optInt("splitIndexInSurface"),
        )
    }

    private fun JsonObject.req(key: String, index: Int): String =
        opt(key)?.takeIf { it.isNotEmpty() }
            ?: throw OracleParseException("entries[$index].$key 缺失或为空")

    private fun JsonObject.opt(key: String): String? {
        val v = this[key] ?: return null
        if (v !is JsonPrimitive) return null
        if (v is kotlinx.serialization.json.JsonNull) return null
        return v.content
    }

    private fun JsonObject.optInt(key: String): Int? = opt(key)?.trim()?.toIntOrNull()

    private fun JsonObject.reqStringList(key: String): List<String> {
        val arr = this[key]?.jsonArray ?: throw OracleParseException("v01 缺少 $key")
        return arr.map { it.jsonPrimitive.content }
    }

    @Suppress("unused")
    private fun JsonObject.optBoolean(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    @Suppress("unused")
    private fun JsonObject.optDouble(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull
}
