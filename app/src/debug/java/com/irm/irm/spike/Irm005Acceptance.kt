package com.irm.irm.spike

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Publication
import kotlin.system.measureTimeMillis

/** JS 侧 `__irm005.rects()` 的一条：CSS px、相对 WebView 视口。 */
data class IrmWordRect(
    val id: String,
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double,
    val centerX: Double,
    val centerY: Double,
)

/** JS 侧 `__irm005.linkRects()` 的一条。 */
data class IrmLinkRect(
    val href: String,
    val text: String,
    val centerX: Double,
    val centerY: Double,
)

data class IrmViewport(
    val innerWidth: Double,
    val innerHeight: Double,
    val devicePixelRatio: Double,
    val docClientWidth: Double,
    val docClientHeight: Double,
)

/**
 * R4 的**设备侧**操作面。
 *
 * 只做"在 WebView 上做动作 + 把结果原样取回来"，**不做任何判定** ——
 * 判定全在 [Irm005TapTally]（纯 JVM，编排层可脱离设备复核）。
 *
 * 为什么放在 debug 而不是 androidTest：这些操作需要 SpikeActivity 的内部句柄
 * （publication / navigator / plan / 真值表），且必须在 main 线程调 suspend 的
 * `evaluateJavascript`。androidTest 只负责"注入真实点击"和"记账"。
 */
class Irm005Acceptance internal constructor(private val activity: SpikeActivity) {

    private val json = Json { ignoreUnknownKeys = true }

    private val pub: Publication get() = checkNotNull(activity.publication) { "publication 未就绪" }
    private val nav: EpubNavigatorFragment get() = checkNotNull(activity.navigator) { "navigator 未就绪" }
    private val plan: DecorationPlan get() = checkNotNull(activity.decorationPlan) { "plan 未就绪" }
    private val table: ExpectedWordsTable get() = checkNotNull(activity.truthTable) { "真值表未就绪" }

    fun bookId(): String = activity.targetBookId()

    fun words(): List<ExpectedWord> = table.words.filter { it.bookId == bookId() }

    fun readingOrderHrefs(): List<String> = pub.readingOrder.map { it.href.toString() }

    /** 真值表 href -> Readium 实际 href。 */
    fun actualHref(truthHref: String): String? = plan.resolvedHrefs[truthHref]

    private fun linkOf(actualHref: String): Link? =
        pub.readingOrder.firstOrNull { it.href.toString() == actualHref }

    private fun decorationsOf(actualHref: String): List<Decoration> =
        plan.decorations.filter { it.locator.href.toString() == actualHref }

    // ------------------------------------------------------------------ 脚本与求值

    suspend fun injectScript() {
        val setup = "window.__IRM005_BRIDGE_NAME__='${Irm005Instrument.JS_BRIDGE_NAME}';"
        runCatching { eval(setup + activity.injectedScript) }
            .onFailure { SpikeRuntime.log("injectScript 失败: ${it.message}") }
    }

    suspend fun eval(script: String): String? = activity.eval(script)

    suspend fun evalJson(expression: String): String? = activity.evalJson(expression)

    // ------------------------------------------------------------------ 翻页

    /** 跳到指定资源并等 onPageLoaded。返回 false = 超时（不假装成功）。 */
    suspend fun goTo(actualHref: String, timeoutMs: Long = 15_000L): Boolean {
        val link = linkOf(actualHref) ?: return false
        activity.pageLoadedSignal = kotlinx.coroutines.CompletableDeferred()
        val went = runCatching { nav.go(link, false) }
            .onFailure { SpikeRuntime.log("go() 抛异常 href=$actualHref: ${it.message}") }
            .getOrDefault(false)
        val loaded = withTimeoutOrNull(timeoutMs) { activity.pageLoadedSignal.await() }
        if (loaded != null) return true

        // 兜底：**已经在这一页时** go() 不会再触发 onPageLoaded（首资源尤其常见），
        // 这时不能判成失败 —— 否则整章的词会被误记成 GO_TIMEOUT/未施测。
        val alreadyThere = runCatching { nav.currentLocator.value.href.toString() == actualHref }
            .getOrDefault(false)
        if (alreadyThere) {
            SpikeRuntime.log("goTo href=$actualHref 未触发 onPageLoaded，但当前页已是该资源 (go=$went)")
            delay(500)
            return true
        }
        SpikeRuntime.log("TIMEOUT: goTo href=$actualHref (go=$went current=${runCatching { nav.currentLocator.value.href }.getOrNull()})")
        return false
    }

