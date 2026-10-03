package com.irm.irm.feature.reader.qa

import android.os.SystemClock
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import com.irm.domain.model.BookId
import com.irm.irm.R
import com.irm.irm.feature.reader.ReaderActivity
import com.irm.irm.feature.reader.ReaderState
import com.irm.irm.feature.reader.ReaderTestFixture
import com.irm.irm.feature.reader.awaitState
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Real screen taps, source-authored ranges, and persisted Room events. */
class ReaderWordInteractionTest {
    private val asset = "reader-word-interaction.epub"
    private val bookId: BookId = ReaderTestFixture.importCorpus(asset)

    @get:Rule val rule = ReaderTestFixture.composeRule(ReaderTestFixture.readerIntent(bookId))

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val oracle by lazy {
        JSONObject(context.assets.open("oracle.json").bufferedReader().use { it.readText() })
    }

    private data class EventRow(
        val id: String,
        val sessionId: String?,
        val entryId: String?,
        val occurrenceId: String?,
        val payload: JSONObject,
    )

    private fun events(): List<EventRow> {
        val result = ArrayList<EventRow>()
        val db = ReaderTestFixture.container().database.openHelper.readableDatabase
        db.query(
            "SELECT event_id, session_id, vocabulary_entry_id, occurrence_id, payload_json " +
                "FROM learning_events WHERE book_id = ? AND event_type = 'LOOKUP_OPENED' ORDER BY rowid",
            arrayOf(bookId.value),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += EventRow(
                    id = cursor.getString(0),
                    sessionId = cursor.getString(1),
                    entryId = cursor.getString(2),
                    occurrenceId = cursor.getString(3),
                    payload = JSONObject(cursor.getString(4)),
                )
            }
        }
        return result
    }

    private fun awaitAdded(before: Int, expected: Int): List<EventRow> {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            val rows = events()
            if (rows.size >= before + expected) return rows.drop(before)
            Thread.sleep(100)
        }
        throw AssertionError("lookup event count did not reach ${before + expected}; actual=${events().size}")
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

    /** Range is selected by the hand-authored source offsets; no production decoration rect is used. */
    private fun tap(id: String): JSONObject {
        val expected = target(id)
        val blockId = expected.getString("block")
        val (ordinal, source) = blockText(blockId)
        val start = expected.getInt("start")
        val end = expected.getInt("end")
        assertEquals(expected.getString("surface"), source.substring(start, end))
        val webView = webView()
        val script = """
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
        """.trimIndent()
        val raw = eval(webView, script)
        assertFalse("source Range missing for $id", raw == "null")
        val rect = JSONObject(JSONTokener(raw).nextValue() as String)
        val hitProbe = eval(webView, """
            (function () {
              const r = document.caretRangeFromPoint(${rect.getDouble("x")}, ${rect.getDouble("y")});
              const p = r && r.startContainer.parentElement.closest('p');
              return JSON.stringify({block:p && p.id, offset:r && r.startOffset});
            })();
        """.trimIndent())
        val hit = JSONObject(JSONTokener(hitProbe).nextValue() as String)
        assertEquals("DOM caret probe is on another block", blockId, hit.optString("block"))
        assertTrue("DOM caret probe offset ${hit.optInt("offset")} misses [$start,$end)",
            hit.optInt("offset") in start..end)
        val loc = IntArray(2)
        instrumentation.runOnMainSync { webView.getLocationOnScreen(loc) }
        val x = (loc[0] + rect.getDouble("x") * webView.width / rect.getDouble("width")).toInt()
        val y = (loc[1] + rect.getDouble("y") * webView.height / rect.getDouble("height")).toInt()
        Log.i("RWI_QA", "tap $id x=$x y=$y web=${webView.width}x${webView.height} loc=${loc[0]},${loc[1]} rect=$rect")
        Log.i("RWI_QA", "tap=$id screen=($x,$y) webView=${webView.width}x${webView.height} caret=${hit.optInt("offset")} nonce=${eval(webView, "document.__irmWordTapNonce")}")
        assertTrue("target $id lies outside WebView viewport: ($x,$y)",
            x in loc[0] until (loc[0] + webView.width) && y in loc[1] until (loc[1] + webView.height))
        val automation = instrumentation.uiAutomation
        val downTime = SystemClock.uptimeMillis()
        fun inject(action: Int, whenMs: Long) {
            val motion = MotionEvent.obtain(downTime, whenMs, action, x.toFloat(), y.toFloat(), 0)
            motion.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(automation.injectInputEvent(motion, true)) } finally { motion.recycle() }
        }
        inject(MotionEvent.ACTION_DOWN, downTime)
        inject(MotionEvent.ACTION_UP, downTime + 90)
        return expected.put("blockOrdinal", ordinal)
    }

    private fun assertEvent(row: EventRow, expected: JSONObject, dictionaryHit: Boolean) {
        val payload = row.payload
        val blockId = expected.getString("block")
        val (_, source) = blockText(blockId)
        val start = expected.getInt("start")
        val end = expected.getInt("end")
        assertNotNull(row.sessionId)
        assertEquals(expected.getString("surface"), payload.getString("rawSurface"))
        assertEquals(oracle.getString("resourceHref"), payload.getString("resourceHref"))
        assertTrue(payload.getString("blockPath").endsWith("/p[${expected.getInt("blockOrdinal")}]"))
        assertEquals(start, payload.getInt("blockTextOffset"))
        assertEquals(source.substring(maxOf(0, start - 32), start), payload.optString("contextBefore"))
        assertEquals(source.substring(end, minOf(source.length, end + 32)), payload.optString("contextAfter"))
        assertEquals(dictionaryHit, payload.optBoolean("dictionaryHit", false))
        assertEquals("UNRESOLVED", payload.optString("lexicalResolution", "UNRESOLVED"))
        assertEquals("UNRESOLVED", payload.optString("occurrenceResolution", "UNRESOLVED"))
        assertNull(row.occurrenceId)
        assertNull(row.entryId)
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
        rule.onNodeWithText(ReaderTestFixture.stringOf(R.string.reader_lookup_close),
            substring = false, useUnmergedTree = true).performClick()
    }

    private fun scrollTo(blockId: String) {
        eval(webView(), "document.getElementById('$blockId').scrollIntoView({block:'center',inline:'center'}); true")
        Thread.sleep(250)
    }

    @Test fun ordinaryNonTargetWordOpensLookupAndPersistsRawEvent() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertEquals(1, rows.size)
        assertEvent(rows[0], expected, dictionaryHit = false)
        rule.onNodeWithText(ReaderTestFixture.stringOf(R.string.reader_lookup_no_result),
            substring = false, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun repeatedSawKeepsTwoDistinctSourceOffsets() {
        ready()
        val before = events().size
        val first = tap("saw-verb")
        assertEvent(awaitAdded(before, 1)[0], first, dictionaryHit = true)
        closePanel()
        val second = tap("saw-noun")
        val rows = awaitAdded(before, 2)
        assertEquals(2, rows.size)
        assertEvent(rows[1], second, dictionaryHit = true)
        assertFalse(rows[0].id == rows[1].id)
    }

    @Test fun noDictionaryResultStillPersistsLookup() {
        ready()
        val before = events().size
        val expected = tap("no-result")
        assertEvent(awaitAdded(before, 1)[0], expected, dictionaryHit = false)
        rule.onNodeWithText(ReaderTestFixture.stringOf(R.string.reader_lookup_no_result),
            substring = false, useUnmergedTree = true).assertIsDisplayed()
        assertEquals(1, events().size - before)
    }

    @Test fun openingAndNavigatingWithoutWordTapMakesNoLookup() {
        ready()
        val before = events().size
        rule.onNodeWithContentDescription(ReaderTestFixture.stringOf(R.string.reader_action_toc),
            substring = false, useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(0, events().size - before)
    }

    @Test fun sameWordAfterCloseCreatesSecondEventButOpenPanelDoesNot() {
        ready()
        val before = events().size
        val first = tap("ordinary-man")
        assertEvent(awaitAdded(before, 1)[0], first, dictionaryHit = false)
        tap("ordinary-man")
        Thread.sleep(300)
        assertEquals(1, events().size - before)
        closePanel()
        val second = tap("ordinary-man")
        val rows = awaitAdded(before, 2)
        assertEquals(2, rows.size)
        assertEvent(rows[1], second, dictionaryHit = false)
    }

    @Test fun adjacentBlocksNeverCreateGreenhouseLookup() {
        ready()
        val before = events().size
        scrollTo("split-a")
        val green = tap("split-green")
        assertEvent(awaitAdded(before, 1)[0], green, dictionaryHit = false)
        closePanel()
        scrollTo("split-b")
        val house = tap("split-house")
        val rows = awaitAdded(before, 2)
        assertEvent(rows[1], house, dictionaryHit = false)
        assertEquals(2, rows.size)
        assertTrue(rows.none { it.payload.optString("rawSurface").equals("greenhouse", ignoreCase = true) })
        assertTrue(oracle.getJSONArray("absentTokens").getString(0) == "greenhouse")
    }

    @Test fun fontResizeAndOrientationKeepSawAtSourceOffset() {
        ready()
        val before = events().size
        val first = tap("saw-verb")
        assertEvent(awaitAdded(before, 1)[0], first, dictionaryHit = true)
        closePanel()
        val newSize = eval(webView(), "document.getElementById('repeat').style.fontSize='32px'; getComputedStyle(document.getElementById('repeat')).fontSize")
        assertTrue("font size override was not applied: $newSize", newSize.contains("32px"))
        val afterFont = tap("saw-verb")
        assertEvent(awaitAdded(before, 2)[1], afterFont, dictionaryHit = true)
        closePanel()
        val beforeNonce = eval(webView(), "document.__irmWordTapNonce")
        rule.runOnUiThread { rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        val rotationDeadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < rotationDeadline &&
            rule.activity.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) {
            Thread.sleep(100)
        }
        assertEquals(Configuration.ORIENTATION_LANDSCAPE,
            rule.activity.resources.configuration.orientation)
        rule.awaitState { it is ReaderState.Ready }
        ready()
        scrollTo("repeat")
        val afterNonce = eval(webView(), "document.__irmWordTapNonce")
        Log.i("RWI_QA", "rotation beforeNonce=$beforeNonce afterNonce=$afterNonce orientation=${rule.activity.resources.configuration.orientation}")
        eval(webView(), "document.__rwiClicks=0; document.addEventListener('click', function(){document.__rwiClicks++}, true); true")
        val afterRotate = tap("saw-verb")
        try {
            assertEvent(awaitAdded(before, 3)[2], afterRotate, dictionaryHit = true)
        } catch (error: AssertionError) {
            val clicks = eval(webView(), "document.__rwiClicks")
            throw AssertionError("rotation lookup failed, beforeNonce=$beforeNonce afterNonce=$afterNonce webClicks=$clicks", error)
        }
        assertEquals(3, events().size - before)
    }

    @Test fun morphologicalSurfacesStayRawWhenLemmaIsUnresolved() {
        ready()
        val before = events().size
        val ids = listOf("running", "went", "saw-morph", "better")
        ids.forEachIndexed { index, id ->
            scrollTo("morphology")
            val expected = tap(id)
            assertEvent(awaitAdded(before, index + 1)[index], expected, dictionaryHit = id == "saw-morph")
            if (index < ids.lastIndex) closePanel()
        }
        assertEquals(4, events().size - before)
    }
}
