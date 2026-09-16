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
 * IRM-005 / **V01**：正确 occurrence 与重排（对 F01/F02 的最小验证执行链）。
 *
 * 与历史 `Irm005AcceptanceTest`（A1~A8）的关系：
 * - 那份文件**一字未改**，历史两轮的 64/64、30/32、4/4 仍可原样复现；
 * - 本文件是审计之后新增的**独立**执行链，判据完全不同：
 *   施测点来自**预注册正文 oracle**（`irm005-oracle.json`，离线由 EPUB 源文本推出），
 *   验证同时要求 `caretRangeFromPoint` 独立确认"这个点下面是目标的第几个字符"。
 *   装饰自己的 rect **只作为诊断量**，从不参与真值。
 *
 * 为什么在本文件里另抄一份 Host/标定/注入工具：历史矩阵的结论依赖那份实现保持不变；
 * 与其改动被引用的代码，不如让新链自带一份（宁可重复，不要污染历史证据）。
 *
 * V01 的覆盖（审计 §8 V01 行）：
 *   普通 occurrence / 重复上下文 / soft-hyphen / inline / 跨 block 控制 /
 *   非初始位置的字号变化 / 旋转 / 切章后返回。
 */
@RunWith(AndroidJUnit4::class)
class Irm005V01Test {

    // ------------------------------------------------------------------ 用例

    @Test
    fun v01_highRisk_occurrenceReflowRotationChapterReturn() {
        runV01(
            epubAsset = SpikeActivity.HIGH_RISK_EPUB_ASSET,
            truthAsset = SpikeActivity.HIGH_RISK_TRUTH_ASSET,
            bookId = SpikeActivity.HIGH_RISK_BOOK_ID,
            withStability = true,
        )
    }

    @Test
    fun v01_epub2_plainOccurrence() {
        runV01("epub2-reflowable.epub", SpikeActivity.DEFAULT_TRUTH_ASSET, "epub2-reflowable", withStability = false)
    }

    @Test
    fun v01_epub3_plainOccurrenceAndChapterReturn() {
        runV01("epub3-reflowable.epub", SpikeActivity.DEFAULT_TRUTH_ASSET, "epub3-reflowable", withStability = true)
    }

    @Test
    fun v01_complexMarkup_plainOccurrence() {
        runV01("complex-markup.epub", SpikeActivity.DEFAULT_TRUTH_ASSET, "complex-markup", withStability = false)
    }

    /**
     * **判据自检（fault injection）**：故意把标定采成坏样，确认
     * `CALIBRATION_SUSPECT` 真的会被触发，且**不会**污染 `explicitFailures`。
     *
     * 为什么必须跑这一条：`CALIBRATION_SUSPECT` 是"样本可疑"时才走的分支，
     * 而 AVD 的标定一直很干净 —— 不注入就永远走不到那条分支，等于**没被验证过**。
     * 只靠本机单测（`Irm005OracleTallyTest`）只能证明"给定坏证据时判定正确"，
     * 证明不了"设备链路上真能把坏证据识别出来并送达判定"。
     *
     * 注入方式刻意选在**标定采样本身**（与真机 2026-09-16 的坏样同源）：
     * 把第二次采样点的屏幕坐标挪掉半格，使换算出的 `scale` 严重偏离 `dpr`
     * —— 制造出与 `scale=2.2903 offset=(-31.0,44.5)` 同类的**工具侧退化**，
     * 而不是伪造一个"可疑"布尔值直接喂给判定。
     */
    @Test
    fun v01_faultInjection_corruptCalibrationMustBecomeCalibrationSuspect() {
        runV01(
            epubAsset = "epub2-reflowable.epub",
            truthAsset = SpikeActivity.DEFAULT_TRUTH_ASSET,
            bookId = "epub2-reflowable",
            withStability = false,
            corruptCalibration = true,
        )
    }

    // ------------------------------------------------------------------ 主流程

