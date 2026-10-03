package com.irm.domain.model

import java.security.MessageDigest
import java.util.UUID

private const val UNIT_SEPARATOR = "␟"

private fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { byte -> "%02x".format(byte) }
}

private fun join(vararg parts: String?): String =
    parts.joinToString(UNIT_SEPARATOR) { part -> part.orEmpty() }

/**
 * 确定性哈希与 ID 派生（规格 E2）。
 *
 * 关键约束：**locator hash 不得包含 progression**。
 * 字号、行距、设备、主题都会改变分页，progression 变化会让同一个词在
 * 重新排版后变成"新位置"，从而重复计分。稳定部分只有 href + text context。
 */
object IrmHashes {

    fun locatorHash(locator: PublicationLocator): LocatorHash =
        LocatorHash(
            sha256Hex(
                join(
                    locator.href.value,
                    locator.text.before,
                    locator.text.highlight,
                    locator.text.after,
                ),
            ),
        )

    fun sentenceHash(sentence: SentenceText): SentenceHash = SentenceHash(sha256Hex(sentence.value))
}

object IrmIds {

    fun tokenId(
        contentHash: ContentHash,
        resourceHref: ResourceHref,
        textStart: TextOffset,
        surface: Surface,
    ): TokenId = TokenId(sha256Hex(join("token", contentHash.value, resourceHref.value, textStart.value.toString(), surface.value)))

    fun occurrenceId(
        contentHash: ContentHash,
        resourceHref: ResourceHref,
        textStart: TextOffset,
        lemma: Lemma,
    ): OccurrenceId = OccurrenceId(
        sha256Hex(join("occurrence", contentHash.value, resourceHref.value, textStart.value.toString(), lemma.value)),
    )
}

/**
 * 幂等键集中定义。
 *
 * 原则：键要"窄到能区分真实事件，宽到能挡住重试"，
 * 但不能宽到吞掉合法的新证据（规格 IRM-015 风险）。
 */
object IrmDedupeKeys {

    /** 同 session 内同一 occurrence 只计一次 encounter。 */
    fun encounter(
        sessionId: SessionId,
        occurrenceId: OccurrenceId,
    ): DedupeKey = DedupeKey(sha256Hex(join("encounter", sessionId.value, occurrenceId.value)))

    /** 一次面板打开只记一次 lookup；重新打开同一词算新的 lookup（由调用方防抖）。 */
    fun lookup(
        sessionId: SessionId,
        occurrenceId: OccurrenceId,
        openedAt: IrmInstant,
    ): DedupeKey = DedupeKey(sha256Hex(join("lookup", sessionId.value, occurrenceId.value, openedAt.epochMillis.toString())))

    /** 点击动作 ID 在面板打开时生成；同一次写入重试复用它，关闭后再次打开生成新 ID。 */
    fun rawLookup(sessionId: SessionId, interactionId: UUID): DedupeKey =
        DedupeKey(sha256Hex(join("raw-lookup", sessionId.value, interactionId.toString())))

    /** Discovery 是每个词全局只展示一次（规格 E3）。 */
    fun discovery(vocabularyEntryId: VocabularyEntryId): DedupeKey =
        DedupeKey(sha256Hex(join("discovery", vocabularyEntryId.value)))

    fun override(
        vocabularyEntryId: VocabularyEntryId,
        occurredAt: IrmInstant,
    ): DedupeKey = DedupeKey(
        sha256Hex(join("override", vocabularyEntryId.value, occurredAt.epochMillis.toString())),
    )
}
