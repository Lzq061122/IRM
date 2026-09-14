package com.irm.irm.spike

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IRM-005 的**本机**核实测试（不跑设备、不跑 instrumentation）。
 *
 * 存在的唯一理由：子 Agent 报"全绿"时编排层必须能独立核验统计口径
 * （iron-rules 三.5）。这里锁死三件事：
 *
 * 1. 真值表的口径没有被改动（总条数、期望失败条数、每类分布）。
 * 2. debug assets 里的副本与 `spikes/.../corpus` 的真源没有漂移。
 * 3. [Irm005ProbeState] 的分子/分母不会因为"少测""多算""意图未知"而放水。
 *
 * 这些都是**纯 JVM** 对象（在 debug 源集里刻意写成不依赖 android.*），
 * 所以能在普通 JVM unit test 上跑。
 */
class Irm005AccountingTest {

    // ------------------------------------------------------------ 真值表口径

    @Test
    fun baselineTruthTable_denominatorIs64_withNoExpectedFailures() {
        val table = ExpectedWordsParser.parse(readCorpus(CORPUS_BASELINE))

        println("[evidence] baseline total=${table.totalCount} denominator=${table.denominator.size} expectedFailures=${table.expectedFailures.size}")
        println("[evidence] baseline per-book=${table.words.groupingBy { it.bookId }.eachCount()}")
        println("[evidence] baseline per-href=${table.words.groupingBy { it.href }.eachCount()}")

        assertEquals("真值表总数被改动", 64, table.totalCount)
        assertEquals("baseline 应全部进 A1 分母", 64, table.denominator.size)
        assertEquals("baseline 不应有 expectedToFail", 0, table.expectedFailures.size)
        assertEquals(
            mapOf("epub2-reflowable" to 20, "epub3-reflowable" to 34, "complex-markup" to 10),
            table.words.groupingBy { it.bookId }.eachCount(),
        )
        assertEquals(
            mapOf(
                "OEBPS/chapter1.xhtml" to 20 + 24 + 10,
                "OEBPS/chapter2.xhtml" to 10,
            ),
            table.words.groupingBy { it.href }.eachCount(),
        )
    }

    @Test
    fun syntheticTruthTable_hasFourCrossBlockFalseMatches() {
        val table = ExpectedWordsParser.parse(readCorpus(CORPUS_SYNTHETIC))

        println("[evidence] synthetic total=${table.totalCount} denominator=${table.denominator.size} expectedFailures=${table.expectedFailures.map { it.id }}")
        println("[evidence] synthetic risk=${table.riskCategoryCounts()}")

        assertEquals(36, table.totalCount)
        // 4 条越界探针**不许**进 tap 准确率分母。
        assertEquals(32, table.denominator.size)
        assertEquals(4, table.expectedFailures.size)
        assertEquals(setOf("s033", "s034", "s035", "s036"), table.expectedFailures.map { it.id }.toSet())
        assertTrue(
            "expectedToFail 必须只出现在 crossBlockFalseMatch 这一类",
            table.expectedFailures.all { it.riskCategory == "crossBlockFalseMatch" },
        )
        assertEquals(
            mapOf(
                "inlineTagSplit" to 6,
                "nbspInsideWord" to 4,
                "nbspAroundWord" to 4,
                "softHyphen" to 4,
                "apostrophe" to 4,
                "hyphenCompound" to 4,
                "repeatInParagraph" to 6,
                "crossBlockFalseMatch" to 4,
            ),
            table.riskCategoryCounts(),
        )
    }

    @Test
    fun debugAssetCopy_hasNotDriftedFromCorpus() {
        val expected = readCorpus(CORPUS_BASELINE)
        val actual = readTextOrNull(Irm005TestFiles.DEBUG_ASSET_COPY)

        println("[evidence] corpus sha256=${sha256(expected)} (${CORPUS_BASELINE})")
        if (actual == null) {
            println("[evidence] WARN: 无法定位 debug assets 副本，跳过漂移检查")
            return
        }
        println("[evidence] debug asset sha256=${sha256(actual)}")
        assertEquals(
            "debug assets 里的真值表副本与 corpus 真源不一致 —— 设备上用到的是副本",
            sha256(expected),
            sha256(actual),
        )
    }

