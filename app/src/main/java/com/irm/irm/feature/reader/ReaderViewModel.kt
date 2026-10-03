package com.irm.irm.feature.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.irm.domain.model.BookId
import com.irm.domain.model.OpenPublicationResult
import com.irm.domain.ports.PublicationRepository
import com.irm.irm.data.publication.BookFileStorage
import com.irm.irm.reader.readium.navigator.OpenedPublication
import com.irm.irm.reader.readium.navigator.ReadiumPublicationOpener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication

/**
 * 阅读器外壳的状态持有者（IRM-007）。
 *
 * 三条刻意的边界：
 * - **不持有 navigator**：Fragment 由 Activity 管，ViewModel 只算"该去哪一章"这类纯数据，
 *   避免 Fragment 引用活过 Fragment 自己（规格 Risk：Compose/Fragment 重建重复实例）。
 * - **持有 [Publication] 并跨配置变更存活**：旋转时不重新解包，位置由 [lastLocator] 续上。
 * - **位置恢复不做进程死亡恢复**：那是 IRM-008；这里宁可从头开，也不返回一个"看起来对"的进度。
 */
class ReaderViewModel(
    application: Application,
    private val repository: PublicationRepository,
    private val storage: BookFileStorage,
    private val opener: ReadiumPublicationOpener,
    val lookupStore: ReaderLookupStore,
) : AndroidViewModel(application) {

    private val _state = MutableStateFlow<ReaderState>(ReaderState.Loading)
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    /** 交给 Activity 建 navigator 用的真身；Compose 侧不碰它。 */
    var publication: Publication? = null
        private set

    /** 最近一次已知位置：旋转重建时作为 `initialLocator`，让阅读不回到第一页。 */
    var lastLocator: Locator? = null
        private set

    private var readingOrderHrefs: List<String> = emptyList()
    private var linksByHref: Map<String, Link> = emptyMap()
    private var tocItems: List<TocItem> = emptyList()
    private var currentHref: String? = null
    private var bookTitle: String = ""

    fun load(bookId: BookId?) {
        // 旋转等配置变更会重新走 onCreate：Publication 已经开着就别再解一次包，
        // 否则每转一次屏就多一个没被 close 的 Publication（它持有容器与资源句柄）。
        if (publication != null) return
        if (bookId == null) {
            _state.value = ReaderState.Empty
            return
        }
        viewModelScope.launch {
            _state.value = ReaderState.Loading
            when (val result = repository.open(bookId)) {
                is OpenPublicationResult.Failed -> _state.value = ReaderState.Error(result.message)
                is OpenPublicationResult.Opened -> {
                    lookupStore.startSession(result.book.id)
                    openPublication(result.book.id, result.book.title)
                }
            }
        }
    }

    private suspend fun openPublication(bookId: BookId, title: String) {
        bookTitle = title
        when (val opened = opener.open(storage.bookFile(bookId))) {
            is OpenedPublication.Failed -> _state.value = ReaderState.Error(opened.message)
            is OpenedPublication.Ok -> bind(opened.publication)
        }
    }

    private fun bind(publication: Publication) {
        this.publication = publication
        readingOrderHrefs = publication.readingOrder.map { it.href.toString() }
        tocItems = flattenToc(publication.tableOfContents)
        val byHref = LinkedHashMap<String, Link>()
        publication.readingOrder.forEach { byHref.putIfAbsent(it.href.toString(), it) }
        publication.tableOfContents.forEach { collectLinks(it, byHref) }
        linksByHref = byHref

        if (readingOrderHrefs.isEmpty()) {
            // 空白态：能打开、但没有任何可阅读内容。与"打开失败"是两回事，不能混成 Error。
            _state.value = ReaderState.Empty
            return
        }
        _state.value = readyState()
    }

    /** navigator 报告位置变化。失败的定位匹配返回 null，不做"就近猜一个"的兜底。 */
    fun onLocatorChanged(locator: Locator) {
        lastLocator = locator
        currentHref = matchHref(locator.href.toString())
        if (_state.value is ReaderState.Ready) {
            _state.value = readyState()
        }
    }

    fun previousHref(): String? = siblingHref(-1)

    fun nextHref(): String? = siblingHref(+1)

    fun linkFor(href: String): Link? = linksByHref[href]

    private fun siblingHref(delta: Int): String? {
        val current = currentHref ?: return readingOrderHrefs.firstOrNull()
        val index = readingOrderHrefs.indexOf(current)
        if (index < 0) return null
        return readingOrderHrefs.getOrNull(index + delta)
    }

    private fun readyState(): ReaderState.Ready {
        val current = currentHref
        return ReaderState.Ready(
            bookTitle = bookTitle,
            chapterTitle = current?.let { chapterTitleOf(it) },
            currentHref = current,
            toc = tocItems,
            canGoPrevious = current != null && siblingHref(-1) != null,
            canGoNext = current != null && siblingHref(+1) != null,
        )
    }

    private fun chapterTitleOf(href: String): String? =
        tocItems.firstOrNull { it.href == href }?.title
            ?: linksByHref[href]?.title?.takeIf(String::isNotBlank)

    override fun onCleared() {
        publication?.close()
        publication = null
    }

    // ---- 目录与链接的纯数据整理 ----

    private fun flattenToc(links: List<Link>, depth: Int = 0): List<TocItem> =
        links.flatMap { link ->
            val href = link.href.toString()
            val title = link.title?.takeIf { it.isNotBlank() } ?: href
            listOf(TocItem(href = href, title = title, depth = depth)) +
                flattenToc(link.children, depth + 1)
        }

    private fun collectLinks(link: Link, out: MutableMap<String, Link>) {
        out.putIfAbsent(link.href.toString(), link)
        link.children.forEach { collectLinks(it, out) }
    }

    /**
     * 定位器的 href 可能带 `#fragment`，目录里的 href 也可能带；
     * 先全等，再退掉 fragment 比一次。仍匹配不上就返回 null——
     * 章节按钮置灰，好过跳到一个"大概是这章"的地方。
     */
    private fun matchHref(candidate: String): String? {
        if (readingOrderHrefs.contains(candidate)) return candidate
        val stripped = candidate.substringBefore('#')
        return readingOrderHrefs.firstOrNull { it.substringBefore('#') == stripped }
    }
}

/** 阅读器四态（规格 DoD）。 */
sealed interface ReaderState {

    data object Loading : ReaderState

    /** 没有书 / 没有可阅读内容。与"打不开"区分开。 */
    data object Empty : ReaderState

    data class Error(val message: String) : ReaderState

    data class Ready(
        val bookTitle: String,
        val chapterTitle: String?,
        val currentHref: String?,
        val toc: List<TocItem>,
        val canGoPrevious: Boolean,
        val canGoNext: Boolean,
    ) : ReaderState
}

data class TocItem(
    val href: String,
    val title: String,
    val depth: Int,
)
