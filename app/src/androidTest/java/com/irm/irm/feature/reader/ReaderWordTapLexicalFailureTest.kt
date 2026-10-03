package com.irm.irm.feature.reader

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.platform.app.InstrumentationRegistry
import com.irm.domain.model.BookId
import com.irm.domain.model.ResolutionFailureStage
import com.irm.irm.R
import com.irm.irm.reader.readium.navigator.RawWordInteraction
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * RWI-11 第一切片：**词法解析的尝试与失败**（验收裁决 2026-09-25）。
 *
 * 三条硬约束来自裁决：
 * 1. fake **必须参与真实点击 → [ReaderLookupStore] 落库的同一调用链**，
 *    不得让测试直接调 fake 拿预设结果；
 * 2. 至少一个**非故障**用例证明生产实现确实被调用（正控）；
 * 3. 失败时 raw 事实保留、失败阶段码落库、**不写伪造的 lemma/entry/occurrence**。
 *
 * ⚠️ 注入时机的关键：`@get:Rule` 在**测试方法体之前**启动 Activity 并构造 ViewModel，
 * 所以在方法体里赋值 `lexicalResolverOverride` 已经太晚 —— 实测日志为
 * `resolverOverride=null(production)`。本类因此用 `@Before` 在**规则生效之前**
 * （字段初始化早于规则求值不可靠，故配合 `@Before`+惰性规则）完成注入。
 *
 * 本类**只**覆盖词法阶段；locator / sentence / occurrence 全部未接通，保持 [BLOCKED]。
 */
class ReaderWordTapLexicalFailureTest {

    private val asset = "reader-word-interaction.epub"

    private companion object {
        @Volatile
        var calls: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()

        @Volatile
        var positionCalls: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()
    }

    private val bookId: BookId = ReaderTestFixture.importCorpus(asset)

    private val composeRule = ReaderTestFixture.composeRule(ReaderTestFixture.readerIntent(bookId))

    @get:Rule
    val chain: org.junit.rules.TestRule = org.junit.rules.RuleChain
        .outerRule(InjectResolverRule())
        .around(composeRule)

    /** 供测试体使用；[composeRule] 即规则链内的 Activity 规则。 */
    private val rule: androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, ReaderActivity>
        get() = composeRule

    private inner class InjectResolverRule : org.junit.rules.TestRule {
        override fun apply(base: org.junit.runners.model.Statement, description: org.junit.runner.Description) =
            object : org.junit.runners.model.Statement() {
                override fun evaluate() {
                    // 每轮清空正控计数，避免读取前一轮残留值（验收裁决第 5 条）。
                    calls = CopyOnWriteArrayList()
                    positionCalls = CopyOnWriteArrayList()
                    ReaderActivity.lexicalResolverOverride = resolverFor(description.methodName)
                    ReaderActivity.positionResolverOverride = positionResolverFor(description.methodName)
                    try {
                        base.evaluate()
                    } finally {
                        ReaderActivity.lexicalResolverOverride = null
                        ReaderActivity.positionResolverOverride = null
                        calls = CopyOnWriteArrayList()
                        positionCalls = CopyOnWriteArrayList()
                    }
                }
            }
    }

    /**
     * locator / sentence 注入（RWI-11 第二切片）。
     * 默认 `null`（不参与）；仅在用例名点名时注入，且**必须先过词法**（LEXICAL 失败时不进入位置解析）。
     */
    private fun positionResolverFor(methodName: String): WordPositionResolver? = when {
        methodName.contains("injectedPositionResolver") -> object : WordPositionResolver {
            override suspend fun resolve(tap: RawWordInteraction): PositionResolution {
                positionCalls += tap.surface
                return PositionResolution.Unresolved
            }
        }
        methodName.contains("locatorFailure") -> object : WordPositionResolver {
            override suspend fun resolve(tap: RawWordInteraction): PositionResolution {
                positionCalls += tap.surface
                return PositionResolution.Failed(ResolutionFailureStage.LOCATOR)
            }
        }
        methodName.contains("sentenceFailure") -> object : WordPositionResolver {
            override suspend fun resolve(tap: RawWordInteraction): PositionResolution {
                positionCalls += tap.surface
                return PositionResolution.Failed(ResolutionFailureStage.SENTENCE)
            }
        }
        methodName.contains("throwingPosition") -> object : WordPositionResolver {
            override suspend fun resolve(tap: RawWordInteraction): PositionResolution {
                positionCalls += tap.surface
                throw IllegalStateException("injected position failure")
            }
        }
        methodName.contains("positionResolved") -> object : WordPositionResolver {
            override suspend fun resolve(tap: RawWordInteraction): PositionResolution {
                positionCalls += tap.surface
                return PositionResolution.Resolved(blockIndex = 0, sentenceStart = 0, sentenceEnd = 10)
            }
        }
        methodName.contains("positionNotAttempted") ||
            methodName.contains("positionUnresolved") -> object : WordPositionResolver {
            override suspend fun resolve(tap: RawWordInteraction): PositionResolution {
                positionCalls += tap.surface
                return PositionResolution.Unresolved
            }
        }
        // 短路用例：词法失败 + 位置解析器同时注入，用于断言位置阶段**根本没被调用**。
        methodName.contains("lexicalFailureShortCircuits") -> object : WordPositionResolver {
            override suspend fun resolve(tap: RawWordInteraction): PositionResolution {
                positionCalls += tap.surface
                return PositionResolution.Failed(ResolutionFailureStage.SENTENCE)
            }
        }
        else -> null
    }

