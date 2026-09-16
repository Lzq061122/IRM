package com.irm.irm.spike

import android.os.Bundle
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import androidx.lifecycle.lifecycleScope
import com.irm.irm.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.AbsoluteUrl
import java.io.File
import kotlin.system.measureTimeMillis

/**
 * IRM-005 的尖刺宿主 Activity（**只在 debug 源集，不进 release**）。
 *
 * 职责：
 * - R1：用 Readium 3.0.0 现行 API 打开 debug assets 里的语料 EPUB，并渲染 EpubNavigatorFragment。
 * - R2：按真值表给指定词建 Decoration（自定义 Style + 透明模板），并按 spine 逐资源 apply。
 * - R3：注入 `irm005-visibility.js`，用 IntersectionObserver 批量上报可见词。
 *
 * 观测面全在 [SpikeRuntime]。本 Activity 不写任何"看起来通过"的东西 ——
 * 定位不到就是定位不到，会在 locatedIds 与 probe 报告里如实体现。
 *
 * 所有签名都来源于对 `readium-*-3.0.0.aar` 的 javap 反编译，不是凭记忆写的：
 * - `Decoration(id: String, locator, style, extras)`、`Decoration.Style : Parcelable`
 * - `DecorableNavigator.applyDecorations(List<Decoration>, group)` 是 suspend
 * - `DecorableNavigator.addDecorationListener(group, DecorableNavigator.Listener)`
 * - `EpubNavigatorFragment.go(Link, Boolean): Boolean`（非 suspend，返回是否跳成功）
 * - `EpubNavigatorFragment.evaluateJavascript(script): String?`（suspend）
 * - `EpubNavigatorFragment.Configuration` 主构造 private，只能走 Companion `invoke { }`
 */
class SpikeActivity : FragmentActivity() {

    companion object {
        const val ROOT_TEST_TAG = "irm-spike-root"

        const val EXTRA_EPUB_ASSET = "com.irm.irm.spike.EPUB_ASSET"
        const val EXTRA_TRUTH_ASSET = "com.irm.irm.spike.TRUTH_ASSET"
        const val EXTRA_TARGET_BOOK_ID = "com.irm.irm.spike.TARGET_BOOK_ID"
        const val EXTRA_AUTO_PROBE = "com.irm.irm.spike.AUTO_PROBE"

        const val DEFAULT_EPUB_ASSET = "epub2-reflowable.epub"
        const val DEFAULT_TRUTH_ASSET = "irm005/expected-words.json"

        /** 高风险合成语料：runner 可以用这对 extras 把 SpikeActivity 切到 high-risk 上。 */
        const val HIGH_RISK_EPUB_ASSET = "high-risk.epub"
        const val HIGH_RISK_TRUTH_ASSET = "expected-words-synthetic.json"
        const val HIGH_RISK_BOOK_ID = "high-risk"

        private const val SCRIPT_ASSET = "irm005/irm005-visibility.js"

        /**
         * V01 的正文 oracle 脚本。与可见性脚本**分开注入**：
         * V02 只管可见性，V01 只管 occurrence，两条链互不干扰、互不背书。
         */
        private const val ORACLE_SCRIPT_ASSET = "irm005/irm005-oracle.js"
        private const val PAGE_LOAD_TIMEOUT_MS = 15_000L
        private const val NAVIGATOR_READY_TIMEOUT_MS = 20_000L

        /**
         * 主动挂载驱动的超时。必须**小于**插桩测试 `awaitNavigatorReady()` 的 20s，
         * 否则测试先超时、Activity 侧的具体原因（[attachNote]）就来不及写进 lastError，
         * 现场又会变成一句没有信息量的 "boot ok=false err=null"。
         */
        private const val ATTACH_TIMEOUT_MS = 12_000L
        private const val DECORATION_TIMEOUT_MS = 8_000L
        private const val POLL_INTERVAL_MS = 150L
        private const val STABLE_POLLS_REQUIRED = 3
        private const val BATCH_WINDOW_WAIT_MS = 600L
    }

    private sealed interface Stage {
        data object Booting : Stage
        data class Working(val message: String) : Stage
        data class Failed(val message: String) : Stage
        data object NavigatorReady : Stage
    }

    private var stage by mutableStateOf<Stage>(Stage.Booting)

    internal var publication: Publication? = null
        private set
    internal var navigator: EpubNavigatorFragment? = null
        private set
    internal var decorationPlan: DecorationPlan? = null
        private set

