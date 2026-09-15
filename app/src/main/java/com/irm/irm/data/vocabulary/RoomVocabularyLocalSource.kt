package com.irm.irm.data.vocabulary

import com.irm.irm.data.local.db.IrmDatabase
import com.irm.irm.data.local.db.VocabularyEntryEntity
import com.irm.irm.data.local.db.VocabularyListEntity
import com.irm.irm.data.local.db.VocabularyListMemberEntity
import com.irm.irm.data.local.db.VocabularyListRevisionEntity
import kotlinx.coroutines.flow.Flow
import androidx.room.withTransaction

/**
 * [VocabularyLocalSource] 的 Room 实现（IRM-012）。
 *
 * 落库、删除、以及"list + revision + members + active_revision_id"的更新全部走
 * `IrmDatabase.inTransaction`，保证要么全成、要么全回滚——不会留下指向空 revision 的
 * `active_revision_id`，也不会留下半份词表。
 */
class RoomVocabularyLocalSource(private val database: IrmDatabase) : VocabularyLocalSource {

    private val dao get() = database.vocabularyDao()

    override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }

    override suspend fun findEntry(language: String, normalizedLemma: String, entryType: String): VocabularyEntryEntity? =
        dao.findEntry(language, normalizedLemma, entryType)

    override suspend fun insertEntry(entry: VocabularyEntryEntity) = dao.insertEntry(entry)
    override suspend fun nextRevisionNumber(listId: String): Int = dao.nextRevisionNumber(listId)
    override suspend fun findRevisionBySourceHash(listId: String, sourceHash: String): VocabularyListRevisionEntity? =
        dao.findRevisionBySourceHash(listId, sourceHash)

    override suspend fun findListByName(name: String): VocabularyListEntity? = dao.findListByName(name)

    override suspend fun insertList(list: VocabularyListEntity) = dao.insertList(list)
    override suspend fun insertRevision(revision: VocabularyListRevisionEntity) = dao.insertRevision(revision)
    override suspend fun insertMembers(members: List<VocabularyListMemberEntity>) = dao.insertMembers(members)
    override suspend fun setActiveRevision(listId: String, revisionId: String, updatedAt: Long) =
        dao.setActiveRevision(listId, revisionId, updatedAt)

    override suspend fun setEnabled(listId: String, enabled: Boolean, updatedAt: Long) =
        dao.setEnabled(listId, enabled, updatedAt)

    override suspend fun deleteList(listId: String) {
        dao.deleteList(listId)
    }
    override suspend fun countMembersForList(listId: String): Int = dao.countMembersForList(listId)
    override suspend fun memberEntryIdsForList(listId: String): List<String> = dao.memberEntryIdsForList(listId)
    override suspend fun memberEntryIdsExcludingList(listId: String): List<String> = dao.memberEntryIdsExcludingList(listId)
    override suspend fun countEventsForEntries(entryIds: List<String>): Int = dao.countEventsForEntries(entryIds)
    override suspend fun deleteEventsForEntries(entryIds: List<String>): Int = dao.deleteEventsForEntries(entryIds)
    override suspend fun findList(listId: String): VocabularyListEntity? = dao.findList(listId)
    override suspend fun revisionsForList(listId: String): List<VocabularyListRevisionEntity> = dao.revisionsForList(listId)
    override fun observeLists(): Flow<List<VocabularyListEntity>> = dao.observeLists()
}
