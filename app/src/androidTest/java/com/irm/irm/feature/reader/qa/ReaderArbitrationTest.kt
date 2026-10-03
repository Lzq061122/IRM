package com.irm.irm.feature.reader.qa

import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.irm.domain.model.BookId
import com.irm.irm.R
import com.irm.irm.feature.reader.LexicalResolution
import com.irm.irm.feature.reader.ReaderActivity
import com.irm.irm.feature.reader.ReaderState
import com.irm.irm.feature.reader.ReaderTestFixture
import com.irm.irm.feature.reader.TokenizingLexicalResolver
import com.irm.irm.feature.reader.WordLexicalResolver
import com.irm.irm.feature.reader.WordPositionResolver
import com.irm.irm.feature.reader.PositionResolution
import com.irm.irm.feature.reader.awaitState
import com.irm.irm.reader.readium.navigator.RawWordInteraction
import com.irm.domain.model.ResolutionFailureStage
import com.irm.domain.model.NormalizedToken
import com.irm.domain.model.Surface
import com.irm.domain.model.TextOffset
import com.irm.domain.model.Token
import com.irm.domain.model.TokenFlag
import com.irm.domain.model.ProcessorConfig
import com.irm.textprocessing.DEFAULT_PROCESSOR_VERSION
import com.irm.textprocessing.lemma.ConservativeLemmatizer
import com.irm.textprocessing.tokenize.Tokenizer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.readium.r2.navigator.epub.EpubNavigatorFragment

/** Independent QA corpus: two-sided apostrophe taps and observable navigation. */
class ReaderArbitrationTest {
    private companion object {
        @Volatile var resolverCalls: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()
        @Volatile var positionCalls: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()
    }
    private val bookId: BookId = ReaderTestFixture.importCorpus("arbitration/qa-arbitration.epub")
    private val rule = ReaderTestFixture.composeRule(ReaderTestFixture.readerIntent(bookId))
    @get:Rule val chain: TestRule = RuleChain.outerRule(ResolverRule()).around(rule)

    private inner class ResolverRule : TestRule {
        override fun apply(base: Statement, description: Description): Statement = object : Statement() {
            override fun evaluate() {
                resolverCalls = CopyOnWriteArrayList()
                positionCalls = CopyOnWriteArrayList()
                ReaderActivity.lexicalResolverOverride = when (description.methodName) {
                    "lexicalProductionPathCalledOnce" -> object : WordLexicalResolver {
                        override fun resolve(tap: RawWordInteraction): LexicalResolution {
                            resolverCalls += tap.surface
                            return TokenizingLexicalResolver.resolve(tap)
                        }
                    }
                    "lexicalThrowKeepsOneRawEvent" -> object : WordLexicalResolver {
                        override fun resolve(tap: RawWordInteraction): LexicalResolution {
                            resolverCalls += tap.surface
                            throw IllegalStateException("QA injected secret exception text")
                        }
                    }
                    "lexicalTypedFailureKeepsOneRawEvent" -> object : WordLexicalResolver {
                        override fun resolve(tap: RawWordInteraction): LexicalResolution {
                            resolverCalls += tap.surface
                            return LexicalResolution.Failed(ResolutionFailureStage.LEXICAL)
                        }
                    }
                    "lexicalFailureSkipsPositionResolver" -> object : WordLexicalResolver {
                        override fun resolve(tap: RawWordInteraction): LexicalResolution =
                            LexicalResolution.Failed(ResolutionFailureStage.LEXICAL)
                    }
                    else -> null
                }
                ReaderActivity.positionResolverOverride = when (description.methodName) {
                    "positionResolvedCalledOnce", "positionLocatorFailureKeepsRaw",
                    "positionSentenceFailureKeepsRaw", "positionThrowKeepsRaw",
                    "lexicalFailureSkipsPositionResolver" -> object : WordPositionResolver {
                        override suspend fun resolve(tap: RawWordInteraction): PositionResolution {
                            positionCalls += tap.surface
                            return when (description.methodName) {
                                "positionLocatorFailureKeepsRaw" -> PositionResolution.Failed(ResolutionFailureStage.LOCATOR)
                                "positionSentenceFailureKeepsRaw" -> PositionResolution.Failed(ResolutionFailureStage.SENTENCE)
                                "positionThrowKeepsRaw" -> throw IllegalStateException("QA secret position exception")
                                else -> PositionResolution.Resolved(0, 0, 11)
                            }
                        }
                    }
                    else -> null
                }
                try { base.evaluate() } finally {
                    ReaderActivity.lexicalResolverOverride = null
                    ReaderActivity.positionResolverOverride = null
                    resolverCalls = CopyOnWriteArrayList()
                    positionCalls = CopyOnWriteArrayList()
                }
            }
        }
    }
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val oracle by lazy {
        JSONObject(instrumentation.targetContext.assets.open("arbitration/oracle.json")
            .bufferedReader().use { it.readText() })
    }

