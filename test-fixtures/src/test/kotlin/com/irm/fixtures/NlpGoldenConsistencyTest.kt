package com.irm.fixtures

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * IRM-004 NLP golden 一致性校验。
 *
 * 校验 test-fixtures/nlp 下每个 golden 文件的偏移自洽，使 IRM-010/011
 * 能直接当作输入→期望（sentence/token 偏移 + lemma）的基准：
 *  - text.substring(start,end)（去掉软连字符 U+00AD）等于标注的 surface/text；
 *  - 句子与 token 拼接后还原原文（覆盖完整、无错位）。
 */
class NlpGoldenConsistencyTest {

    private val root: File = run {
        val p = System.getProperty("irm.fixtures.root")
        File(if (p.isNullOrBlank()) "." else p)
    }

    private val shy = '\u00ad'

    private fun loadNlpDocs(): List<Pair<String, JsonObject>> {
        val manifest = Json.parseToJsonElement(File(root, "MANIFEST.json").readText(Charsets.UTF_8)).jsonObject
        val fixtures = (manifest["fixtures"] as JsonArray).map { it.jsonObject }
        return fixtures.filter { it["category"]!!.jsonPrimitive.content == "nlp-golden" }
            .map { f ->
                val rel = f["path"]!!.jsonPrimitive.content
                val doc = Json.parseToJsonElement(File(root, rel).readText(Charsets.UTF_8)).jsonObject
                rel to doc
            }
    }

    @Test
    fun allNlpGoldenFilesParsed() {
        val docs = loadNlpDocs()
        assertTrue("应至少包含一个 NLP golden 文件", docs.isNotEmpty())
    }

    @Test
    fun offsetsAreSelfConsistent() {
        for ((rel, doc) in loadNlpDocs()) {
            val text = doc["text"]!!.jsonPrimitive.content
            val stripped = text.replace(shy.toString(), "")

            // 句子偏移
            val sentences = (doc["sentences"] as JsonArray).map { it.jsonObject }
            var prevEnd = 0
            for (s in sentences) {
                val sText = s["text"]!!.jsonPrimitive.content
                val start = s["start"]!!.jsonPrimitive.content.toInt()
                val end = s["end"]!!.jsonPrimitive.content.toInt()
                assertTrue("$rel: 句子偏移越界 [$start,$end)", start in 0..text.length && end in 0..text.length && start < end)
                assertTrue("$rel: 句子偏移应有序", start >= prevEnd)
                prevEnd = end
                val slice = text.substring(start, end).replace(shy.toString(), "")
                assertEquals("$rel: 句子切片与标注不符: '$slice' vs '${sText.replace(shy.toString(), "")}'", sText.replace(shy.toString(), ""), slice)
            }

            // token 偏移
            val tokens = (doc["tokens"] as JsonArray).map { it.jsonObject }
            var prevTokEnd = 0
            for (tk in tokens) {
                val surface = tk["surface"]!!.jsonPrimitive.content
                val start = tk["start"]!!.jsonPrimitive.content.toInt()
                val end = tk["end"]!!.jsonPrimitive.content.toInt()
                assertTrue("$rel: token 偏移越界 [$start,$end]", start in 0..text.length && end in 0..text.length && start < end)
                assertTrue("$rel: token 偏移应有序", start >= prevTokEnd)
                prevTokEnd = end
                val slice = text.substring(start, end).replace(shy.toString(), "")
                assertEquals("$rel: token 切片与 surface 不符: '$slice' vs '${surface.replace(shy.toString(), "")}'", surface.replace(shy.toString(), ""), slice)
                // lemma 必须给出（IRM-011 基准）
                assertTrue("$rel: token '$surface' 缺少 lemma", tk.containsKey("lemma"))
            }

            // 拼接还原
            val sentRecon = sentences.joinToString(" ") { it["text"]!!.jsonPrimitive.content.replace(shy.toString(), "") }
            assertEquals("$rel: 句子拼接未还原原文", stripped, sentRecon)
            val tokRecon = tokens.joinToString(" ") { it["surface"]!!.jsonPrimitive.content.replace(shy.toString(), "") }
            assertEquals("$rel: token 拼接未还原原文", stripped, tokRecon)
        }
    }
}
