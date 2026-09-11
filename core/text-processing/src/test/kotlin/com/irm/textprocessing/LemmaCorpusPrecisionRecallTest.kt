package com.irm.textprocessing

import com.irm.domain.model.Token
import com.irm.textprocessing.lemma.ConservativeLemmatizer
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * IRM-011 保守词形还原的真实 precision / recall 统计。
 *
 * 不靠感觉：从 test resources 的 200+ 条 gold 标注集逐条跑 [ConservativeLemmatizer]，
 * 计算真实数字并断言达到阈值（precision ≥ 0.97，recall ≥ 0.95）。
 *
 * - recall：gold lemma 是否出现在候选列表（含 EXACT/CASE_FOLDED 兜底）。
 * - precision：取候选列表首位（主候选）是否与 gold 一致。
 *
 * 任何未命中的条目都会被打印出来，便于定位是资源缺失还是算法问题。
 */
class LemmaCorpusPrecisionRecallTest {

    private val lemmatizer = ConservativeLemmatizer()

    private data class Entry(val w: String, val l: String)

    private fun loadCorpus(): List<Entry> {
        val stream = this::class.java.getResourceAsStream("/lemma_corpus.json")
            ?: error("缺少标注集 /lemma_corpus.json")
        val text = BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
        val re = Regex("""\{"w":"([^"]*)","l":"([^"]*)"\}""")
        return re.findAll(text).map { m ->
            Entry(m.groupValues[1], m.groupValues[2].lowercase())
        }.toList()
    }

    @Test
    fun `precision-recall-真实统计并断言阈值`() {
        val corpus = loadCorpus()
        assertTrue("标注集应至少 200 条（实际 ${corpus.size}）", corpus.size >= 200)

        var recallHit = 0
        var precisionTop1 = 0
        val recallMiss = mutableListOf<String>()
        val precisionMiss = mutableListOf<String>()

        for ((w, gold) in corpus) {
            val token = tok(w)
            val cands = lemmatizer.candidates(token)
            val candsLemmas = cands.map { it.lemma.value }
            val primary = cands.firstOrNull()?.lemma?.value

            if (gold in candsLemmas) {
                recallHit++
            } else {
                recallMiss += "w=$w gold=$gold cands=${candsLemmas.joinToString()}"
            }
            if (primary == gold) {
                precisionTop1++
            } else {
                precisionMiss += "w=$w gold=$gold primary=$primary cands=${candsLemmas.joinToString()}"
            }
        }

        val n = corpus.size.toDouble()
        val recall = recallHit / n
        val precision = precisionTop1 / n

        // 打印真实数字（测试报告也会引用）
        println("=== LemmaCorpusPrecisionRecall ===")
        println("标注集规模 N = $n")
        println("recall    = $recallHit/$n = $recall")
        println("precision = $precisionTop1/$n = $precision")
        if (recallMiss.isNotEmpty()) {
            println("--- recall 未命中（前 60）---")
            recallMiss.take(60).forEach { println(it) }
        }
        if (precisionMiss.isNotEmpty()) {
            println("--- precision 首位未命中（前 60）---")
            precisionMiss.take(60).forEach { println(it) }
        }

        assertTrue("recall 应 ≥ 0.95（实际 $recall，未命中 ${recallMiss.size}）", recall >= 0.95)
        assertTrue("precision 应 ≥ 0.97（实际 $precision，首位未命中 ${precisionMiss.size}）", precision >= 0.97)
    }
}