    private fun runV01(
        epubAsset: String,
        truthAsset: String,
        bookId: String,
        withStability: Boolean,
        /** fault injection：把标定采成坏样（见 `v01_faultInjection_...` 用例）。 */
        corruptCalibration: Boolean = false,
    ) {
        val log = StringBuilder()
        log.line("=")
        log.line("V01 book=$bookId epub=$epubAsset truth=$truthAsset stability=$withStability")
        log.line("device=${deviceFingerprint()}")
        if (corruptCalibration) {
            log.line("⚠️ FAULT INJECTION 开启：标定将被故意采成坏样（本用例的结论**不得**当作产品证据）")
        }

        val host = Host(epubAsset, truthAsset, bookId)
        val scenario = host.launch()
        try {
            val booted = host.awaitBoot()
            log.line("boot ok=$booted err=${SpikeRuntime.lastError}")
            if (!booted) dumpTimeline(log)
            assertTrue("SpikeActivity boot 失败：${SpikeRuntime.lastError}", booted)

            val acc = host.acceptance()
            assertTrue("acceptance 会话为空（oracle 未加载？）", acc != null)

            val oracleTable = acc!!.oracleTable()
            val truthTable = acc.truthTable()
            val plan = oracleTable.v01
            val tally = Irm005OracleTally(oracleTable, truthTable)
            val stability = Irm005StabilityTally()

            val bookMain = plan.mainSet.filter { oracleTable.byId(it)?.bookId == bookId }
            val bookControl = plan.controlSet.filter { oracleTable.byId(it)?.bookId == bookId }
            log.line(
                "V01 固定分母 book=$bookId main=${bookMain.size}/${plan.mainDenominator} " +
                    "control=${bookControl.size}/${plan.controlDenominator} " +
                    "reflow=${plan.reflowSet} rotation=${plan.rotationSet} chapterReturn=${plan.chapterReturnSet}",
            )

            val hrefs = (bookMain + bookControl).mapNotNull { oracleTable.byId(it)?.href }.distinct()
            log.line("hrefs=$hrefs readingOrder=${acc.readingOrderHrefs()}")

            for (href in hrefs) {
                val actualHref = acc.actualHref(href)
                if (actualHref == null) {
                    markNotProbed(tally, oracleTable, bookMain + bookControl, href, "HREF_UNRESOLVED")
                    log.line("V01 href=$href -> HREF_UNRESOLVED")
                    continue
                }
                if (!onMain { acc.goTo(actualHref) }) {
                    markNotProbed(tally, oracleTable, bookMain + bookControl, href, "GO_TIMEOUT")
                    log.line("V01 href=$actualHref -> GO_TIMEOUT")
                    continue
                }
                onMain { acc.injectScript() }
                onMain { acc.injectOracleScript() }
                log.line("V01 oracleBlocks href=$actualHref -> ${truncate(onMain { acc.oracleBlockInventory() })}")
                log.line("V01 oracleViewport href=$actualHref -> ${onMain { acc.oracleViewportInfo() }}")

                val (applied, applyMs) = onMain { acc.applyDecorations(actualHref) }
                val located = onMain { acc.waitStable() }
                log.line(
                    "V01 locate href=$actualHref applied=$applied located=${located.size} " +
                        "page=${acc.pageIndex()}/${acc.pageCount()} applyMs=$applyMs",
                )

                val wv = host.currentWebView()
                val calib = if (wv == null) null else calibrate(acc, wv, host, corruptCalibration)
                if (wv == null || calib == null) {
                    markNotProbed(
                        tally, oracleTable, bookMain + bookControl, href,
                        if (wv == null) "NO_WEBVIEW" else "CALIB_FAILED",
                        if (wv == null) null else columnCount(acc),
                    )
                    log.line("V01 href=$actualHref -> ${if (wv == null) "NO_WEBVIEW" else "CALIB_FAILED"}")
                    continue
                }
                log.line("V01 calib href=$actualHref -> ${calib.evidence}")

                val wordsHere = bookMain.filter { oracleTable.byId(it)?.href == href }
                val controlsHere = bookControl.filter { oracleTable.byId(it)?.href == href }

                var rectsById = loadOracleRects(acc, actualHref)
                for (id in wordsHere) {
                    val entry = oracleTable.byId(id) ?: continue
                    val outcome = measureAndTap(host, acc, calib, entry, rectsById, actualHref)
                    if (outcome.pageChanged) {
                        rectsById = loadOracleRects(acc, actualHref)
                    }
                    tally.record(outcome.observation)
                    log.line("V01 row $id ${rowLine(outcome.observation, oracleTable)}")
                }
                for (id in controlsHere) {
                    val entry = oracleTable.byId(id) ?: continue
                    val obs = measureControl(host, acc, calib, entry)
                    tally.record(obs)
                    log.line("V01 ctl $id notProbed=${obs.notProbedReason} decorationPresent=${obs.decorationPresent} actual=${obs.actualId}")
                }

                if (withStability) {
                    runFontAndRotation(
                        host, acc, log, oracleTable, stability, href, actualHref,
                        plan.reflowSet.filter { oracleTable.byId(it)?.href == href },
                        plan.rotationSet.filter { oracleTable.byId(it)?.href == href },
                    )
                    val chapterRef = plan.chapterReturnSet.filter {
                        oracleTable.byId(it)?.bookId == bookId && oracleTable.byId(it)?.href == href
                    }
                    if (chapterRef.isNotEmpty()) {
                        log.line("V01 chapterReturn 参考阶段 href=$href ids=$chapterRef")
                        probePhase(host, acc, log, oracleTable, stability, "CH_REF", href, chapterRef)
                    }
                }
            }

            // ---- 切章往返：全部资源都走过一遍之后，逐个"回到"先前的资源重新核对
            if (withStability) {
                val chapterIds = plan.chapterReturnSet.filter { oracleTable.byId(it)?.bookId == bookId }
                if (chapterIds.isNotEmpty()) {
                    log.line("V01 chapterReturn 开始 ids=$chapterIds hrefs(倒序)=${hrefs.reversed()}")
                    hrefs.reversed().forEach { truthHref ->
                        val actual = acc.actualHref(truthHref) ?: return@forEach
                        if (!onMain { acc.goTo(actual) }) {
                            log.line("V01 chapterReturn goTo 失败 href=$actual")
                            return@forEach
                        }
                        onMain { acc.injectScript() }
                        onMain { acc.injectOracleScript() }
                        probePhase(
                            host, acc, log, oracleTable, stability, "CH_BACK", truthHref,
                            chapterIds.filter { oracleTable.byId(it)?.href == truthHref },
                        )
                    }
                }
            }

            // ---------------------------------------------------------- 报告
            val report = tally.report(bookId)
            log.line("-- V01 总表 book=${report.overall.label}")
            log.line("   ${report.overall.oneLine()}")
            if (report.overall.invalidatedByCalibration) {
                log.line(
                    "   ⚠️ 本轮 overall 的 accFixed 因标定退化**不可引用**（CALIB_SUSPECT=" +
                        "${report.overall.calibrationSuspect}）；它既不算通过也不算失败。" +
                        "不得把它读成 reader 漂移。",
                )
            }
            // ---- 跨排版门禁（2026-09-16 真机复跑逼出来的常驻维度）
            // 同一份 APK 在 column-count=1 / 2 下失败集合会换人；合并报数=虚假安全感。
            if (report.overall.perColumnCount.isEmpty()) {
                log.line("-- V01 per-column 无列数信息（column-count 解析失败）")
            } else {
                log.line("-- V01 per-column（跨排版门禁：各列必须**分别**达标）")
                report.overall.perColumnCount.forEach { (col, t) ->
                    log.line("   col=$col ${t.oneLine()}")
                    if (t.explicitFailures > 0 && t.detail.isNotEmpty()) log.line("     fail=${t.detail}")
                }
                val cols = report.overall.perColumnCount.keys.sorted()
                val rates = cols.map { report.overall.perColumnCount.getValue(it).accuracyFixed() }
                log.line("   per-column accFixed=${cols.zip(rates).joinToString(" ") { "${it.first}:${Irm005OracleTally.fmt(it.second)}" }}")
                if (rates.size > 1 && rates.any { it == null }) {
                    log.line("   跨排版结论=INCONCLUSIVE（有列无数）")
                } else if (rates.filterNotNull().distinct().size > 1) {
                    log.line("   ⚠️ 跨排版结论=NOT_CONSISTENT：单列达标**不能**外推为达标")
                } else {
                    log.line("   跨排版结论=CONSISTENT")
                }
            }
            report.perBook.forEach { (book, t) -> log.line("-- V01 per-book book=$book ${t.oneLine()}") }
            report.perRiskCategory.forEach { (risk, t) ->
                log.line("-- V01 per-risk risk=$risk ${t.oneLine()}")
                if (t.detail.isNotEmpty()) log.line("     detail=${t.detail}")
            }
            log.line("-- V01 control ${report.control.oneLine()}")
            if (report.control.detail.isNotEmpty()) log.line("   controlDetail=${report.control.detail}")
            log.line("-- V01 全量明细（含无法测量/漂移原因）")
            report.overall.detail.forEach { log.line("   $it") }
            log.line("-- V01 能力分栏（禁止用一栏覆盖另一栏）")
            report.capability.forEach { c ->
                log.line("   [${c.status}] ${c.capability} num=${c.numerator} den=${c.denominator} :: ${c.note}")
            }
            log.line("-- V01 duplicates=${report.duplicates}")
            log.line("-- V01 稳定性（重排/旋转/切章往返）")
            stability.rows().forEach { r ->
                log.line("   ${r.id} ${r.verdict} ref=${r.referencePhase}${r.referenceCell} cells=${r.cells}")
            }
            log.line("-- V01 stabilitySummary=${stability.summary()}")
            log.line("-- V01 一行摘要 | book=$bookId | 分母=${report.overall.denominatorExpected} | VERIFIED=${report.overall.verified} | accFixed=${Irm005OracleTally.fmt(report.overall.accuracyFixed())} | control=${report.control.cleanReject}/${report.control.denominatorExpected}")
            log.line(
                "-- V01 门禁一行 | book=$bookId | calibSuspect=${report.overall.calibrationSuspect} " +
                    "| colCounts=${report.overall.perColumnCount.keys.sorted()} " +
                    "| perColAccFixed=${report.overall.perColumnCount.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${Irm005OracleTally.fmt(it.value.accuracyFixed())}" }}",
            )

