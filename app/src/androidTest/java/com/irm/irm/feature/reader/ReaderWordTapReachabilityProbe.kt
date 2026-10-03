package com.irm.irm.feature.reader

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import com.irm.domain.model.BookId
import com.irm.irm.R
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.json.JSONTokener
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * DEV 自测：自然横屏下，被 Reader 顶栏覆盖带内的正文词，其触点必须到达 WebView。
 *
 * 与 QA 的 `ReaderWordInteractionTest` 刻意分开：
 * - 不读 oracle.json（那是 QA 独占的人工预期），只用源文里可自行核对的事实；
 * - 不施加任何布局修饰（没有 fontSize / marginTop 注入），
 *   要证的正是"自然布局下不再依赖测试边距"。
 *
 * 观测口径的关键点：生产 word-tap handler 在 `document` 上以 capture 注册并调用
 * `stopImmediatePropagation()`。监听器若装在同一节点/同相位且注册更晚就会被跳过，
 * 于是"生产 handler 正常消费"会表现成 click=0，与"触点根本没到"无法区分。
 * 因此计数器装在 **window 的 capture 相位**，先于 document 收到事件。
 */
class ReaderWordTapReachabilityProbe {

    private val asset = "reader-word-interaction.epub"
    private val bookId: BookId = ReaderTestFixture.importCorpus(asset)

    @get:Rule
    val rule = ReaderTestFixture.composeRule(ReaderTestFixture.readerIntent(bookId))

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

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

    private fun rotateToLandscape() {
        rule.runOnUiThread {
            rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline &&
            rule.activity.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        ) {
            Thread.sleep(100)
        }
        assertTrue(
            "device did not reach landscape",
            rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
        )
        rule.awaitState { it is ReaderState.Ready }
    }

    @Test
    fun landscapeWordUnderBar_reachesWebView_withoutLayoutHacks() {
        ready()
        rotateToLandscape()
        ready()

        val webView = webView()
        val loc = IntArray(2)
        instrumentation.runOnMainSync { webView.getLocationOnScreen(loc) }

        // "The man saw the saw." 的 man，块内 [4,7)
        val probe = eval(webView, """
            (function () {
              const p = document.getElementById('repeat');
              if (!p || !p.firstChild) return null;
              const r = document.createRange();
              r.setStart(p.firstChild, 4); r.setEnd(p.firstChild, 7);
              const b = r.getClientRects()[0];
              if (!b) return null;
              return JSON.stringify({x:(b.left+b.right)/2, y:(b.top+b.bottom)/2,
                innerW:innerWidth, innerH:innerHeight,
                surface:document.getElementById('repeat').textContent.slice(4,7)});
            })();
        """.trimIndent())
        assertTrue("source Range missing for repeat[4,7) in landscape", probe != "null")
        val d = JSONObject(JSONTokener(probe).nextValue() as String)
        assertTrue("probe did not resolve to expected surface", d.getString("surface") == "man")

        val x = (loc[0] + d.getDouble("x") * webView.width / d.getDouble("innerW")).toInt()
        val y = (loc[1] + d.getDouble("y") * webView.height / d.getDouble("innerH")).toInt()
        Log.i("RWI_DEV", "natural-landscape man screen=($x,$y) web=${webView.width}x${webView.height} loc=${loc[0]},${loc[1]}")

        eval(webView,
            "window.__devClicks=0;" +
                "if(!window.__devInstalled){" +
                "window.addEventListener('click', function(){window.__devClicks++}, true);" +
                "window.__devInstalled=true;}" +
                "true")

        val automation = instrumentation.uiAutomation
        fun tapAt(px: Int, py: Int) {
            val t = SystemClock.uptimeMillis()
            val dn = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, px.toFloat(), py.toFloat(), 0)
            dn.source = InputDevice.SOURCE_TOUCHSCREEN
            assertTrue(automation.injectInputEvent(dn, true))
            dn.recycle()
            val up = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, px.toFloat(), py.toFloat(), 0)
            up.source = InputDevice.SOURCE_TOUCHSCREEN
            assertTrue(automation.injectInputEvent(up, true))
            up.recycle()
            Thread.sleep(500)
        }

        tapAt(x, y)
        val clicks = eval(webView, "window.__devClicks").trim('"').toInt()
        Log.i("RWI_DEV", "TARGET ($x,$y) clicks=$clicks")

        // 正控：WebView 正中。正控也收不到 ⇒ 观测手段无效，本轮结论作废。
        eval(webView, "window.__devClicks=0; true")
        tapAt(loc[0] + webView.width / 2, loc[1] + webView.height / 2)
        val control = eval(webView, "window.__devClicks").trim('"').toInt()
        Log.i("RWI_DEV", "POSITIVE-CONTROL clicks=$control")
        assertTrue("positive control never reached the WebView; measurement is invalid", control > 0)

        assertTrue(
            "tap at natural-landscape ($x,$y) never reached the WebView (clicks=$clicks): " +
                "the word is still under the Compose top bar",
            clicks > 0,
        )
    }
}