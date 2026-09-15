package com.irm.irm.data.vocabulary

import com.irm.irm.data.vocabulary.parser.CsvParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IRM-012 解析层 JVM 单测（纯 JVM，无 Android）。
 *
 * 覆盖规格点名的边界：引号内含逗号/换行、转义引号、空行、列数异常、缺 lemma、
 * CRLF、文件内重复合并、行号准确。每条断言都对应一个验收项，避免"看起来对"。
 */
class VocabularyCsvParserTest {

    // ---- 底层 CsvParser ----

    @Test
    fun quotedFieldMayContainComma() {
        val rows = CsvParser(',').parse("\"a,b\",c")
        assertEquals(1, rows.size)
        assertEquals(listOf("a,b", "c"), rows[0].fields)
    }

    @Test
    fun quotedFieldMayContainNewline_andLineNumberPointsToStart() {
        val rows = CsvParser(',').parse("\"line1\nline2\",x")
        assertEquals(1, rows.size)
        assertEquals("line1\nline2", rows[0].fields[0])
        assertEquals(1, rows[0].startLine) // 跨行记录的行号取起始行
    }

    @Test
    fun escapedQuoteIsDoubledQuote() {
        val rows = CsvParser(',').parse("\"he said \"\"hi\"\"\",x")
        assertEquals(listOf("he said \"hi\"", "x"), rows[0].fields)
    }

    @Test
    fun crlfAndLfBothTerminateRecords() {
        val rows = CsvParser(',').parse("a,1\r\nb,2\nc,3")
        assertEquals(listOf("a", "b", "c"), rows.map { it.fields[0] })
        assertEquals(listOf(1, 2, 3), rows.map { it.startLine })
    }

    @Test
    fun trailingNewlineDoesNotProduceEmptyRecord() {
        val rows = CsvParser(',').parse("a,1\n")
        assertEquals(1, rows.size)
    }

    @Test
    fun emptyFileYieldsNoRows() {
        assertEquals(0, CsvParser(',').parse("").size)
    }

    @Test
    fun tsvUsesTabDelimiter() {
        val rows = CsvParser('\t').parse("a\t苹果\tnoun")
        assertEquals(listOf("a", "苹果", "noun"), rows[0].fields)
    }

    // ---- 分类（classifyRows）----

    @Test
    fun validCsvWithHeader_countsCorrectly() {
        val text = "lemma,gloss_zh,pos,rank\napple,苹果,noun,1\nbanana,香蕉,noun,2"
        val r = classifyRows(text, ',', VocabularyImportConfig.MAX_ROWS)
        assertEquals(2, r.validRows.size)
        assertEquals(0, r.duplicateCount)
        assertEquals(0, r.rejected.size)
    }

    @Test
    fun missingLemmaIsRejectedWithLineNumber() {
        val text = "lemma,gloss_zh\napple,苹果\n,中文"
        val r = classifyRows(text, ',', VocabularyImportConfig.MAX_ROWS)
        assertEquals(1, r.validRows.size)
        assertEquals(1, r.rejected.size)
        assertEquals(3, r.rejected[0].lineNumber)
        assertTrue(r.rejected[0].reason.contains("缺 lemma"))
    }

    @Test
    fun blankLineInMiddleIsRejected() {
        val text = "lemma\napple\n\nbanana"
        val r = classifyRows(text, ',', VocabularyImportConfig.MAX_ROWS)
        // 有效 2 条（apple, banana），中间空行 1 条拒绝
        assertEquals(2, r.validRows.size)
        assertEquals(1, r.rejected.size)
        assertEquals(3, r.rejected[0].lineNumber)
        assertTrue(r.rejected[0].reason.contains("空行"))
    }

    @Test
    fun columnCountAnomalyIsRejected() {
        val text = "lemma,gloss_zh\napple,苹果,extra"
        val r = classifyRows(text, ',', VocabularyImportConfig.MAX_ROWS)
        assertEquals(0, r.validRows.size)
        assertEquals(1, r.rejected.size)
        assertTrue(r.rejected[0].reason.contains("列数异常"))
    }

    @Test
    fun intraFileDuplicateIsMerged() {
        val text = "lemma,gloss_zh\napple,苹果\napple,苹果二\nbanana,香蕉"
        val r = classifyRows(text, ',', VocabularyImportConfig.MAX_ROWS)
        assertEquals(2, r.validRows.size) // apple, banana
        assertEquals(1, r.duplicateCount) // 第二个 apple 被合并
        // 保留第一条的 gloss
        assertEquals("苹果", r.validRows.first { it.lemma == "apple" }.glossZh)
    }

    @Test
    fun lemmaWithWhitespaceIsRejected() {
        val text = "lemma\n\"two words\""
        val r = classifyRows(text, ',', VocabularyImportConfig.MAX_ROWS)
        assertEquals(0, r.validRows.size)
        assertEquals(1, r.rejected.size)
        assertTrue(r.rejected[0].reason.contains("空白"))
    }

    @Test
    fun invalidRankIsRejected() {
        val text = "lemma,rank\napple,notanumber"
        val r = classifyRows(text, ',', VocabularyImportConfig.MAX_ROWS)
        assertEquals(0, r.validRows.size)
        assertEquals(1, r.rejected.size)
        assertTrue(r.rejected[0].reason.contains("rank"))
    }

    @Test
    fun oversizeWholeFileIsRejected() {
        val text = (0 until 5).joinToString("\n") { "w$it" }
        val r = classifyRows(text, ',', maxRows = 3)
        assertTrue(r.oversize)
        assertEquals(0, r.validRows.size)
        assertTrue(r.rejected.any { it.reason.contains("上限") })
    }

    @Test
    fun positionalMappingWithoutHeader() {
        val text = "apple,苹果,noun,1\nbanana"
        val r = classifyRows(text, ',', VocabularyImportConfig.MAX_ROWS)
        assertEquals(2, r.validRows.size)
        assertEquals("苹果", r.validRows[0].glossZh)
        assertEquals("noun", r.validRows[0].pos)
        assertEquals(1, r.validRows[0].rank)
        assertEquals(null, r.validRows[1].glossZh) // 第二行只有 lemma
    }
}
