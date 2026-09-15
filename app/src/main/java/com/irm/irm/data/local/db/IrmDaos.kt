package com.irm.irm.data.local.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * 书架列表的一行投影（IRM-006）。
 *
 * 刻意不带 `local_uri` 与正文：书架只需要能画出一格卡片的数据，
 * 把整本书读进内存是 IRM-025 性能验收会点名的问题。
 */
data class BookSummaryRow(
    val bookId: String,
    val title: String,
    val authorsJson: String,
    val coverPath: String?,
    val importStatus: String,
    val lastOpenedAt: Long?,
    val totalProgression: Double?,
)

@Dao
interface BookDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(book: BookEntity)

    @Query("DELETE FROM books WHERE book_id = :bookId")
    suspend fun deleteById(bookId: String): Int

    @Query("SELECT * FROM books WHERE book_id = :bookId")
    suspend fun findById(bookId: String): BookEntity?

    /**
     * 去重查询（IRM-006）：content_hash 上有唯一索引，最多命中一行。
     *
     * 只用活跃行：被删除的书不参与去重，否则"删掉再导入"会被误判成重复。
     */
    @Query("SELECT * FROM books WHERE content_hash = :contentHash")
    suspend fun findByContentHash(contentHash: String): BookEntity?

    @Query("UPDATE books SET last_opened_at = :at WHERE book_id = :bookId")
    suspend fun markLastOpened(bookId: String, at: Long)

    /** 供导入矩阵断言"没有多出第二行/没有留下半本书"。 */
    @Query("SELECT COUNT(*) FROM books")
    suspend fun countAll(): Int

    /**
     * 按来源文件名查书（IRM-006 导入矩阵用）：断言"某个损坏样本被拒绝后没有留下行"。
     *
     * 为什么不用 [countAll]：矩阵是**逐个**样本跑的，一旦某个样本被接受而产生一行，
     * 后续每个被拒绝的样本都会撞上这个残留计数，报出假的"被拒绝了却仍在库里留了行"
     * （2026-09-15 设备实测踩到过）。按来源名精确查才能定位到具体样本。
     */
    @Query("SELECT * FROM books WHERE source_file_name = :sourceFileName")
    suspend fun findBySourceFileName(sourceFileName: String): BookEntity?

    /**
     * 书架流。排序键用 `COALESCE(last_opened_at, created_at)`，
     * 让"刚导入还没打开的书"排在最新位置，而不是永远沉底。
     */
    @Query(
        """
        SELECT
            b.book_id            AS bookId,
            b.title              AS title,
            b.authors_json       AS authorsJson,
            b.cover_path         AS coverPath,
            b.import_status      AS importStatus,
            b.last_opened_at     AS lastOpenedAt,
            p.total_progression  AS totalProgression
        FROM books b
        LEFT JOIN reading_positions p ON p.book_id = b.book_id
        ORDER BY COALESCE(b.last_opened_at, b.created_at) DESC
        """,
    )
    fun observeSummaries(): Flow<List<BookSummaryRow>>
}

@Dao
interface ChapterDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(chapter: ChapterEntity)

    @Query("SELECT COUNT(*) FROM chapters WHERE book_id = :bookId")
    suspend fun countForBook(bookId: String): Int
}

@Dao
interface ReadingDao {
    @Upsert suspend fun upsertPosition(position: ReadingPositionEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertSession(session: ReadingSessionEntity)
    @Query("SELECT COUNT(*) FROM reading_sessions WHERE book_id = :bookId") suspend fun sessionCountForBook(bookId: String): Int
}

@Dao
interface VocabularyDao {
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertEntry(entry: VocabularyEntryEntity)
    @Query("SELECT COUNT(*) FROM vocabulary_entries WHERE vocabulary_entry_id = :entryId") suspend fun entryCount(entryId: String): Int
    /** 测试/诊断用：统计全部共享 entry（不依赖具体 id）。 */
    @Query("SELECT COUNT(*) FROM vocabulary_entries") suspend fun countAllEntries(): Int