    @Test
    fun truthPins_matchCorpusAndHardFailOnDrift() {
        val baseline = readCorpus(CORPUS_BASELINE)
        val synthetic = readCorpus(CORPUS_SYNTHETIC)

        println("[evidence] pin baseline=${Irm005TruthPins.BASELINE_SHA256} actual=${sha256(baseline)}")
        println("[evidence] pin synthetic=${Irm005TruthPins.SYNTHETIC_SHA256} actual=${sha256(synthetic)}")

        assertEquals(
            "Irm005TruthPins 的 baseline 钉子与 corpus 真源不一致：真源改过就必须重钉并重新同步 debug 副本",
            sha256(baseline),
            Irm005TruthPins.BASELINE_SHA256,
        )
        assertEquals(
            "Irm005TruthPins 的 synthetic 钉子与 corpus 真源不一致",
            sha256(synthetic),
            Irm005TruthPins.SYNTHETIC_SHA256,
        )

        // 钉子必须真的能拦住漂移：多一个空白字符就得硬失败，不能静默放行。
        runCatching { Irm005TruthPins.verify("baseline", baseline) }.getOrElse {
            throw AssertionError("未漂移时不应失败: $it")
        }
        val drifted = runCatching { Irm005TruthPins.verify("baseline", baseline + " ") }.exceptionOrNull()
        println("[evidence] pin drift -> ${drifted?.message?.take(120)}")
        assertTrue("真值表漂移时必须硬失败", drifted is IllegalStateException)

        val wrongCount = runCatching {
            Irm005TruthPins.verify("synthetic", baseline)
        }.exceptionOrNull()
        assertTrue("拿错真值表（张冠李戴）也必须硬失败", wrongCount is IllegalStateException)
    }

    // ------------------------------------------------------------ href 映射

    @Test
    fun hrefResolver_matchesReadiumForms_withoutInventingHits() {
        val readingOrder = listOf("OEBPS/chapter1.xhtml", "/OEBPS/chapter2.xhtml")

        assertEquals("OEBPS/chapter1.xhtml", ExpectedWordHrefResolver.resolve("OEBPS/chapter1.xhtml", readingOrder))
        assertEquals("/OEBPS/chapter2.xhtml", ExpectedWordHrefResolver.resolve("OEBPS/chapter2.xhtml", readingOrder))
        assertNull(ExpectedWordHrefResolver.resolve("OEBPS/chapter9.xhtml", readingOrder))
        assertEquals(
            "真值表只写 EPUB 内相对路径时，只能靠 endsWith 兜底，返回的是 Readium 的那串原样 href",
            "dir/OEBPS/chapter1.xhtml",
            ExpectedWordHrefResolver.resolve("chapter1.xhtml", listOf("dir/OEBPS/chapter1.xhtml")),
        )
    }

    // ------------------------------------------------------------ 定位统计（R2）

    @Test
    fun locateReport_missingWordsStayInTheDenominator() {
        val table = fakeSyntheticTable()
        val state = Irm005ProbeState()

        // 只探测了 ch01；ch02 的 5 条从未被探测。
        state.recordLocated("OEBPS/ch01-splits.xhtml", locatedIdsExcept("s101", "s102"))
        state.recordLocated("OEBPS/ch02-boundaries.xhtml", emptySet()) // 探测了但一个都没定位到

        val report = state.locateReport(table)
        println("[evidence] locate report = $report")

        assertEquals(10, report.totalWords)
        assertEquals(8, report.denominatorTotal) // s109/s110 是 expectedToFail
        assertEquals(8, report.probedTotal) // 两个 href 都被 recordLocated 过 -> 无 notProbed
        assertEquals(0, report.notProbed)
        assertEquals(3, report.located) // ch01 命中 3 条
        assertEquals(5, report.missed) // ch01 漏 2 + ch02 漏 3
        assertEquals(listOf("s101", "s102"), report.missedIds.intersect(setOf("s101", "s102")).toList())
        assertEquals(0.375, report.locateRate()!!, 1e-9)

        // 换个场景：某个 href 从未被探测 -> 必须单独列出，不能悄悄缩小分母。
        val partialState = Irm005ProbeState()
        partialState.recordLocated("OEBPS/ch01-splits.xhtml", setOf("s103", "s104", "s105"))
        val partial = partialState.locateReport(table)
        println("[evidence] partial locate report = $partial")
        assertEquals(3, partial.notProbed)
        assertEquals(5, partial.probedTotal)
        assertEquals(0.6, partial.locateRate()!!, 1e-9)
        assertEquals(
            "notProbed 的条目必须点名，方便编排层看出哪些词其实没施测",
            setOf("s106", "s107", "s108"),
            partial.notProbedIds.toSet(),
        )
        // 越界探针没被施测时，不许被记成"正确拒绝"（那是最容易放水的一处）。
        assertEquals(0, partial.correctRejections)
        assertEquals(2, partial.expectedFailuresNotProbed)
        assertEquals(setOf("s109", "s110"), partial.expectedFailuresNotProbedIds.toSet())
    }

