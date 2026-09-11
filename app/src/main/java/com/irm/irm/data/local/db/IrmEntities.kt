package com.irm.irm.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * IRM-003 persistence records. IDs are deliberately plain TEXT here: mapping to the
 * domain value classes belongs to repository implementations, not Room converters.
 * All timestamp columns are UTC epoch milliseconds.
 */
@Entity(
    tableName = "books",
    indices = [Index(value = ["content_hash"], unique = true)],
)
data class BookEntity(
    @PrimaryKey @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "content_hash") val contentHash: String,
    val title: String,
    @ColumnInfo(name = "authors_json") val authorsJson: String,
    val language: String,
    @ColumnInfo(name = "source_file_name") val sourceFileName: String,
    @ColumnInfo(name = "local_uri") val localUri: String,
    @ColumnInfo(name = "cover_path") val coverPath: String? = null,
    @ColumnInfo(name = "layout_type") val layoutType: String,
    @ColumnInfo(name = "drm_status") val drmStatus: String,
    @ColumnInfo(name = "import_status") val importStatus: String,
    @ColumnInfo(name = "import_error_code") val importErrorCode: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "last_opened_at") val lastOpenedAt: Long? = null,
)

@Entity(
    tableName = "chapters",
    foreignKeys = [ForeignKey(
        entity = BookEntity::class,
        parentColumns = ["book_id"],
        childColumns = ["book_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [
        Index(value = ["book_id", "spine_index"]),
        Index(value = ["book_id", "resource_href"], unique = true),
    ],
)
data class ChapterEntity(
    @PrimaryKey @ColumnInfo(name = "chapter_id") val chapterId: String,
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "spine_index") val spineIndex: Int,
    @ColumnInfo(name = "resource_href") val resourceHref: String,
    val title: String? = null,
    @ColumnInfo(name = "media_type") val mediaType: String,
    val linear: Boolean,
    @ColumnInfo(name = "text_hash") val textHash: String? = null,
    @ColumnInfo(name = "processing_status") val processingStatus: String,
    @ColumnInfo(name = "processor_version") val processorVersion: String? = null,
    @ColumnInfo(name = "token_count") val tokenCount: Int? = null,
)

@Entity(
    tableName = "reading_positions",
    foreignKeys = [ForeignKey(
        entity = BookEntity::class,
        parentColumns = ["book_id"],
        childColumns = ["book_id"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class ReadingPositionEntity(
    @PrimaryKey @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "locator_json") val locatorJson: String,
    @ColumnInfo(name = "locator_hash") val locatorHash: String,
    @ColumnInfo(name = "resource_href") val resourceHref: String,
    val progression: Double? = null,
    @ColumnInfo(name = "total_progression") val totalProgression: Double? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "app_version") val appVersion: String,
)

@Entity(
    tableName = "reading_sessions",
    foreignKeys = [ForeignKey(
        entity = BookEntity::class,
        parentColumns = ["book_id"],
        childColumns = ["book_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["book_id"])],
)
data class ReadingSessionEntity(
    @PrimaryKey @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "last_active_at") val lastActiveAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long? = null,
    val state: String,
    @ColumnInfo(name = "active_duration_ms") val activeDurationMs: Long,
    @ColumnInfo(name = "start_locator_json") val startLocatorJson: String? = null,
    @ColumnInfo(name = "end_locator_json") val endLocatorJson: String? = null,
    @ColumnInfo(name = "end_reason") val endReason: String? = null,
)

@Entity(
    tableName = "vocabulary_entries",
    indices = [Index(value = ["language", "normalized_lemma", "entry_type"], unique = true)],
)
data class VocabularyEntryEntity(
    @PrimaryKey @ColumnInfo(name = "vocabulary_entry_id") val vocabularyEntryId: String,
    val lemma: String,
    @ColumnInfo(name = "normalized_lemma") val normalizedLemma: String,
    val language: String,
    @ColumnInfo(name = "entry_type") val entryType: String,
    @ColumnInfo(name = "default_pos") val defaultPos: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "vocabulary_lists")
data class VocabularyListEntity(
    @PrimaryKey @ColumnInfo(name = "list_id") val listId: String,
    val name: String,
    @ColumnInfo(name = "source_type") val sourceType: String,
    @ColumnInfo(name = "active_revision_id") val activeRevisionId: String? = null,
    val enabled: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "vocabulary_list_revisions",
    foreignKeys = [ForeignKey(
        entity = VocabularyListEntity::class,
        parentColumns = ["list_id"],
        childColumns = ["list_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [
        Index(value = ["list_id", "revision_number"], unique = true),
        Index(value = ["list_id", "source_hash"], unique = true),
    ],
)
data class VocabularyListRevisionEntity(
    @PrimaryKey @ColumnInfo(name = "revision_id") val revisionId: String,
    @ColumnInfo(name = "list_id") val listId: String,
    @ColumnInfo(name = "revision_number") val revisionNumber: Int,
    @ColumnInfo(name = "source_hash") val sourceHash: String,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
    @ColumnInfo(name = "valid_count") val validCount: Int,
    @ColumnInfo(name = "rejected_count") val rejectedCount: Int,
)

@Entity(
    tableName = "vocabulary_list_members",
    primaryKeys = ["revision_id", "vocabulary_entry_id"],
    foreignKeys = [
        ForeignKey(
            entity = VocabularyListRevisionEntity::class,
            parentColumns = ["revision_id"],
            childColumns = ["revision_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        // Entries are shared history. Deleting an entry must be explicit, never hidden by a cascade.
        ForeignKey(
            entity = VocabularyEntryEntity::class,
            parentColumns = ["vocabulary_entry_id"],
            childColumns = ["vocabulary_entry_id"],
        ),
    ],
    indices = [Index(value = ["vocabulary_entry_id"])],
)
data class VocabularyListMemberEntity(
    @ColumnInfo(name = "revision_id") val revisionId: String,
    @ColumnInfo(name = "vocabulary_entry_id") val vocabularyEntryId: String,
    @ColumnInfo(name = "display_word") val displayWord: String,
    @ColumnInfo(name = "gloss_zh") val glossZh: String? = null,
    val pos: String? = null,
    val rank: Int? = null,
    @ColumnInfo(name = "metadata_json") val metadataJson: String? = null,
)

@Entity(
    tableName = "text_occurrences",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["book_id"], childColumns = ["book_id"], onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["chapter_id"], childColumns = ["chapter_id"], onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = VocabularyEntryEntity::class,
            parentColumns = ["vocabulary_entry_id"], childColumns = ["vocabulary_entry_id"],
        ),
    ],
    indices = [
        Index(value = ["book_id"]),
        Index(value = ["chapter_id", "text_start"]),
        Index(value = ["vocabulary_entry_id", "book_id"]),
    ],
)
data class TextOccurrenceEntity(
    @PrimaryKey @ColumnInfo(name = "occurrence_id") val occurrenceId: String,
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "chapter_id") val chapterId: String,
    @ColumnInfo(name = "vocabulary_entry_id") val vocabularyEntryId: String? = null,
    val surface: String,
    val normalized: String,
    val lemma: String,
    @ColumnInfo(name = "sentence_text") val sentenceText: String,
    @ColumnInfo(name = "sentence_hash") val sentenceHash: String,
    @ColumnInfo(name = "resource_href") val resourceHref: String,
    @ColumnInfo(name = "text_start") val textStart: Int,
    @ColumnInfo(name = "text_end") val textEnd: Int,
    @ColumnInfo(name = "locator_json") val locatorJson: String,
    @ColumnInfo(name = "locator_hash") val locatorHash: String,
    @ColumnInfo(name = "processor_version") val processorVersion: String,
)

@Entity(
    tableName = "learning_events",
    foreignKeys = [
        ForeignKey(
            entity = ReadingSessionEntity::class,
            parentColumns = ["session_id"], childColumns = ["session_id"], onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["book_id"], childColumns = ["book_id"], onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["chapter_id"], childColumns = ["chapter_id"], onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = VocabularyEntryEntity::class,
            parentColumns = ["vocabulary_entry_id"], childColumns = ["vocabulary_entry_id"],
        ),
        ForeignKey(
            entity = TextOccurrenceEntity::class,
            parentColumns = ["occurrence_id"], childColumns = ["occurrence_id"], onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["dedupe_key"], unique = true),
        Index(value = ["vocabulary_entry_id", "occurred_at"]),
        Index(value = ["book_id", "occurred_at"]),
        Index(value = ["session_id", "occurred_at"]),
        Index(value = ["event_type", "occurred_at"]),
        Index(value = ["chapter_id"]),
        Index(value = ["occurrence_id"]),
    ],
)
data class LearningEventEntity(
    @PrimaryKey @ColumnInfo(name = "event_id") val eventId: String,
    @ColumnInfo(name = "event_type") val eventType: String,
    @ColumnInfo(name = "schema_version") val schemaVersion: Int,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "recorded_at") val recordedAt: Long,
    @ColumnInfo(name = "session_id") val sessionId: String? = null,
    @ColumnInfo(name = "book_id") val bookId: String? = null,
    @ColumnInfo(name = "chapter_id") val chapterId: String? = null,
    @ColumnInfo(name = "vocabulary_entry_id") val vocabularyEntryId: String? = null,
    @ColumnInfo(name = "occurrence_id") val occurrenceId: String? = null,
    @ColumnInfo(name = "dedupe_key") val dedupeKey: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "algorithm_version") val algorithmVersion: String? = null,
)

@Entity(
    tableName = "user_word_states",
    foreignKeys = [ForeignKey(
        entity = VocabularyEntryEntity::class,
        parentColumns = ["vocabulary_entry_id"], childColumns = ["vocabulary_entry_id"],
    )],
    indices = [Index(value = ["system_state", "updated_at"])],
)
data class UserWordStateEntity(
    @PrimaryKey @ColumnInfo(name = "vocabulary_entry_id") val vocabularyEntryId: String,
    val score: Double? = null,
    val confidence: Double,
    @ColumnInfo(name = "system_state") val systemState: String,
    @ColumnInfo(name = "manual_override") val manualOverride: String? = null,
    @ColumnInfo(name = "encounter_count") val encounterCount: Int,
    @ColumnInfo(name = "lookup_count") val lookupCount: Int,
    @ColumnInfo(name = "qualified_no_lookup_count") val qualifiedNoLookupCount: Int,
    @ColumnInfo(name = "first_encounter_at") val firstEncounterAt: Long? = null,
    @ColumnInfo(name = "last_encounter_at") val lastEncounterAt: Long? = null,
    @ColumnInfo(name = "last_lookup_at") val lastLookupAt: Long? = null,
    @ColumnInfo(name = "last_evidence_at") val lastEvidenceAt: Long? = null,
    @ColumnInfo(name = "algorithm_version") val algorithmVersion: String,
    @ColumnInfo(name = "projection_version") val projectionVersion: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "dictionary_entries",
    indices = [
        Index(value = ["normalized_lemma", "locale", "dictionary_version"], unique = true),
        Index(value = ["normalized_lemma", "locale"]),
    ],
)
data class DictionaryEntryEntity(
    @PrimaryKey @ColumnInfo(name = "dictionary_entry_id") val dictionaryEntryId: String,
    @ColumnInfo(name = "normalized_lemma") val normalizedLemma: String,
    val locale: String,
    val pos: String? = null,
    @ColumnInfo(name = "senses_json") val sensesJson: String,
    @ColumnInfo(name = "dictionary_version") val dictionaryVersion: String,
)
