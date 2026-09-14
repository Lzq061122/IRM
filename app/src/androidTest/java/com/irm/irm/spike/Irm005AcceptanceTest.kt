package com.irm.irm.spike

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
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
import kotlin.math.abs

/**
 * IRM-005 R4：验收矩阵 A1~A8 的**真机**自动化。
 *
 * 三个刻意的取舍：
 *
 * 1. **点击注入用 `android.app.UiAutomation.injectInputEvent`，不引 uiautomator。**
 *    理由：`UiAutomation` 是 instrumentation 自带的能力（API 18+，无需额外依赖、无需改构建文件），
 *    注入的是真正的 touch 事件，WebView 会照常派发 click —— 而 A1 要测的正是
 *    "真实点击坐标 -> Readium 回传哪个 decoration id"这条链路。
 *    Compose 的 `performTouchInput` 走的是 Compose 语义树，Readium 的内容在 WebView 里，
 *    不经过 Compose 命中测试，拿不到这个链路，所以不用它。
 *
 * 2. **CSS px -> 屏幕 px 的换算靠实测反推，不靠 `devicePixelRatio` 猜。**
 *    先在页面里装一个捕获阶段的 click 记录器，点两个已知屏幕点，读回 Readium 看到的
 *    clientX/clientY，两点解出线性映射（scale + offset）。
 *    Readium 的命中测试用的就是 event.clientX/clientY（已反编译 readium-reflowable.js 确认）。
 *
 * 3. **统计口径全部交给 [Irm005TapTally]（纯 JVM，有本机单测锁死）**，本文件只负责"施测 + 记账"。
 */
@RunWith(AndroidJUnit4::class)
class Irm005AcceptanceTest {

    @Test
    fun a1_epub2Reflowable() {
        runBook("epub2-reflowable.epub", SpikeActivity.DEFAULT_TRUTH_ASSET, "epub2-reflowable")
    }

    @Test
    fun a1_epub3Reflowable() {
        runBook("epub3-reflowable.epub", SpikeActivity.DEFAULT_TRUTH_ASSET, "epub3-reflowable")
    }

    @Test
    fun a1_complexMarkup() {
        runBook("complex-markup.epub", SpikeActivity.DEFAULT_TRUTH_ASSET, "complex-markup")
    }

    @Test
    fun a1_highRiskSynthetic() {
        runBook(
            SpikeActivity.HIGH_RISK_EPUB_ASSET,
            SpikeActivity.HIGH_RISK_TRUTH_ASSET,
            SpikeActivity.HIGH_RISK_BOOK_ID,
        )
    }

    @Test
    fun a3_a5_a6_reflowAndLinksAndSelection() {
        runA3A5A6("complex-markup.epub", SpikeActivity.DEFAULT_TRUTH_ASSET, "complex-markup")
    }

    // ------------------------------------------------------------------ 主流程

