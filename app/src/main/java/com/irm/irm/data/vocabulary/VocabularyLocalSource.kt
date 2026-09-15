package com.irm.irm.data.vocabulary

import com.irm.irm.data.local.db.VocabularyEntryEntity
import com.irm.irm.data.local.db.VocabularyListEntity
import com.irm.irm.data.local.db.VocabularyListMemberEntity
import com.irm.irm.data.local.db.VocabularyListRevisionEntity
import kotlinx.coroutines.flow.Flow

/**
 * 词表本地数据源（IRM-012）。Room 实现见 [RoomVocabularyLocalSource]。
 *
 * 所有落库与删除都必须走 [transaction] 提供的边界：list + revision + members +
 * active_revision_id 更新必须同生共死，否则会出现"指向空 revision 的 active_revision_id"。
 */
interface VocabularyLocalSource {

    /** 同一连接上的事务边界；Fake 实现直接执行 block（JVM 单测不需要真事务）。 */
    suspend fun <T> transaction(block: suspend () -> T): T

    /** 共享 entry 查找：落库前先查，复用已有 entry，不靠 ABORT 兜底。 */
    suspend fun findEntry(language: String, normalizedLemma: String, entryType: String): VocabularyEntryEntity?

    suspend fun insertEntry(entry: VocabularyEntryEntity)

    /** 该 list 当前最大 revision_number + 1（新 list 返回 1）。 */
    suspend fun nextRevisionNumber(listId: String): Int

    /** 幂等键查询：同一 list 下已存在该 source hash 的 revision → 返回既有 revision。 */
    suspend fun findRevisionBySourceHash(listId: String, sourceHash: String): VocabularyListRevisionEntity?

    /** 按名字解析目标 list（同名再导入 = 追加 revision）。 */
    suspend fun findListByName(name: String): VocabularyListEntity?

    suspend fun insertList(list: VocabularyListEntity)
    suspend fun insertRevision(revision: VocabularyListRevisionEntity)
    suspend fun insertMembers(members: List<VocabularyListMemberEntity>)
    suspend fun setActiveRevision(listId: String, revisionId: String, updatedAt: Long)
    suspend fun setEnabled(listId: String, enabled: Boolean, updatedAt: Long)
    suspend fun deleteList(listId: String)

    /** 删除前如实上报该 list 的成员总数。 */
    suspend fun countMembersForList(listId: String): Int

    /** 该 list 去重后的成员 entry id。 */
    suspend fun memberEntryIdsForList(listId: String): List<String>

    /** 除本 list 外其他 list 引用的 entry id（共享 entry 不可被本 list 删除波及）。 */
    suspend fun memberEntryIdsExcludingList(listId: String): List<String>

    suspend fun countEventsForEntries(entryIds: List<String>): Int
    suspend fun deleteEventsForEntries(entryIds: List<String>): Int

    suspend fun findList(listId: String): VocabularyListEntity?
    suspend fun revisionsForList(listId: String): List<VocabularyListRevisionEntity>
    fun observeLists(): Flow<List<VocabularyListEntity>>
}