    private fun resolverFor(methodName: String): WordLexicalResolver? = when {
        // 短路用例需要**词法失败 + 位置解析器同时注入**，故必须排在位置分支之前。
        methodName.contains("lexicalFailureShortCircuits") -> object : WordLexicalResolver {
            override fun resolve(tap: RawWordInteraction) =
                LexicalResolution.Failed(ResolutionFailureStage.LEXICAL)
        }
        // 其余位置相关用例走生产词法（若词法失败会短路掉位置解析，用例就失去意义）。
        methodName.contains("Position") || methodName.contains("locatorFailure") ||
            methodName.contains("sentenceFailure") -> null
        methodName.contains("lexicalFailure") -> object : WordLexicalResolver {
            override fun resolve(tap: RawWordInteraction) =
                LexicalResolution.Failed(ResolutionFailureStage.LEXICAL)
        }
        methodName.contains("throwing") -> object : WordLexicalResolver {
            override fun resolve(tap: RawWordInteraction): LexicalResolution {
                calls += tap.surface
                throw RuntimeException("injected resolver failure")
            }
        }
        methodName.contains("unresolved") -> object : WordLexicalResolver {
            override fun resolve(tap: RawWordInteraction) = LexicalResolution.Unresolved
        }
        methodName.contains("injectedResolver") -> probeWrappingProduction()
        else -> null
    }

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

    private fun tap(id: String): JSONObject {
        val expected = target(id)
        val blockId = expected.getString("block")
        val (_, source) = blockText(blockId)
        val start = expected.getInt("start")
        val end = expected.getInt("end")
        assertEquals(expected.getString("surface"), source.substring(start, end))
        val webView = webView()
        val raw = eval(
            webView,
            """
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
            """.trimIndent(),
        )
        assertFalse("source Range missing for $id", raw == "null")
        val rect = JSONObject(JSONTokener(raw).nextValue() as String)
        val loc = IntArray(2)
        instrumentation.runOnMainSync { webView.getLocationOnScreen(loc) }
        val x = (loc[0] + rect.getDouble("x") * webView.width / rect.getDouble("width")).toInt()
        val y = (loc[1] + rect.getDouble("y") * webView.height / rect.getDouble("height")).toInt()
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

    /**
     * 正控：生产 word-tap 处理链**确实调用了**注入的解析器。
     * 若这里看到空列表，说明注入入口不在真实调用链上 —— 后续故障用例全部无意义。
     *
     * 解析器由 [InjectResolverRule]（方法名含 `injectedResolver`）注入探针，
     * 探针包装生产实现并记录调用。
     */
    @Test fun injectedResolverIsInvokedByRealTapChain() {
        ready()
        val before = events().size
        tap("ordinary-man")
        awaitAdded(before, 1)
        assertTrue("注入的解析器未被真实点击链路调用：seen=$calls", calls.contains("man"))
        assertEquals(
            "每轮调用数应恰好为 1（一次真实点击），不得读取上一轮残留",
            1, calls.count { it == "man" },
        )
    }

    /** 受控故障：`Failed(LEXICAL)`。raw 事实必须全保留，且不写伪造的派生字段。 */
    @Test fun lexicalFailureKeepsRawFactsAndRecordsFailureStage() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertEquals("失败也必须恰好落一条事件", 1, rows.size)
        assertPosition(rows[0], expected)
        assertEquals("LEXICAL", rows[0].optString("resolutionFailureStage", ""))
        assertEquals("UNRESOLVED", rows[0].optString("lexicalResolution", "UNRESOLVED"))
        assertEquals("UNRESOLVED", rows[0].optString("occurrenceResolution", "UNRESOLVED"))
    }

