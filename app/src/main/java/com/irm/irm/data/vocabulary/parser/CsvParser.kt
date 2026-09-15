package com.irm.irm.data.vocabulary.parser

/**
 * RFC 4180 风格的分隔符解析器，支持任意分隔符（CSV 用 `,`，TSV 用 `\t`）。
 *
 * 纯 JVM，不依赖任何 Android 类型，因此 `app/src/test` 可直接在 JVM 上单测，
 * 无需 Robolectric（与 `BookImporter` 的编排层同一条规矩：最容易自欺的解析行为必须能断言）。
 *
 * 与 IRM-012 验收强相关的关键行为（逐一在 [com.irm.irm.data.vocabulary.VocabularyCsvParserTest] 覆盖）：
 * - 引号字段内可含分隔符与换行（`"a,b\nc"` 是一条记录的单个字段）。
 * - 转义引号写成 `""`（相邻两个双引号）。
 * - 行结束支持 CRLF / LF / 单独 CR。
 * - 物理行号：记录跨越多个物理行时，行号取该记录**起始**物理行，把错误定位回原文件。
 * - 文件末尾的空行（trailing newline 产生的空记录）不产出，避免把"末尾换行"误报成空行错误；
 *   但文件**中间**的空行会正常产出（作为空记录，由上层判为"空行"并拒绝）。
 */
data class RawRow(val startLine: Int, val fields: List<String>)

class CsvParser(private val delimiter: Char) {

    fun parse(text: String): List<RawRow> {
        val rows = mutableListOf<RawRow>()
        var line = 1
        var recordStartLine = 1
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var recordStarted = false

        fun endField() {
            fields.add(current.toString())
            current.setLength(0)
        }

        fun endRecord() {
            if (recordStarted) {
                rows.add(RawRow(recordStartLine, fields.toList()))
            }
            fields.clear()
            current.setLength(0)
            recordStarted = false
            recordStartLine = line
        }

        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < n && text[i + 1] == '"') {
                            current.append('"')
                            i += 2
                            continue
                        }
                        inQuotes = false
                        i += 1
                        continue
                    }
                    current.append(c)
                }
                c == '"' -> {
                    // 引号开始一个引用字段。模板不会在非字段开头放引号，故宽松处理为"进入引用模式"。
                    inQuotes = true
                    recordStarted = true
                }
                c == delimiter -> {
                    recordStarted = true
                    endField()
                }
                c == '\r' -> {
                    if (i + 1 < n && text[i + 1] == '\n') i += 1
                    line += 1
                    recordStarted = true
                    endField()
                    endRecord()
                }
                c == '\n' -> {
                    line += 1
                    recordStarted = true
                    endField()
                    endRecord()
                }
                else -> {
                    current.append(c)
                    recordStarted = true
                }
            }
            i += 1
        }
        // EOF：仅当还有待处理内容才补一条记录；trailing 空记录丢弃。
        if (recordStarted && current.isNotEmpty()) {
            endField()
            endRecord()
        }
        return rows
    }
}