    private fun runBook(epubAsset: String, truthAsset: String, bookId: String) {
        val log = StringBuilder()
        log.line("=")
        log.line("A1/A2/A4/A7 book=$bookId epub=$epubAsset truth=$truthAsset")
        log.line("device=${deviceFingerprint()}")

        val host = Host(epubAsset, truthAsset, bookId)
        val scenario = host.launch()
        try {
            val booted = host.awaitBoot()
            log.line("boot ok=$booted err=${SpikeRuntime.lastError}")
            if (!booted) dumpTimeline(log)
            assertTrue("SpikeActivity boot 失败：${SpikeRuntime.lastError}", booted)
            val acc = host.acceptance()
            assertTrue("acceptance 会话为空", acc != null)

            val words = acc!!.words()
            val tally = Irm005TapTally(words)
            log.line("words=${words.size} denominator=${words.count { !it.expectedToFail }} expectedToFail=${words.count { it.expectedToFail }}")

            val hrefs = words.map { it.href }.distinct()
            log.line("hrefs=$hrefs readingOrder=${acc.readingOrderHrefs()}")

            var totalApplyMs = 0L
            var totalApplied = 0
            var pad50: Pair<Int, Long>? = null
            var maxResidual = 0.0
            var residualSamples = 0
            var residualSum = 0.0

            for (href in hrefs) {
                val actual = acc.actualHref(href)
                if (actual == null) {
                    words.filter { it.href == href }.forEach { tally.recordNotProbed(it.id, "HREF_UNRESOLVED") }
                    log.line("A1 href=$href -> HREF_UNRESOLVED（真值表 href 没能映射到 readingOrder）")
                    continue
                }
                if (!onMain { acc.goTo(actual) }) {
                    words.filter { it.href == href }.forEach { tally.recordNotProbed(it.id, "GO_TIMEOUT") }
                    log.line("A1 href=$actual -> GO_TIMEOUT")
                    continue
                }
                onMain { acc.injectScript() }

                // A4 基线（instrument 前）
                val before = onMain { acc.layoutMetrics() }
                log.line("A4 baseline href=$actual -> $before")

                // 坐标标定：必须在 applyDecorations 之前，避免标定点击误触发装饰
                val wv = host.currentWebView()
                if (wv == null) {
                    words.filter { it.href == href }.forEach { tally.recordNotProbed(it.id, "NO_WEBVIEW") }
                    log.line("A1 href=$actual -> NO_WEBVIEW（找不到 WebView，无法注入点击）")
                    continue
                }
                val calib = calibrate(acc, wv, host)
                if (calib == null) {
                    words.filter { it.href == href }.forEach { tally.recordNotProbed(it.id, "CALIB_FAILED") }
                    log.line("A1 href=$actual -> CALIB_FAILED（坐标标定失败，不敢瞎点）")
                    continue
                }
                log.line("A1 calib href=$actual -> ${calib.evidence}")

                // A7：应用装饰的耗时
                val (applied, applyMs) = onMain { acc.applyDecorations(actual) }
                totalApplyMs += applyMs
                totalApplied += applied
                val located = onMain { acc.waitStable() }
                log.line("A1 locate href=$actual applied=$applied located=${located.size} missing=${(words.filter { it.href == href }.map { it.id }.toSet() - located)}")
                log.line("A7 apply href=$actual count=$applied tookMs=$applyMs")

                // A4 instrument 后
                val after = onMain { acc.layoutMetrics() }
                log.line("A4 after href=$actual -> $after")

                // A2：可见曝光批量
                val batchBefore = acc.batchCount()
                val observed = onMain { acc.installObserver() }
                Thread.sleep(BATCH_WINDOW_WAIT_MS)
                val batchAfter = acc.batchCount()
                val sizesInWindow = acc.batchReport().batchSizes.drop(batchBefore)
                log.line("A2 href=$actual observedCount=$observed batchesInWindow=${batchAfter - batchBefore} sizes=$sizesInWindow")
                log.line("A2 diagnostics href=$actual -> ${onMain { acc.diagnostics() }}")

                // A1：逐词点击
                val vp = onMain { acc.viewport() }
                val rects = onMain { acc.rects() }
                val byId = rects.groupBy { it.id }
                val wordsHere = words.filter { it.href == href }
                for (word in wordsHere) {
                    val candidate = byId[word.id].orEmpty().firstOrNull { r ->
                        r.width > 0 && r.height > 0 &&
                            r.centerX >= EDGE_MARGIN && r.centerX <= (vp?.innerWidth ?: 0.0) - EDGE_MARGIN &&
                            r.centerY >= EDGE_MARGIN && r.centerY <= (vp?.innerHeight ?: 0.0) - EDGE_MARGIN
                    }
                    if (word.id !in located || candidate == null) {
                        tally.recordNotProbed(word.id, "NOT_LOCATED_OR_OFF_VIEWPORT")
                        continue
                    }
                    val screen = calib.toScreen(candidate.centerX, candidate.centerY)
                    if (!host.inScreen(screen.first, screen.second)) {
                        tally.recordNotProbed(word.id, "OFF_SCREEN")
                        continue
                    }
                    SpikeRuntime.intendedTapId = word.id
                    val tapsBefore = SpikeRuntime.probe.taps().size
                    val injected = host.injectTap(screen.first, screen.second)
                    Thread.sleep(TAP_SETTLE_MS)
                    val clicks = onMain { acc.drainClickLog() }
                    val newTaps = SpikeRuntime.probe.taps().drop(tapsBefore)

                    if (!injected) {
                        tally.recordNotProbed(word.id, "INJECT_FAILED")
                        continue
                    }
                    if (clicks.isEmpty()) {
                        tally.recordNotProbed(word.id, "NO_CLICK_EVENT")
                        continue
                    }
                    val observedClick = clicks.first()
                    val residual = abs(observedClick.first - candidate.centerX) +
                        abs(observedClick.second - candidate.centerY)
                    residualSum += residual
                    residualSamples += 1
                    maxResidual = maxOf(maxResidual, residual)

                    val hit = newTaps.firstOrNull()
                    when {
                        hit == null -> tally.recordNoEvent(word.id, candidate.centerX, candidate.centerY)
                        hit.actualId == word.id -> tally.recordExact(word.id, candidate.centerX, candidate.centerY)
                        else -> tally.recordMismatch(word.id, hit.actualId, candidate.centerX, candidate.centerY)
                    }
                }
                SpikeRuntime.intendedTapId = null

                if (pad50 == null && applied > 0) {
                    pad50 = onMain { acc.applyPaddedDecorations(actual, 50) }
                }
            }

            val report = tally.report(bookId)
            log.line("A1 calib residual: samples=$residualSamples meanCssPx=${if (residualSamples == 0) "-" else "%.2f".format(residualSum / residualSamples)} maxCssPx=${"%.2f".format(maxResidual)}")
            log.line("A7 total applied=$totalApplied totalMs=$totalApplyMs perWordMs=${if (totalApplied == 0) "-" else "%.2f".format(totalApplyMs.toDouble() / totalApplied)}")
            log.line("A7 padded50=${pad50?.first} tookMs=${pad50?.second}")
            logReport(log, report)
        } finally {
            flush(log)
            runCatching { scenario.close() }
        }
    }

