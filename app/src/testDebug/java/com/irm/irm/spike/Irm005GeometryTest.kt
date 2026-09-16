package com.irm.irm.spike

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Irm005Geometry] 的本机钉子。
 *
 * 为什么必须钉这么细：设备上"装饰包围盒重叠"至今只有观察结论，几何通道一旦算错
 * （尤其是把"没量到"当成 0），就会把旧的误读再生产一次。
 * 与 fault injection 那条教训同源：**fixture 比产品更容易骗过你** ——
 * 所以物理一致/不一致两面都要有断言。
 */
class Irm005GeometryTest {

    private fun r(l: Double, t: Double, rr: Double, b: Double) = Irm005OracleTally.IrmRect(
        left = l, top = t, right = rr, bottom = b,
        width = rr - l, height = b - t,
        centerX = (l + rr) / 2.0, centerY = (t + b) / 2.0,
    )

    private fun deco(id: String, order: Int, box: Irm005OracleTally.IrmRect) =
        Irm005Geometry.DecoBox(id, box, order)

    // ---------------------------------------------------------------- 基础几何

    @Test
    fun intersectArea_countsOnlyOverlap() {
        assertEquals(100.0, Irm005Geometry.intersectArea(r(0.0, 0.0, 20.0, 10.0), r(10.0, 0.0, 30.0, 10.0)), 1e-9)
        assertEquals(0.0, Irm005Geometry.intersectArea(r(0.0, 0.0, 10.0, 10.0), r(20.0, 0.0, 30.0, 10.0)), 1e-9)
    }

    @Test
    fun touchingEdgesAreNotOverlap() {
        // 只在边上相接：w=0 → 相交面积 0。若这里算成 >0，会把"相邻"误判成"重叠"。
        assertEquals(0.0, Irm005Geometry.intersectArea(r(0.0, 0.0, 10.0, 10.0), r(10.0, 0.0, 20.0, 10.0)), 1e-9)
    }

    @Test
    fun iou_isOneForIdenticalAndZeroForDisjoint() {
        val a = r(0.0, 0.0, 10.0, 10.0)
        assertEquals(1.0, Irm005Geometry.iou(a, r(0.0, 0.0, 10.0, 10.0))!!, 1e-9)
        assertEquals(0.0, Irm005Geometry.iou(a, r(50.0, 50.0, 60.0, 60.0))!!, 1e-9)
    }

    @Test
    fun iou_isNullWhenUnionHasNoArea() {
        // 两个零面积矩形：不可算，必须 null —— 落 0 会被读成"完全不重叠"。
        assertNull(Irm005Geometry.iou(r(5.0, 5.0, 5.0, 5.0), r(5.0, 5.0, 5.0, 5.0)))
    }

    @Test
    fun boundingOf_emptyIsNullAndMergesOtherwise() {
        assertNull(Irm005Geometry.boundingOf(emptyList()))
        val box = Irm005Geometry.boundingOf(listOf(r(0.0, 0.0, 10.0, 4.0), r(30.0, 2.0, 40.0, 6.0)))
        assertEquals(0.0, box!!.left, 1e-9)
        assertEquals(40.0, box.right, 1e-9)
        assertEquals(20.0, box.centerX, 1e-9)
    }

    // ---------------------------------------------------------------- 覆盖与命中预测

    @Test
    fun covering_twoDecorationsMeansMultiCoveredAndWinnerIsLastInDom() {
        val target = r(0.0, 0.0, 20.0, 10.0)
        val report = Irm005Geometry.measure(
            href = "h",
            columnCount = 1,
            targets = mapOf("s015" to listOf(target)),
            decos = listOf(
                deco("s015", 0, r(0.0, 0.0, 20.0, 10.0)),
                deco("s018", 1, r(5.0, 0.0, 25.0, 10.0)), // 与 s015 重叠，DOM 序在后
            ),
        )
        val w = report.words.single()
        assertEquals(listOf("s015", "s018"), w.covering)
        assertTrue(w.multiCovered)
        // Readium：items.reverse() → 第一个命中者胜出 = DOM 序最大者
        assertEquals("s018", w.predictedWinner)
        assertTrue(w.predictedMismatch)
        assertEquals(listOf("s015"), report.multiCoveredIds)
        assertEquals(listOf("s015"), report.mismatchIds)
    }

    @Test
    fun noRivalMeansMaxRivalIouIsNullNotZero() {
        val report = Irm005Geometry.measure(
            href = "h",
            columnCount = 1,
            targets = mapOf("w001" to listOf(r(0.0, 0.0, 10.0, 10.0))),
            decos = listOf(deco("w001", 0, r(0.0, 0.0, 10.0, 10.0))),
        )
        val w = report.words.single()
        assertNull(w.maxRivalIou)
        assertTrue(w.rivals.isEmpty())
        assertFalse(w.predictedMismatch)
        assertEquals("w001", w.predictedWinner)
    }

    @Test
    fun noMeasurableTargetMakesRatioNull() {
        val report = Irm005Geometry.measure(
            href = "h",
            columnCount = null,
            targets = mapOf("w001" to emptyList()),
            decos = listOf(deco("w001", 0, r(0.0, 0.0, 10.0, 10.0))),
        )
        assertEquals(0, report.measuredCount)
        assertNull(report.multiCoveredRatio) // 不是 0
        assertTrue(report.multiCoveredIds.isEmpty())
    }

