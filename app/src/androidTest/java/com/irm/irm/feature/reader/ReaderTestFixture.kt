package com.irm.irm.feature.reader

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.irm.domain.model.BookId
import com.irm.domain.model.ImportResult
import com.irm.domain.model.ImportSource
import com.irm.irm.IrmApplication
import com.irm.irm.data.publication.BookImporter
import com.irm.irm.data.publication.ImportSourceOpener
import com.irm.irm.data.publication.PublicationRepositoryImpl
import com.irm.irm.data.publication.RoomBookLocalSource
import com.irm.irm.di.AppContainer
import com.irm.irm.reader.readium.importer.ReadiumPublicationInspector
import kotlinx.coroutines.runBlocking

/**
 * IRM-007 设备验证的共用脚手架。
 *
 * 四条容易被改坏的地方，改之前先读完：
 *
 * 1. **语料导入必须落进被测 app 自己的库与 filesDir**。
 *    `BookImportMatrixTest` 用的是内存 Room，书再成功也只是在测试进程里；
 *    这里我们拿 `container.database` 与 `container.bookFileStorage`，
 *    这样 `ReaderActivity` 走生产路径时读得到同一行、同一个文件。
 *
 * 2. **为什么还要自己拼一个 repository**：`AppContainer` 的 importer 绑的是
 *    SAF Uri 通道（`AndroidImportSourceOpener`），插桩测试里造不出 content Uri。
 *    所以复用真 importer 的全部实现，只把"来源流"换成 assets。
 *
 * 3. **Compose 断言口径照 `AppSmokeTest`**：`substring = false` + `useUnmergedTree = true`。
 *
 * 4. **Compose 1.7.6 没有 `createAndroidIntentComposeRule`**（已 javap 确认
 *    `ui-test-junit4-1.7.6` 里没有该符号），所以手动用
 *    `ActivityScenarioRule(Intent)` 组出 `AndroidComposeTestRule`。
 *    这比反过来改 Activity 去读某个 test-only 钩子干净。
 */
object ReaderTestFixture {

    /** 同时出现在 debug assets（`app/build.gradle.kts` 挂的是 `$rootDir/test-fixtures/epub`）。 */
    const val CORPUS_ASSET = "epub3-reflowable.epub"

    const val POLL_INTERVAL_MS = 100L
    const val STATE_TIMEOUT_MS = 45_000L

    private fun application(): IrmApplication = ApplicationProvider.getApplicationContext()

    private fun context(): Context = application().applicationContext

    fun container(): AppContainer = application().container

    /** 从**被测 app** 取文案，不在测试里抄字面量（改文案时测试跟着改，而不是悄悄失效）。 */
    fun stringOf(resId: Int): String = context().getString(resId)

    /**
     * 把 assets 里的语料导进被测 app 的真实书架。幂等：重复导入会命中
     * 内容 hash 去重，返回已存在的那本书。
     */
    fun importCorpus(assetName: String = CORPUS_ASSET): BookId = runBlocking {
        val container = container()
        val appContext = context()
        val books = RoomBookLocalSource(container.database)
        val importer = BookImporter(
            sourceOpener = ImportSourceOpener { source -> appContext.assets.open(source.reference) },
            storage = container.bookFileStorage,
            inspector = ReadiumPublicationInspector(appContext),
            books = books,
            clock = container.clock,
        )
        val repository = PublicationRepositoryImpl(
            importer = importer,
            books = books,
            storage = container.bookFileStorage,
            clock = container.clock,
        )
        val result = repository.importFrom(
            ImportSource(reference = assetName, displayName = assetName),
        )
        when (result) {
            is ImportResult.Imported -> result.book.id
            is ImportResult.Duplicate -> result.existingBookId
            is ImportResult.Rejected -> throw AssertionError(
                "语料 $assetName 被拒绝：${result.rejection.code} / ${result.rejection.message}",
            )
        }
    }

