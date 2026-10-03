package com.irm.domain.qa

import com.irm.domain.model.BookId
import com.irm.domain.model.IrmDedupeKeys
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LearningEventType
import com.irm.domain.model.LearningEventPayload
import com.irm.domain.model.LookupOpenedPayload
import com.irm.domain.model.LookupTrigger
import com.irm.domain.model.NewLearningEvent
import com.irm.domain.model.OccurrenceId
import com.irm.domain.model.ResolutionFailureStage
import com.irm.domain.model.ResolutionStatus
import com.irm.domain.model.SchemaVersion
import com.irm.domain.model.SessionId
import java.util.UUID
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RawLookupContractTest {
    private val json = Json { prettyPrint = false }

    private val session = SessionId.random()
    private val book = BookId.random()
    private val payload = LookupOpenedPayload(
        trigger = LookupTrigger.WORD_TAP,
        rawSurface = "saw",
        resourceHref = "OEBPS/chapter.xhtml",
        blockPath = "html[1]/body[1]/p[3]",
        blockTextOffset = 8,
        contextBefore = "The man ",
        contextAfter = " the saw.",
        lexicalResolution = ResolutionStatus.UNRESOLVED,
        occurrenceResolution = ResolutionStatus.UNRESOLVED,
    )

    private fun event(
        sessionId: SessionId? = session,
        bookId: BookId? = book,
        value: LookupOpenedPayload = payload,
        occurrenceId: OccurrenceId? = null,
        schemaVersion: SchemaVersion = SchemaVersion(2),
    ) = NewLearningEvent(
        type = LearningEventType.LOOKUP_OPENED,
        occurredAt = IrmInstant(1),
        sessionId = sessionId,
        bookId = bookId,
        occurrenceId = occurrenceId,
        dedupeKey = IrmDedupeKeys.rawLookup(session, UUID.fromString("00000000-0000-0000-0000-000000000001")),
        payload = value,
        schemaVersion = schemaVersion,
    )

    private fun rejects(block: () -> Unit) {
        try {
            block()
            throw AssertionError("缺失或矛盾的 raw lookup 事实被接受")
        } catch (_: IllegalArgumentException) {
            // contract rejected the event
        }
    }

    @Test fun rawLookupWithoutEntryOrOccurrenceIsValid() {
        val actual = event()
        assertNull(actual.vocabularyEntryId)
        assertNull(actual.occurrenceId)
        assertEquals("saw", (actual.payload as LookupOpenedPayload).rawSurface)
    }

    @Test fun rawLookupRequiresSessionBookSurfaceAndSourcePosition() {
        rejects { event(sessionId = null) }
        rejects { event(bookId = null) }
        rejects { event(value = payload.copy(rawSurface = "")) }
        rejects { event(value = payload.copy(resourceHref = null)) }
        rejects { event(value = payload.copy(blockPath = null)) }
        rejects { event(value = payload.copy(blockTextOffset = null)) }
        rejects { event(value = payload.copy(blockTextOffset = -1)) }
    }

    @Test fun unresolvedOccurrenceCannotCarryAnOccurrenceId() {
        rejects { event(occurrenceId = OccurrenceId("a".repeat(64))) }
    }

    /** 带解析失败阶段的 payload 必须使用 schema v3，不允许 v2 携带新字段。 */
    @Test fun failureStageRequiresSchemaV3() {
        val withStage = payload.copy(resolutionFailureStage = ResolutionFailureStage.LEXICAL)
        rejects {
            event(value = withStage, schemaVersion = SchemaVersion(2))
        }
        val ok = event(value = withStage, schemaVersion = SchemaVersion(3))
        assertEquals(
            ResolutionFailureStage.LEXICAL,
            (ok.payload as LookupOpenedPayload).resolutionFailureStage,
        )
    }

    /** 词法失败阶段不得与词法解析状态矛盾（失败 ≠ 已解析）。 */
    @Test fun lexicalFailureStageCannotCoexistWithResolvedLexical() {
        val contradictory = payload.copy(
            resolutionFailureStage = ResolutionFailureStage.LEXICAL,
            lexicalResolution = ResolutionStatus.RESOLVED,
        )
        rejects { event(value = contradictory, schemaVersion = SchemaVersion(3)) }
    }

    /**
     * 旧版 schema v2 payload（不含新失败字段）须可被当前反序列化路径解码。
     *
     * 用固定 v2 JSON（落库时的 `payload_json` 形态，无 `resolutionFailureStage` 键），
     * 经与 [LearningEventPayload] 相同的反序列化路径实际解码，证明向后兼容。
     */
    @Test fun oldSchemaV2PayloadStillDecodes() {
        val v2Json = """
            {"type":"com.irm.domain.model.LookupOpenedPayload",
             "trigger":"WORD_TAP","dictionaryVersion":"self-authored-fixture-v1",
             "dictionaryHit":false,"rawSurface":"saw",
             "resourceHref":"OEBPS/chapter.xhtml","blockPath":"html[1]/body[1]/p[3]",
             "blockTextOffset":8,"contextBefore":"The man ","contextAfter":" the saw.",
             "lexicalResolution":"UNRESOLVED","occurrenceResolution":"UNRESOLVED"}
        """.trimIndent()
        val decoded = json.decodeFromString(LearningEventPayload.serializer(), v2Json) as LookupOpenedPayload
        // 新字段不在旧 JSON 里，解码后必须为 null，且能不带默认 null 之外的值。
        assertNull(decoded.resolutionFailureStage)
        assertEquals("saw", decoded.rawSurface)
    }

    @Test fun retryUsesSameActionKeyButNewActionHasAnotherKey() {
        val first = UUID.fromString("00000000-0000-0000-0000-000000000001")
        val second = UUID.fromString("00000000-0000-0000-0000-000000000002")
        assertEquals(IrmDedupeKeys.rawLookup(session, first), IrmDedupeKeys.rawLookup(session, first))
        assertNotEquals(IrmDedupeKeys.rawLookup(session, first), IrmDedupeKeys.rawLookup(session, second))
        assertNotEquals(IrmDedupeKeys.rawLookup(session, first), IrmDedupeKeys.rawLookup(SessionId.random(), first))
    }
}
