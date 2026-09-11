package com.irm.domain.model

import kotlinx.serialization.Serializable

/** 一书一行，upsert；删书级联（规格 G2）。 */
@Serializable
data class ReadingPosition(
    val bookId: BookId,
    val locator: PublicationLocator,
    val locatorHash: LocatorHash,
    val resourceHref: ResourceHref,
    val progression: Double? = null,
    val totalProgression: Double? = null,
    val updatedAt: IrmInstant,
    val appVersion: String,
) {
    init {
        require(progression == null || progression in 0.0..1.0) { "progression 必须在 0..1" }
        require(totalProgression == null || totalProgression in 0.0..1.0) { "totalProgression 必须在 0..1" }
    }
}

/**
 * 阅读会话。
 *
 * [activeDurationMs] 由单调时钟累计，只算前台且有阅读活动的时间；
 * 后台时间不累计（规格 F1/N）。
 */
@Serializable
data class ReadingSession(
    val id: SessionId,
    val bookId: BookId,
    val startedAt: IrmInstant,
    val lastActiveAt: IrmInstant,
    val endedAt: IrmInstant? = null,
    val state: ReadingSessionState,
    val activeDurationMs: Long = 0L,
    val startLocator: PublicationLocator? = null,
    val endLocator: PublicationLocator? = null,
    val endReason: String? = null,
) {
    init {
        require(activeDurationMs >= 0L) { "activeDurationMs 不能为负" }
        require(endedAt == null || endedAt.epochMillis >= startedAt.epochMillis) {
            "endedAt 不能早于 startedAt"
        }
    }

    val isOpen: Boolean
        get() = endedAt == null && state != ReadingSessionState.ENDED

    companion object {
        fun start(
            id: SessionId,
            bookId: BookId,
            startedAt: IrmInstant,
            locator: PublicationLocator? = null,
        ): ReadingSession = ReadingSession(
            id = id,
            bookId = bookId,
            startedAt = startedAt,
            lastActiveAt = startedAt,
            state = ReadingSessionState.STARTED,
            startLocator = locator,
        )
    }
}
