package com.irm.irm.data.vocabulary

import com.irm.domain.model.Lemma
import com.irm.domain.model.RejectedRow
import com.irm.irm.data.vocabulary.parser.CsvParser
import com.irm.irm.data.vocabulary.parser.RawRow

/**
 * 词表行的解析与分类（纯 JVM，无 Android 依赖）。
 *
 * 输入：解码后的纯文本 + 分隔符；输出：合法行（去重后）、行级拒绝、重复计数。
 * 列映射、lemma 校验、文件内重复合并都在这里完成，便于 JVM 单测独立证明，
 * 不依赖真机点一遍（见 `VocabularyCsvParserTest`）。
 */

/** 一条通过全部校验、将被写入成员的合法行。 */
data class ParsedRow(
    val lemma: String,
    val glossZh: String?,
    val pos: String?,
    val rank: Int?,
    val lineNumber: Int,
    val raw: String,
)

data class RowParseResult(
    val validRows: List<ParsedRow>,
    val duplicateCount: Int,
    val rejected: List<RejectedRow>,
    val oversize: Boolean,
)

/**
 * 列映射。
 *
 * - header 模式：按表头列名映射到 lemma/gloss_zh/pos/rank（支持少量别名），
 *   只要求有 lemma 列；可选列缺失不报错，多余列报"列数异常"。
 * - positional 模式（无表头）：固定 `lemma,gloss_zh,pos,rank`，最多 4 列。
 */
private data class ColumnMap(
    val lemmaIndex: Int,
    val glossIndex: Int?,
    val posIndex: Int?,
    val rankIndex: Int?,
    /** 非 null 表示 header 模式，其值为表头列数（用于"列数异常"判定）。 */
    val headerSize: Int?,
)

internal fun sniffDelimiter(text: String): Char {
    // 取首个非空行里 tab 与逗号的出现次数，谁多听谁的；都没有默认逗号。
    val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return ','
    val tabs = firstLine.count { it == '\t' }
    val commas = firstLine.count { it == ',' }
    return if (tabs >= commas) '\t' else ','
}

private fun detectColumns(headerFields: List<String>?): ColumnMap {
    if (headerFields == null) {
        return ColumnMap(lemmaIndex = 0, glossIndex = 1, posIndex = 2, rankIndex = 3, headerSize = null)
    }
    var lemma = -1
    var gloss = -1
    var pos = -1
    var rank = -1
    headerFields.forEachIndexed { idx, raw ->
        when (raw.trim().lowercase()) {
            "lemma", "word", "term" -> if (lemma < 0) lemma = idx
            "gloss_zh", "gloss", "translation", "中文" -> if (gloss < 0) gloss = idx
            "pos", "part_of_speech", "partofspeech" -> if (pos < 0) pos = idx
            "rank", "level", "order" -> if (rank < 0) rank = idx
        }
    }
    // 表头没显式写 lemma 时，退化用第 0 列当 lemma（兼容只有一列的裸文件）。
    val lemmaIdx = if (lemma >= 0) lemma else 0
    return ColumnMap(
        lemmaIndex = lemmaIdx,
        glossIndex = gloss.takeIf { it >= 0 },
        posIndex = pos.takeIf { it >= 0 },
        rankIndex = rank.takeIf { it >= 0 },
        headerSize = headerFields.size,
    )
}

private fun pickField(fields: List<String>, index: Int?): String? =
    if (index == null) null else fields.getOrNull(index)

/**
 * 解析并分类整份词表文本。
 *
 * @param text 已解码（UTF-8）的文本，BOM 已剥离。
 * @param delimiter 分隔符（来自 `VocabularyImportSource.detectedDelimiter` 或嗅探）。
 * @param maxRows 行上限；超过则整份拒绝（计入一条"超上限"拒绝行，[RowParseResult.oversize]=true）。
 */
