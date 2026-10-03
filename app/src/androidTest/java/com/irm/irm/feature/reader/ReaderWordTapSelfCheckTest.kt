package com.irm.irm.feature.reader

import android.content.res.Configuration
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.irm.domain.model.BookId
import com.irm.domain.model.ResolutionFailureStage
import com.irm.domain.model.VocabularyEntryId
import com.irm.domain.model.VocabularyEntryType
import com.irm.irm.R
import com.irm.irm.data.local.db.VocabularyEntryEntity
import com.irm.irm.reader.readium.navigator.RawWordInteraction
import com.irm.textprocessing.lemma.ConservativeLemmatizer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.readium.r2.navigator.epub.EpubNavigatorFragment

/**
 * 开发组自测：只覆盖 `docs/qa/reader-word-interaction/testplan.md` 里 QA 点名、但目前无人跑过的
 * 最小可复现项。不与 QA 独占用例 [com.irm.irm.feature.reader.qa.ReaderWordInteractionTest] 重叠。
 *
 * 常规用例的期望值来自 QA 手写的 `oracle.json`（已存在的 fixture 资产，本类只读不改）；
 * 撇号回归另用本类明写的合成正文与字符区间，不从生产实现反推期望。
 */
class ReaderWordTapSelfCheckTest {
    private val asset = "reader-word-interaction.epub"
    private val bookId: BookId = ReaderTestFixture.importCorpus(asset)

    @get:Rule val rule = ReaderTestFixture.composeRule(ReaderTestFixture.readerIntent(bookId))

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val oracle by lazy {
        JSONObject(context.assets.open("oracle.json").bufferedReader().use { it.readText() })
    }

    private fun events(): List<JSONObject> {
        val result = ArrayList<JSONObject>()
        val db = ReaderTestFixture.container().database.openHelper.readableDatabase
        db.query(
            "SELECT payload_json FROM learning_events WHERE book_id = ? AND event_type = 'LOOKUP_OPENED' ORDER BY rowid",
            arrayOf(bookId.value),
        ).use { cursor ->
            while (cursor.moveToNext()) result += JSONObject(cursor.getString(0))
        }
        return result
    }

    private fun target(id: String): JSONObject {
        val targets = oracle.getJSONArray("targets")
        for (i in 0 until targets.length()) {
            val value = targets.getJSONObject(i)
            if (value.getString("id") == id) return value
        }
        throw AssertionError("missing hand-authored oracle target $id")
    }

    private fun blockText(blockId: String): Pair<Int, String> {
        val blocks = oracle.getJSONArray("blocks")
        for (i in 0 until blocks.length()) {
            val value = blocks.getJSONObject(i)
            if (value.getString("id") == blockId) return (i + 1) to value.getString("text")
        }
        throw AssertionError("missing hand-authored oracle block $blockId")
    }

    private fun webView(): WebView {
        var best: WebView? = null
        var bestArea = 0
        instrumentation.runOnMainSync {
            fun walk(view: View) {
                if (view is WebView) {
                    val rect = android.graphics.Rect()
                    if (view.getGlobalVisibleRect(rect) && rect.width() * rect.height() > bestArea) {
                        best = view
                        bestArea = rect.width() * rect.height()
                    }
                }
                if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
            walk(rule.activity.window.decorView)
        }
        return best ?: throw AssertionError("Reader has no visible WebView")
    }

    private fun eval(webView: WebView, script: String): String {
        val latch = CountDownLatch(1)
        var value: String? = null
        instrumentation.runOnMainSync {
            webView.evaluateJavascript(script) {
                value = it
                latch.countDown()
            }
        }
        assertTrue("WebView JS callback timed out", latch.await(10, TimeUnit.SECONDS))
        return requireNotNull(value)
    }

    private fun ready() {
        rule.awaitState { it is ReaderState.Ready }
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (eval(webView(), "document.__irmWordTapInstalled === true") == "true") return
            Thread.sleep(100)
        }
        throw AssertionError("word tap script was not installed")
    }

