package com.irm.irm.feature.reader

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import com.irm.domain.model.BookId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * DEV 自测：竖屏下顶栏留白不产生新布局问题。
 *
 * 关注两件事：
 * 1. 正文首段的字形不被顶栏压住（留白确实把正文推到了栏下方）；
 * 2. 视口仍有可用高度（留白没有把内容挤成不可读）。
 */
class ReaderPortraitClearanceProbe {

    private val bookId: BookId = ReaderTestFixture.importCorpus("reader-word-interaction.epub")

    @get:Rule
    val rule = ReaderTestFixture.composeRule(ReaderTestFixture.readerIntent(bookId))

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun webView(): WebView {
        var best: WebView? = null; var area = 0
        instrumentation.runOnMainSync {
            fun walk(v: View) {
                if (v is WebView) {
                    val r = android.graphics.Rect()
                    if (v.getGlobalVisibleRect(r) && r.width() * r.height() > area) {
                        best = v; area = r.width() * r.height()
                    }
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(rule.activity.window.decorView)
        }
        return best ?: throw AssertionError("no WebView")
    }

    private fun eval(wv: WebView, js: String): String {
        val latch = CountDownLatch(1)
        var v: String? = null
        instrumentation.runOnMainSync { wv.evaluateJavascript(js) { v = it; latch.countDown() } }
        assertTrue("JS timeout", latch.await(10, TimeUnit.SECONDS))
        return requireNotNull(v)
    }

    @Test
    fun portraitTopBarDoesNotCoverFirstParagraph() {
        rule.awaitState { it is ReaderState.Ready }
        // 明确要求竖屏
        rule.runOnUiThread {
            rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        val dl = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < dl &&
            rule.activity.resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT
        ) {
            Thread.sleep(100)
        }
        assertTrue(
            "device did not reach portrait",
            rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT,
        )
        rule.awaitState { it is ReaderState.Ready }
        Thread.sleep(1200)

        val wv = webView()
        val loc = IntArray(2)
        instrumentation.runOnMainSync { wv.getLocationOnScreen(loc) }
        val dm = rule.activity.resources.displayMetrics
        val statusId = rule.activity.resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusPx = if (statusId > 0) rule.activity.resources.getDimensionPixelSize(statusId) else 0
        Log.i("RWI_PORT", "density=${dm.density} screen=${dm.widthPixels}x${dm.heightPixels}")
        Log.i("RWI_PORT", "webView loc=(${loc[0]},${loc[1]}) size=${wv.width}x${wv.height} statusBar=$statusPx")

        val geo = eval(wv, "JSON.stringify({iw:innerWidth,ih:innerHeight})")
        val first = eval(wv, "JSON.stringify(document.getElementById('basic').getBoundingClientRect())")
        Log.i("RWI_PORT", "viewport=$geo firstPara=$first")

        val o = JSONObject(org.json.JSONTokener(geo).nextValue() as String)
        val innerH = o.getInt("ih")
        val p = JSONObject(org.json.JSONTokener(first).nextValue() as String)
        val paraTopScreen = loc[1] + p.getDouble("top") * wv.height / innerH

        Log.i("RWI_PORT", "first paragraph top on screen = ${paraTopScreen.toInt()}")
        Log.i("RWI_PORT", "top bar bottom edge         = ${statusPx + (40 * dm.density).toInt()}")

        // 断言 1：首段不应落在顶栏覆盖带内
        val barBottom = statusPx + (40 * dm.density).toInt()
        assertTrue(
            "first paragraph top($paraTopScreen) is under the top bar (bottom=$barBottom)",
            paraTopScreen >= barBottom - 2,
        )
        // 断言 2：视口仍应有可用高度（留白不至于把内容挤没）
        assertTrue("viewport too short after clearance: innerH=$innerH", innerH > 120)
    }
}