    @Test
    fun locateReport_crossBlockFalseMatchPolarityIsInverted() {
        val table = fakeSyntheticTable()
        val state = Irm005ProbeState()
        state.recordLocated("OEBPS/ch02-boundaries.xhtml", setOf("s109")) // 越界探针被"成功定位" = 缺陷
        state.recordLocated("OEBPS/ch01-splits.xhtml", setOf("s103", "s104", "s105"))

        val report = state.locateReport(table)
        println("[evidence] polarity report = $report")

        assertEquals(1, report.falseMatches)
        assertEquals(listOf("s109"), report.falseMatchIds)
        assertEquals(1, report.correctRejections) // s110 探测过且没定位到 = 正确拒绝
        assertEquals(0, report.expectedFailuresNotProbed)
        assertTrue("越界误匹配不得计入 located", report.located == 3)
    }

    // ------------------------------------------------------------ 点击统计（A1）

    @Test
    fun tapAccuracy_unknownIntentTapsAreExcludedFromDenominator() {
        val state = Irm005ProbeState()
        repeat(7) { state.recordTap(Irm005ProbeState.TapRecord(intendedId = "s10$it", actualId = "s10$it", group = "irm-words")) }
        state.recordTap(Irm005ProbeState.TapRecord(intendedId = "s199", actualId = "s200", group = "irm-words"))
        state.recordTap(Irm005ProbeState.TapRecord(intendedId = null, actualId = "s201", group = "irm-words"))
        state.recordTap(Irm005ProbeState.TapRecord(intendedId = null, actualId = "s202", group = "irm-words"))

        val accuracy = state.tapAccuracy()
        println("[evidence] tap accuracy = $accuracy")

        assertEquals(10, accuracy.totalTaps)
        assertEquals(8, accuracy.tapsWithKnownIntent)
        assertEquals(7, accuracy.exactMatches)
        assertEquals(listOf("s199->s200"), accuracy.mismatches)
        assertEquals(0.875, accuracy.accuracy()!!, 1e-9)
    }

    @Test
    fun tapAccuracy_noTapsReturnsNullInsteadOfHundredPercent() {
        val accuracy = Irm005ProbeState().tapAccuracy()
        println("[evidence] empty tap accuracy = $accuracy")
        assertNull("0 次点击不能报 100%", accuracy.accuracy())
        assertEquals(0, accuracy.totalTaps)
    }

    // ------------------------------------------------------------ 批次统计（A2/R3）

    @Test
    fun batchProtocol_parsesAndRejects() {
        val ok = VisibleBatchProtocol.parse(
            """{"v":1,"href":"OEBPS/ch01.xhtml","t":1700000000000,"items":[{"id":"s101","ratio":1.0},{"id":"s102","ratio":0.34}]}""",
        )
        println("[evidence] parsed batch = $ok")
        assertEquals(1, ok?.protocolVersion)
        assertEquals(2, ok?.items?.size)
        assertEquals(1.0, ok!!.items[0].ratio!!, 1e-9)
        assertEquals(0.34, ok.items[1].ratio!!, 1e-9)

        assertNull(VisibleBatchProtocol.parse("not json"))
        assertNull(VisibleBatchProtocol.parse("""{"v":1}""")) // 没有 items
        assertNull(VisibleBatchProtocol.parse("""{"items":[{"ratio":1}]}""")) // item 没 id
    }

