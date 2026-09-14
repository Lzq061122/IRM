package com.irm.irm.spike

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Irm005TapTally] 的**本机**口径核实（不跑设备）。
 *
 * 与 `Irm005AccountingTest` 同一目的（iron-rules 三.5：子 Agent 报"全绿"时编排层
 * 必须能独立核验统计有没有放水），这里锁的是 R4/A1 新引入的点击口径。
 */
class Irm005TapTallyTest {

    // ---------------------------------------------------------------- 分母

    @Test
    fun notProbedNeverEntersNumeratorOrDenominator() {
        val tally = Irm005TapTally(table())
        tally.recordExact("a1", 1.0, 1.0)
        tally.recordExact("a2", 1.0, 1.0)
        tally.recordNotProbed("a3", "NOT_LOCATED")
        tally.recordNotProbed("a4", "OFF_VIEWPORT")

        val report = tally.report("bookA")
        println("[evidence] notProbed report = ${report.overall}")

        assertEquals(4, report.overall.denominatorExpected)
        // 分母只认真正施测成功的：2 次
        assertEquals(2, report.overall.probed)
        assertEquals(2, report.overall.exact)
        assertEquals(2, report.overall.notProbed)
        assertEquals(1.0, report.overall.accuracy()!!, 1e-9)
        assertEquals(
            "notProbed 必须点名，便于编排层看出哪些词其实没施测",
            listOf("a3(NOT_LOCATED)", "a4(OFF_VIEWPORT)"),
            report.overall.notProbedIds,
        )
    }

    @Test
    fun noEventCountsAsProbedFailure_notSilentlyDropped() {
        val tally = Irm005TapTally(table())
        tally.recordExact("a1", 0.0, 0.0)
        tally.recordNoEvent("a2", 0.0, 0.0)

        val report = tally.report("bookA")
        println("[evidence] noEvent report = ${report.overall}")

        assertEquals(2, report.overall.probed)
        assertEquals(1, report.overall.noEvent)
        assertEquals(0.5, report.overall.accuracy()!!, 1e-9)
        // 宽松口径只是给编排层判断"是不是注入装置本身的问题"，不能拿来当主口径
        assertEquals(1.0, report.overall.accuracyExcludingNoEvent()!!, 1e-9)
        assertEquals(listOf("a2"), report.overall.noEventIds)
    }

    @Test
    fun zeroProbedReturnsNullInsteadOfHundredPercent() {
        val tally = Irm005TapTally(table())
        val report = tally.report("bookA")
        println("[evidence] empty report = ${report.overall}")
        assertEquals(0, report.overall.probed)
        assertNull("0 次施测不能报 100%", report.overall.accuracy())
        assertNull(report.overall.accuracyExcludingNoEvent())
    }

    // ---------------------------------------------------------------- 越界探针

    @Test
    fun expectedToFailPolarityIsInvertedAndNeverInMainDenominator() {
        val tally = Irm005TapTally(table())
        tally.recordExact("a1", 0.0, 0.0)
        // 越界探针被"点中" = 缺陷
        tally.recordExact("f1", 0.0, 0.0)
        // 越界探针施测过但没点中 = 正确拒绝
        tally.recordNoEvent("f2", 0.0, 0.0)

        val report = tally.report("bookA")
        println("[evidence] expectedFail = ${report.expectedFail} overall=${report.overall}")

        // 主分母仍然只有 a1~a4
        assertEquals(4, report.overall.denominatorExpected)
        assertEquals(1, report.expectedFail.total)
        assertEquals(1, report.expectedFail.falseMatched)
        assertEquals(listOf("f1"), report.expectedFail.falseMatchedIds)
        assertEquals(0, report.expectedFail.correctRejections)
        assertEquals(0, report.expectedFail.notProbed)
        assertTrue("越界探针的命中不得进主分子", report.overall.exact == 1)
    }

