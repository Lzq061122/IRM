package com.irm.irm.data.local.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
interface BookDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(book: BookEntity)

    @Query("DELETE FROM books WHERE book_id = :bookId")
    suspend fun deleteById(bookId: String): Int

    @Query("SELECT * FROM books WHERE book_id = :bookId")
    suspend fun findById(bookId: String): BookEntity?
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
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertList(list: VocabularyListEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertRevision(revision: VocabularyListRevisionEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertMember(member: VocabularyListMemberEntity)
    @Query("DELETE FROM vocabulary_lists WHERE list_id = :listId") suspend fun deleteList(listId: String): Int
    @Query("SELECT COUNT(*) FROM vocabulary_list_members WHERE revision_id = :revisionId") suspend fun memberCount(revisionId: String): Int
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