    private fun rows(): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        ReaderTestFixture.container().database.openHelper.readableDatabase.query(
            "SELECT payload_json FROM learning_events WHERE book_id = ? AND event_type = 'LOOKUP_OPENED' ORDER BY rowid",
            arrayOf(bookId.value),
        ).use { c -> while (c.moveToNext()) result += JSONObject(c.getString(0)) }
        return result
    }

    private fun webView(): WebView {
        var found: WebView? = null
        var area = 0
        instrumentation.runOnMainSync {
            fun visit(view: View) {
                if (view is WebView) {
                    val rect = android.graphics.Rect()
                    if (view.getGlobalVisibleRect(rect) && rect.width() * rect.height() > area) {
                        found = view
                        area = rect.width() * rect.height()
                    }
                }
                if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
            }
            visit(rule.activity.window.decorView)
        }
        return found ?: throw AssertionError("visible Reader WebView missing")
    }

    private fun eval(script: String): String {
        val latch = CountDownLatch(1)
        var value: String? = null
        val web = webView()
        instrumentation.runOnMainSync {
            web.evaluateJavascript(script) { value = it; latch.countDown() }
        }
        assertTrue("JavaScript callback timed out", latch.await(10, TimeUnit.SECONDS))
        return requireNotNull(value)
    }

    private fun ready() {
        rule.awaitState { it is ReaderState.Ready && it.currentHref != null }
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (eval("document.__irmWordTapInstalled === true") == "true") return
            Thread.sleep(100)
        }
        throw AssertionError("word tap bridge not installed")
    }

    private fun tap(x: Int, y: Int) {
        val automation = instrumentation.uiAutomation
        val down = SystemClock.uptimeMillis()
        fun inject(action: Int, time: Long) {
            val event = MotionEvent.obtain(down, time, action, x.toFloat(), y.toFloat(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(automation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        inject(MotionEvent.ACTION_DOWN, down)
        inject(MotionEvent.ACTION_UP, down + 90)
    }

    private fun target(id: String): JSONObject {
        val targets = oracle.getJSONArray("chapters").getJSONObject(0).getJSONArray("targets")
        for (i in 0 until targets.length()) {
            val item = targets.getJSONObject(i)
            if (item.getString("id") == id) return item
        }
        throw AssertionError("oracle target missing: $id")
    }

    private fun navigator(): EpubNavigatorFragment =
        rule.activity.supportFragmentManager.fragments
            .filterIsInstance<EpubNavigatorFragment>().firstOrNull()
            ?: throw AssertionError("Reader navigator missing")

    private fun progression(): Double? = rule.runOnIdle {
        navigator().currentLocator.value.locations.progression
    }

    private fun firstAnchor(): JSONObject = JSONObject(JSONTokener(eval("""
        (function () {
          const b = document.getElementById('page-001').getBoundingClientRect();
          return JSON.stringify({left:b.left,top:b.top});
        })();
    """.trimIndent())).nextValue() as String)

    private fun swipe(horizontal: Boolean) {
        val web = webView()
        val loc = IntArray(2)
        instrumentation.runOnMainSync { web.getLocationOnScreen(loc) }
        val x1 = loc[0] + web.width * 3 / 4
        val x2 = loc[0] + web.width / 4
        val y1 = loc[1] + web.height * 3 / 4
        val y2 = loc[1] + web.height / 4
        val down = SystemClock.uptimeMillis()
        val automation = instrumentation.uiAutomation
        listOf(0, 1, 2, 3, 4).forEach { step ->
            val action = when (step) { 0 -> MotionEvent.ACTION_DOWN; 4 -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
            val motion = MotionEvent.obtain(down, down + step * 80L, action,
                (if (horizontal) x1 + (x2 - x1) * step / 4 else loc[0] + web.width / 2).toFloat(),
                (if (horizontal) loc[1] + web.height / 2 else y1 + (y2 - y1) * step / 4).toFloat(), 0)
            motion.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(automation.injectInputEvent(motion, true)) } finally { motion.recycle() }
        }
    }

    private fun apostropheTap(id: String) {
        ready()
        val expected = target(id)
        val block = expected.getString("block")
        val start = expected.getInt("tapStart")
        val end = expected.getInt("tapEnd")
        val before = rows().size
        val raw = eval("""
            (function () {
              const p = document.getElementById('$block');
              if (!p || !p.firstChild || p.firstChild.nodeType !== Node.TEXT_NODE) return null;
              const r = document.createRange();
              r.setStart(p.firstChild, $start); r.setEnd(p.firstChild, $end);
              const b = r.getClientRects()[0];
              if (!b) return null;
              return JSON.stringify({x:(b.left+b.right)/2,y:(b.top+b.bottom)/2,
                width:innerWidth,height:innerHeight});
            })();
        """.trimIndent())
        assertFalse("target $id has no visible Range", raw == "null")
        val rect = JSONObject(JSONTokener(raw).nextValue() as String)
        val hit = JSONObject(JSONTokener(eval("""
            (function () {
              const r = document.caretRangeFromPoint(${rect.getDouble("x")},${rect.getDouble("y")});
              const p = r && r.startContainer.parentElement.closest('p');
              return JSON.stringify({block:p && p.id,offset:r && r.startOffset});
            })();
        """.trimIndent())).nextValue() as String)
        assertEquals("caret hit another block", block, hit.getString("block"))
        assertTrue("caret missed clicked side: $hit", hit.getInt("offset") in start..end)
        val web = webView()
        val loc = IntArray(2)
        instrumentation.runOnMainSync { web.getLocationOnScreen(loc) }
        val x = (loc[0] + rect.getDouble("x") * web.width / rect.getDouble("width")).toInt()
        val y = (loc[1] + rect.getDouble("y") * web.height / rect.getDouble("height")).toInt()
        assertTrue("$id outside WebView", x in loc[0] until loc[0] + web.width &&
            y in loc[1] until loc[1] + web.height)
        tap(x, y)
        val deadline = SystemClock.uptimeMillis() + 8_000
        while (SystemClock.uptimeMillis() < deadline && rows().size == before) Thread.sleep(100)
        val added = rows().drop(before)
        assertEquals("$id must make one lookup", 1, added.size)
        val row = added.single()
        assertEquals("$id raw surface at actual offset ${row.getInt("blockTextOffset")}",
            expected.getString("surface"), row.getString("rawSurface"))
        assertEquals("$id block start", expected.getInt("start"), row.getInt("blockTextOffset"))
        assertEquals(oracle.getJSONArray("chapters").getJSONObject(0).getString("href"),
            row.getString("resourceHref"))
        assertEquals("UNRESOLVED", row.optString("occurrenceResolution", "UNRESOLVED"))
    }

    @Test fun straightApostropheLeftSide() = apostropheTap("straight-left")
    @Test fun straightApostropheRightSide() = apostropheTap("straight-right")
    @Test fun curlyApostropheLeftSide() = apostropheTap("curly-left")
    @Test fun curlyApostropheRightSide() = apostropheTap("curly-right")
    @Test fun possessiveApostropheLeftSide() = apostropheTap("possessive-left")
    @Test fun possessiveApostropheRightSide() = apostropheTap("possessive-right")

    private fun assertNoDerivedIds() {
        ReaderTestFixture.container().database.openHelper.readableDatabase.query(
            "SELECT vocabulary_entry_id, occurrence_id, schema_version FROM learning_events " +
                "WHERE book_id = ? AND event_type = 'LOOKUP_OPENED' ORDER BY rowid DESC LIMIT 1",
            arrayOf(bookId.value),
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertTrue("entry ID must be absent", c.isNull(0))
            assertTrue("occurrence ID must be absent", c.isNull(1))
            assertEquals(3, c.getInt(2))
        }
    }

    @Test fun lexicalProductionPathCalledOnce() {
        apostropheTap("ordinary-rush")
        assertEquals(listOf("rush"), resolverCalls.toList())
        val payload = rows().last()
        assertTrue("successful attempt has no failure stage", !payload.has("resolutionFailureStage") ||
            payload.isNull("resolutionFailureStage"))
        assertNoDerivedIds()
    }

    @Test fun lexicalThrowKeepsOneRawEvent() {
        apostropheTap("ordinary-rush")
        assertEquals(listOf("rush"), resolverCalls.toList())
        val payload = rows().last()
        assertEquals("LEXICAL", payload.getString("resolutionFailureStage"))
        assertEquals("UNRESOLVED", payload.optString("lexicalResolution", "UNRESOLVED"))
        assertFalse(payload.toString().contains("QA injected secret exception text"))
        assertFalse(payload.has("lemma"))
        assertNoDerivedIds()
    }

    @Test fun lexicalTypedFailureKeepsOneRawEvent() {
        apostropheTap("ordinary-rush")
        assertEquals(listOf("rush"), resolverCalls.toList())
        val payload = rows().last()
        assertEquals("LEXICAL", payload.getString("resolutionFailureStage"))
        assertEquals("UNRESOLVED", payload.optString("lexicalResolution", "UNRESOLVED"))
        assertFalse(payload.has("lemma"))
        assertNoDerivedIds()
    }

    @Test fun positionResolvedCalledOnce() {
        apostropheTap("ordinary-rush")
        assertEquals(listOf("rush"), positionCalls.toList())
        assertTrue(!rows().last().has("resolutionFailureStage") ||
            rows().last().isNull("resolutionFailureStage"))
        assertNoDerivedIds()
    }

    @Test fun positionLocatorFailureKeepsRaw() {
        apostropheTap("ordinary-rush")
        assertEquals(listOf("rush"), positionCalls.toList())
        assertEquals("LOCATOR", rows().last().getString("resolutionFailureStage"))
        assertNoDerivedIds()
    }

    @Test fun positionSentenceFailureKeepsRaw() {
        apostropheTap("ordinary-rush")
        assertEquals(listOf("rush"), positionCalls.toList())
        assertEquals("SENTENCE", rows().last().getString("resolutionFailureStage"))
        assertNoDerivedIds()
    }

    @Test fun positionThrowKeepsRaw() {
        apostropheTap("ordinary-rush")
        assertEquals(listOf("rush"), positionCalls.toList())
        val payload = rows().last()
        assertEquals("LOCATOR", payload.getString("resolutionFailureStage"))
        assertFalse(payload.toString().contains("QA secret position exception"))
        assertNoDerivedIds()
    }

    @Test fun lexicalFailureSkipsPositionResolver() {
        apostropheTap("ordinary-rush")
        assertTrue(positionCalls.isEmpty())
        assertEquals("LEXICAL", rows().last().getString("resolutionFailureStage"))
        assertNoDerivedIds()
    }

    @Test fun tokenizerDigitsFlagDistinguishesBypass() {
        // Resolver-only discriminator: the Reader bridge deliberately rejects digits.
        val tap = RawWordInteraction("mp3", "OEBPS/apostrophes.xhtml", "html[1]/body[1]/p[1]",
            0, "", "")
        val tokens = Tokenizer.tokenize("mp3", 0, 3, 0,
            ProcessorConfig(processorVersion = DEFAULT_PROCESSOR_VERSION), 0)
        assertEquals(1, tokens.size)
        assertTrue(tokens.single().flags.contains(TokenFlag.DIGITS))
        assertEquals(LexicalResolution.Unresolved, TokenizingLexicalResolver.resolve(tap))
        val bypass = Token(0, Surface("mp3"), NormalizedToken("mp3"), 0,
            TextOffset(0), TextOffset(3), emptySet())
        assertTrue("empty-flags manual token must discriminate the test sample",
            ConservativeLemmatizer().candidates(bypass).isNotEmpty())
    }

    @Test fun nextChapterReallyChangesHrefWithoutLookup() {
        ready()
        val before = rule.awaitState { it is ReaderState.Ready && it.currentHref != null } as ReaderState.Ready
        assertEquals("OEBPS/apostrophes.xhtml", before.currentHref)
        val baseline = rows().size
        rule.onNodeWithContentDescription(ReaderTestFixture.stringOf(R.string.reader_action_next),
            substring = false).performClick()
        val after = rule.awaitState {
            it is ReaderState.Ready && it.currentHref != before.currentHref
        } as ReaderState.Ready
        Log.i("RWI_QA", "chapter href ${before.currentHref} -> ${after.currentHref}")
        assertEquals("OEBPS/long.xhtml", after.currentHref)
        Thread.sleep(300)
        assertEquals("chapter action created lookup", baseline, rows().size)
    }

    @Test fun longChapterShowsPageMovementWithoutLookup() {
        ready()
        rule.onNodeWithContentDescription(ReaderTestFixture.stringOf(R.string.reader_action_next),
            substring = false).performClick()
        rule.awaitState { it is ReaderState.Ready && it.currentHref == "OEBPS/long.xhtml" }
        val baseline = rows().size
        val geometry = JSONObject(JSONTokener(eval("""
            JSON.stringify({width:document.documentElement.scrollWidth,
              viewport:innerWidth,height:document.documentElement.scrollHeight,
              viewportHeight:innerHeight,scrollX:scrollX,scrollY:scrollY})
        """.trimIndent())).nextValue() as String)
        assertTrue("long text must overflow: $geometry",
            geometry.getInt("width") > geometry.getInt("viewport") ||
                geometry.getInt("height") > geometry.getInt("viewportHeight"))
        val beforeProgression = progression()
        val beforeAnchor = firstAnchor()
        swipe(horizontal = true)
        val deadline = SystemClock.uptimeMillis() + 6_000
        var moved = false
        while (SystemClock.uptimeMillis() < deadline && !moved) {
            val current = progression()
            val anchor = firstAnchor()
            moved = (current != null && beforeProgression != null && current > beforeProgression) ||
                anchor.getDouble("left") < beforeAnchor.getDouble("left") - 20.0
            if (!moved) Thread.sleep(100)
        }
        Log.i("RWI_QA", "page progression $beforeProgression -> ${progression()}, " +
            "anchor $beforeAnchor -> ${firstAnchor()}, geometry=$geometry")
        assertTrue("horizontal swipe did not move inside long chapter: geometry=$geometry " +
            "locator=$beforeProgression -> ${progression()}, anchor=$beforeAnchor -> ${firstAnchor()}", moved)
        Thread.sleep(300)
        assertEquals("page action created lookup", baseline, rows().size)
    }

    @Test fun longChapterScrollOnlyCountsIfVerticalPositionChanges() {
        ready()
        rule.onNodeWithContentDescription(ReaderTestFixture.stringOf(R.string.reader_action_next),
            substring = false).performClick()
        rule.awaitState { it is ReaderState.Ready && it.currentHref == "OEBPS/long.xhtml" }
        val baseline = rows().size
        val beforeProgression = progression()
        val beforeAnchor = firstAnchor()
        swipe(horizontal = false)
        val deadline = SystemClock.uptimeMillis() + 6_000
        var moved = false
        while (SystemClock.uptimeMillis() < deadline && !moved) {
            val current = progression()
            val anchor = firstAnchor()
            moved = (current != null && beforeProgression != null && current > beforeProgression) ||
                anchor.getDouble("top") < beforeAnchor.getDouble("top") - 20.0
            if (!moved) Thread.sleep(100)
        }
        Log.i("RWI_QA", "scroll progression $beforeProgression -> ${progression()}, " +
            "anchor $beforeAnchor -> ${firstAnchor()}")
        assertTrue("vertical scroll not observed: locator=$beforeProgression -> ${progression()}, " +
            "anchor=$beforeAnchor -> ${firstAnchor()}", moved)
        Thread.sleep(300)
        assertEquals("scroll action created lookup", baseline, rows().size)
    }
}
