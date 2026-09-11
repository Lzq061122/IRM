package com.irm.domain.model

import kotlinx.serialization.Serializable

/** 词项。MVP 唯一键为 (language, normalizedLemma, entryType)。 */
@Serializable
data class VocabularyEntry(
    val id: VocabularyEntryId,
    val lemma: Lemma,
    val normalizedLemma: Lemma,
    val language: LanguageCode,
    val entryType: VocabularyEntryType = VocabularyEntryType.SINGLE_WORD,
    val defaultPos: String? = null,
    val createdAt: IrmInstant,
) {
    companion object {
        fun create(
            lemma: Lemma,
            language: LanguageCode = LanguageCode.ENGLISH,
            entryType: VocabularyEntryType = VocabularyEntryType.SINGLE_WORD,
            defaultPos: String? = null,
            createdAt: IrmInstant,
        ): VocabularyEntry {
            // 构造即规范化：normalizedLemma 必须可用于稳定比较。
            val normalized = Lemma.of(lemma.value)
            return VocabularyEntry(
                id = VocabularyEntryId.random(),
                lemma = lemma,
                normalizedLemma = normalized,
                language = language,
                entryType = entryType,
                defaultPos = defaultPos,
                createdAt = createdAt,
            )
        }
    }
}

@Serializable
data class VocabularyList(
    val id: ListId,
    val name: String,
    val sourceType: VocabularyListSourceType,
    val activeRevisionId: RevisionId? = null,
    val enabled: Boolean = true,
    val createdAt: IrmInstant,
    val updatedAt: IrmInstant,
) {
    init { require(name.isNotBlank()) { "词表名不能为空" } }
}

/**
 * 词表 revision。
 *
 * 修改词表不原地覆盖：新建 revision，重新匹配受影响章节，历史事件不改写（规格 E5）。
 */
@Serializable
data class VocabularyListRevision(
    val id: RevisionId,
    val listId: ListId,
    val revisionNumber: Int,
    val sourceHash: String,
    val importedAt: IrmInstant,
    val validCount: Int,
    val rejectedCount: Int,
) {
    init {
        require(revisionNumber >= 1) { "revisionNumber 从 1 开始" }
        require(validCount >= 0 && rejectedCount >= 0) { "计数不能为负" }
    }
}

@Serializable
data class VocabularyListMember(
    val revisionId: RevisionId,
    val vocabularyEntryId: VocabularyEntryId,
    val displayWord: String,
    val glossZh: String? = null,
    val pos: String? = null,
    val rank: Int? = null,
)

/**
 * 匹配用的只读快照：当前启用词表的所有 revision + lemma 索引。
 *
 * 同一 lemma 可属于多个词表，occurrence 只存一份；
 * 统计范围由成员关系查询决定（规格 IRM-013）。
 */
// 注意：VocabularySnapshot 是运行时内存结构，不需要序列化，故不加 @Serializable。
data class VocabularySnapshot(
    val revisionIds: Set<RevisionId>,
    /** active revision set 的哈希，作为 chapter cache key 的一部分（规格 O2）。 */
    val revisionSetHash: String,
    val entriesByLemma: Map<Lemma, VocabularyEntryId>,
) {
    val lemmas: Set<Lemma> get() = entriesByLemma.keys

    val isEmpty: Boolean get() = entriesByLemma.isEmpty()

    fun entryIdFor(lemma: Lemma): VocabularyEntryId? = entriesByLemma[lemma]
}