internal fun classifyRows(text: String, delimiter: Char, maxRows: Int): RowParseResult {
    val rawRows = CsvParser(delimiter).parse(text)

    val header = rawRows.firstOrNull()
    val hasHeader = header?.fields?.firstOrNull()?.trim()?.equals("lemma", ignoreCase = true) == true
    val dataRows = if (hasHeader) rawRows.drop(1) else rawRows
    val columns = detectColumns(if (hasHeader) header!!.fields else null)

    // 大表上限：超过 maxRows 条数据行，整份拒绝（避免 OOM / 截断），不写入任何成员。
    if (dataRows.size > maxRows) {
        val firstLine = dataRows.firstOrNull()?.startLine ?: 1
        return RowParseResult(
            validRows = emptyList(),
            duplicateCount = 0,
            rejected = listOf(
                RejectedRow(
                    lineNumber = firstLine,
                    raw = "",
                    reason = "词表超过 $maxRows 行上限，已拒绝整份导入。请拆分后重试。",
                ),
            ),
            oversize = true,
        )
    }

    val validRows = mutableListOf<ParsedRow>()
    val rejected = mutableListOf<RejectedRow>()
    var duplicateCount = 0
    val seen = linkedSetOf<String>() // 规范化 lemma，保序并记录"首次出现"
    val joiner: (List<String>) -> String = { it.joinToString(delimiter.toString()) }

    for (row in dataRows) {
        val fields = row.fields

        // 空行：所有字段都为空/空白。
        if (fields.all { it.isBlank() }) {
            rejected.add(RejectedRow(row.startLine, "", "空行（无内容）"))
            continue
        }

        // 列数异常。
        if (columns.headerSize != null) {
            if (fields.size > columns.headerSize) {
                rejected.add(
                    RejectedRow(
                        row.startLine,
                        joiner(fields),
                        "列数异常：本行 ${fields.size} 列，表头 ${columns.headerSize} 列",
                    ),
                )
                continue
            }
        } else if (fields.size > 4) {
            rejected.add(
                RejectedRow(
                    row.startLine,
                    joiner(fields),
                    "列数异常：本行 ${fields.size} 列（最多 4 列：lemma,gloss_zh,pos,rank）",
                ),
            )
            continue
        }

        val lemma = (if (columns.headerSize != null) fields.getOrNull(columns.lemmaIndex) else fields.getOrNull(0))
            ?.trim() ?: ""

        if (lemma.isBlank()) {
            rejected.add(RejectedRow(row.startLine, joiner(fields), "缺 lemma（必填列）"))
            continue
        }
        if (lemma.any { it.isWhitespace() }) {
            rejected.add(RejectedRow(row.startLine, joiner(fields), "lemma 含空白字符（MVP 仅支持单词）"))
            continue
        }
        if (lemma.length > VocabularyImportConfig.MAX_LEMMA_LENGTH) {
            rejected.add(
                RejectedRow(
                    row.startLine,
                    joiner(fields),
                    "lemma 超长（${lemma.length} 字符，上限 ${VocabularyImportConfig.MAX_LEMMA_LENGTH}）",
                ),
            )
            continue
        }

        val gloss = pickField(fields, columns.glossIndex)?.takeIf { it.isNotBlank() }
        val pos = pickField(fields, columns.posIndex)?.takeIf { it.isNotBlank() }
        val rankRaw = pickField(fields, columns.rankIndex)?.takeIf { it.isNotBlank() }
        val rank = rankRaw?.toIntOrNull()
        if (rankRaw != null && rank == null) {
            rejected.add(RejectedRow(row.startLine, joiner(fields), "rank 不是合法整数：$rankRaw"))
            continue
        }

        // 文件内重复合并：规范化后相同的 lemma，保留第一条的数据（含其 gloss/pos/rank）。
        val normalized = Lemma.of(lemma).value
        if (!seen.add(normalized)) {
            duplicateCount++
            continue
        }

        validRows.add(
            ParsedRow(
                lemma = lemma,
                glossZh = gloss,
                pos = pos,
                rank = rank,
                lineNumber = row.startLine,
                raw = joiner(fields),
            ),
        )
    }

    return RowParseResult(validRows, duplicateCount, rejected, oversize = false)
}