    // ------------------------------------------------------------------ A3 / A5 / A6

    private fun runA3A5A6(epubAsset: String, truthAsset: String, bookId: String) {
        val log = StringBuilder()
        log.line("=")
        log.line("A3/A5/A6 book=$bookId")
        log.line("device=${deviceFingerprint()}")

        val host = Host(epubAsset, truthAsset, bookId)
        val scenario = host.launch()
        try {
            val booted = host.awaitBoot()
            if (!booted) dumpTimeline(log)
            assertTrue("boot 失败：${SpikeRuntime.lastError}", booted)
            val acc = host.acceptance()!!
            val href = acc.words().firstOrNull()?.href
            if (href == null) {
                log.line("A3/A5/A6 跳过：真值表无条目")
                return
            }
            val actual = acc.actualHref(href)!!
            assertTrue("goTo 失败", onMain { acc.goTo(actual) })
            onMain { acc.injectScript() }
            Thread.sleep(400)

            // ---- A3 重排恢复：必须先上装饰，否则"重排后还在不在"无从谈起
            val (appliedA3, msA3) = onMain { acc.applyDecorations(actual) }
            val locatedA3 = onMain { acc.waitStable() }
            log.line("A3 prepare applied=$appliedA3 tookMs=$msA3 located=${locatedA3.size}")
            val locBefore = onMain { acc.currentLocator() }
            val locatedBefore = onMain { acc.locatedIds() }.size
            onMain { acc.setFontSize(FONT_SCALE) }
            Thread.sleep(REFLOW_WAIT_MS)
            val locAfter = onMain { acc.currentLocator() }
            val locatedAfter = onMain { acc.locatedIds() }.size
            log.line("A3 fontSize=$FONT_SCALE")
            log.line("A3 locator before = $locBefore")
            log.line("A3 locator after  = $locAfter")
            log.line("A3 locatedCount before=$locatedBefore after=$locatedAfter")

            // ---- A5 内部链接
            val links = onMain { acc.linkRects() }
            if (links.isEmpty()) {
                log.line("A5 未自动验证：该资源正文里没有 <a href>（linkRects 为空）")
            } else {
                val wv = host.currentWebView()
                val calib = if (wv == null) null else calibrate(acc, wv, host)
                if (calib == null) {
                    log.line("A5 未自动验证：坐标标定失败（links=${links.map { it.href }}）")
                } else {
                    val target = links.first()
                    val before = onMain { acc.currentLocator() }
                    val jumpsBefore = SpikeRuntime.jumpToLocatorCount
                    val tapsBefore = SpikeRuntime.onTapCount
                    val p = calib.toScreen(target.centerX, target.centerY)
                    val injected = host.injectTap(p.first, p.second)
                    Thread.sleep(800)
                    val after = onMain { acc.currentLocator() }
                    log.line("A5 link href=${target.href} text=${target.text.take(20)} injected=$injected")
                    log.line("A5 onJumpToLocator 次数 $jumpsBefore -> ${SpikeRuntime.jumpToLocatorCount} / onTap 次数 $tapsBefore -> ${SpikeRuntime.onTapCount}")
                    log.line("A5 locator before = $before")
                    log.line("A5 locator after  = $after")
                    log.line("A5 locatorChanged=${before != after}")
                }
            }

            // ---- A6 文本选择
            val wv2 = host.currentWebView()
            val calib2 = if (wv2 == null) null else calibrate(acc, wv2, host)
            val rects = onMain { acc.rects() }
            if (calib2 == null || rects.isEmpty()) {
                log.line("A6 未自动验证：标定失败或无装饰坐标（rects=${rects.size}）")
            } else {
                val r = rects.first()
                val p = calib2.toScreen(r.centerX, r.centerY)
                onMain { acc.clearSelection() }
                val injected = host.injectLongPress(p.first, p.second)
                Thread.sleep(800)
                val selection = onMain { acc.currentSelection() }
                log.line("A6 longPress at css=(${r.centerX},${r.centerY}) screen=($p) injected=$injected")
                log.line("A6 selection = ${selection ?: "null（未产生选区）"}")
            }
        } finally {
            flush(log)
            runCatching { scenario.close() }
        }
    }