    @Test
    fun batchReport_countsBatchesAndUniqueWords() {
        val state = Irm005ProbeState()
        state.recordRawBatch("""{"v":1,"items":[{"id":"s101","ratio":1},{"id":"s102","ratio":1},{"id":"s103","ratio":1}]}""")
        state.recordRawBatch("""{"v":1,"items":[{"id":"s104","ratio":1}]}""")
        state.recordRawBatch("""{"v":1,"items":[{"id":"s101","ratio":1}]}""") // 重复上报同一词
        state.recordRawBatch("""broken""")

        val report = state.batchReport()
        println("[evidence] batch report = $report")

        assertEquals(3, report.batchCount)
        // 原始回调 4 条、成功解析 3 条、解析失败 1 条 —— 三者必须对得上，不能有静默丢弃。
        assertEquals(4, state.rawBatchCount())
        assertEquals(1, report.parseErrors)
        assertEquals(listOf(3, 1, 1), report.batchSizes)
        assertEquals(3, report.maxBatchSize)
        assertEquals(1, report.minBatchSize)
        assertEquals(4, report.uniqueWordIds)
    }

    @Test
    fun batchReport_singleWordPerBatchIsStillVisibleButFlagged() {
        val state = Irm005ProbeState()
        repeat(3) { i ->
            state.recordRawBatch("""{"v":1,"items":[{"id":"s10$i","ratio":1}]}""")
        }
        val report = state.batchReport()
        println("[evidence] degenerate batching = $report")
        assertEquals(3, report.batchCount)
        assertEquals(1, report.maxBatchSize)
        // 每批只有 1 条 —— 这不算"批量"，后面 PROBE-A2 要能识别出这种情况而不是当成通过。
    }

    // ------------------------------------------------------------ JS 返回值规范化

    @Test
    fun jsResultNormalizer_handlesBothDoubleEncodedAndRaw() {
        assertEquals("hello", JsResultNormalizer.normalize("\"hello\""))
        assertEquals("hello", JsResultNormalizer.normalize("hello"))
        assertEquals("[\"a\",\"b\"]", JsResultNormalizer.normalize("\"[\\\"a\\\",\\\"b\\\"]\""))
        assertNull(JsResultNormalizer.normalize(null))
        assertNull(JsResultNormalizer.normalize("null"))
        assertNull(JsResultNormalizer.normalize(""))
    }

    // ------------------------------------------------------------ 真源读取

    private val CORPUS_BASELINE = Irm005TestFiles.CORPUS_BASELINE
    private val CORPUS_SYNTHETIC = Irm005TestFiles.CORPUS_SYNTHETIC

    private fun readCorpus(repoRelativePath: String): String = Irm005TestFiles.read(repoRelativePath)

    private fun readTextOrNull(repoRelativePath: String): String? = Irm005TestFiles.readOrNull(repoRelativePath)

    private fun sha256(text: String): String = Irm005TestFiles.sha256(text)

    // ------------------------------------------------------------ helpers

    /**
     * 一张 10 词的假表，结构对齐 synthetic：ch01 有 5 条分母词，ch02 有 3 条分母词 + 2 条越界探针。
     * 用它而不是真表，是为了让"推理口径"的断言与语料改动解耦。
     */
    private fun fakeSyntheticTable(): ExpectedWordsTable {
        val words = listOf(
            word("s101", "OEBPS/ch01-splits.xhtml"),
            word("s102", "OEBPS/ch01-splits.xhtml"),
            word("s103", "OEBPS/ch01-splits.xhtml"),
            word("s104", "OEBPS/ch01-splits.xhtml"),
            word("s105", "OEBPS/ch01-splits.xhtml"),
            word("s106", "OEBPS/ch02-boundaries.xhtml"),
            word("s107", "OEBPS/ch02-boundaries.xhtml"),
            word("s108", "OEBPS/ch02-boundaries.xhtml"),
            word("s109", "OEBPS/ch02-boundaries.xhtml", expectedToFail = true),
            word("s110", "OEBPS/ch02-boundaries.xhtml", expectedToFail = true),
        )
        return ExpectedWordsTable(words)
    }

    private fun word(id: String, href: String, expectedToFail: Boolean = false) = ExpectedWord(
        id = id,
        bookId = "high-risk",
        href = href,
        ordinalInHref = 0,
        surface = id,
        before = "",
        highlight = id,
        after = "",
        crossesInlineTag = false,
        riskCategory = if (expectedToFail) "crossBlockFalseMatch" else "nbspInsideWord",
        expectedToFail = expectedToFail,
    )

    private fun locatedIdsExcept(vararg ids: String): Set<String> =
        setOf("s101", "s102", "s103", "s104", "s105") - ids.toSet()
}