    /**
     * 打开某本书。`bookId` 为 null 时不带 extra —— 那正是"没指定书"的 Empty 路径。
     *
     * 走 `ReaderActivity.createIntent` 而不是自己抄一遍 extra 的键名：一旦那边改名，
     * 测试应当编译失败或行为失效，而不是带着一个永远读不到的 extra 悄悄通过。
     */
    fun readerIntent(bookId: BookId?): Intent =
        if (bookId != null) {
            ReaderActivity.createIntent(context(), bookId)
        } else {
            Intent(context(), ReaderActivity::class.java)
        }

    fun composeRule(
        intent: Intent,
    ): AndroidComposeTestRule<ActivityScenarioRule<ReaderActivity>, ReaderActivity> =
        AndroidComposeTestRule(ActivityScenarioRule(intent)) { rule ->
            var activity: ReaderActivity? = null
            rule.scenario.onActivity { activity = it }
            requireNotNull(activity) { "ReaderActivity 尚未就绪" }
        }

    fun readerViewModel(activity: ReaderActivity): ReaderViewModel =
        ViewModelProvider(activity, factory())[ReaderViewModel::class.java]

    /**
     * 当前 Publication 的 readingOrder（href 序列）。
     *
     * 用它来把"下一章"断言到**具体是哪一个下标**：只看 href 变化是不够的——
     * 初始 `currentHref` 可能为 null（navigator 尚未上报首个 locator），
     * 那时任何一次后续上报都会被误读成"导航成功"。
     */
    fun readingOrderHrefs(activity: ReaderActivity): List<String> =
        readerViewModel(activity).publication
            ?.readingOrder
            ?.map { it.href.toString() }
            .orEmpty()

    /**
     * 这里冗余地重建一次 ViewModel 构造，是为了让 `ViewModelProvider` 在
     * Activity 还没建出 ViewModel 时也能给出同配置的实例（正常路径下它只会拿到
     * Activity 已经建好的那一个）。
     */
    private fun factory(): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass != ReaderViewModel::class.java) {
                throw IllegalArgumentException("未知的 ViewModel: $modelClass")
            }
            val container = container()
            return ReaderViewModel(
                application = application() as Application,
                repository = container.publicationRepository,
                storage = container.bookFileStorage,
                opener = container.publicationOpener,
                lookupStore = ReaderLookupStore(container.database, container.clock),
            ) as T
        }
    }
}

// ---- 状态等待：一律轮询到具体状态，不 sleep 一个"应该够长"的时间 --------------------------
// 刻意放在 object 外面：成员扩展要在每个调用点 import，纯属样板（编译已证不信 ⟹ 见上述错误列表）。

// ⚠️ `timeoutMs` 必须排在 `condition` 前面：Kotlin 的尾随 lambda 只能落在最后一个形参上，
//    否则 `awaitState { ... }` 会被当成给 Long 传参，报 "expected Long"。

fun ActivityScenario<ReaderActivity>.awaitState(
    timeoutMs: Long = ReaderTestFixture.STATE_TIMEOUT_MS,
    condition: (ReaderState) -> Boolean,
): ReaderState = awaitStateUntil(timeoutMs, condition) {
    var observed: ReaderState? = null
    onActivity { observed = ReaderTestFixture.readerViewModel(it).state.value }
    observed
}

fun AndroidComposeTestRule<*, ReaderActivity>.awaitState(
    timeoutMs: Long = ReaderTestFixture.STATE_TIMEOUT_MS,
    condition: (ReaderState) -> Boolean,
): ReaderState = awaitStateUntil(timeoutMs, condition) {
    runOnIdle { ReaderTestFixture.readerViewModel(activity).state.value }
}

private fun awaitStateUntil(
    timeoutMs: Long,
    condition: (ReaderState) -> Boolean,
    sample: () -> ReaderState?,
): ReaderState {
    val deadline = System.currentTimeMillis() + timeoutMs
    var last: ReaderState? = null
    while (System.currentTimeMillis() < deadline) {
        runCatching { last = sample() }
        val current = last
        if (current != null && condition(current)) return current
        Thread.sleep(ReaderTestFixture.POLL_INTERVAL_MS)
    }
    throw AssertionError("等待阅读器状态超时（${timeoutMs}ms），最后一次观测到的状态是 $last")
}