            if (corruptCalibration) {
                // ---- fault-injection 自检：**必须**真的触发，否则这个用例什么也没证明。
                // 只断言"跑了没崩"是最容易写出的假测试；这里要求判定链真的把它识别成
                // 工具侧退化，并且**没有**把它算成被测对象的失败。
                val suspect = report.overall.calibrationSuspect
                val drift = report.overall.tapDrift
                val explicit = report.overall.explicitFailures
                log.line(
                    "-- V01 FAULT-INJECTION 自检 | calibSuspect=$suspect tapDrift=$drift " +
                        "explicitFailures=$explicit invalidated=${report.overall.invalidatedByCalibration}",
                )
                assertTrue(
                    "fault injection 未生效：CALIBRATION_SUSPECT 必须 > 0（实际 $suspect）——" +
                        "说明坏标定没有被识别，或注入点没走到判定链",
                    suspect > 0,
                )
                assertTrue(
                    "坏标定被错误记成 explicitFailures（$explicit）—— 工具问题不得写成产品缺陷",
                    explicit == 0,
                )
                assertTrue(
                    "overall 必须被标为 invalidatedByCalibration，否则下游仍会引用这个假准确率",
                    report.overall.invalidatedByCalibration,
                )
                // 反面对照：真正的问题类型（错目标 / 跨块控制）不该被这个注入抹掉
                log.line(
                    "-- V01 FAULT-INJECTION 对照 | control=${report.control.oneLine()}",
                )
            }
        } finally {
            flush(log)
            runCatching { scenario.close() }
        }
    }

    // ------------------------------------------------------------------ 单个目标的施测

    private data class TapOutcome(
        val observation: Irm005OracleTally.Observation,
        val pageChanged: Boolean,
    )

    /**
     * 测一个 `IN_BLOCK` 目标。
     *
     * 顺序：oracle 定位 → （必要时翻页把目标带入视口）→ 标定换算 → 真实触摸 →
     * 页面自报点击点 → caret 独立探针 → 歧义集 → 回传 id。
     */
    /**
     * 用 Readium 自己的翻页把目标带进视口（分页模式没有滚动补测）。
     *
     * 返回 (最后一次定位结果, 翻了几页)。翻页后若该装饰从 DOM 消失就重下装饰。
     */
    private fun bringIntoViewport(
        acc: Irm005Acceptance,
        entry: OracleEntry,
        actualHref: String,
    ): Pair<Irm005OracleTally.OracleLocate?, Int> {
        var locate = OracleJsParser.locate(onMain { acc.oracleLocate(entry) })
        var hops = 0
        while (locate?.point != null && !pointInViewport(acc, locate.point) && hops < MAX_PAGE_HOPS) {
            if (!onMain { acc.goForwardPage() }) break
            Thread.sleep(PAGE_TURN_WAIT_MS)
            onMain { acc.injectOracleScript() }
            if (!onMain { acc.locatedIds() }.contains(entry.id)) {
                onMain { acc.applyDecorations(actualHref) }
                onMain { acc.waitStable() }
            }
            locate = OracleJsParser.locate(onMain { acc.oracleLocate(entry) })
            hops += 1
        }
        return locate to hops
    }

    private fun measureAndTap(
        host: Host,
        acc: Irm005Acceptance,
        calib: Calibration,
        entry: OracleEntry,
        oracleRects: Map<String, List<Irm005OracleTally.IrmRect>>,
        actualHref: String,
    ): TapOutcome {
        val (locate, pageHops) = bringIntoViewport(acc, entry, actualHref)
        val columns = columnCount(acc)

        if (locate == null || !locate.measurable || locate.point == null) {
            return TapOutcome(
                observation = Irm005OracleTally.Observation(
                    id = entry.id, notProbedReason = null, oracleLocate = locate,
                    requestedCssX = null, requestedCssY = null, tapCssX = null, tapCssY = null,
                    caret = null, actualId = null, ambiguousIds = emptyList(),
                    eventPointCss = null, decorationRects = emptyList(), decorationPresent = false,
                    calibration = calib.tallyEvidence, columnCount = columns,
                ),
                pageChanged = pageHops > 0,
            )
        }

        val point = locate.point!!
        val screen = calib.toScreen(point.first, point.second)
        val notProbed = when {
            !pointInViewport(acc, point) -> "OFF_VIEWPORT_AFTER_${pageHops}_PAGE_HOPS"
            !host.inScreen(screen.first, screen.second) -> "OFF_SCREEN"
            else -> null
        }
        if (notProbed != null) {
            return TapOutcome(
                observation = Irm005OracleTally.Observation(
                    id = entry.id, notProbedReason = notProbed, oracleLocate = locate,
                    requestedCssX = point.first, requestedCssY = point.second,
                    tapCssX = null, tapCssY = null, caret = null, actualId = null,
                    ambiguousIds = emptyList(), eventPointCss = null,
                    decorationRects = emptyList(), decorationPresent = false,
                    calibration = calib.tallyEvidence, columnCount = columns,
                ),
                pageChanged = pageHops > 0,
            )
        }

        onMain { acc.startClickLog() }
        SpikeRuntime.intendedTapId = entry.id
        val tapsBefore = SpikeRuntime.probe.taps().size
        val injected = host.injectTap(screen.first, screen.second)
        Thread.sleep(TAP_SETTLE_MS)
        val clicks = onMain { acc.drainClickLog() }
        val newTaps = SpikeRuntime.probe.taps().drop(tapsBefore)
        SpikeRuntime.intendedTapId = null

        if (!injected) {
            return TapOutcome(
                notProbedObs(entry.id, "INJECT_FAILED", locate, point, calib.tallyEvidence, columns),
                pageChanged = pageHops > 0,
            )
        }
        if (clicks.isEmpty()) {
            return TapOutcome(
                notProbedObs(entry.id, "NO_CLICK_EVENT", locate, point, calib.tallyEvidence, columns),
                pageChanged = pageHops > 0,
            )
        }

        val tap = clicks.last()
        val caret = OracleJsParser.caret(onMain { acc.caretAt(tap.first, tap.second) })
        val ambiguous = oracleRects.filter { (_, rects) -> rects.any { it.contains(tap.first, tap.second) } }.keys.toList()
        val hit = newTaps.firstOrNull()
        val decoRects = decorationRectsFor(acc, entry.id)

        return TapOutcome(
            observation = Irm005OracleTally.Observation(
                id = entry.id,
                notProbedReason = null,
                oracleLocate = locate,
                requestedCssX = point.first,
                requestedCssY = point.second,
                tapCssX = tap.first,
                tapCssY = tap.second,
                caret = caret,
                actualId = hit?.actualId,
                ambiguousIds = ambiguous,
                eventPointCss = hit?.let { h ->
                    if (h.pointCssX == null || h.pointCssY == null) null else h.pointCssX to h.pointCssY!!
                },
                decorationRects = decoRects,
                decorationPresent = decoRects.isNotEmpty(),
                calibration = calib.tallyEvidence,
                columnCount = columns,
            ),
            pageChanged = pageHops > 0,
        )
    }

    /**
     * 测一个越界控制项：正文里不存在该 surface（oracle 独立推出 `CROSS_BLOCK_ONLY`）。
     *
     * 施测点只能取"Readium 自己渲染出来的装饰" —— 这里**故意**如此：
     * 要问的问题正是"Readium 会不会把一个正文里不存在的词当成可定位词"。
     */
    private fun measureControl(
        host: Host,
        acc: Irm005Acceptance,
        calib: Calibration,
        entry: OracleEntry,
    ): Irm005OracleTally.Observation {
        val decoRects = decorationRectsFor(acc, entry.id)
        val columns = columnCount(acc)
        val empty = Irm005OracleTally.Observation(
            id = entry.id, notProbedReason = null, oracleLocate = null,
            requestedCssX = null, requestedCssY = null, tapCssX = null, tapCssY = null,
            caret = null, actualId = null, ambiguousIds = emptyList(),
            eventPointCss = null, decorationRects = decoRects, decorationPresent = decoRects.isNotEmpty(),
            calibration = calib.tallyEvidence, columnCount = columns,
        )
        if (decoRects.isEmpty()) {
            // Readium 没有为这个跨块假词解析出任何装饰 —— 这才是干净拒绝。
            return empty
        }
        val target = decoRects.first()
        val screen = calib.toScreen(target.centerX, target.centerY)
        if (!host.inScreen(screen.first, screen.second)) {
            return empty.copy(notProbedReason = "CONTROL_OFF_SCREEN")
        }
        onMain { acc.startClickLog() }
        SpikeRuntime.intendedTapId = entry.id
        val tapsBefore = SpikeRuntime.probe.taps().size
        val injected = host.injectTap(screen.first, screen.second)
        Thread.sleep(TAP_SETTLE_MS)
        val clicks = onMain { acc.drainClickLog() }
        val newTaps = SpikeRuntime.probe.taps().drop(tapsBefore)
        SpikeRuntime.intendedTapId = null
        if (!injected) return empty.copy(notProbedReason = "INJECT_FAILED")
        if (clicks.isEmpty()) return empty.copy(notProbedReason = "NO_CLICK_EVENT")
        val tap = clicks.last()
        val hit = newTaps.firstOrNull()
        return empty.copy(
            requestedCssX = target.centerX,
            requestedCssY = target.centerY,
            tapCssX = tap.first,
            tapCssY = tap.second,
            actualId = hit?.actualId,
            eventPointCss = hit?.let { h ->
                if (h.pointCssX == null || h.pointCssY == null) null else h.pointCssX to h.pointCssY!!
            },
        )
    }

    private fun notProbedObs(
        id: String,
        reason: String,
        locate: Irm005OracleTally.OracleLocate?,
        point: Pair<Double, Double>,
        calibration: Irm005OracleTally.CalibrationEvidence? = null,
        columnCount: Int? = null,
    ) = Irm005OracleTally.Observation(
        id = id, notProbedReason = reason, oracleLocate = locate,
        requestedCssX = point.first, requestedCssY = point.second,
        tapCssX = null, tapCssY = null, caret = null, actualId = null,
        ambiguousIds = emptyList(), eventPointCss = null,
        decorationRects = emptyList(), decorationPresent = false,
        calibration = calibration, columnCount = columnCount,
    )

    // ------------------------------------------------------------------ 重排 / 旋转 / 切章往返

    private fun runFontAndRotation(
        host: Host,
        acc: Irm005Acceptance,
        log: StringBuilder,
        oracleTable: OracleTable,
        stability: Irm005StabilityTally,
        truthHref: String,
        actualHref: String,
        reflow: List<String>,
        rotation: List<String>,
    ) {
        // ---- 字号变化。reflowSet 的成员都满足"块索引 > 0 且资源不是该书首个文档"，
        //      即审计要求的**非初始位置**；此处额外把当时的页号一起留证。
        if (reflow.isNotEmpty()) {
            log.line("V01 reflow 开始 href=$actualHref ids=$reflow page=${acc.pageIndex()}/${acc.pageCount()}")
            probePhase(host, acc, log, oracleTable, stability, "FONT_1.0", truthHref, reflow)
            onMain { acc.setFontSize(FONT_SCALE) }
            Thread.sleep(REFLOW_WAIT_MS)
            probePhase(host, acc, log, oracleTable, stability, "FONT_1.5", truthHref, reflow)
            onMain { acc.setFontSize(1.0) }
            Thread.sleep(REFLOW_WAIT_MS)
            probePhase(host, acc, log, oracleTable, stability, "FONT_1.0_BACK", truthHref, reflow)
        }

        // ---- 旋转（debug manifest 已声明 configChanges，Activity 不会被重建）
        if (rotation.isNotEmpty()) {
            log.line("V01 rotation 开始 href=$actualHref ids=$rotation")
            probePhase(host, acc, log, oracleTable, stability, "PORTRAIT", truthHref, rotation)
            onMain { acc.requestLandscape(true) }
            Thread.sleep(ROTATE_WAIT_MS)
            probePhase(host, acc, log, oracleTable, stability, "LANDSCAPE", truthHref, rotation)
            onMain { acc.requestLandscape(false) }
            Thread.sleep(ROTATE_WAIT_MS)
            probePhase(host, acc, log, oracleTable, stability, "PORTRAIT_BACK", truthHref, rotation)
        }
    }

    /** 一次相位：重新注入脚本 → 重新应用装饰 → 重新标定 → 逐目标"定位 + 真实触摸"。 */
    private fun probePhase(
        host: Host,
        acc: Irm005Acceptance,
        log: StringBuilder,
        oracleTable: OracleTable,
        stability: Irm005StabilityTally,
        phase: String,
        truthHref: String,
        ids: List<String>,
    ) {
        if (ids.isEmpty()) return
        val actualHref = acc.actualHref(truthHref) ?: return
        onMain { acc.injectScript() }
        onMain { acc.injectOracleScript() }
        onMain { acc.applyDecorations(actualHref) }
        val located = onMain { acc.waitStable() }
        val wv = host.currentWebView()
        val calib = if (wv == null) null else calibrate(acc, wv, host)
        log.line(
            "V01 phase=$phase href=$actualHref located=${located.size} " +
                "page=${acc.pageIndex()}/${acc.pageCount()} calib=${calib != null}",
        )

        ids.forEach { id ->
            val entry = oracleTable.byId(id) ?: return@forEach
            if (calib == null || wv == null) {
                stability.record(
                    Irm005StabilityTally.Probe(
                        id = id, phase = phase, blockIndex = null, charStart = null, charEnd = null,
                        surfaceInDom = null, matchKind = "UNRESOLVED", contextOk = false,
                        actualId = null, notProbedReason = "NO_WEBVIEW_OR_CALIB",
                    ),
                )
                return@forEach
            }
            // 相位切换（字号/旋转/切章）可能把目标挤到另一页；用翻页把它带回视口，
            // 否则"未测"会把稳定性结论说小 —— 但**绝不**用缩小分母的方式掩盖。
            val (locate, hops) = bringIntoViewport(acc, entry, actualHref)
            var actualId: String? = null
            var reason: String? = null
            when {
                locate == null || !locate.measurable || locate.point == null -> reason = "LOCATE_FAILED"
                !onMain { acc.locatedIds() }.contains(id) -> reason = "DECORATION_NOT_LOCATED"
                !pointInViewport(acc, locate.point) -> reason = "OFF_VIEWPORT_AFTER_${hops}_PAGE_HOPS"
                else -> {
                    val screen = calib.toScreen(locate.point.first, locate.point.second)
                    onMain { acc.startClickLog() }
                    SpikeRuntime.intendedTapId = id
                    val before = SpikeRuntime.probe.taps().size
                    val injected = host.injectTap(screen.first, screen.second)
                    Thread.sleep(TAP_SETTLE_MS)
                    val taps = SpikeRuntime.probe.taps().drop(before)
                    onMain { acc.drainClickLog() }
                    SpikeRuntime.intendedTapId = null
                    if (!injected) reason = "INJECT_FAILED" else actualId = taps.firstOrNull()?.actualId
                }
            }
            if (hops > 0) {
                log.line("V01 phase=$phase id=$id 翻页 $hops 次后 page=${acc.pageIndex()}/${acc.pageCount()}")
            }
            stability.record(
                Irm005StabilityTally.Probe(
                    id = id,
                    phase = phase,
                    blockIndex = locate?.blockIndex,
                    charStart = locate?.charStart,
                    charEnd = locate?.charEnd,
                    surfaceInDom = locate?.surfaceInDom,
                    matchKind = locate?.matchKind ?: "UNRESOLVED",
                    contextOk = locate?.contextOk ?: false,
                    actualId = actualId,
                    notProbedReason = reason,
                ),
            )
        }
    }

    // ------------------------------------------------------------------ 工具

    private fun loadOracleRects(acc: Irm005Acceptance, actualHref: String): Map<String, List<Irm005OracleTally.IrmRect>> =
        OracleJsParser.oracleRectsById(onMain { acc.oracleRectsForHref(actualHref) })

    private fun decorationRectsFor(acc: Irm005Acceptance, id: String): List<Irm005OracleTally.IrmRect> =
        onMain { acc.rects() }.filter { it.id == id }.map {
            Irm005OracleTally.IrmRect(
                left = it.left, top = it.top, right = it.left + it.width, bottom = it.top + it.height,
                width = it.width, height = it.height, centerX = it.centerX, centerY = it.centerY,
            )
        }

    private fun pointInViewport(acc: Irm005Acceptance, point: Pair<Double, Double>): Boolean {
        val vp = runBlocking { withContext(Dispatchers.Main) { acc.viewport() } } ?: return false
        return point.first >= EDGE_MARGIN && point.second >= EDGE_MARGIN &&
            point.first <= vp.innerWidth - EDGE_MARGIN && point.second <= vp.innerHeight - EDGE_MARGIN
    }

    private fun rowLine(obs: Irm005OracleTally.Observation, oracleTable: OracleTable): String {
        val l = obs.oracleLocate
        val entry = oracleTable.byId(obs.id)
        return buildString {
            append("kind=").append(entry?.oracleKind)
            append(" oracle=[block=").append(l?.blockIndex).append(",char=").append(l?.charStart)
            append('-').append(l?.charEnd).append(",m=").append(l?.matchKind)
            append(",ctx=").append(l?.contextOk).append('/').append(l?.contextMode).append(']')
            append(" surface=").append(l?.surfaceInDom?.let { escape(it) })
            append(" point=(").append(fmt(l?.point?.first)).append(',').append(fmt(l?.point?.second)).append(')')
            append(" tap=(").append(fmt(obs.tapCssX)).append(',').append(fmt(obs.tapCssY)).append(')')
            append(" caret=[b=").append(obs.caret?.blockIndex).append(",o=").append(obs.caret?.charOffset)
            append(",sup=").append(obs.caret?.supported).append(']')
            append(" ambiguous=").append(obs.ambiguousIds)
            append(" actual=").append(obs.actualId)
            append(" decoOverlapOracle=").append(obs.decorationOverlapsOracle)
            append(" decoPresent=").append(obs.decorationPresent)
        }
    }

    private fun markNotProbed(
        tally: Irm005OracleTally,
        oracleTable: OracleTable,
        allIds: List<String>,
        href: String,
        reason: String,
        columnCount: Int? = null,
    ) {
        allIds.filter { oracleTable.byId(it)?.href == href }.forEach { id ->
            tally.record(
                Irm005OracleTally.Observation(
                    id = id, notProbedReason = reason, oracleLocate = null,
                    requestedCssX = null, requestedCssY = null, tapCssX = null, tapCssY = null,
                    caret = null, actualId = null, ambiguousIds = emptyList(),
                    eventPointCss = null, decorationRects = emptyList(), decorationPresent = false,
                    columnCount = columnCount,
                ),
            )
        }
    }

    private fun escape(text: String): String = text.replace("\u00ad", "<SH>").replace("\u00a0", "<NBSP>")

    private fun fmt(value: Double?): String = if (value == null) "null" else "%.2f".format(value)

    private fun truncate(text: String?, max: Int = 320): String =
        if (text == null) "null" else if (text.length <= max) text else text.take(max) + "…(${text.length})"

    private fun dumpTimeline(log: StringBuilder) {
        log.line("-- SpikeRuntime.timeline（倒序前 60 行）--")
        SpikeRuntime.timeline().takeLast(60).forEach { log.line("   $it") }
        log.line("-- timeline end --")
    }

    private fun deviceFingerprint(): String =
        "${android.os.Build.MODEL}/${android.os.Build.DEVICE}/Android${android.os.Build.VERSION.RELEASE}/" +
            "API${android.os.Build.VERSION.SDK_INT}/${android.os.Build.SUPPORTED_ABIS.firstOrNull()}"

    // ------------------------------------------------------------------ 点击注入 / 标定

    private data class Calibration(
        val scaleX: Double,
        val offsetX: Double,
        val scaleY: Double,
        val offsetY: Double,
        val evidence: String,
        /**
         * 供判定使用的结构化证据（区分"标定退化"与"tap 漂移"）。
         *
         * 2026-09-16 真机复跑里 complex-markup 全组 10 条被判 `TAP_DRIFT`，真因是标定采了一次坏样
         * （`offset=(-31.0,44.5)`，其余书全为 `offset=(1.0,61.4)`）。当时只能人工比对 logcat 才分清。
         */
        val tallyEvidence: Irm005OracleTally.CalibrationEvidence,
    ) {
        fun toScreen(cssX: Double, cssY: Double): Pair<Int, Int> =
            (cssX * scaleX + offsetX).toInt() to (cssY * scaleY + offsetY).toInt()
    }

    private fun calibrate(
        acc: Irm005Acceptance,
        webView: WebView,
        host: Host,
        /** fault injection：见 [runV01] 的 `corruptCalibration`。 */
        corrupt: Boolean = false,
    ): Calibration? {
        val vp = onMain { acc.viewport() } ?: return null
        SpikeRuntime.devicePixelRatio = vp.devicePixelRatio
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
        // ---- fault injection 的注入点：**页面自报坐标**，不是注入点本身。
        // 完整推导与踩坑见 `docs/spikes/IRM-005-v01-report.md` §9.2.4。
        //
        // 为什么不能改 `s2`（2026-09-16 AVD 实测踩到）：
        // 两点标定在数学上**恒等自洽** —— 页面报的 `o = (s - offset)/scale_true`，
        // 于是 N=s2-s1、dx=o2-o1=N/scale_true，拟合出的 scale ≡ scale_true。
        // 把 s2 沿两点连线挪 15%，分子分母**同比例**变化，scale 纹丝不动（offset 也不动）。
        // 第一次就是这么写的，结果 AVD 上 calibSuspect=0，被本文件的自检断言当场抓住。
        // 更值得记的是：那个错误的注入在**纯 JVM 单测里是"绿"的** —— 因为 fixture 里
        // "只挪注入点、不挪自报点"是设备上不存在的组合，人造出了偏离。fixture 替代码说了谎。
        //
        // 真实的坏样（真机 `scale=2.2903 offset=(-31.0,44.5)`）来源是**采样点与落点对不上**
        // —— 落点被记录成了另一个位置。所以注入必须落在"页面自报的那一半"上，
        // 让 `o2` 与真实落点脱钩，这才是与真机同源的退化。
        val o2 = if (corrupt) {
            val (rx, ry) = clicks[clicks.size - 1]
            // 落点朝 o1 回撤 2.5% → dx 缩小 → scale 放大 ≈ 2.56%（越过 1% 容差），
            // 且 offset 同步转深负 —— 与真机坏样同号、同量级、同判据命中。
            rx - (rx - o1.first) * 25 / 1000 to ry - (ry - o1.second) * 25 / 1000
        } else {
            clicks[clicks.size - 1]
        }
        val dx = o2.first - o1.first
        val dy = o2.second - o1.second
        if (abs(dx) < 20 || abs(dy) < 20) return null

        val scaleX = (s2.first - s1.first) / dx
        val scaleY = (s2.second - s1.second) / dy
        val offsetX = s1.first - o1.first * scaleX
        val offsetY = s1.second - o1.second * scaleY
        val evidence = "guessDpr=${"%.3f".format(guessX)}x${"%.3f".format(guessY)} " +
            "scale=${"%.4f".format(scaleX)}x${"%.4f".format(scaleY)} " +
            "offset=(${"%.1f".format(offsetX)},${"%.1f".format(offsetY)}) " +
            "cssViewport=${"%.1f".format(vp.innerWidth)}x${"%.1f".format(vp.innerHeight)} dpr=${vp.devicePixelRatio}"
        // 结构化证据喂给判定：标定本身可疑时，后续 (a) 分支的坐标失配不许再记成 reader 漂移。
        val tallyEvidence = Irm005OracleTally.CalibrationEvidence.of(
            scaleX = scaleX,
            scaleY = scaleY,
            offsetX = offsetX,
            offsetY = offsetY,
            guessDprX = guessX,
            guessDprY = guessY,
            cssViewportWidth = vp.innerWidth,
            cssViewportHeight = vp.innerHeight,
            devicePixelRatio = vp.devicePixelRatio,
        )
        if (tallyEvidence.suspect) {
            SpikeRuntime.log("calibrate SUSPECT ${tallyEvidence.short()} reasons=${tallyEvidence.suspectReasons}")
        }
        return Calibration(scaleX, offsetX, scaleY, offsetY, evidence, tallyEvidence)
    }

    /**
     * 当前排版列数（`column-count`）—— 跨排版门禁的自变量。
     *
     * 2026-09-16 真机复跑证实：同一份书在 `column-count=1` 与 `2` 下**失败集合不同**
     * （`s015/s017→s018` vs `s023/s025→s026`，数量恒 2/32）。所以"单列达标"不能外推成"达标"。
     * 探测失败给 null，**不猜 1**。
     */
    private fun columnCount(acc: Irm005Acceptance): Int? =
        OracleJsParser.viewportInfo(onMain { acc.oracleViewportInfo() })?.columnCount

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
            if (!runBlocking { act.awaitBoot() }) return false
            return runBlocking { act.awaitNavigatorReady() }
        }

        fun acceptance(): Irm005Acceptance? = activity?.acceptanceOrNull()

        fun inScreen(x: Int, y: Int): Boolean {
            val decor = activity?.window?.decorView ?: return true
            return x >= 0 && y >= 0 && x <= decor.width && y <= decor.height
        }

        fun toScreen(webView: WebView, dx: Double, dy: Double): Pair<Int, Int> {
            val loc = IntArray(2)
            instrumentation.runOnMainSync { webView.getLocationOnScreen(loc) }
            return (loc[0] + dx).toInt() to (loc[1] + dy).toInt()
        }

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

        fun injectTap(x: Int, y: Int): Boolean = inject(x, y, TAP_HOLD_MS)
    }

    private fun <T> onMain(block: suspend () -> T): T =
        runBlocking { withContext(Dispatchers.Main) { block() } }

    private fun StringBuilder.line(text: String) {
        append(text).append('\n')
    }

    private fun flush(log: StringBuilder) {
        log.toString().lineSequence().filter { it.isNotBlank() }.forEach { Log.i(TAG, it) }
    }

    private companion object {
        const val TAG = "IRM005-V01"
        const val TAP_HOLD_MS = 60L
        const val TAP_SETTLE_MS = 260L
        const val CALIB_SETTLE_MS = 300L
        const val PAGE_TURN_WAIT_MS = 500L
        const val REFLOW_WAIT_MS = 1_500L
        const val ROTATE_WAIT_MS = 2_000L
        const val EDGE_MARGIN = 4.0
        const val FONT_SCALE = 1.5
        const val MAX_PAGE_HOPS = 12
    }
}