    /**
     * 共享 entry 查找（IRM-012）：落库前先查，复用已有 entry，绝不靠 ABORT 兜底。
     * 唯一索引是 (language, normalized_lemma, entry_type)。
     */
    @Query(
        """
        SELECT * FROM vocabulary_entries
        WHERE language = :language AND normalized_lemma = :normalizedLemma AND entry_type = :entryType
        LIMIT 1
        """,
    )
    suspend fun findEntry(language: String, normalizedLemma: String, entryType: String): VocabularyEntryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertList(list: VocabularyListEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertRevision(revision: VocabularyListRevisionEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertMember(member: VocabularyListMemberEntity)

    /** 批量插入成员（同一 revision 的成员一次性写入，配合事务保证原子）。 */
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertMembers(members: List<VocabularyListMemberEntity>)

    /**
     * revision_number 取该 list 当前 max+1（IRM-012：导入=新建 revision，不覆盖历史）。
     * 新 list 必然返回 1。
     */
    @Query("SELECT COALESCE(MAX(revision_number), 0) + 1 FROM vocabulary_list_revisions WHERE list_id = :listId")
    suspend fun nextRevisionNumber(listId: String): Int

    /**
     * 幂等键查询（IRM-012）：同一 list 下已存在该 source hash 的 revision → 返回既有 revision。
     * 对应 schema 的 (list_id, source_hash) 唯一索引，幂等按"list + 源内容"判定。
     */
    @Query("SELECT * FROM vocabulary_list_revisions WHERE list_id = :listId AND source_hash = :sourceHash LIMIT 1")
    suspend fun findRevisionBySourceHash(listId: String, sourceHash: String): VocabularyListRevisionEntity?

    /** 按名字解析目标 list（同名再导入 = 追加 revision，而非新建 list）。 */
    @Query("SELECT * FROM vocabulary_lists WHERE name = :name LIMIT 1")
    suspend fun findListByName(name: String): VocabularyListEntity?

    /** 把 list 的 active_revision_id 指向刚建的 revision（与 list/revision/members 同事务）。 */
    @Query("UPDATE vocabulary_lists SET active_revision_id = :revisionId, updated_at = :updatedAt WHERE list_id = :listId")
    suspend fun setActiveRevision(listId: String, revisionId: String, updatedAt: Long)

    @Query("UPDATE vocabulary_lists SET enabled = :enabled, updated_at = :updatedAt WHERE list_id = :listId")
    suspend fun setEnabled(listId: String, enabled: Boolean, updatedAt: Long)

    @Query("DELETE FROM vocabulary_lists WHERE list_id = :listId") suspend fun deleteList(listId: String): Int
    @Query("SELECT COUNT(*) FROM vocabulary_list_members WHERE revision_id = :revisionId") suspend fun memberCount(revisionId: String): Int

    /** 该 list 全部 revision 下的成员总数（删除前如实上报 deletedMembers）。 */
    @Query(
        """
        SELECT COUNT(*) FROM vocabulary_list_members m
        JOIN vocabulary_list_revisions r ON r.revision_id = m.revision_id
        WHERE r.list_id = :listId
        """,
    )
    suspend fun countMembersForList(listId: String): Int

    /** 该 list 去重后的成员 entry id（用于判定"相关学习事件"的范围）。 */
    @Query(
        """
        SELECT DISTINCT m.vocabulary_entry_id FROM vocabulary_list_members m
        JOIN vocabulary_list_revisions r ON r.revision_id = m.revision_id
        WHERE r.list_id = :listId
        """,
    )
    suspend fun memberEntryIdsForList(listId: String): List<String>

    /** 除本 list 外、其他 list 引用的 entry id（共享 entry 不能被本 list 删除波及）。 */
    @Query(
        """
        SELECT DISTINCT m.vocabulary_entry_id FROM vocabulary_list_members m
        JOIN vocabulary_list_revisions r ON r.revision_id = m.revision_id
        WHERE r.list_id != :listId
        """,
    )
    suspend fun memberEntryIdsExcludingList(listId: String): List<String>

    /** DELETE_RELATED_LEARNING_DATA 时，只数/删"专属本词表"的 entry 的事件。 */
    @Query("SELECT COUNT(*) FROM learning_events WHERE vocabulary_entry_id IN (:entryIds)")
    suspend fun countEventsForEntries(entryIds: List<String>): Int

    @Query("DELETE FROM learning_events WHERE vocabulary_entry_id IN (:entryIds)")
    suspend fun deleteEventsForEntries(entryIds: List<String>): Int

    @Query("SELECT * FROM vocabulary_lists ORDER BY created_at DESC")
    fun observeLists(): Flow<List<VocabularyListEntity>>

    @Query("SELECT * FROM vocabulary_lists WHERE list_id = :listId")
    suspend fun findList(listId: String): VocabularyListEntity?

    @Query("SELECT * FROM vocabulary_list_revisions WHERE list_id = :listId ORDER BY revision_number DESC")
    suspend fun revisionsForList(listId: String): List<VocabularyListRevisionEntity>
}

@Dao
interface OccurrenceDao {
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(occurrence: TextOccurrenceEntity)
    @Delete suspend fun delete(occurrence: TextOccurrenceEntity)
    @Query("SELECT COUNT(*) FROM text_occurrences WHERE chapter_id = :chapterId") suspend fun countForChapter(chapterId: String): Int
}

@Dao
interface EventDao {
    /** ABORT makes dedupe violations observable; IRM-015 translates them to typed Duplicate. */
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(event: LearningEventEntity)
    @Query("SELECT * FROM learning_events WHERE dedupe_key = :dedupeKey") suspend fun findByDedupeKey(dedupeKey: String): LearningEventEntity?

    /**
     * 按词读取最近事件（IRM-015 开发诊断查询）：occurred_at 倒序、限条数。
     * vocabulary_entry_id 列上有 (vocabulary_entry_id, occurred_at) 索引。
     */
    @Query(
        """
        SELECT * FROM learning_events
        WHERE vocabulary_entry_id = :vocabularyEntryId
        ORDER BY occurred_at DESC
        LIMIT :limit
        """,
    )
    suspend fun recentEventsForWord(vocabularyEntryId: String, limit: Int): List<LearningEventEntity>

    /**
     * 把事件与某本书解绑（IRM-006 的"删书但保留历史"）。
     *
     * `learning_events.book_id` 的外键是 ON DELETE CASCADE，所以想留住事件，
     * 唯一办法是先让这三个外键列变 NULL——NULL 不参与外键约束，删书就不会级联。
     * 返回受影响行数。
     */
    @Query(
        """
        UPDATE learning_events
        SET book_id = NULL, chapter_id = NULL, session_id = NULL
        WHERE book_id = :bookId
        """,
    )
    suspend fun detachFromBook(bookId: String): Int
    @Query("SELECT COUNT(*) FROM learning_events WHERE book_id = :bookId") suspend fun countForBook(bookId: String): Int
    @Query("SELECT occurrence_id FROM learning_events WHERE event_id = :eventId") suspend fun occurrenceIdFor(eventId: String): String?
}

@Dao
interface UserWordStateDao {
    @Upsert suspend fun upsert(state: UserWordStateEntity)
    @Query("SELECT COUNT(*) FROM user_word_states WHERE vocabulary_entry_id = :entryId") suspend fun countForEntry(entryId: String): Int
}

@Dao
interface DictionaryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(entry: DictionaryEntryEntity)
    @Query("SELECT * FROM dictionary_entries WHERE normalized_lemma = :lemma AND locale = :locale ORDER BY dictionary_version DESC")
    suspend fun findByLemmaAndLocale(lemma: String, locale: String): List<DictionaryEntryEntity>
}