    // ------------------------------------------------------------------ 装饰

    suspend fun clearDecorations() {
        runCatching { nav.applyDecorations(emptyList(), Irm005Instrument.DECORATION_GROUP) }
            .onFailure { SpikeRuntime.log("clearDecorations 失败: ${it.message}") }
        delay(120)
    }

    /** 应用该资源的装饰，返回 (条数, 耗时ms)。A7 用。 */
    suspend fun applyDecorations(actualHref: String): Pair<Int, Long> {
        val decorations = decorationsOf(actualHref)
        val ms = measureTimeMillis {
            runCatching { nav.applyDecorations(decorations, Irm005Instrument.DECORATION_GROUP) }
                .onFailure { SpikeRuntime.log("applyDecorations 失败 href=$actualHref: ${it.message}") }
        }
        return decorations.size to ms
    }

    /**
     * A7 的"50 词"计时：把该资源的装饰补齐到 [target] 条（多出来的用同 locator 的不同 id），
     * 返回 (实际条数, 耗时ms)。这是**纯计时**用的合成负载，不参与任何准确率统计。
     */
    suspend fun applyPaddedDecorations(actualHref: String, target: Int): Pair<Int, Long> {
        val base = decorationsOf(actualHref)
        if (base.isEmpty()) return 0 to 0L
        val padded = ArrayList<Decoration>(target)
        padded += base
        var i = 0
        while (padded.size < target) {
            val src = base[i % base.size]
            padded += Decoration(
                id = "__pad${padded.size}",
                locator = src.locator,
                style = IrmWordStyle(),
                extras = src.extras,
            )
            i += 1
        }
        val ms = measureTimeMillis {
            runCatching { nav.applyDecorations(padded, Irm005Instrument.DECORATION_GROUP) }
                .onFailure { SpikeRuntime.log("applyPaddedDecorations 失败: ${it.message}") }
        }
        return padded.size to ms
    }