    // ------------------------------------------------------------------ 报告

    /**
     * 把 Activity 侧的内存时间线倒进 logcat。
     *
     * `SpikeRuntime.log` 只写内存（`timeline` + `probe.note`），**不进 logcat** ——
     * 于是设备上失败时只能看到一句 `boot ok=false err=null`，完全不知道卡在哪。
     * 2026-09-14 排查"navigator 从未挂载"就吃了这个亏：光看 boot 结果推不出来。
     * 失败路径一律先倒时间线再断言。
     */
    private fun dumpTimeline(log: StringBuilder) {
        val lines = SpikeRuntime.timeline()
        log.line("-- SpikeRuntime.timeline（${lines.size} 行，倒序前 60 行）--")
        lines.takeLast(60).forEach { log.line("   $it") }
        log.line("-- timeline end --")
    }

    private fun logReport(log: StringBuilder, report: Irm005TapTally.Report) {
        val o = report.overall
        log.line("-- A1 总表 book=${report.bookId}")
        log.line("   denominatorExpected=${o.denominatorExpected} probed=${o.probed} exact=${o.exact} mismatch=${o.mismatch} noEvent=${o.noEvent} notProbed=${o.notProbed}")
        log.line("   accuracy(strict)=${fmt(o.accuracy())} accuracy(exclNoEvent)=${fmt(o.accuracyExcludingNoEvent())}")
        log.line("   mismatchDetail=${o.mismatchDetail}")
        log.line("   noEventIds=${o.noEventIds}")
        log.line("   notProbedIds=${o.notProbedIds}")
        log.line("   duplicates=${report.duplicates}")

        report.perBook.forEach { (book, t) ->
            log.line("-- A1 per-book book=$book expected=${t.denominatorExpected} probed=${t.probed} exact=${t.exact} mismatch=${t.mismatch} noEvent=${t.noEvent} notProbed=${t.notProbed} acc=${fmt(t.accuracy())}")
        }
        report.perRiskCategory.forEach { (risk, t) ->
            log.line("-- A1 per-risk risk=$risk expected=${t.denominatorExpected} probed=${t.probed} exact=${t.exact} mismatch=${t.mismatch} noEvent=${t.noEvent} notProbed=${t.notProbed} acc=${fmt(t.accuracy())}")
            if (t.notProbed > 0) log.line("     notProbedIds=${t.notProbedIds}")
            if (t.mismatch > 0) log.line("     mismatchDetail=${t.mismatchDetail}")
            if (t.noEvent > 0) log.line("     noEventIds=${t.noEventIds}")
        }
        val ef = report.expectedFail
        log.line("-- A1 expectedToFail total=${ef.total} falseMatched=${ef.falseMatched}${ef.falseMatchedIds} correctRejections=${ef.correctRejections} notProbed=${ef.notProbed}${ef.notProbedIds}")
        log.line("-- A1 上下文退化词(before/after 为空串)=${report.degenerateContextWords}")
        log.line("-- A1 一行摘要 | book=${report.bookId} | probed=${o.probed} | exact=${o.exact} | mismatch=${o.mismatch} | noEvent=${o.noEvent} | notProbed=${o.notProbed} | acc=${fmt(o.accuracy())}")
    }