    @Test
    fun reproducesKnownFailureShape_s015ands017BothLoseTos018() {
        // 2026-09-16 真机横屏的观察失败：s015 / s017 都命中了 s018。
        // 这里用**纯几何**复算同一形状：两者字形中心都落在 s018 的装饰矩形里，
        // 且 s018 的 DOM 序在它们之后 → 命中规则必然选 s018。
        // ⚠️ 第一版 fixture 把 s018 写成 18..48：它与 s015 **相交**（面积 20），
        // 但**不覆盖 s015 的字形中心 x=10** → 按命中规则根本不会误中 s015。
        // 那就是"fixture 比产品更容易骗过你"：相交 ≠ 覆盖，机制断言必须覆盖到中心点。
        val s015 = r(0.0, 0.0, 20.0, 10.0)
        val s017 = r(30.0, 0.0, 44.0, 10.0)
        val s018 = r(5.0, 0.0, 50.0, 10.0) // 覆盖 s015（中心 x=10）与 s017（中心 x=37）的字形中心
        val report = Irm005Geometry.measure(
            href = "OEBPS/ch01-splits.xhtml",
            columnCount = 2,
            targets = mapOf("s015" to listOf(s015), "s017" to listOf(s017)),
            decos = listOf(deco("s015", 0, s015), deco("s017", 1, s017), deco("s018", 2, s018)),
        )
        assertEquals(listOf("s015", "s017"), report.mismatchIds)
        report.words.forEach { w ->
            assertEquals("s018", w.predictedWinner)
            assertTrue(w.rivals.any { it.id == "s018" })
            assertTrue((w.maxRivalIou ?: 0.0) > 0.0)
        }
        assertEquals(1.0, report.multiCoveredRatio!!, 1e-9)
    }

    @Test
    fun rivalOverlapIsQuantifiedWithAreaAndIou() {
        val target = r(0.0, 0.0, 20.0, 10.0)
        val report = Irm005Geometry.measure(
            href = "h",
            columnCount = 1,
            targets = mapOf("w001" to listOf(target)),
            decos = listOf(
                deco("w001", 0, target),
                deco("w002", 1, r(10.0, 0.0, 30.0, 10.0)), // 相交 10x10=100
            ),
        )
        val rival = report.words.single().rivals.single()
        assertEquals("w002", rival.id)
        assertEquals(100.0, rival.intersectArea, 1e-9)
        // 并集 = 200 + 200 - 100 = 300 → IoU = 1/3
        assertEquals(1.0 / 3.0, rival.iou!!, 1e-9)
    }

    /**
     * 2026-09-17 在 AVD 横屏实测到的**机制**（首次拿到几何证据，见报告 §9.3）：
     *
     * `s026`（surface `state-of-the-art`）的装饰是**跨行**的 inline 元素，
     * 它的 `getBoundingClientRect()` 是一个 x=145.8..682.7 / y=50.5..93.7 的**两行大 box**，
     * 于是把同一段里 `s023`（中心 x≈223.6）与 `s025`（中心 x≈507.8）的字形中心都盖住了。
     * 按 Readium 的命中规则（reverse 后第一个命中者胜出 = DOM 序最大），
     * 点 s023 / s025 必然落到 s026 —— 与真机竖屏观察到的 `s023/s025→s026` 完全对上。
     *
     * 这条用实测数量级（同页、两行、宽 ~537px）钉住该机制，防止几何通道以后算错。
     */
    @Test
    fun crossLineDecorationBoxCoversNeighbourCenters_s023ands025LoseTos026() {
        val s023 = r(178.5, 50.5, 268.8, 69.5) // 第一行
        val s024 = r(300.0, 74.8, 420.0, 93.7) // 第二行
        val s025 = r(482.5, 50.5, 533.2, 69.5) // 第一行右侧
        val s026 = r(145.8, 50.5, 682.7, 93.7) // 跨两行的大 box（实测值）
        val report = Irm005Geometry.measure(
            href = "OEBPS/ch01-splits.xhtml",
            columnCount = 1,
            targets = mapOf("s023" to listOf(s023), "s025" to listOf(s025), "s026" to listOf(s026)),
            decos = listOf(
                deco("s023", 0, s023),
                deco("s024", 1, s024),
                deco("s025", 2, s025),
                deco("s026", 3, s026),
            ),
        )
        val byId = report.words.associateBy { it.id }
        assertEquals(listOf("s023", "s026"), byId["s023"]!!.covering)
        assertEquals(listOf("s025", "s026"), byId["s025"]!!.covering)
        assertEquals("s026", byId["s023"]!!.predictedWinner)
        assertEquals("s026", byId["s025"]!!.predictedWinner)
        // s026 自身不是 mismatch（它覆盖自己、且 DOM 序最大）
        assertEquals("s026", byId["s026"]!!.predictedWinner)
        assertFalse(byId["s026"]!!.predictedMismatch)
        assertEquals(listOf("s023", "s025"), report.mismatchIds)
    }

    @Test
    fun reportLinesPrintNullInsteadOfZeroWhenNotMeasured() {
        val report = Irm005Geometry.measure(
            href = "h",
            columnCount = null,
            targets = emptyMap(),
            decos = emptyList(),
        )
        val head = report.lines().first()
        assertTrue(head.contains("ratio=null"))
        assertTrue(head.contains("measured=0/0"))
    }
}