    suspend fun locatedIds(): Set<String> {
        val raw = evalJson("__irm005.locatedIds()") ?: return emptySet()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray.map { it.jsonPrimitive.content }.toSet()
        }.getOrElse { emptySet() }
    }

    /** 等 DOM 稳定（N 次轮询一致或超时），返回最后一次 located 集合。 */
    suspend fun waitStable(timeoutMs: Long = 8_000L, intervalMs: Long = 150L, stablePolls: Int = 3): Set<String> {
        var stable = 0
        var last: Set<String> = emptySet()
        val started = System.currentTimeMillis()
        while (System.currentTimeMillis() - started < timeoutMs) {
            delay(intervalMs)
            val ids = locatedIds()
            if (ids == last) {
                stable += 1
                if (stable >= stablePolls) break
            } else {
                stable = 0
            }
            last = ids
        }
        return last
    }

    // ------------------------------------------------------------------ 度量（A1/A4/A5）

    suspend fun rects(): List<IrmWordRect> {
        val raw = evalJson("__irm005.rects()") ?: return emptyList()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray.map { e ->
                val o = e.jsonObject
                IrmWordRect(
                    id = o["id"]!!.jsonPrimitive.content,
                    left = o["left"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                    top = o["top"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                    width = o["width"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                    height = o["height"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                    centerX = o["centerX"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                    centerY = o["centerY"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                )
            }
        }.getOrElse {
            SpikeRuntime.log("rects 解析失败 raw=${raw.take(200)} err=${it.message}")
            emptyList()
        }
    }

    suspend fun viewport(): IrmViewport? {
        val raw = evalJson("__irm005.viewport()") ?: return null
        return runCatching {
            val o = json.parseToJsonElement(raw).jsonObject
            IrmViewport(
                innerWidth = o["innerWidth"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                innerHeight = o["innerHeight"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                devicePixelRatio = o["devicePixelRatio"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                docClientWidth = o["docClientWidth"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                docClientHeight = o["docClientHeight"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
            )
        }.getOrNull()
    }

    suspend fun linkRects(): List<IrmLinkRect> {
        val raw = evalJson("__irm005.linkRects()") ?: return emptyList()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray.map { e ->
                val o = e.jsonObject
                IrmLinkRect(
                    href = o["href"]!!.jsonPrimitive.content,
                    text = o["text"]?.jsonPrimitive?.content ?: "",
                    centerX = o["centerX"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                    centerY = o["centerY"]!!.jsonPrimitive.doubleOrNull ?: -1.0,
                )
            }
        }.getOrElse { emptyList() }
    }

    suspend fun startClickLog() {
        evalJson("__irm005.clearClickLog()")
        evalJson("__irm005.startClickLog()")
    }

    /** 取回并清空点击日志：[(cssX, cssY)]。 */
    suspend fun drainClickLog(): List<Pair<Double, Double>> {
        val raw = evalJson("__irm005.readClickLog()") ?: return emptyList()
        val parsed = runCatching {
            json.parseToJsonElement(raw).jsonArray.map { e ->
                val o = e.jsonObject
                (o["x"]!!.jsonPrimitive.doubleOrNull ?: -1.0) to
                    (o["y"]!!.jsonPrimitive.doubleOrNull ?: -1.0)
            }
        }.getOrElse { emptyList() }
        evalJson("__irm005.clearClickLog()")
        return parsed
    }

    suspend fun layoutMetrics(): String? = evalJson("__irm005.layoutMetrics()")

    suspend fun installObserver(): Int? = evalJson("__irm005.install()")?.trim()?.toIntOrNull()

    suspend fun diagnostics(): String? = evalJson("__irm005.diagnostics()")

    // ------------------------------------------------------------------ A3

    suspend fun currentLocator(): String? {
        val locator = nav.currentLocator.value
        val locations = locator.locations
        return "href=${locator.href} " +
            "position=${locations.position} " +
            "progression=${locations.progression} " +
            "totalProgression=${locations.totalProgression} " +
            "fragments=${locations.fragments} " +
            "text=${locator.text.highlight.orEmpty().take(40)}"
    }

    /** 改字号触发重排（A3）。Readium 的 submitPreferences 是**非 suspend**（javap 已确认）。 */
    fun setFontSize(scale: Double) {
        runCatching { nav.submitPreferences(EpubPreferences(fontSize = scale)) }
            .onFailure { SpikeRuntime.log("submitPreferences 失败: ${it.message}") }
    }

    // ------------------------------------------------------------------ A6

    /** 读当前选区（A6）。Readium 的 currentSelection 是 suspend。 */
    suspend fun currentSelection(): String? {
        val selection = runCatching { nav.currentSelection() }.getOrNull() ?: return null
        return "locator=${selection.locator.href} " +
            "highlight=${selection.locator.text.highlight.orEmpty().take(60)} " +
            "rect=${selection.rect}"
    }

    suspend fun clearSelection() {
        runCatching { nav.clearSelection() }
    }

    // ------------------------------------------------------------------ A2

    fun batchCount(): Int = SpikeRuntime.probe.batchCount()

    fun batchReport(): Irm005ProbeState.BatchReport = SpikeRuntime.probe.batchReport()
}
