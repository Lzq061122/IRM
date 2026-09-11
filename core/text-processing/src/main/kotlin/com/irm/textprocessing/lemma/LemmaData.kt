package com.irm.textprocessing.lemma

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * 加载 lemmatizer 所需的静态资源（IRM-011）。
 *
 * - [irregular_en.json]：不规则词形 → lemma 映射（suppletion / 强变化）。
 * - [base_en.txt]：常见英文 base lemma 词表，用于后缀规则的“词典存在性验证”
 *   （候选 stem 必须在词表中才被采信，宁可漏配不可误配）。
 *
 * 资源放在 src/main/resources/assets/ 下，纯 JVM 通过 classpath 加载，不依赖 Android。
 */
internal object LemmaData {

    val irregularMap: Map<String, String> by lazy { loadIrregular() }
    val baseWords: Set<String> by lazy { loadBaseWords() }

    private fun loadIrregular(): Map<String, String> {
        val raw = readResource("/assets/irregular_en.json")
        val element = Json.parseToJsonElement(raw)
        val obj = element.jsonObject
        return obj.mapValues { (_, v) -> v.jsonPrimitive.content.lowercase(Locale.ROOT) }
    }

    private fun loadBaseWords(): Set<String> {
        val raw = readResource("/assets/base_en.txt")
        return raw.lineSequence()
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .toSet()
    }

    private fun readResource(path: String): String {
        val stream = LemmaData::class.java.getResourceAsStream(path)
            ?: throw IllegalStateException("缺少词形还原资源：$path")
        return stream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
    }
}