    private fun fmt(value: Double?): String = if (value == null) "null(分母为0)" else "%.4f".format(value)

    // ------------------------------------------------------------------ 点击注入 / 标定

    private data class Calibration(
        val scaleX: Double,
        val offsetX: Double,
        val scaleY: Double,
        val offsetY: Double,
        val evidence: String,
    ) {
        fun toScreen(cssX: Double, cssY: Double): Pair<Int, Int> =
            (cssX * scaleX + offsetX).toInt() to (cssY * scaleY + offsetY).toInt()
    }

    /**
     * 两点实测反推 CSS px -> 屏幕 px 的线性映射。
     *
     * 先验猜测只用来决定"点在哪"，最终映射完全由 Readium 实际看到的 clientX/clientY 解出，
     * 所以 `devicePixelRatio` 猜错了也不会污染结果。
     */
    private fun calibrate(acc: Irm005Acceptance, webView: WebView, host: Host): Calibration? {
        val vp = onMain { acc.viewport() } ?: return null
        val guessX = webView.width.toDouble() / vp.innerWidth
        val guessY = webView.height.toDouble() / vp.innerHeight
        onMain { acc.startClickLog() }

        val c1 = (vp.innerWidth * 0.25) to (vp.innerHeight * 0.30)
        val c2 = (vp.innerWidth * 0.70) to (vp.innerHeight * 0.65)
        val s1 = host.toScreen(webView, c1.first * guessX, c1.second * guessY)
        val s2 = host.toScreen(webView, c2.first * guessX, c2.second * guessY)

        SpikeRuntime.intendedTapId = null
        if (!host.injectTap(s1.first, s1.second)) return null
        Thread.sleep(CALIB_SETTLE_MS)
        if (!host.injectTap(s2.first, s2.second)) return null
        Thread.sleep(CALIB_SETTLE_MS)

        val clicks = onMain { acc.drainClickLog() }
        if (clicks.size < 2) return null
        val o1 = clicks[clicks.size - 2]
        val o2 = clicks[clicks.size - 1]
        val dx = o2.first - o1.first
        val dy = o2.second - o1.second
        if (abs(dx) < 20 || abs(dy) < 20) return null

        val scaleX = (s2.first - s1.first) / dx
        val scaleY = (s2.second - s1.second) / dy
        val offsetX = s1.first - o1.first * scaleX
        val offsetY = s1.second - o1.second * scaleY

        val evidence = "先验dpr猜测=${"%.3f".format(guessX)}x${"%.3f".format(guessY)} " +
            "实测scale=${"%.4f".format(scaleX)}x${"%.4f".format(scaleY)} " +
            "offset=(${"%.1f".format(offsetX)},${"%.1f".format(offsetY)}) " +
            "webViewOnScreen=${host.locationOf(webView).toList()} webViewSize=${webView.width}x${webView.height} " +
            "cssViewport=${"%.1f".format(vp.innerWidth)}x${"%.1f".format(vp.innerHeight)} dpr=${vp.devicePixelRatio}"
        return Calibration(scaleX, offsetX, scaleY, offsetY, evidence)
    }

    // ------------------------------------------------------------------ 宿主封装