    /** Loaded 信号：每次翻页前 reset，由 PaginationListener 完成。 */
    internal var pageLoadedSignal = CompletableDeferred<Unit>()

    /** boot 结束信号。R4 的插桩测试必须等它，否则会拿到半初始化状态。 */
    internal val bootCompleted = CompletableDeferred<Boolean>()

    /** Fragment 挂载信号：runProbe 必须等它完成后才能 evaluateJavascript。 */
    private var navigatorReadySignal = CompletableDeferred<Unit>()

    @Volatile
    var probeRunning: Boolean = false
        private set

    @Volatile
    var probeFinished: Boolean = false
        private set

    internal val injectedScript: String by lazy {
        assets.open(SCRIPT_ASSET).bufferedReader().use { it.readText() }
    }

    internal val injectedOracleScript: String by lazy {
        assets.open(ORACLE_SCRIPT_ASSET).bufferedReader().use { it.readText() }
    }

    internal fun targetBookId(): String =
        intent?.getStringExtra(EXTRA_TARGET_BOOK_ID) ?: bookIdFromAsset(
            intent?.getStringExtra(EXTRA_EPUB_ASSET) ?: DEFAULT_EPUB_ASSET,
        )

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SpikeRuntime.reset()
        setContent {
            MaterialTheme {
                Surface {
                    SpikeRoot(stage)
                }
            }
        }
        lifecycleScope.launch { boot() }
    }

    override fun onDestroy() {
        runCatching { publication?.close() }
        publication = null
        navigator = null
        super.onDestroy()
    }

    // ---------------------------------------------------------------- R1: open + render

    private suspend fun boot() {
        // bootInternal 里每一处失败都是 `return false`，这里统一收口到 bootCompleted，
        // 免得某条路径忘了发信号导致插桩测试永久等待。
        val ok = runCatching { bootInternal() }.getOrElse {
            fail("boot 异常: ${it.javaClass.simpleName}: ${it.message}")
            false
        }
        bootCompleted.complete(ok)
    }

    private suspend fun bootInternal(): Boolean {
        val epubAsset = intent?.getStringExtra(EXTRA_EPUB_ASSET) ?: DEFAULT_EPUB_ASSET
        val truthAsset = intent?.getStringExtra(EXTRA_TRUTH_ASSET) ?: DEFAULT_TRUTH_ASSET

        stage = Stage.Working("正在解包语料：$epubAsset")
        SpikeRuntime.log("boot: epubAsset=$epubAsset truthAsset=$truthAsset")

        val file = runCatching { copyAsset(epubAsset) }
            .getOrElse {
                fail("asset 复制到私有目录失败: ${it.message}")
                return false
            }

        val opened = SpikePublication.open(this, file)
        val pub = opened.getOrElse {
            fail(it.message ?: "打开出版物失败（未知原因）")
            return false
        }
        publication = pub
        SpikeRuntime.log("opened: readingOrder=${pub.readingOrder.map { it.href }}")

        val truthJson = runCatching {
            assets.open(truthAsset).bufferedReader().use { it.readText() }
        }.getOrElse {
            fail("读取真值表失败: ${it.message}")
            return false
        }

        // 硬失败防线：设备上读到的真值表必须与 Irm005TruthPins 钉子一致。
        // 不一致就停在这里 —— 继续跑只会拿错真值表算出一个"看起来正常"的准确率。
        val truthWhich = truthPinWhich(truthAsset)
        if (truthWhich == null) {
            SpikeRuntime.log("WARN: 未识别的真值表 $truthAsset，跳过 sha256 钉子校验")
        } else {
            val pinError = runCatching { Irm005TruthPins.verify(truthWhich, truthJson) }.exceptionOrNull()
            if (pinError != null) {
                SpikeRuntime.log("TRUTH PIN FAIL: ${pinError.message}")
                fail(pinError.message ?: "真值表钉子校验失败")
                return false
            }
            SpikeRuntime.log(
                "truth pin OK: which=$truthWhich sha256=${Irm005TruthPins.sha256(truthJson)} bytes=${truthJson.length}",
            )
        }

        val table = runCatching { ExpectedWordsParser.parse(truthJson) }
            .getOrElse {
                fail("解析真值表失败: ${it.message}")
                return false
            }
        truthTable = table
        SpikeRuntime.log(
            "truth table: total=${table.totalCount} denominator=${table.denominator.size} " +
                "expectedFailures=${table.expectedFailures.size}",
        )

        // V01 的独立正文 oracle：与真值表一样钉 sha256，不匹配就停在这里。
        val oracleJson = runCatching {
            assets.open(Irm005TruthPins.ORACLE_ASSET).bufferedReader().use { it.readText() }
        }.getOrElse {
            fail("读取正文 oracle 失败: ${it.message}")
            return false
        }
        val oraclePinError = runCatching { Irm005TruthPins.verifyOracle(oracleJson) }.exceptionOrNull()
        if (oraclePinError != null) {
            SpikeRuntime.log("ORACLE PIN FAIL: ${oraclePinError.message}")
            fail(oraclePinError.message ?: "正文 oracle 钉子校验失败")
            return false
        }
        val oracleTable = runCatching { OracleParser.parse(oracleJson) }.getOrElse {
            fail("解析正文 oracle 失败: ${it.message}")
            return false
        }
        this.oracleTable = oracleTable
        SpikeRuntime.log(
            "oracle: entries=${oracleTable.entries.size} " +
                "inBlock=${oracleTable.entries.count { it.isInBlock }} " +
                "crossBlockOnly=${oracleTable.entries.count { it.isCrossBlockOnly }} " +
                "v01 main=${oracleTable.v01.mainDenominator} control=${oracleTable.v01.controlDenominator} " +
                "sha256=${Irm005TruthPins.sha256(oracleJson)}",
        )

        val bookId = intent?.getStringExtra(EXTRA_TARGET_BOOK_ID) ?: bookIdFromAsset(epubAsset)
        val wordsForBook = table.words.filter { it.bookId == bookId }
        if (wordsForBook.isEmpty()) {
            fail("真值表里没有 bookId=$bookId 的条目（全书 ids=${table.words.map { it.bookId }.toSet()}）")
            return false
        }

        val plan = Irm005Decorations.plan(wordsForBook, pub)
        decorationPlan = plan
        SpikeRuntime.log(
            "plan: bookId=$bookId words=${wordsForBook.size} " +
                "decorations=${plan.decorations.size} " +
                "unresolved=${plan.unresolvedWords.map { it.id }}",
        )
        if (plan.unresolvedWords.isNotEmpty()) {
            // 这是必须曝光的失败：真值表里的 href 在 readingOrder 里找不到，等于这一批词没被施测。
            SpikeRuntime.lastError = "有 ${plan.unresolvedWords.size} 个词的 href 无法映射到 readingOrder"
        }

        navigator = buildNavigatorFragment(pub)
        stage = Stage.Working("等待 navigator 挂载")
        // 主动驱动挂载，不等 Compose 的 AndroidView.update 回调（首轮真机证明那不可靠）。
        startAttachDriver()

        if (intent?.getBooleanExtra(EXTRA_AUTO_PROBE, true) != false) {
            lifecycleScope.launch { runProbe() }
        } else {
            stage = Stage.NavigatorReady
        }
        return true
    }

    /** 真值表 assets 名 -> 钉子标识；认不出来返回 null（宁可显式跳过，也不要拿错钉子比对）。 */
    private fun truthPinWhich(truthAsset: String): String? {
        val name = truthAsset.substringAfterLast('/')
        return when (name) {
            "expected-words-synthetic.json" -> "synthetic"
            "expected-words.json" -> "baseline"
            else -> null
        }
    }

    /** 等 boot 走完（成功 true / 失败 false）。插桩测试必须等它，否则会读到半初始化状态。 */
    suspend fun awaitBoot(): Boolean = bootCompleted.await()

    /**
     * 等 navigator Fragment 真正挂上宿主。
     *
     * `awaitBoot()` 返回时 Fragment **可能还没 attach**，此时 `evaluateJavascript` 拿不到东西，
     * 表现为"脚本没生效"而不是报错 —— 所以这一层必须显式等，不能省。
     * 挂载由 [startAttachDriver] 在 boot 之后主动驱动（早于本函数被调用）。
     */
    suspend fun awaitNavigatorReady(timeoutMs: Long = 20_000L): Boolean =
        withTimeoutOrNull(timeoutMs) { navigatorReadySignal.await() } != null

    /** R4 的验收会话。boot 未成功时返回 null，绝不返回半初始化对象。 */
    fun acceptanceOrNull(): Irm005Acceptance? {
        if (!bootCompleted.isCompleted) return null
        if (publication == null || navigator == null || decorationPlan == null ||
            truthTable == null || oracleTable == null
        ) {
            return null
        }
        return Irm005Acceptance(this)
    }

    private fun fail(message: String) {
        SpikeRuntime.lastError = message
        SpikeRuntime.log("FAIL: $message")
        stage = Stage.Failed(message)
    }

    @OptIn(ExperimentalReadiumApi::class)
    private fun buildNavigatorFragment(pub: Publication): EpubNavigatorFragment {
        val navigationListener = object : EpubNavigatorFragment.Listener {
            /**
             * `EpubNavigatorFragment.Listener` 继承链上的其它方法（`onTap` / `shouldJumpToLink` /
             * `shouldFollowInternalLink` / `onJumpToLocator` / `onResourceLoadFailed`）在 3.0.0 里
             * 都带了默认实现（`$DefaultImpls` 已反编译确认），唯一没有默认的是这一个，
             * 所以这里只 override 它。返回即 Unit。
             */
            override fun onExternalLinkActivated(url: AbsoluteUrl) {
                // A5 需要知道"点了外部链接"这件事真的被 Readium 交出来了。
                SpikeRuntime.log("onExternalLinkActivated url=$url")
            }

            /**
             * A5 取证之一：Readium 用 `onJumpToLocator` 通知"跳到了某个 locator"。
             * 点到内部链接时它应该被触发。
             *
             * （注：`shouldFollowInternalLink` 虽然在 javap 里可见，但 Kotlin 元数据把它藏了，
             *   override 会报 "overrides nothing"，改用 onJumpToLocator + onTap 做判别。）
             */
            override fun onJumpToLocator(locator: Locator) {
                SpikeRuntime.jumpToLocatorCount += 1
                SpikeRuntime.log("A5 onJumpToLocator href=${locator.href} loc=${locator.locations}")
            }

            /**
             * A5 取证之二：点击**没有**命中装饰时 Readium 会调 `onTap`。
             * 所以"点了链接 -> onTap 未增加 + onJumpToLocator 增加"就是链接被消费的证据。
             */
            override fun onTap(point: android.graphics.PointF): Boolean {
                SpikeRuntime.onTapCount += 1
                SpikeRuntime.log("onTap point=$point")
                return false
            }
        }

        val paginationListener = object : EpubNavigatorFragment.PaginationListener {
            override fun onPageChanged(pageIndex: Int, pageCount: Int, locator: Locator) {
                SpikeRuntime.lastPageIndex = pageIndex
                SpikeRuntime.lastPageCount = pageCount
                SpikeRuntime.log("onPageChanged idx=$pageIndex/$pageCount href=${locator.href}")
                pageLoadedSignal = CompletableDeferred()
            }

            override fun onPageLoaded() {
                SpikeRuntime.log("onPageLoaded")
                if (pageLoadedSignal.isCompleted) pageLoadedSignal = CompletableDeferred()
                pageLoadedSignal.complete(Unit)
            }
        }

        // Configuration 的主构造是 private，只有 Companion.invoke { } 能用（javap 已确认）。
        val fragmentConfig = EpubNavigatorFragment.Configuration {
            decorationTemplates = Irm005Instrument.decorationTemplates()
            registerJavascriptInterface(Irm005Instrument.JS_BRIDGE_NAME) { _: Link ->
                SpikeRuntime.bridge
            }
        }

        val factory = EpubNavigatorFactory(pub, EpubNavigatorFactory.Configuration())
        val fragmentFactory = factory.createFragmentFactory(
            initialLocator = pub.locatorFromLink(pub.readingOrder.first()),
            readingOrder = null,
            initialPreferences = EpubPreferences(),
            listener = navigationListener,
            paginationListener = paginationListener,
            configuration = fragmentConfig,
        )

        val fragment = fragmentFactory.instantiate(
            classLoader,
            EpubNavigatorFragment::class.java.name,
        ) as EpubNavigatorFragment

        // ⚠️ 这里**不能**注册 decoration 监听、也不能查 supportsDecorationStyle ——
        // 两者都只是转发到 `by viewModels`，fragment 未 attach 时必抛
        // IllegalStateException: Can't access ViewModels from detached fragment。
        // 见 registerDecorationListener() 的注释。注册动作挪到 attachNavigatorFragment()。
        return fragment
    }

    /** 保证 decoration 监听只注册一次（attachNavigatorFragment 会被 Compose 的 update 反复调用）。 */
    private var decorationListenerRegistered = false

    /**
     * 注册装饰点击监听（A1 的取数链路：Readium 回调 -> [Irm005ProbeState.recordTap]）。
     *
     * **必须在 fragment attach 之后调用。** 依据 Readium 3.0.0 sources jar（3.0.0-sources）：
     *
     * ```
     * EpubNavigatorFragment.kt:302  private val viewModel: EpubNavigatorViewModel by viewModels { … }
     * EpubNavigatorFragment.kt:751  override fun <T : Decoration.Style> supportsDecorationStyle(style: KClass<T>) =
     *                                   viewModel.supportsDecorationStyle(style)
     * EpubNavigatorFragment.kt:754  override fun addDecorationListener(group: String, listener: DecorableNavigator.Listener) {
     *                                   viewModel.addDecorationListener(group, listener) }
     * ```
     *
     * 也就是说这两个方法**看着是 Fragment API，实际是 ViewModel API**；`by viewModels` 在
     * detached 状态下会抛 `IllegalStateException: Can't access ViewModels from detached fragment`。
     * 2026-09-14 首轮真机矩阵的 5 个验收用例正是全部死在这一句上（boot 异常）。
     *
     * 原先"先装监听再 add fragment，避免第一批 decoration 事件漏掉"的写法是**错的**：
     * applyDecorations 只会在 attach 之后由验收会话发起，attach 后再注册不会漏事件。
     */
    private fun registerDecorationListener(fragment: EpubNavigatorFragment) {
        if (decorationListenerRegistered) return
        val ok = runCatching {
            // DecorableNavigator.Listener 是 Kotlin 接口（含抽象方法），用 object 显式实现而不是 SAM lambda。
            fragment.addDecorationListener(
                Irm005Instrument.DECORATION_GROUP,
                object : DecorableNavigator.Listener {
                    override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
                        val intended = SpikeRuntime.intendedTapId
                        val dpr = SpikeRuntime.devicePixelRatio
                        val raw = event.point
                        val cssX = if (raw != null && dpr > 0) (raw.x / dpr).toDouble() else null
                        val cssY = if (raw != null && dpr > 0) (raw.y / dpr).toDouble() else null
                        SpikeRuntime.probe.recordTap(
                            Irm005ProbeState.TapRecord(
                                intendedId = intended,
                                actualId = event.decoration.id,
                                group = event.group,
                                pointCssX = cssX,
                                pointCssY = cssY,
                            ),
                        )
                        SpikeRuntime.log(
                            "decorationActivated id=${event.decoration.id} intended=$intended " +
                                "point=${event.point} cssPoint=($cssX,$cssY) dpr=$dpr rect=${event.rect}",
                        )
                        return true
                    }
                },
            )
            SpikeRuntime.log(
                "supportsDecorationStyle(IrmWordStyle)=${fragment.supportsDecorationStyle(IrmWordStyle::class)}",
            )
        }.onFailure {
            fail("注册 decoration 监听失败: ${it.javaClass.simpleName}: ${it.message}")
        }
        if (ok.isSuccess) decorationListenerRegistered = true
    }

    /**
     * 尝试把 navigator fragment 挂上容器并注册装饰监听。返回是否已就绪。
     *
     * **不依赖 Compose 的 `update` 回调。** 2026-09-14 首轮真机矩阵证明"等 Compose 调 update
     * 来 attach"是不可靠的：5 个用例全部 `booted=true navigatorReady=false`（各自 20s 超时），
     * 即 attach 从未发生。改为由 [startAttachDriver] 主动轮询；本函数只"试一次"，
     * 且**失败不置 Failed** —— 容器尚未进入视图树属于正常中间态，不是错误。
     */
    private fun attachNavigatorFragmentOnce(): Boolean {
        if (navigatorReadySignal.isCompleted) return true
        val fragment = navigator ?: return false
        val containerId = R.id.irm005_navigator_container
        if (findViewById<View>(containerId) == null) {
            attachNote = "容器 $containerId 尚未进入视图树（Compose 还没把 AndroidView 挂上）"
            return false
        }
        if (supportFragmentManager.findFragmentById(containerId) == null) {
            val r = runCatching { supportFragmentManager.commitNow { replace(containerId, fragment) } }
            if (r.isFailure) {
                val e = r.exceptionOrNull()
                attachNote = "commitNow 失败: ${e?.javaClass?.simpleName}: ${e?.message}"
                return false
            }
            SpikeRuntime.log("navigator fragment attached")
        }
        // commitNow 返回时 fragment 已 attach（mFragmentManager 非空），此时 viewModels 才可用。
        registerDecorationListener(fragment)
        if (!decorationListenerRegistered) {
            attachNote = "decoration 监听注册未成功（见上面 timeline 的 fail 行）"
            return false
        }
        attachNote = null
        if (stage !is Stage.Failed) stage = Stage.NavigatorReady
        navigatorReadySignal.complete(Unit)
        return true
    }

    /** 挂载轮询最近一次失败原因，超时报错时用来给出可行动的线索。 */
    private var attachNote: String? = null

    private var attachDriverStarted = false

    /**
     * 挂载驱动：boot 之后主动轮询直到挂上，或超时**明确失败**。
     *
     * 为什么不能省：`awaitBoot()` 返回时 fragment 可能还没 attach，此时 `evaluateJavascript`
     * 拿不到东西（表现为"脚本没生效"而非报错）。旧实现把这件事寄托在 Compose 的 update 回调上，
     * 结果是静默超时、日志里什么都没有。现在超时会 `fail()` 出具体原因。
     * 幂等，多次调用只有第一次生效。
     */
    private fun startAttachDriver() {
        if (attachDriverStarted) return
        attachDriverStarted = true
        lifecycleScope.launch {
            val deadline = System.currentTimeMillis() + ATTACH_TIMEOUT_MS
            var attempts = 0
            while (System.currentTimeMillis() < deadline) {
                if (navigatorReadySignal.isCompleted) return@launch
                attempts += 1
                if (attachNavigatorFragmentOnce()) {
                    SpikeRuntime.log("attach driver: 第 $attempts 次尝试后 navigator 就绪")
                    return@launch
                }
                delay(POLL_INTERVAL_MS)
            }
            fail("navigator 挂载超时（${ATTACH_TIMEOUT_MS}ms / 尝试 $attempts 次）：${attachNote ?: "未知原因"}")
        }
    }

    // ---------------------------------------------------------------- R2/R3: probe

    /**
     * 逐 spine 文档做：清装饰 -> 注入脚本 -> 取基线 -> 应用装饰 -> 等待稳定 -> 记账 -> 可见批次。
     *
     * 所有等待都有超时；超时不会假装成功，只会在日志里写 TIMEOUT。
     */
    suspend fun runProbe() {
        if (probeRunning) return
        val pub = publication
        if (pub == null) {
            fail("runProbe: publication 未就绪")
            return
        }
        val nav = navigator
        if (nav == null) {
            fail("runProbe: navigator 未就绪")
            return
        }
        val plan = decorationPlan
        if (plan == null) {
            fail("runProbe: decorationPlan 未就绪")
            return
        }

        probeRunning = true
        probeFinished = false
        SpikeRuntime.log("probe start")

        try {
            val ready = withTimeoutOrNull(NAVIGATOR_READY_TIMEOUT_MS) { navigatorReadySignal.await() }
            if (ready == null) {
                SpikeRuntime.log("TIMEOUT: 等待 navigator 挂载超时，probe 放弃")
                return
            }

            // 用 decoration.locator.href（Readium 解析后的 Url）作主键分组。
            val decorationsByActualHref = LinkedHashMap<String, MutableList<Decoration>>()
            plan.decorations.forEach { decoration ->
                val actualHref = decoration.locator.href.toString()
                decorationsByActualHref.getOrPut(actualHref) { ArrayList() } += decoration
            }
            // actualHref -> 真值表里对应的 href（可能多个），用于把定位结果记回真值表口径。
            val truthHrefsByActualHref = LinkedHashMap<String, MutableList<String>>()
            plan.resolvedHrefs.forEach { (truthHref, actualHref) ->
                truthHrefsByActualHref.getOrPut(actualHref) { ArrayList() } += truthHref
            }

            SpikeRuntime.log(
                "grouping: actualHrefs=${decorationsByActualHref.keys} sizes=${decorationsByActualHref.mapValues { it.value.size }}",
            )

            probedLinks@ for (link in pub.readingOrder) {
                val actualHref = link.href.toString()
                val decorations = decorationsByActualHref[actualHref]
                if (decorations.isNullOrEmpty()) {
                    SpikeRuntime.log("skip href=$actualHref (真值表未覆盖该资源)")
                    continue
                }
                if (stage is Stage.Failed) {
                    SpikeRuntime.log("abort probe: 已进入 Failed 阶段")
                    break@probedLinks
                }
                probeOneResource(
                    nav = nav,
                    link = link,
                    decorations = decorations,
                    actualHref = actualHref,
                    truthHrefs = truthHrefsByActualHref[actualHref].orEmpty(),
                )
            }
        } catch (t: Throwable) {
            SpikeRuntime.lastError = "probe 异常: ${t.javaClass.simpleName}: ${t.message}"
            SpikeRuntime.log("probe exception: ${t.stackTraceToString().take(500)}")
        } finally {
            probeRunning = false
            probeFinished = true
            val batches = SpikeRuntime.probe.batchReport()
            SpikeRuntime.log(
                "probe finished: batches=${batches.batchCount} sizes=${batches.batchSizes} " +
                    "unique=${batches.uniqueWordIds} parseErrors=${batches.parseErrors}",
            )
        }
    }

    private suspend fun probeOneResource(
        nav: EpubNavigatorFragment,
        link: Link,
        decorations: List<Decoration>,
        actualHref: String,
        truthHrefs: List<String>,
    ) {
        SpikeRuntime.log("probe href=$actualHref words=${decorations.map { it.id }}")

        // 1) 到这一页（首页已经在位，go 自身幂等）
        pageLoadedSignal = CompletableDeferred()
        val went = runCatching { nav.go(link, false) }
            .onFailure { SpikeRuntime.log("go() 抛异常 href=$actualHref: ${it.message}") }
            .getOrDefault(false)
        val loaded = withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MS) { pageLoadedSignal.await() }
        if (loaded == null) {
            SpikeRuntime.log("TIMEOUT: href=$actualHref 等待 onPageLoaded 超时 (go=$went)")
            return
        }

        // 2) 清掉该 group 下的装饰，拿到"干净"的起点
        runCatching { nav.applyDecorations(emptyList(), Irm005Instrument.DECORATION_GROUP) }
            .onFailure { SpikeRuntime.log("清空装饰失败 href=$actualHref: ${it.message}") }
        delay(POLL_INTERVAL_MS)

        // 3) 注入可见脚本（先于任何度量，否则 __irm005 还不存在）
        injectVisibilityScript()

        // 4) instrument 前的正文度量（A4 基线）
        val baseline = evalJson("__irm005.layoutMetrics()")
        SpikeRuntime.log("A4 baseline href=$actualHref -> $baseline")
        SpikeRuntime.probe.note("A4 baseline $actualHref $baseline")

        // 5) 应用该页的装饰（A7 计时）
        val applyMs = measureTimeMillis {
            runCatching { nav.applyDecorations(decorations, Irm005Instrument.DECORATION_GROUP) }
                .onFailure { SpikeRuntime.log("applyDecorations 抛异常 href=$actualHref: ${it.message}") }
        }
        SpikeRuntime.log(
            "A7 applyDecorations href=$actualHref count=${decorations.size} tookMs=$applyMs",
        )
        SpikeRuntime.probe.note("A7 apply $actualHref count=${decorations.size} tookMs=$applyMs")

        // 6) 等 DOM 稳定（直到 N 次轮询结果一致或超时），取最后一次结果
        val (located, settleMs) = waitForLocatedIds()
        truthHrefs.forEach { SpikeRuntime.probe.recordLocated(it, located) }
        val expectedIds = decorations.mapTo(mutableSetOf()) { it.id }
        val missing = expectedIds - located
        SpikeRuntime.log(
            "locate href=$actualHref expected=${expectedIds.size} located=${located.size} " +
                "missing=$missing settleMs=$settleMs",
        )
        if (missing.isNotEmpty()) {
            // 逐个列出漏掉的词，避免"整页失败"被一个总数掩盖。
            val missedWords = planMissingDetail(missing)
            SpikeRuntime.log("locate miss detail href=$actualHref -> $missedWords")
        }

        // 7) instrument 后的正文度量（A4）
        val after = evalJson("__irm005.layoutMetrics()")
        SpikeRuntime.log("A4 after href=$actualHref -> $after")
        SpikeRuntime.probe.note("A4 after $actualHref $after")

        // 8) 装 IntersectionObserver，并给一个批窗口（A2）
        val observed = eval("__irm005.install()")
        SpikeRuntime.log("visibility install href=$actualHref observedCount=$observed")
        delay(BATCH_WINDOW_WAIT_MS)
        val diagnostics = evalJson("__irm005.diagnostics()")
        SpikeRuntime.log("visibility diagnostics href=$actualHref -> $diagnostics")
        val batchesAtThisPoint = SpikeRuntime.probe.batchCount()
        SpikeRuntime.log("visibility batches so far=$batchesAtThisPoint")
    }

    /** 把漏掉的 decoration id 翻回真值表条目，输出 riskCategory，便于定位是哪一类失败。 */
    private fun planMissingDetail(missingIds: Set<String>): String {
        val table = truthTable
        if (table == null) return missingIds.sorted().joinToString(",") { "$it(<unknown>)" }
        return missingIds.mapNotNull { id -> table.byId(id) }
            .sortedBy { it.id }
            .joinToString(",") { "${it.id}[${it.riskCategory}]" }
    }

    private suspend fun waitForLocatedIds(): Pair<Set<String>, Long> {
        var stableCount = 0
        var lastIds: Set<String> = emptySet()
        val started = System.currentTimeMillis()
        while (System.currentTimeMillis() - started < DECORATION_TIMEOUT_MS) {
            delay(POLL_INTERVAL_MS)
            val ids = readLocatedIds()
            if (ids == lastIds) {
                stableCount += 1
                if (stableCount >= STABLE_POLLS_REQUIRED) break
            } else {
                stableCount = 0
            }
            lastIds = ids
        }
        return lastIds to (System.currentTimeMillis() - started)
    }

    private suspend fun readLocatedIds(): Set<String> {
        val raw = evalJson("__irm005.locatedIds()")
        if (raw == null) {
            // 脚本没注入成功时不要静默当成"0 个词"。
            SpikeRuntime.log("readLocatedIds: __irm005.locatedIds() 返回 null（脚本未生效？）")
            return emptySet()
        }
        return runCatching {
            Json.parseToJsonElement(raw).jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
        }.getOrElse {
            SpikeRuntime.log("readLocatedIds 解析失败: raw=${raw.take(200)} err=${it.message}")
            emptySet()
        }
    }

    private suspend fun injectVisibilityScript() {
        val bridgeSetup = "window.__IRM005_BRIDGE_NAME__='${Irm005Instrument.JS_BRIDGE_NAME}';"
        runCatching { eval(bridgeSetup + injectedScript) }
            .onFailure { SpikeRuntime.log("注入可见脚本失败: ${it.message}") }
    }

    internal suspend fun eval(script: String): String? = withContext(Dispatchers.Main) {
        navigator?.evaluateJavascript(script)
    }

    internal suspend fun evalJson(expression: String): String? =
        JsResultNormalizer.normalize(eval(expression))

    // ---------------------------------------------------------------- misc

    /** 最近一次解析成功的真值表，只给 miss detail 与验收会话用。 */
    internal var truthTable: ExpectedWordsTable? = null
        private set

    /** V01 的独立正文 oracle（钉过 sha256）。 */
    internal var oracleTable: OracleTable? = null
        private set

    private suspend fun copyAsset(name: String): File = withContext(Dispatchers.IO) {
        val target = File(filesDir, "irm005/$name")
        target.parentFile?.mkdirs()
        assets.open(name).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        target
    }

    private fun bookIdFromAsset(assetName: String): String =
        assetName.substringBeforeLast('.').substringAfterLast('/')

    @Composable
    private fun SpikeRoot(stage: Stage) {
        Box(modifier = Modifier.fillMaxSize().testTag(ROOT_TEST_TAG)) {
            Column(modifier = Modifier.padding(8.dp)) {
                Text(text = "IRM-005 SPIKE", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = when (stage) {
                        is Stage.Booting -> "booting…"
                        is Stage.Working -> stage.message
                        is Stage.Failed -> "FAIL: ${stage.message}"
                        is Stage.NavigatorReady -> "navigator ready"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "group=${Irm005Instrument.DECORATION_GROUP} bridge=${Irm005Instrument.JS_BRIDGE_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            AndroidView(
                factory = { context ->
                    FragmentContainerView(context).apply {
                        id = R.id.irm005_navigator_container
                    }
                },
                update = { attachNavigatorFragmentOnce() },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