    /**
     * 解析器**抛异常**而非返回 Failed：异常必须被转成受控 LEXICAL 失败，
     * raw 点击仍落一条事件（裁决 2026-09-25 第 1 条）。
     */
    @Test fun throwingResolverStillPersistsRawLookup() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertEquals("解析器抛异常时也必须恰好落一条事件", 1, rows.size)
        assertPosition(rows[0], expected)
        assertEquals("LEXICAL", rows[0].optString("resolutionFailureStage", ""))
        assertEquals("UNRESOLVED", rows[0].optString("lexicalResolution", "UNRESOLVED"))
        // 异常消息不得进入 payload
        assertFalse(rows[0].toString().contains("injected resolver failure"))
    }

    /** 解析器返回 `Unresolved` 时不得落失败码；此结果不表示“未尝试”。 */
    @Test fun unresolvedIsNotRecordedAsFailure() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertPosition(rows[0], expected)
        assertFalse(
            "Unresolved 不得落失败码：${rows[0].optString("resolutionFailureStage", "")}",
            rows[0].has("resolutionFailureStage") && !rows[0].isNull("resolutionFailureStage"),
        )
    }

    private fun probeWrappingProduction(): WordLexicalResolver = object : WordLexicalResolver {
        override fun resolve(tap: RawWordInteraction): LexicalResolution {
            calls = CopyOnWriteArrayList(calls).also { it += tap.surface }
            return TokenizingLexicalResolver.resolve(tap)
        }
    }

    // ---- RWI-11 第二切片：locator / sentence 的真实生产路径与失败语义 ----
    //
    // 边界：occurrence 未接通（依赖 IRM-013 的词表匹配与落库），本切片不写 occurrenceId、
    // 不产 OCCURRENCE 失败码。RWI-11 整体仍 [BLOCKED]。

    /** 正控：注入的位置解析器**确实被真实点击链调用**（且词法先通过）。 */
    @Test fun injectedPositionResolverIsInvokedByRealTapChain() {
        ready()
        val before = events().size
        tap("ordinary-man")
        awaitAdded(before, 1)
        assertTrue("位置解析器未被真实点击链路调用：seen=$positionCalls", positionCalls.contains("man"))
        assertEquals("本轮位置解析调用数应为 1", 1, positionCalls.count { it == "man" })
    }

    /** locator 阶段失败：raw 全保留、恰好 1 条、失败码为 LOCATOR。 */
    @Test fun locatorFailureKeepsRawFactsAndRecordsStage() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertEquals("locator 失败也必须恰好落一条事件", 1, rows.size)
        assertPosition(rows[0], expected)
        assertEquals("LOCATOR", rows[0].optString("resolutionFailureStage", ""))
        assertEquals("UNRESOLVED", rows[0].optString("occurrenceResolution", "UNRESOLVED"))
    }

    /** sentence 阶段失败：raw 全保留、恰好 1 条、失败码为 SENTENCE。 */
    @Test fun sentenceFailureKeepsRawFactsAndRecordsStage() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertEquals("sentence 失败也必须恰好落一条事件", 1, rows.size)
        assertPosition(rows[0], expected)
        assertEquals("SENTENCE", rows[0].optString("resolutionFailureStage", ""))
    }

    /** 位置解析器抛异常：同样必须保留 raw 事件（与词法同一纪律），异常文本不得入 payload。 */
    @Test fun throwingPositionResolverStillPersistsRawLookup() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertEquals("位置解析抛异常也必须恰好落一条事件", 1, rows.size)
        assertPosition(rows[0], expected)
        assertEquals("LOCATOR", rows[0].optString("resolutionFailureStage", ""))
        assertFalse(rows[0].toString().contains("injected position failure"))
    }

    /** 位置解析成功（Resolved）时不得落失败码。 */
    @Test fun positionResolvedDoesNotRecordFailure() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertPosition(rows[0], expected)
        assertFalse(
            "位置解析成功不得落失败码：${rows[0].optString("resolutionFailureStage", "")}",
            rows[0].has("resolutionFailureStage") && !rows[0].isNull("resolutionFailureStage"),
        )
    }

    /** 位置解析 Unresolved 时不得落失败码（与“尝试后失败”区分）。 */
    @Test fun positionUnresolvedDoesNotRecordFailure() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertPosition(rows[0], expected)
        assertFalse(
            "位置 Unresolved 不得落失败码：${rows[0].optString("resolutionFailureStage", "")}",
            rows[0].has("resolutionFailureStage") && !rows[0].isNull("resolutionFailureStage"),
        )
    }

    /**
     * 词法先失败时**不得**进入位置解析：断言位置解析调用列表为空，
     * 防止两个阶段的失败码互相覆盖。
     */
    @Test fun lexicalFailureShortCircuitsPositionResolution() {
        ready()
        val before = events().size
        val expected = tap("ordinary-man")
        val rows = awaitAdded(before, 1)
        assertPosition(rows[0], expected)
        assertEquals("LEXICAL", rows[0].optString("resolutionFailureStage", ""))
        assertTrue("词法失败后不应再执行位置解析，实际=$positionCalls", positionCalls.isEmpty())
    }
}