    private fun closePanel() {
        rule.onNodeWithText(
            ReaderTestFixture.stringOf(R.string.reader_lookup_close),
            substring = false, useUnmergedTree = true,
        ).performClick()
    }

    private fun scrollTo(blockId: String) {
        eval(webView(), "document.getElementById('$blockId').scrollIntoView({block:'center',inline:'center'}); true")
        Thread.sleep(250)
    }

    /** 触点来自 QA 手写 oracle 的源区间对应的 DOM Range 屏幕矩形。 */
    private fun tap(id: String): JSONObject {
        val expected = target(id)
        val blockId = expected.getString("block")
        val (_, source) = blockText(blockId)
        val start = expected.getInt("start")
        val end = expected.getInt("end")
        assertEquals(expected.getString("surface"), source.substring(start, end))
        val webView = webView()
        val raw = eval(webView, """
            (function () {
              const p = document.getElementById('$blockId');
              if (!p || !p.firstChild || p.firstChild.nodeType !== Node.TEXT_NODE) return null;
              const r = document.createRange();
              r.setStart(p.firstChild, $start); r.setEnd(p.firstChild, $end);
              const box = r.getClientRects()[0];
              if (!box) return null;
              return JSON.stringify({x:(box.left+box.right)/2,y:(box.top+box.bottom)/2,
                width:innerWidth,height:innerHeight});
            })();
        """.trimIndent())
        assertFalse("source Range missing for $id", raw == "null")
        val rect = JSONObject(JSONTokener(raw).nextValue() as String)
        val loc = IntArray(2)
        instrumentation.runOnMainSync { webView.getLocationOnScreen(loc) }
        val x = (loc[0] + rect.getDouble("x") * webView.width / rect.getDouble("width")).toInt()
        val y = (loc[1] + rect.getDouble("y") * webView.height / rect.getDouble("height")).toInt()
        assertTrue(
            "target $id lies outside WebView viewport: ($x,$y)",
            x in loc[0] until (loc[0] + webView.width) && y in loc[1] until (loc[1] + webView.height),
        )
        val automation = instrumentation.uiAutomation
        val downTime = SystemClock.uptimeMillis()
        fun inject(action: Int, whenMs: Long) {
            val motion = MotionEvent.obtain(downTime, whenMs, action, x.toFloat(), y.toFloat(), 0)
            motion.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(automation.injectInputEvent(motion, true)) } finally { motion.recycle() }
        }
        inject(MotionEvent.ACTION_DOWN, downTime)
        inject(MotionEvent.ACTION_UP, downTime + 90)
        return expected
    }

    private fun tapSyntheticRange(start: Int, end: Int) {
        val webView = webView()
        val raw = eval(webView, """
            (function () {
              const p = document.getElementById('basic');
              if (!p || !p.firstChild || p.firstChild.nodeType !== Node.TEXT_NODE) return null;
              const r = document.createRange();
              r.setStart(p.firstChild, $start); r.setEnd(p.firstChild, $end);
              const box = r.getClientRects()[0];
              if (!box) return null;
              return JSON.stringify({x:(box.left+box.right)/2,y:(box.top+box.bottom)/2,
                width:innerWidth,height:innerHeight});
            })();
        """.trimIndent())
        assertFalse("synthetic source Range missing [$start,$end)", raw == "null")
        val rect = JSONObject(JSONTokener(raw).nextValue() as String)
        val loc = IntArray(2)
        instrumentation.runOnMainSync { webView.getLocationOnScreen(loc) }
        val x = (loc[0] + rect.getDouble("x") * webView.width / rect.getDouble("width")).toInt()
        val y = (loc[1] + rect.getDouble("y") * webView.height / rect.getDouble("height")).toInt()
        assertTrue("synthetic tap is outside WebView", x in loc[0] until loc[0] + webView.width &&
            y in loc[1] until loc[1] + webView.height)
        val downTime = SystemClock.uptimeMillis()
        fun inject(action: Int, whenMs: Long) {
            val motion = MotionEvent.obtain(downTime, whenMs, action, x.toFloat(), y.toFloat(), 0)
            motion.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(instrumentation.uiAutomation.injectInputEvent(motion, true)) }
            finally { motion.recycle() }
        }
        inject(MotionEvent.ACTION_DOWN, downTime)
        inject(MotionEvent.ACTION_UP, downTime + 90)
    }

    private fun awaitAdded(before: Int, expected: Int): List<JSONObject> {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            val rows = events()
            if (rows.size >= before + expected) return rows.drop(before)
            Thread.sleep(100)
        }
        throw AssertionError("lookup event count did not reach ${before + expected}; actual=${events().size}")
    }

    private fun assertPosition(row: JSONObject, expected: JSONObject) {
        val blockId = expected.getString("block")
        val (ordinal, source) = blockText(blockId)
        val start = expected.getInt("start")
        val end = expected.getInt("end")
        assertEquals(expected.getString("surface"), row.getString("rawSurface"))
        assertEquals(oracle.getString("resourceHref"), row.getString("resourceHref"))
        assertTrue(row.getString("blockPath").endsWith("/p[$ordinal]"))
        assertEquals(start, row.getInt("blockTextOffset"))
        assertEquals(source.substring(maxOf(0, start - 32), start), row.optString("contextBefore"))
        assertEquals(source.substring(end, minOf(source.length, end + 32)), row.optString("contextAfter"))
    }

    @Test fun internalApostrophesKeepWholeWordFromBothSides() {
        ready()
        val source = " 'Don't' can’t river’s '"
        val webView = webView()
        eval(webView, "document.getElementById('basic').textContent = ${JSONObject.quote(source)}; " +
            "document.getElementById('basic').scrollIntoView({block:'center',inline:'center'}); true")
        val cases = listOf(
            Triple(2 to 7, 3 to 5, "Don't"),
            Triple(2 to 7, 6 to 7, "Don't"),
            Triple(9 to 14, 10 to 12, "can’t"),
            Triple(9 to 14, 13 to 14, "can’t"),
            Triple(15 to 22, 16 to 20, "river’s"),
            Triple(15 to 22, 21 to 22, "river’s"),
        )
        for ((word, touch, surface) in cases) {
            assertEquals(surface, source.substring(word.first, word.second))
            val before = events().size
            tapSyntheticRange(touch.first, touch.second)
            val rows = awaitAdded(before, 1)
            assertEquals("one lookup per $surface tap", 1, rows.size)
            assertEquals(surface, rows[0].getString("rawSurface"))
            assertEquals(word.first, rows[0].getInt("blockTextOffset"))
            assertEquals(source.substring(0, word.first), rows[0].optString("contextBefore"))
            assertEquals(source.substring(word.second), rows[0].optString("contextAfter"))
            closePanel()
        }
    }

    /** RWI-01 的最小可复现条件：普通词 Apple 位于段首，且当前没有任何 VocabularyEntry。 */
    @Test fun appleAtBlockStartKeepsSourceRangeWithoutAnyEntry() {
        ready()
        val entries = kotlinx.coroutines.runBlocking {
            ReaderTestFixture.container().database.vocabularyDao().countAllEntries()
        }
        assertEquals(0, entries)
        val before = events().size
        val expected = tap("first-word")
        val row = awaitAdded(before, 1)[0]
        assertPosition(row, expected)
        assertEquals(1, events().size - before)
    }

    /** RWI-02 的最小可复现条件：river 在小词典中无结果，仍必须落一条 lookup。 */
    @Test fun riverWithNoDictionaryResultStillPersists() {
        ready()
        val before = events().size
        val expected = tap("non-target")
        val row = awaitAdded(before, 1)[0]
        assertPosition(row, expected)
        assertEquals(false, row.optBoolean("dictionaryHit", false))
    }

    /** RWI-03 的最小可复现条件：高频词 the 不受停用词过滤。 */
    @Test fun commonWordTheIsNotFilteredOut() {
        ready()
        val before = events().size
        val expected = tap("common-word")
        val row = awaitAdded(before, 1)[0]
        assertPosition(row, expected)
        assertEquals("the", row.getString("rawSurface"))
    }

    /**
     * RWI-01 的「已有 entry」子场景：预置 VocabularyEntry 后点击同一位置。
     * 期望：entry 不是交互前置 —— 事件仍然落库，且位置事实与无 entry 时逐字段相同。
     */
    @Test fun tapWithPreexistingVocabularyEntryKeepsIdenticalRawFacts() {
        val entry = VocabularyEntryId.random()
        runBlockingInsert(entry)
        try {
            ready()
            val before = events().size
            val expected = tap("first-word")
            val row = awaitAdded(before, 1)[0]
            assertPosition(row, expected)
            assertEquals(1, events().size - before)
        } finally {
            val db = ReaderTestFixture.container().database.openHelper.writableDatabase
            db.execSQL("DELETE FROM vocabulary_entries WHERE vocabulary_entry_id = ?", arrayOf(entry.value))
        }
    }

    /**
     * RWI-07 之一（DEV 自测）：**本 fixture 上同样不可验证，不予采信。**
     *
     * 加正控后实测失败：`scrollIntoView` 前后 `progression` 都是 `0.0`
     * （`AssertionError: 滚动未改变阅读位置 … Actual: 0.0`）。
     * 原因是本 fixture 正文仅 189 字符、单屏即可容纳，**没有任何可滚动的溢出内容**，
     * `scrollIntoView` 不产生位置变化。因此原用例的"增量为 0"同样可能只是"什么都没发生"，
     * 与翻页用例属同一类空绿。
     *
     * 本用例改为断言"本 fixture 无可滚动溢出"，如实记录该限制，
     * 而不是继续以通过形式声称滚动已覆盖。滚动覆盖须由 QA 用**长正文**样本重做。
     */
    @Test fun singleShortChapterHasNoScrollOverflowSoScrollCoverageIsNotClaimed() {
        ready()
        val nav = rule.runOnIdle { navigatorOrNull() }
        assertNotNull("找不到 navigator，无法检查滚动正控", nav)
        val progStart = rule.runOnIdle { nav!!.currentLocator.value.locations.progression }
        listOf("basic", "morphology", "repeat", "unknown", "split-b").forEach { scrollTo(it) }
        val progEnd = rule.runOnIdle { nav!!.currentLocator.value.locations.progression }
        assertEquals(
            "本 fixture 正文单屏可容纳、无可滚动溢出；若此断言失败说明样本已变长，" +
                "请让 QA 用其独立样本覆盖滚动/翻页无事件",
            progStart, progEnd,
        )
    }

    private fun navigatorOrNull(): EpubNavigatorFragment? =
        rule.activity.supportFragmentManager.fragments
            .filterIsInstance<EpubNavigatorFragment>()
            .firstOrNull()

    /**
     * RWI-07 之二（DEV 自测）：**不予采信，仅作为"为什么在本 fixture 上无法验证"的证据保留。**
     *
     * 原实现有两条缺陷（Work Order1 审计 §13 + `arbitration.md` 第 9 行，2026-09-24）：
     * 1. 用 `useUnmergedTree = true` 取到的是**没有 `OnClick` 的 `Icon` 节点**，
     *    `performClick()` 根本没有发出导航动作 —— 连"点禁用按钮不产生事件"都没证明到。
     *    实测：unmerged 树 `disabled=false hasOnClick=false`；merged 树 `disabled=true hasOnClick=true`。
     * 2. 本 fixture 的 `<spine>` 只有 1 个 `itemref`，`readingOrder.size == 1`，
     *    `canGoPrevious == canGoNext == false`，**没有可用的切章目标**。
     *
     * 另外实测：即使直接调用 `nav.goForward(animated = false)`（返回 `true`），
     * 因本 fixture 正文仅 189 字符、单屏可容纳，`progression` 始终为 `0.0` ——
     * **同章内页间翻页在此样本上不可观测**。
     *
     * 因此本用例**不能**声名"翻页无事件"通过。切章与页内翻页须由 QA 用**可切章、
     * 可验证页内翻页**的独立样本重做（`arbitration.md` 执行顺序第 1 条）。
     * 本用例改为断言"本 fixture 上确实无可翻页"，防止它继续以空绿形式被误读为已覆盖。
     */
    @Test fun singleChapterFixtureHasNoTurnablePageSoFlipCoverageIsNotClaimed() {
        rule.awaitState { it is ReaderState.Ready }
        val hrefs = rule.runOnIdle { ReaderTestFixture.readingOrderHrefs(rule.activity) }
        val state = rule.runOnIdle { ReaderTestFixture.readerViewModel(rule.activity).state.value } as ReaderState.Ready
        assertEquals("本 fixture 应只有一章；若已换成多章节样本，请让 QA 用其独立用例覆盖翻页", 1, hrefs.size)
        assertFalse("单章节样本不应提供上一章", state.canGoPrevious)
        assertFalse("单章节样本不应提供下一章", state.canGoNext)
    }

    /**
     * 真实存在的保存失败：本次点击所属的会话行缺失（learning_events.session_id 外键 ABORT）。
     *
     * 只删**本测试自己**建立的那条会话，不去动同一次 instrumentation 里其它用例留下的会话行——
     * `learning_events.session_id` 是 ON DELETE CASCADE，删光全部会话会连带删掉别的用例的事件，
     * 让本用例的 before 基线失真（实测：与 commonWord 用例同跑时 before=1 而非 0）。
     */
    @Test fun persistFailureIsSurfacedAndWritesNoForgedEvent() {
        ready()
        val before = events().size
        val db = ReaderTestFixture.container().database.openHelper.writableDatabase
        // 阅读器每次启动只会建立一条会话；本测试独占一次启动，故取最新那条即为本测试的会话。
        val session = db.query(
            "SELECT session_id FROM reading_sessions WHERE book_id = ? ORDER BY started_at DESC LIMIT 1",
            arrayOf(bookId.value),
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
        assertTrue("本次点击没有可用的阅读会话", session != null)
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("DELETE FROM reading_sessions WHERE session_id = ?", arrayOf(session))
        try {
            tap("ordinary-man")
            val deadline = SystemClock.uptimeMillis() + 5_000
            var failedShown = false
            while (SystemClock.uptimeMillis() < deadline) {
                val text = ReaderTestFixture.stringOf(R.string.reader_lookup_not_saved)
                val found = runCatching {
                    rule.onAllNodesWithText(text, substring = false, useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
                if (found) { failedShown = true; break }
                Thread.sleep(100)
            }
            assertTrue("失败态未在面板上显示", failedShown)
            assertEquals("失败时不得写入新事件", before, events().size)
        } finally {
            db.execSQL(
                "INSERT INTO reading_sessions(session_id, book_id, started_at, last_active_at, state, active_duration_ms) " +
                    "VALUES(?, ?, ?, ?, 'STARTED', 0)",
                arrayOf(session, bookId.value, 0L, 0L),
            )
        }
    }

    private fun runBlockingInsert(id: VocabularyEntryId) {
        kotlinx.coroutines.runBlocking {
            ReaderTestFixture.container().database.vocabularyDao().insertEntry(
                VocabularyEntryEntity(
                    vocabularyEntryId = id.value,
                    lemma = "apple",
                    normalizedLemma = "apple",
                    language = "en",
                    entryType = VocabularyEntryType.SINGLE_WORD.name,
                    createdAt = 0L,
                ),
            )
        }
    }

    // ---- RWI-11 第一切片：词法解析的尝试与失败 ----
    //
    // 边界：只覆盖**词法**阶段。locator / sentence / occurrence 未接通，保持 [BLOCKED]，
    // 本文件不声称 RWI-11 整体通过。
    //
    // ⚠️ 三个注入用例放在独立的 [ReaderWordTapLexicalFailureTest]：
    // `@get:Rule` 会在**测试方法体之前**启动 Activity 并构造 ViewModel，
    // 因此在方法体里设置 override 已经太晚（实测日志 `resolverOverride=null(production)`）。
    // 注入必须在规则创建**之前**完成。

    /** 生产默认路径（不注入）：词法仍不得标 RESOLVED，且不落失败码。 */
    @Test fun defaultProductionPathKeepsLexicalUnresolved() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertPosition(rows[0], expected)
        assertEquals("UNRESOLVED", rows[0].optString("lexicalResolution", "UNRESOLVED"))
        assertFalse(
            "未注入故障时不得出现失败阶段码",
            rows[0].has("resolutionFailureStage") && !rows[0].isNull("resolutionFailureStage"),
        )
    }

    /**
     * 生产解析器**确实调用真实 Tokenizer** 的判别性断言（设备测试中的直接解析器断言，
     * **不计入 JVM 单测统计**；QA 复核口径见 arbitration.md 第 44 行）。
     *
     * 判别样本用 `mp3`：真实 `Tokenizer.tokenize` 会给它打 `DIGITS` 标志，
     * 而 `ConservativeLemmatizer.candidates` 见到 `DIGITS` flags 直接返回**空候选**
     * （`ConservativeLemmatizer.kt:39`），故生产解析器应得 `Unresolved`。
     * **如果实现回退到"手工构造空 flags 的 Token"，则 `DIGITS` 不在 flags 里，
     * 不会走空候选路径，结果必然不同** —— 因此本断言能拦住"绕过 Tokenizer"的回归。
     *
     * `mp3` 不在 Reader bridge 允许的点击字符范围（`RawWordInteraction.kt:38` 只认字母+撇号），
     * 按裁定仅作解析器级测试，**不写成设备点击覆盖**。
     */
    @Test fun resolverDiscriminatesTokenizerDigitsFlag() {
        val tap = RawWordInteraction(
            surface = "mp3",
            resourceHref = "OEBPS/chapter.xhtml",
            blockPath = "html[1]/body[1]/p[2]",
            blockTextOffset = 0,
            contextBefore = "an ",
            contextAfter = " file",
        )
        // 真实 tokenizer：DIGITS -> 空候选 -> Unresolved
        val real = TokenizingLexicalResolver.resolve(tap)
        assertTrue(
            "真实 tokenizer 应对含数字词 'mp3' 返回 Unresolved（DIGITS 标志致空候选），实际=$real",
            real == LexicalResolution.Unresolved,
        )

        // 判别对照组：手工构造"把整个 surface 当词、空 flags"的 Token，应能掩盖 DIGITS 从而给出不同结果。
        val handBuiltToken = com.irm.domain.model.Token(
            index = 0,
            surface = com.irm.domain.model.Surface("mp3"),
            normalized = com.irm.domain.model.NormalizedToken("mp3"),
            sentenceIndex = 0,
            textStart = com.irm.domain.model.TextOffset(0),
            textEnd = com.irm.domain.model.TextOffset(3),
            flags = emptySet(),
        )
        val handBuiltCandidates = ConservativeLemmatizer().candidates(handBuiltToken)
        assertNotEquals(
            "本判别样本必须以空候选（DIGITS 路径）与手工构造 Token 的结果区分开，否则无判别力",
            emptyList<Any>(), handBuiltCandidates,
        )
    }
}