    private inner class Host(
        private val epubAsset: String,
        private val truthAsset: String,
        private val bookId: String,
    ) {
        private val instrumentation = InstrumentationRegistry.getInstrumentation()
        private var activity: SpikeActivity? = null

        fun launch(): ActivityScenario<SpikeActivity> {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val intent = Intent(context, SpikeActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(SpikeActivity.EXTRA_EPUB_ASSET, epubAsset)
                putExtra(SpikeActivity.EXTRA_TRUTH_ASSET, truthAsset)
                putExtra(SpikeActivity.EXTRA_TARGET_BOOK_ID, bookId)
                putExtra(SpikeActivity.EXTRA_AUTO_PROBE, false)
            }
            val scenario = ActivityScenario.launch<SpikeActivity>(intent)
            scenario.onActivity { activity = it }
            return scenario
        }

        fun awaitBoot(): Boolean {
            val act = activity ?: return false
            val booted = runBlocking { act.awaitBoot() }
            if (!booted) return false
            // Fragment 在 Compose 的 AndroidView.update 里才 attach，必须显式等，
            // 否则 evaluateJavascript 会静默拿不到结果，被误判成"脚本没生效"。
            val ready = runBlocking { act.awaitNavigatorReady() }
            Log.i(TAG, "awaitBoot: booted=$booted navigatorReady=$ready")
            return ready
        }

        fun acceptance(): Irm005Acceptance? = activity?.acceptanceOrNull()

        fun locationOf(view: View): IntArray {
            val loc = IntArray(2)
            instrumentation.runOnMainSync { view.getLocationOnScreen(loc) }
            return loc
        }

        fun toScreen(webView: WebView, dx: Double, dy: Double): Pair<Int, Int> {
            val loc = locationOf(webView)
            return (loc[0] + dx).toInt() to (loc[1] + dy).toInt()
        }

        fun inScreen(x: Int, y: Int): Boolean {
            val decor = activity?.window?.decorView ?: return true
            return x >= 0 && y >= 0 && x <= decor.width && y <= decor.height
        }

        /** 当前可见的 WebView：可见面积最大者（ViewPager 会保留相邻页）。 */
        fun currentWebView(): WebView? {
            val act = activity ?: return null
            var best: WebView? = null
            var bestArea = 0
            instrumentation.runOnMainSync {
                val views = ArrayList<WebView>()
                collectWebViews(act.window.decorView, views)
                val rect = android.graphics.Rect()
                views.forEach { wv ->
                    val visible = wv.getGlobalVisibleRect(rect)
                    val area = if (visible) rect.width() * rect.height() else 0
                    if (area > bestArea) {
                        bestArea = area
                        best = wv
                    }
                }
            }
            return best
        }

        private fun collectWebViews(view: View, out: MutableList<WebView>) {
            if (view is WebView) out += view
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) collectWebViews(view.getChildAt(i), out)
            }
        }

        /** 真实 tap：DOWN -> 短暂停留 -> UP。返回是否注入成功。 */
        fun injectTap(x: Int, y: Int): Boolean = inject(x, y, TAP_HOLD_MS)

        /** 长按（A6 触发选区）。 */
        fun injectLongPress(x: Int, y: Int): Boolean = inject(x, y, LONG_PRESS_MS)

        private fun inject(x: Int, y: Int, holdMs: Long): Boolean {
            val automation = instrumentation.uiAutomation ?: return false
            val downTime = SystemClock.uptimeMillis()
            return runCatching {
                val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat(), 0)
                down.source = InputDevice.SOURCE_TOUCHSCREEN
                automation.injectInputEvent(down, true)
                down.recycle()
                Thread.sleep(holdMs)
                val upTime = SystemClock.uptimeMillis()
                val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, x.toFloat(), y.toFloat(), 0)
                up.source = InputDevice.SOURCE_TOUCHSCREEN
                automation.injectInputEvent(up, true)
                up.recycle()
                true
            }.getOrDefault(false)
        }
    }

    // ------------------------------------------------------------------ 工具

    private fun <T> onMain(block: suspend () -> T): T =
        runBlocking { withContext(Dispatchers.Main) { block() } }

    private fun StringBuilder.line(text: String) {
        append(text).append('\n')
    }

    /** logcat 单行有长度上限，按行切片打。 */
    private fun flush(log: StringBuilder) {
        log.toString().lineSequence().filter { it.isNotBlank() }.forEach { Log.i(TAG, it) }
    }

    private fun deviceFingerprint(): String =
        "${android.os.Build.MODEL}/${android.os.Build.DEVICE}/Android${android.os.Build.VERSION.RELEASE}/API${android.os.Build.VERSION.SDK_INT}"

    private companion object {
        const val TAG = "IRM005-R4"
        const val TAP_HOLD_MS = 60L
        const val LONG_PRESS_MS = 900L
        const val TAP_SETTLE_MS = 260L
        const val CALIB_SETTLE_MS = 300L
        const val BATCH_WINDOW_WAIT_MS = 700L
        const val REFLOW_WAIT_MS = 1_500L
        const val FONT_SCALE = 1.5
        const val EDGE_MARGIN = 4.0
    }
}
