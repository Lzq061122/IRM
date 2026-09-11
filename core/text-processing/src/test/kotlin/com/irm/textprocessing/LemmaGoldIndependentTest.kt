package com.irm.textprocessing

import com.irm.domain.model.Token
import com.irm.textprocessing.lemma.ConservativeLemmatizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * IRM-011 独立 gold 语料评测（返修验收）。
 *
 * 与 [LemmaCorpusPrecisionRecallTest]（旧基线 lemma_corpus.json，自证预言、不可信）不同，
 * 本测试使用 **独立于实现的** `lemma_gold_independent.json`：gold lemma 由英语语言事实标注，
 * 不来自被测实现的 irregular_en.json / base_en.txt。
 *
 * 统计口径（修正版）：
 * - precision：取候选列表 **首位（主候选）** 与 gold 比较。
 * - recall：gold 是否出现在候选列表中（含实现自带的 surface 兜底候选）。
 * - 同时报告候选列表 **平均长度**——若平均返回多候选，recall 高是虚的，需在报告点明。
 * - 分别报告 **难例子集（cat=hard）** 与 **全量** 的数字。
 *
 * 注意：本测试只断言结构（规模、去重），不硬性断言 0.97/0.95 阈值——
 * 真实数字打印在 stdout，由验收报告引用。达不到门槛就如实呈现。
 */
class LemmaGoldIndependentTest {

    private val lemmatizer = ConservativeLemmatizer()

    private data class Entry(val w: String, val l: String, val cat: String)

    private fun loadCorpus(): List<Entry> {
        val stream = this::class.java.getResourceAsStream("/lemma_gold_independent.json")
            ?: error("缺少独立标注集 /lemma_gold_independent.json")
        val text = BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
        val root = Json.parseToJsonElement(text).jsonObject
        val arr = root["entries"]!!.jsonArray
        return arr.map { el ->
            val o = el.jsonObject
            Entry(
                w = o["w"]!!.jsonPrimitive.content,
                l = o["l"]!!.jsonPrimitive.content.lowercase(),
                cat = o["cat"]!!.jsonPrimitive.content,
            )
        }
    }

    @Test
    fun independentGoldCorpusPrecisionRecall() {
        val corpus = loadCorpus()

        // 结构断言：规模与去重（真实验收门槛由报告给出，不在此硬卡）
        assertTrue("独立标注集应至少 300 条（实际 ${corpus.size}）", corpus.size >= 300)
        val dupes = corpus.groupingBy { it.w to it.l }.eachCount().filter { it.value > 1 }
        assertEquals("不允许重复 (w,l) 对：{$dupes}", 0, dupes.size)

        val results = corpus.map { (w, gold, cat) ->
            val token = tok(w)
            val cands = lemmatizer.candidates(token)
            val candsLemmas = cands.map { it.lemma.value.lowercase() }
            val primary = cands.firstOrNull()?.lemma?.value?.lowercase()
            val candCount = cands.size
            val precOk = primary == gold
            val recOk = gold in candsLemmas
            EntryResult(w, gold, cat, primary, candsLemmas, candCount, precOk, recOk)
        }

        report("全量", results)
        report("难例子集(hard)", results.filter { it.cat == "hard" })

        // 打印所有未命中，便于定位
        printMisses("全量 precision 首位未命中", results.filter { !it.precOk })
        printMisses("全量 recall 未命中", results.filter { !it.recOk })
    }

    private data class EntryResult(
        val w: String, val gold: String, val cat: String,
        val primary: String?, val cands: List<String>, val candCount: Int,
        val precOk: Boolean, val recOk: Boolean,
    )

    private fun report(label: String, rs: List<EntryResult>) {
        val n = rs.size.toDouble()
        val prec = rs.count { it.precOk } / n
        val rec = rs.count { it.recOk } / n
        val avgCand = if (rs.isEmpty()) 0.0 else rs.sumOf { it.candCount } / n
        println("===== [$label] N=$n =====")
        println("precision(首位) = ${rs.count { it.precOk }}/$n = %.4f".format(prec))
        println("recall(候选集合) = ${rs.count { it.recOk }}/$n = %.4f".format(rec))
        println("候选列表平均长度 = %.3f".format(avgCand))
        val below = prec < 0.97 || rec < 0.95
        println("是否达 97%%/95%% 门槛：${if (!below) "是" else "否（precision≥0.97 且 recall≥0.95 才达标）"}")
    }

    private fun printMisses(title: String, misses: List<EntryResult>) {
        if (misses.isEmpty()) return
        println("--- $title（共 ${misses.size}）---")
        misses.forEach {
            println("w=${it.w} gold=${it.gold} primary=${it.primary} cands=${it.cands}")
        }
    }
}
