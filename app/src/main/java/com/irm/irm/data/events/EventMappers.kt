package com.irm.irm.data.events

import com.irm.domain.model.AlgorithmVersion
import com.irm.domain.model.BookId
import com.irm.domain.model.ChapterId
import com.irm.domain.model.DedupeKey
import com.irm.domain.model.EventId
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LearningEvent
import com.irm.domain.model.LearningEventPayload
import com.irm.domain.model.LearningEventType
import com.irm.domain.model.SchemaVersion
import com.irm.domain.model.SessionId
import com.irm.domain.model.VocabularyEntryId
import com.irm.domain.model.OccurrenceId
import com.irm.irm.data.local.db.LearningEventEntity
import kotlinx.serialization.json.Json

/**
 * Room 行 ↔ domain 事件映射（ADR-0002：Room 实体不穿越 domain 边界）。
 *
 * `payload` 是 polymorphic sealed 类（事件特有、低查询频率字段，见规格 L 与 Events.kt），
 * 序列化成单列 JSON 存进 `payload_json`；解码时回到 [LearningEventPayload] 子类型。
 * 编码与解码必须使用同一个 [json] 配置——列内 JSON 不对外暴露，默认 `type` 判别器即可。
 */
private val json: Json = Json {}

internal fun LearningEvent.toEntity(): LearningEventEntity = LearningEventEntity(
    eventId = id.value,
    eventType = type.name,
    schemaVersion = schemaVersion.value,
    occurredAt = occurredAt.epochMillis,
    recordedAt = recordedAt.epochMillis,
    sessionId = sessionId?.value,
    bookId = bookId?.value,
    chapterId = chapterId?.value,
    vocabularyEntryId = vocabularyEntryId?.value,
    occurrenceId = occurrenceId?.value,
    dedupeKey = dedupeKey.value,
    payloadJson = json.encodeToString(LearningEventPayload.serializer(), payload),
    algorithmVersion = algorithmVersion?.value,
)

internal fun LearningEventEntity.toDomain(): LearningEvent = LearningEvent(
    id = EventId(eventId),
    type = LearningEventType.valueOf(eventType),
    schemaVersion = SchemaVersion(schemaVersion),
    occurredAt = IrmInstant(occurredAt),
    recordedAt = IrmInstant(recordedAt),
    sessionId = sessionId?.let { SessionId(it) },
    bookId = bookId?.let { BookId(it) },
    chapterId = chapterId?.let { ChapterId(it) },
    vocabularyEntryId = vocabularyEntryId?.let { VocabularyEntryId(it) },
    occurrenceId = occurrenceId?.let { OccurrenceId(it) },
    dedupeKey = DedupeKey(dedupeKey),
    payload = json.decodeFromString(LearningEventPayload.serializer(), payloadJson),
    algorithmVersion = algorithmVersion?.let { AlgorithmVersion(it) },
)
