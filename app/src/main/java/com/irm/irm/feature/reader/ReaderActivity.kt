package com.irm.irm.feature.reader

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import androidx.fragment.app.replace
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.irm.domain.model.BookId
import com.irm.domain.model.RecordResult
import com.irm.irm.IrmApplication
import com.irm.irm.R
import com.irm.irm.di.AppContainer
import com.irm.irm.reader.readium.navigator.RawWordInteraction
import com.irm.irm.reader.readium.navigator.RawWordTapBridge
import com.irm.irm.reader.readium.navigator.WORD_TAP_SCRIPT
import com.irm.irm.ui.theme.IrmTheme
import kotlinx.coroutines.launch
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.shared.DelicateReadiumApi
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import java.util.UUID

/**
 * 阅读器外壳（IRM-007）。
 *
 * 设计要点，都是被 Readium 3.0.0 的实际行为逼出来的：
 * - **Fragment 与 Compose 分层**：navigator 是 Fragment，放在下层容器；
 *   Compose 只画顶/底两条 bar 的浮层，两边生命周期互不牵扯。
 * - **不做 Fragment 状态恢复**：`EpubNavigatorFragment` 官方就不支持
 *   （恢复出来的是 dummy publication，`onResume` 直接抛 RestorationNotSupportedException）。
 *   所以 `super.onCreate(null)`，每次都拿真实 Publication 重新挂一个 Fragment，
 *   阅读位置靠 ViewModel 的 `lastLocator` 续（进程死亡恢复属于 IRM-008，不做）。
 */
class ReaderActivity : FragmentActivity() {

    private lateinit var viewModel: ReaderViewModel
    private var navigatorContainerId: Int = View.NO_ID
    private var lookupPanel by mutableStateOf<ReaderLookupPanelState?>(null)
    private val tapNonce = UUID.randomUUID().toString()

    override fun onCreate(savedInstanceState: Bundle?) {
        // 传 null：不恢复任何 Fragment。理由见类注释。
        super.onCreate(null)

        val container = (application as IrmApplication).container
        viewModel = ViewModelProvider(this, viewModelFactory(container))[ReaderViewModel::class.java]

        val navigatorHost = FragmentContainerView(this).apply {
            id = View.generateViewId()
            navigatorContainerId = id
            // 顶/底栏画在这一层之上且不透明，被压住的正文既不可见也点不到；
            // 分页模式又没有把正文滑出来的手段。给承载 navigator 的容器留出上下内边距，
            // 分栏高度随之缩短，正文就会整体排进两栏之间。
            // 留白加在**我们自己的容器**上：Readium 会反复重设它自己 root 的 padding，
            // 加在那一层会被覆盖掉。
            setPadding(0, topBarHeightPx(), 0, bottomBarHeightPx())
        }
        val overlay = ComposeView(this).apply {
            // 阅读态中间是空的：不声明可点击，触摸才能穿透到下面的 WebView。
            isClickable = false
            setContent {
                IrmTheme {
                    val state by viewModel.state.collectAsState()
                    ReaderScreen(
                        state = state,
                        lookup = lookupPanel,
                        onDismissLookup = { lookupPanel = null },
                        onBack = { finish() },
                        onSelectTocItem = ::goTo,
                        onPrevious = ::goPrevious,
                        onNext = ::goNext,
                    )
                }
            }
        }

        setContentView(
            FrameLayout(this).apply {
                addView(
                    navigatorHost,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
                addView(
                    overlay,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
            },
        )

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    if (state is ReaderState.Ready) attachNavigator()
                }
            }
        }

