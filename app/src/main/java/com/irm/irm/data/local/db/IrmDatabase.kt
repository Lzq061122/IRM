package com.irm.irm.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.withTransaction

/** Schema v1. Migrations are intentionally explicit: no destructive fallback is permitted. */
@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        ReadingPositionEntity::class,
        ReadingSessionEntity::class,
        VocabularyEntryEntity::class,
        VocabularyListEntity::class,
        VocabularyListRevisionEntity::class,
        VocabularyListMemberEntity::class,
        TextOccurrenceEntity::class,
        LearningEventEntity::class,
        UserWordStateEntity::class,
        DictionaryEntryEntity::class,
    ],
    version = IrmDatabase.VERSION,
    exportSchema = true,
)
abstract class IrmDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun readingDao(): ReadingDao
    abstract fun vocabularyDao(): VocabularyDao
    abstract fun occurrenceDao(): OccurrenceDao
    abstract fun eventDao(): EventDao
    abstract fun userWordStateDao(): UserWordStateDao
    abstract fun dictionaryDao(): DictionaryDao

    companion object {
        const val NAME = "irm.db"
        const val VERSION = 1
    }
}

/** 共享事务边界：list + revision + members + active_revision_id 必须同生共死。 */
suspend fun <T> IrmDatabase.inTransaction(block: suspend () -> T): T = withTransaction { block() }
