package com.irm.irm.spike

import android.content.Intent
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * IRM-005 V01：**装饰包围盒的独立几何测量**（设备侧，只测量不判定）。
 *
 * 补的是 2026-09-16 留下的最大证据缺口：缺陷 ①「装饰包围盒重叠导致错目标」
 * 至今只有**观察结论**（换排版就换一组词中招，恒 2/32），没有几何证据。
 *
 * 与 [Irm005V01Test] 的区别：那条链是"施测 → 看命中了谁"，本用例**不点击**，
 * 只量三件事（全部与"这次点击命中了没有"无关）：
 *   1. 目标词**自身字符矩形**（预注册 oracle，非装饰）与各个装饰矩形的相交面积 / IoU；
 *   2. 目标词字形中心被**几个**装饰矩形覆盖；
 *   3. 按 Readium 命中规则（`items.reverse()` + 矩形包含、第一个命中者胜出）
 *      推出的**预期命中者** `predictedWinner`。
 *
 * 分页模式下装饰只存在于当前页的 DOM，所以**逐页前进**测量（最多 [MAX_HOPS] 页），
 * 否则量到的只是首页那十几个从未失败过的样本 —— 那会得出"没有重叠"的假结论。
 *
 * ⚠️ 为什么不加"必须观测到重叠"的断言：已知失败集合随 `column-count` 变化
 * （`col=2` 是 `s015/s017→s018`，`col=1` 是 `s023/s025→s026`），
 * 硬断言具体 id 会把"该排版下没发生"读成"缺陷不存在"。
 * 本用例只钉**内部自洽**（有 mismatch 必须有覆盖者、winner 必在覆盖者里、
 * mismatch 必建立在多重覆盖之上），其余如实打印，供与既有失败集合比对。
 */
@RunWith(AndroidJUnit4::class)
class Irm005GeometryProbeTest {

    private val log = StringBuilder()

    @Test
    fun v01_geometry_decorationOverlapEvidence() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = Intent(context, SpikeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(SpikeActivity.EXTRA_EPUB_ASSET, SpikeActivity.HIGH_RISK_EPUB_ASSET)
            putExtra(SpikeActivity.EXTRA_TRUTH_ASSET, SpikeActivity.HIGH_RISK_TRUTH_ASSET)
            putExtra(SpikeActivity.EXTRA_TARGET_BOOK_ID, SpikeActivity.HIGH_RISK_BOOK_ID)
            putExtra(SpikeActivity.EXTRA_AUTO_PROBE, false)
        }
        val scenario = ActivityScenario.launch<SpikeActivity>(intent)
        var activity: SpikeActivity? = null
        scenario.onActivity { activity = it }

