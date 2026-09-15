package com.irm.irm.data.vocabulary

import com.irm.domain.model.Clock
import com.irm.domain.model.DeleteListResult
import com.irm.domain.model.IrmInstant
import com.irm.domain.model.LanguageCode
import com.irm.domain.model.LearningDataPolicy
import com.irm.domain.model.Lemma
import com.irm.domain.model.ListId
import com.irm.domain.model.PreviewId
import com.irm.domain.model.RejectedRow
import com.irm.domain.model.RevisionId
import com.irm.domain.model.VocabularyEntry
import com.irm.domain.model.VocabularyEntryType
import com.irm.domain.model.VocabularyImportSource
import com.irm.domain.model.VocabularyList
import com.irm.domain.model.VocabularyListRevision
import com.irm.domain.model.VocabularyListSourceType
import com.irm.domain.model.ImportPreview
import com.irm.domain.model.ImportSummary
import com.irm.domain.ports.VocabularyListRepository
import com.irm.irm.data.local.db.VocabularyEntryEntity
import com.irm.irm.data.local.db.VocabularyListEntity
import com.irm.irm.data.local.db.VocabularyListMemberEntity
import com.irm.irm.data.local.db.VocabularyListRevisionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * 词表导入与版本管理编排（IRM-012）。
 *
 * 五个职责对应 [VocabularyListRepository] 的四个契约方法 + 列表观察（UI 用扩展方法）：
 *
 * 1. **previewImport**：读字节 → 剥 BOM → 严格 UTF-8 解码（失败则整份拒绝）→ 嗅探/取定分隔符
 *    → 解析分类（列映射、lemma 校验、文件内重复合并）→ 缓存解析结果（带 source hash）→ 返回 [ImportPreview]。
 * 2. **commitImport**：幂等查重（同 source hash）→ 同一事务写 list + revision + members + active_revision_id；
 *    entry 先查后插（共享，不靠 ABORT 兜底）；失败不留半成品。
 * 3. **setEnabled**：切换 list.enabled。
 * 4. **delete**：删 list（级联 members/revisions，**不**删共享 entry）；DELETE_RELATED_LEARNING_DATA
 *    时只删"专属本词表"的 entry 的事件。
 *
 * 所有 Android 依赖都关在 [VocabularySourceOpener] / [VocabularyLocalSource] 两个端口后面，
 * 因此本类可在 JVM 上用假实现单测（见 `VocabularyListImporterTest`）。
 *
 * 关于"预览→提交"的状态保持：domain 的 [VocabularyImportSource] 只持不透明引用，
 * [VocabularyListRepository.commitImport] 又只收 `previewId`，所以已解析的预览必须缓存于内存，
 * 以 previewId 为键。预览是短暂的 UI 步骤；若缓存已失效（如进程被杀）提交会抛异常，由 ViewModel 捕获报告。
 */