        viewModel.load(intent.getStringExtra(EXTRA_BOOK_ID)?.let(BookId::parseOrNull))
    }

    @OptIn(ExperimentalReadiumApi::class)
    private fun attachNavigator() {
        val publication = viewModel.publication ?: return
        // 已经挂过了就不再挂：旋转后 Activity 重建，这里是新建，但保险起见仍判一次，
        // 直接对应规格点名的风险"Compose/Fragment 重建重复实例"。
        if (supportFragmentManager.findFragmentById(navigatorContainerId) != null) return

        val fragmentConfig = EpubNavigatorFragment.Configuration {
            registerJavascriptInterface("irmWordTap") { link: Link ->
                RawWordTapBridge(link.href.toString(), tapNonce, ::onWordTapped)
            }
        }
        val paginationListener = object : EpubNavigatorFragment.PaginationListener {
            override fun onPageChanged(pageIndex: Int, pageCount: Int, locator: Locator) = Unit

            override fun onPageLoaded() {
                currentNavigator()?.let(::installWordTap)
            }
        }
        val fragmentFactory = EpubNavigatorFactory(publication, EpubNavigatorFactory.Configuration())
            .createFragmentFactory(
                initialLocator = viewModel.lastLocator,
                initialPreferences = EpubPreferences(),
                listener = object : EpubNavigatorFragment.Listener {
                    // 007 不打开外链：app 不申请 INTERNET，也没有内置浏览器。
                    // EPUB 内部链接不受影响（navigator 自己处理）。
                    override fun onExternalLinkActivated(url: AbsoluteUrl) = Unit
                },
                paginationListener = paginationListener,
                configuration = fragmentConfig,
            )

        supportFragmentManager.fragmentFactory = fragmentFactory
        supportFragmentManager.commitNow {
            replace(navigatorContainerId, EpubNavigatorFragment::class.java, null)
        }
        currentNavigator()?.let {
            observeLocator(it)
            installWordTap(it)
        }
    }

    private fun installWordTap(navigator: EpubNavigatorFragment) {
        lifecycleScope.launch {
            navigator.evaluateJavascript(WORD_TAP_SCRIPT.replace("__IRM_TAP_NONCE__", tapNonce))
        }
    }

    /** 顶栏高度：系统栏 inset + 栏内容。栏本身不在 View 树里，按自己的尺寸常量算。 */
    private fun topBarHeightPx(): Int =
        systemBarInsetPx() + resources.getDimensionPixelSize(R.dimen.reader_bar_content_height)

    /** 底栏高度：只算栏内容，底部系统导航栏由 navigator 自己让位。 */
    private fun bottomBarHeightPx(): Int =
        resources.getDimensionPixelSize(R.dimen.reader_bar_content_height)

    private fun systemBarInsetPx(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun onWordTapped(tap: RawWordInteraction) {
        if (lookupPanel != null) return
        val panel = ReaderLookupPanelState(
            surface = tap.surface,
            context = tap.contextBefore + tap.surface + tap.contextAfter,
            meaning = ReaderLookupFixture.find(tap.surface),
            saving = true,
        )
        lookupPanel = panel
        lifecycleScope.launch {
            val result = runCatching { viewModel.lookupStore.recordLookup(tap) }
                .getOrElse { RecordResult.Rejected(it.message ?: "查词记录失败") }
            if (lookupPanel === panel) {
                lookupPanel = panel.copy(
                    saving = false,
                    saved = result is RecordResult.Inserted || result is RecordResult.Duplicate,
                )
            }
        }
    }

    private fun observeLocator(navigator: EpubNavigatorFragment) {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                navigator.currentLocator.collect { viewModel.onLocatorChanged(it) }
            }
        }
    }

    private fun currentNavigator(): EpubNavigatorFragment? =
        supportFragmentManager.findFragmentById(navigatorContainerId) as? EpubNavigatorFragment

    @OptIn(DelicateReadiumApi::class)
    private fun goTo(href: String) {
        val link = viewModel.linkFor(href)
        val navigator = currentNavigator()
        if (link == null || navigator == null || !navigator.go(link, animated = false)) {
            // 跳不过去就如实说，不做"跳到相近位置"的兜底。
            Toast.makeText(this, R.string.reader_msg_navigate_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun goPrevious() {
        viewModel.previousHref()?.let(::goTo)
    }

    private fun goNext() {
        viewModel.nextHref()?.let(::goTo)
    }

    private fun viewModelFactory(container: AppContainer): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass == ReaderViewModel::class.java) { "未知的 ViewModel: $modelClass" }
                return ReaderViewModel(
                    application = application,
                    repository = container.publicationRepository,
                    storage = container.bookFileStorage,
                    opener = container.publicationOpener,
                    lookupStore = ReaderLookupStore(
                        container.database,
                        container.clock,
                        // 默认生产实现；QA 通过注入入口替换，走的是同一条真实点击→落库链路。
                        // 注入必须在**本 ViewModel 构造之前**完成（见 ReaderWordTapLexicalFailureTest 的 RuleChain）。
                        lexicalResolver = lexicalResolverOverride ?: TokenizingLexicalResolver,
                        positionResolver = positionResolverOverride,
                    ),
                ) as T
            }
        }

    companion object {
        private const val EXTRA_BOOK_ID = "com.irm.irm.extra.BOOK_ID"

        /**
         * RWI-11 故障注入入口（验收裁决 2026-09-25 第 3 条）。
         *
         * 放在 `feature/reader`（DEV 独占），**参与真实点击→[ReaderLookupStore] 落库的同一调用链**，
         * 不是让测试直接调 fake。QA 在自己的测试包把它设为 fake；生产路径始终为 `null`。
         */
        @Volatile
        @JvmStatic
        var lexicalResolverOverride: WordLexicalResolver? = null

        /**
         * locator / sentence 解析的注入入口（RWI-11 第二切片）。
         *
         * 与 [lexicalResolverOverride] 同一纪律：参与真实点击→落库链路，生产路径默认为 `null`
         * （即当前 Reader 尚未提供真实章节文本来源，位置解析不参与）。
         */
        @Volatile
        @JvmStatic
        var positionResolverOverride: WordPositionResolver? = null

        fun createIntent(context: Context, bookId: BookId): Intent =
            Intent(context, ReaderActivity::class.java).putExtra(EXTRA_BOOK_ID, bookId.value)
    }
}