        try {
            val act = checkNotNull(activity) { "Activity 未就绪" }
            assertTrue("boot 超时", runBlocking { act.awaitBoot() })
            assertTrue("navigator 未就绪", runBlocking { act.awaitNavigatorReady() })

            val acc = checkNotNull(act.acceptanceOrNull()) { "acceptance 未就绪" }
            val actualHref = checkNotNull(acc.actualHref(TARGET_HREF)) { "href 未解析：$TARGET_HREF" }

            assertTrue("goTo 超时 href=$actualHref", onMain { acc.goTo(actualHref) })
            // 顺序与 Irm005V01Test 一致：翻页 → 注入可见性脚本 → 注入 oracle 脚本 → 下装饰。
            // 少了注入这步，rects() / oracleRectsForHref 都返回空 —— 那是"工具没跑通"，不是"没重叠"。
            onMain { acc.injectScript() }
            onMain { acc.injectOracleScript() }
            onMain { acc.applyDecorations(actualHref) }

            val reports = ArrayList<Irm005Geometry.Report>()
            var hops = 0
            while (true) {
                val report = measurePage(acc, actualHref)
                if (report != null) {
                    reports += report
                    report.lines().forEach { line("[page ${acc.pageIndex()}] $it") }
                }
                if (hops >= MAX_HOPS) break
                if (!onMain { acc.goForwardPage() }) break
                Thread.sleep(PAGE_TURN_WAIT_MS)
                if (onMain { acc.currentLocator() }?.contains(actualHref) == false) break
                onMain { acc.injectOracleScript() }
                onMain { acc.applyDecorations(actualHref) }
                onMain { acc.waitStable() }
                hops += 1
            }

            val measured = reports.sumOf { it.measuredCount }
            val multi = reports.flatMap { it.multiCoveredIds }.distinct()
            val mismatch = reports.flatMap { it.mismatchIds }.distinct()
            val seen = reports.flatMap { r -> r.words.map { it.id } }.distinct()
            line(
                "-- V01 GEO 汇总 | pages=${reports.size} measured=$measured " +
                    "multiCovered=$multi mismatch=$mismatch " +
                    "已知失败样本是否量到=${KNOWN_FAIL_IDS.filter { it in seen }}",
            )

            // 断言 1：通道真的量到了东西。量不到 = 工具没跑通，不是"没有重叠"。
            assertTrue(
                "几何通道没有可测目标（pages=${reports.size}）—— 这是工具没跑通，不得读成'不存在重叠'",
                measured > 0,
            )
            // 断言 2/3：内部自洽（跨所有页）
            reports.forEach { r ->
                r.words.filter { it.predictedWinner != null }.forEach { w ->
                    assertTrue(
                        "id=${w.id} 有 winner=${w.predictedWinner} 却没有覆盖者 —— 判定链自相矛盾",
                        w.covering.isNotEmpty(),
                    )
                    assertTrue(
                        "id=${w.id} winner=${w.predictedWinner} 不在覆盖者 ${w.covering} 里",
                        w.predictedWinner in w.covering,
                    )
                }
                r.words.filter { it.predictedMismatch }.forEach { w ->
                    assertTrue(
                        "id=${w.id} 判为 mismatch 却不是多重覆盖（covering=${w.covering}）",
                        w.multiCovered,
                    )
                }
            }
        } finally {
            flush()
            runCatching { scenario.close() }
        }
    }

    /** 测当前页；没有任何可测目标时返回 null（不把"没量到"记成 0）。 */
    private fun measurePage(acc: Irm005Acceptance, actualHref: String): Irm005Geometry.Report? {
        // 装饰矩形：__irm005.rects() 按 DOM 顺序返回 → 下标即 DOM 序（命中规则的依据）
        val decos = onMain { acc.rects() }.mapIndexed { index, w ->
            Irm005Geometry.DecoBox(
                id = w.id,
                rect = Irm005OracleTally.IrmRect(
                    left = w.left, top = w.top, right = w.left + w.width, bottom = w.top + w.height,
                    width = w.width, height = w.height, centerX = w.centerX, centerY = w.centerY,
                ),
                domOrder = index,
            )
        }
        if (decos.isEmpty()) return null
        val decoIds = decos.map { it.id }.toSet()
        val byId = OracleJsParser.oracleRectsById(onMain { acc.oracleRectsForHref(actualHref) })
        val columnCount = OracleJsParser.viewportInfo(onMain { acc.oracleViewportInfo() })?.columnCount

        // 只分析"当前页里真的有装饰、且矩形在视口内"的目标 —— 否则离屏元素会量出假重叠
        val vp = onMain { acc.viewport() }
        val targets = byId.filterKeys { it in decoIds }.filterValues { rects ->
            val box = Irm005Geometry.boundingOf(rects) ?: return@filterValues false
            vp?.let {
                box.left >= -EDGE && box.top >= -EDGE &&
                    box.right <= it.innerWidth + EDGE && box.bottom <= it.innerHeight + EDGE
            } ?: true
        }
        if (targets.isEmpty()) return null
        return Irm005Geometry.measure(actualHref, columnCount, targets, decos)
    }

    // ------------------------------------------------------------------ 工具

    private fun <T> onMain(block: suspend () -> T): T =
        runBlocking { withContext(Dispatchers.Main) { block() } }

    private fun line(text: String) {
        log.append(text).append('\n')
        Log.i("IRM005GEO", text)
    }

    private fun flush() {
        Log.i("IRM005GEO", "===== V01 GEOMETRY PROBE BEGIN =====\n$log===== V01 GEOMETRY PROBE END =====")
    }

    private companion object {
        /** 已知失败样本（s015/s017→s018、s023/s025→s026）所在的资源。 */
        const val TARGET_HREF = "OEBPS/ch01-splits.xhtml"
        const val EDGE = 2.0
        const val MAX_HOPS = 6
        const val PAGE_TURN_WAIT_MS = 800L
        val KNOWN_FAIL_IDS = listOf("s015", "s017", "s018", "s023", "s025", "s026")
    }
}
