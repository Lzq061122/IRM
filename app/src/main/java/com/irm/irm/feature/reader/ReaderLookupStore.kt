package com.irm.irm.feature.reader

import com.irm.domain.events.LearningEventFactory
import com.irm.domain.model.BookId
import com.irm.domain.model.Clock
import com.irm.domain.model.IrmVersions
import com.irm.domain.model.IrmDedupeKeys
import com.irm.domain.model.LearningEventType
import com.irm.domain.model.LookupOpenedPayload
import com.irm.domain.model.LookupTrigger
import com.irm.domain.model.NewLearningEvent
import com.irm.domain.model.ReadingSessionState
import com.irm.domain.model.RecordResult
import com.irm.domain.model.ResolutionFailureStage
import com.irm.domain.model.ResolutionStatus
import com.irm.domain.model.SchemaVersion
import com.irm.domain.model.SessionId
import com.irm.irm.data.events.RoomEventLocalSource
import com.irm.irm.data.events.RoomEventRecorder
import com.irm.irm.data.local.db.IrmDatabase
import com.irm.irm.data.local.db.ReadingSessionEntity
import com.irm.irm.reader.readium.navigator.RawWordInteraction
import java.util.Locale
import java.util.UUID

/** Minimal self-authored fixture. No lemma or sense is inferred from a dictionary hit. */
internal object ReaderLookupFixture {
    const val VERSION = "self-authored-fixture-v1"
    private val definitions = mapOf(
        "apple" to "苹果",
        "bank" to "银行；河岸（需结合语境）",
        "run" to "跑；运行",
        "saw" to "锯；see 的过去式（需结合语境）",
    )

    fun find(surface: String): String? = definitions[surface.lowercase(Locale.ROOT)]
}

/** Keeps the raw tap even when no entry, lemma, or occurrence can be resolved. */
class ReaderLookupStore(
    database: IrmDatabase,
    private val clock: Clock,
    /** 词法解析入口（RWI-11 第一切片）。默认走生产实现；QA 可注入 fake 走同一调用链。 */
    private val lexicalResolver: WordLexicalResolver = TokenizingLexicalResolver,
    /**
     * locator / sentence 解析入口（RWI-11 第二切片）。默认**未接线**（返回 null 表示不参与），
     * 由 Reader 在能提供真实章节文本时注入；QA 同样可注入 fake。
     *
     * occurrence 未接通（依赖 IRM-013 的词表匹配与落库），故本切片**不写** occurrenceId，
     * 也不产 OCCURRENCE 失败码。
     */
    private val positionResolver: WordPositionResolver? = null,
) {
    private val readingDao = database.readingDao()
    private val recorder = RoomEventRecorder(RoomEventLocalSource(database), LearningEventFactory(clock))
    private var bookId: BookId? = null
    private var sessionId: SessionId? = null
    var sessionError: String? = null
        private set

    suspend fun startSession(bookId: BookId) {
        if (sessionId != null) return
        val id = SessionId.random()
        val now = clock.now()
        try {
            readingDao.insertSession(
                ReadingSessionEntity(
                    sessionId = id.value,
                    bookId = bookId.value,
                    startedAt = now.epochMillis,
                    lastActiveAt = now.epochMillis,
                    state = ReadingSessionState.STARTED.name,
                    activeDurationMs = 0L,
                ),
            )
            this.bookId = bookId
            sessionId = id
        } catch (e: RuntimeException) {
            sessionError = e.message ?: e.javaClass.simpleName
        }
    }

    suspend fun recordLookup(tap: RawWordInteraction): RecordResult {
        val session = sessionId ?: return RecordResult.Rejected(sessionError ?: "阅读会话尚未建立")
        val book = bookId ?: return RecordResult.Rejected("书籍身份不可用")
        val hit = ReaderLookupFixture.find(tap.surface) != null
        // 解析**尝试**发生在这里；结果只影响失败阶段码。
        // 裁决：当前 payload 无 lemma 字段，即使解析成功也不得写 lexicalResolution = RESOLVED，
        // 否则等于凭"函数返回候选词"冒充"已验证的词法事实"。
        // 解析器抛异常（而不是返回 Failed）也必须保留 raw 点击：把异常转成受控 LEXICAL 失败，
        // 绝不让"解析故障"吞掉整条 lookup 事件，也不把异常消息写入 payload。
        // 失败阶段码非空 = 确已尝试且失败；null 只表示"没有记录失败"，不表示"未尝试"
        // （本切片 store 始终尝试，参见 ResolutionFailureStage 的 KDoc）。
        val failureStage = try {
            when (val resolution = lexicalResolver.resolve(tap)) {
                is LexicalResolution.Failed -> ResolutionFailureStage.LEXICAL
                is LexicalResolution.Resolved, LexicalResolution.Unresolved -> null
            }
        } catch (e: RuntimeException) {
            ResolutionFailureStage.LEXICAL
        }

        // locator / sentence 解析尝试（RWI-11 第二切片）。未注入解析器时不参与。
        // 失败阶段字段是单值：按**从词到句到位置**的实际执行顺序取**首个失败**，
        // 已先失败的阶段不再被后续阶段覆盖（词法失败时位置解析根本不该被当作有效输入）。
        val positionFailure = if (failureStage == null && positionResolver != null) {
            try {
                when (val position = positionResolver.resolve(tap)) {
                    is PositionResolution.Failed -> position.stage
                    is PositionResolution.Resolved, PositionResolution.Unresolved -> null
                }
            } catch (e: RuntimeException) {
                // 位置解析抛异常同样必须保留 raw 事件（与词法同一纪律）。
                ResolutionFailureStage.LOCATOR
            }
        } else {
            null
        }
        val effectiveFailure = failureStage ?: positionFailure
        val event = NewLearningEvent(
            type = LearningEventType.LOOKUP_OPENED,
            occurredAt = clock.now(),
            sessionId = session,
            bookId = book,
            dedupeKey = IrmDedupeKeys.rawLookup(session, UUID.randomUUID()),
            payload = LookupOpenedPayload(
                trigger = LookupTrigger.WORD_TAP,
                dictionaryVersion = ReaderLookupFixture.VERSION,
                dictionaryHit = hit,
                rawSurface = tap.surface,
                resourceHref = tap.resourceHref,
                blockPath = tap.blockPath,
                blockTextOffset = tap.blockTextOffset,
                contextBefore = tap.contextBefore,
                contextAfter = tap.contextAfter,
                lexicalResolution = ResolutionStatus.UNRESOLVED,
                occurrenceResolution = ResolutionStatus.UNRESOLVED,
                resolutionFailureStage = effectiveFailure,
            ),
            schemaVersion = IrmVersions.EVENT_SCHEMA_WITH_RESOLUTION_FAILURE,
        )
        return recorder.record(event)
    }
}