class VocabularyListImporter(
    private val opener: VocabularySourceOpener,
    private val local: VocabularyLocalSource,
    private val clock: Clock,
) : VocabularyListRepository {

    // 仅支持英文单词（MVP）。文件不带语言列，统一归到 ENGLISH。
    private val language: LanguageCode = LanguageCode.ENGLISH
    private val entryType: VocabularyEntryType = VocabularyEntryType.SINGLE_WORD

    /** previewId → 已解析预览。提交时取出，避免重复解析与重复读文件。 */
    private val previewCache = LinkedHashMap<PreviewId, CachedPreview>()

    // ----------------------------------------------------------- previewImport

    override suspend fun previewImport(source: VocabularyImportSource): ImportPreview {
        val bytes = try {
            opener.open(source).use { it.readBytes() }
        } catch (t: Throwable) {
            return ImportPreview(
                previewId = PreviewId.random(),
                totalLines = 0,
                validCount = 0,
                duplicateCount = 0,
                rejected = listOf(RejectedRow(1, "", "无法读取词表文件：${t.readableMessage()}")),
                hasBom = false,
                encodingOk = false,
            )
        }

        val (stripped, hasBom) = stripBom(bytes)
        val text = try {
            decodeUtf8Strict(stripped)
        } catch (_: Exception) {
            // 只支持 UTF-8：解码失败**整份拒绝并给出可解释原因**，不静默跳过、也不逐行猜。
            // 非法 UTF-8 字节无法可靠还原成 lemma，逐行恢复只会悄悄污染匹配。
            return ImportPreview(
                previewId = PreviewId.random(),
                totalLines = 0,
                validCount = 0,
                duplicateCount = 0,
                rejected = listOf(
                    RejectedRow(
                        1,
                        "",
                        "编码错误：文件不是合法 UTF-8。请用 UTF-8（带或不带 BOM 均可）重新保存后导入。",
                    ),
                ),
                hasBom = hasBom,
                encodingOk = false,
            )
        }

        val delimiter = source.detectedDelimiter ?: sniffDelimiter(text)
        val parsed = classifyRows(text, delimiter, VocabularyImportConfig.MAX_ROWS)

        val previewId = PreviewId.random()
        previewCache[previewId] = CachedPreview(
            sourceHash = sha256(stripped),
            validRows = parsed.validRows,
            validCount = parsed.validRows.size,
            rejectedCount = parsed.rejected.size,
            oversize = parsed.oversize,
        )

        return ImportPreview(
            previewId = previewId,
            totalLines = parsed.validRows.size + parsed.duplicateCount + parsed.rejected.size,
            validCount = parsed.validRows.size,
            duplicateCount = parsed.duplicateCount,
            rejected = parsed.rejected,
            hasBom = hasBom,
            encodingOk = true,
        )
    }

    // ----------------------------------------------------------- commitImport

    override suspend fun commitImport(previewId: PreviewId, name: String): ImportSummary {
        val cached = previewCache[previewId]
            ?: throw IllegalStateException("预览已失效，请重新选择文件并预览（previewId=$previewId）")
        if (cached.oversize) {
            throw IllegalStateException("词表超过 ${VocabularyImportConfig.MAX_ROWS} 行上限，无法导入")
        }

        val listName = name.trim().ifBlank { "未命名词表" }
        val now = clock.now()

        // 目标 list 解析：同名再导入 = 追加 revision 到既有 list；否则新建 list。
        // 先按名字查既有 list，再用 (list_id, source_hash) 唯一索引判幂等。
        val targetList = local.findListByName(listName)

        // 幂等：同一 list 下已导入过该源内容 → 返回既有 revision，
        // 不产生新 revision、不重复插 members（对应 schema 的 (list_id, source_hash) 唯一索引）。
        if (targetList != null) {
            val existing = local.findRevisionBySourceHash(targetList.listId, cached.sourceHash)
            if (existing != null) {
                previewCache.remove(previewId)
                return ImportSummary(
                    listId = ListId(existing.listId),
                    revisionId = RevisionId(existing.revisionId),
                    revisionNumber = existing.revisionNumber,
                    validCount = existing.validCount,
                    rejectedCount = existing.rejectedCount,
                    idempotent = true,
                )
            }
        }

        val listId = targetList?.let { ListId(it.listId) } ?: ListId.random()
        val revisionId = RevisionId.random()

        val revisionNumber = local.transaction {
            // ① 新建 list（同名不存在时）；既有 list 复用，不覆盖历史。
            if (targetList == null) {
                local.insertList(
                    VocabularyListEntity(
                        listId = listId.value,
                        name = listName,
                        sourceType = VocabularyListSourceType.USER_IMPORT.name,
                        activeRevisionId = null,
                        enabled = true,
                        createdAt = now.epochMillis,
                        updatedAt = now.epochMillis,
                    ),
                )
            }

            // ② 本 list 的下一 revision 号（新 list 必为 1，再导入为 max+1）。
            val revNo = local.nextRevisionNumber(listId.value)
            local.insertRevision(
                VocabularyListRevisionEntity(
                    revisionId = revisionId.value,
                    listId = listId.value,
                    revisionNumber = revNo,
                    sourceHash = cached.sourceHash,
                    importedAt = now.epochMillis,
                    validCount = cached.validCount,
                    rejectedCount = cached.rejectedCount,
                ),
            )

            // ③ entry 先查后插（共享），再写成员；同事务保证原子。
            val members = cached.validRows.map { row ->
                val normalized = Lemma.of(row.lemma).value
                val entry = local.findEntry(language.value, normalized, entryType.name)
                    ?: run {
                        val created = VocabularyEntry.create(
                            lemma = Lemma(row.lemma),
                            language = language,
                            entryType = entryType,
                            defaultPos = row.pos,
                            createdAt = now,
                        )
                        val entity = VocabularyEntryEntity(
                            vocabularyEntryId = created.id.value,
                            lemma = created.lemma.value,
                            normalizedLemma = created.normalizedLemma.value,
                            language = created.language.value,
                            entryType = created.entryType.name,
                            defaultPos = created.defaultPos,
                            createdAt = created.createdAt.epochMillis,
                        )
                        local.insertEntry(entity)
                        entity
                    }
                VocabularyListMemberEntity(
                    revisionId = revisionId.value,
                    vocabularyEntryId = entry.vocabularyEntryId,
                    displayWord = row.lemma,
                    glossZh = row.glossZh,
                    pos = row.pos,
                    rank = row.rank,
                )
            }
            local.insertMembers(members)

            // ④ 把 active_revision_id 指向刚建的 revision。此时 list/revision/members 都已落库，
            //    即使这一步失败，前面也已提交——但它们同事务，整体回滚，不留半成品。
            local.setActiveRevision(listId.value, revisionId.value, now.epochMillis)
            revNo
        }

        previewCache.remove(previewId)
        return ImportSummary(
            listId = listId,
            revisionId = revisionId,
            revisionNumber = revisionNumber,
            validCount = cached.validCount,
            rejectedCount = cached.rejectedCount,
            idempotent = false,
        )
    }

    // ----------------------------------------------------------- setEnabled / delete

    override suspend fun setEnabled(listId: ListId, enabled: Boolean) {
        local.setEnabled(listId.value, enabled, clock.now().epochMillis)
    }

    override suspend fun delete(listId: ListId, learningDataPolicy: LearningDataPolicy): DeleteListResult {
        val deletedMembers = local.countMembersForList(listId.value)
        var deletedLearningEvents = 0

        if (learningDataPolicy == LearningDataPolicy.DELETE_RELATED_LEARNING_DATA) {
            val entryIds = local.memberEntryIdsForList(listId.value)
            if (entryIds.isNotEmpty()) {
                // 只删"专属本词表"的 entry 的事件：排除同时被其他词表引用的共享 entry，
                // 严守"删 list 不删共享 entry"红线（schema 上 entry 外键无 CASCADE）。
                val sharedWithOthers = local.memberEntryIdsExcludingList(listId.value).toSet()
                val deletable = entryIds.filter { it !in sharedWithOthers }
                if (deletable.isNotEmpty()) {
                    deletedLearningEvents = local.deleteEventsForEntries(deletable)
                }
            }
        }

        local.deleteList(listId.value)
        return DeleteListResult(
            listId = listId,
            deletedMembers = deletedMembers,
            deletedLearningEvents = deletedLearningEvents,
        )
    }

    // ----------------------------------------------------------- UI 辅助（非契约，扩展方法）

    fun observeLists(): Flow<List<VocabularyList>> = local.observeLists().map { it.map { e -> e.toDomain() } }

    suspend fun getList(listId: ListId): VocabularyList? = local.findList(listId.value)?.toDomain()

    suspend fun revisionsForList(listId: ListId): List<VocabularyListRevision> =
        local.revisionsForList(listId.value).map { it.toDomain() }

    // ----------------------------------------------------------- 内部

    private data class CachedPreview(
        val sourceHash: String,
        val validRows: List<ParsedRow>,
        val validCount: Int,
        val rejectedCount: Int,
        val oversize: Boolean,
    )

    private fun stripBom(bytes: ByteArray): Pair<ByteArray, Boolean> {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return bytes.copyOfRange(3, bytes.size) to true
        }
        return bytes to false
    }

    private fun decodeUtf8Strict(bytes: ByteArray): String {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return decoder.decode(ByteBuffer.wrap(bytes)).toString()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

private fun Throwable.readableMessage(): String =
    message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName

private fun VocabularyListEntity.toDomain(): VocabularyList = VocabularyList(
    id = ListId(listId),
    name = name,
    sourceType = VocabularyListSourceType.valueOf(sourceType),
    activeRevisionId = activeRevisionId?.let { RevisionId(it) },
    enabled = enabled,
    createdAt = IrmInstant(createdAt),
    updatedAt = IrmInstant(updatedAt),
)

private fun VocabularyListRevisionEntity.toDomain(): VocabularyListRevision = VocabularyListRevision(
    id = RevisionId(revisionId),
    listId = ListId(listId),
    revisionNumber = revisionNumber,
    sourceHash = sourceHash,
    importedAt = IrmInstant(importedAt),
    validCount = validCount,
    rejectedCount = rejectedCount,
)

/** 便于测试用假 opener 直接喂字节。 */
internal fun byteSourceOpener(bytes: ByteArray): VocabularySourceOpener =
    VocabularySourceOpener { ByteArrayInputStream(bytes) }