    @Test
    fun expectedToFailNotProbedIsNeitherDefectNorPass() {
        val tally = Irm005TapTally(table())
        val report = tally.report("bookA")
        println("[evidence] expectedFailNotProbed = ${report.expectedFail}")
        assertEquals(1, report.expectedFail.notProbed)
        assertEquals(listOf("f1(无记录)"), report.expectedFail.notProbedIds)
        assertEquals(0, report.expectedFail.correctRejections)
        assertEquals(0, report.expectedFail.falseMatched)
    }

    // ---------------------------------------------------------------- 重复与分类

    @Test
    fun duplicateRecordsKeepTheFirstAndAreCounted() {
        val tally = Irm005TapTally(table())
        tally.recordExact("a1", 0.0, 0.0)
        tally.recordExact("a1", 0.0, 0.0) // 刷分：重复登记同一个词
        tally.recordMismatch("a2", "a3", 0.0, 0.0)

        val report = tally.report("bookA")
        println("[evidence] duplicates = ${report.duplicates} overall=${report.overall}")
        assertEquals("重复登记不得提高分子", 1, report.overall.exact)
        assertEquals(1, report.duplicates.size)
    }

    @Test
    fun perRiskCategoryAndPerBookAreBrokenOut() {
        val tally = Irm005TapTally(table())
        tally.recordExact("a1", 0.0, 0.0)
        tally.recordMismatch("a2", "a1", 0.0, 0.0)
        tally.recordExact("b1", 0.0, 0.0)
        tally.recordNotProbed("b2", "OFF_VIEWPORT")

        val report = tally.report()
        println("[evidence] perBook=${report.perBook}")
        println("[evidence] perRisk=${report.perRiskCategory}")

        assertEquals(0.5, report.perBook["bookA"]!!.accuracy()!!, 1e-9)
        assertEquals(1.0, report.perBook["bookB"]!!.accuracy()!!, 1e-9)
        assertEquals(1, report.perBook["bookB"]!!.notProbed)
        assertEquals(0.5, report.perRiskCategory["nbspInsideWord"]!!.accuracy()!!, 1e-9)
        assertEquals(1, report.perRiskCategory["softHyphen"]!!.probed)
    }

    @Test
    fun degenerateContextWordsAreListedSeparately() {
        val tally = Irm005TapTally(table())
        tally.recordNotProbed("a2", "NOT_LOCATED") // before 为空串的退化词
        val report = tally.report("bookA")
        println("[evidence] degenerate = ${report.degenerateContextWords}")
        assertEquals(
            "before/after 为空串的词要单独点出来，不许混进普通词统计",
            listOf("a2" to Irm005TapTally.TapOutcome.NOT_PROBED),
            report.degenerateContextWords,
        )
    }

    // ---------------------------------------------------------------- helpers

    private fun table(): List<ExpectedWord> = listOf(
        word("a1", "bookA", "ch1.xhtml", "nbspInsideWord"),
        word("a2", "bookA", "ch1.xhtml", "nbspInsideWord", before = ""),
        word("a3", "bookA", "ch1.xhtml", "softHyphen"),
        word("a4", "bookA", "ch1.xhtml", "softHyphen"),
        word("f1", "bookA", "ch1.xhtml", "crossBlockFalseMatch", expectedToFail = true),
        word("b1", "bookB", "ch1.xhtml", "softHyphen"),
        word("b2", "bookB", "ch1.xhtml", "nbspInsideWord"),
    )

    private fun word(
        id: String,
        bookId: String,
        href: String,
        risk: String,
        before: String = "xx ",
        after: String = " yy",
        expectedToFail: Boolean = false,
    ) = ExpectedWord(
        id = id,
        bookId = bookId,
        href = href,
        ordinalInHref = 0,
        surface = id,
        before = before,
        highlight = id,
        after = after,
        crossesInlineTag = false,
        riskCategory = risk,
        expectedToFail = expectedToFail,
    )
}
