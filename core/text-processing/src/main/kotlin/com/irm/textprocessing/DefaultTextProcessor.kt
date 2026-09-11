package com.irm.textprocessing

import com.irm.domain.model.ChapterText
import com.irm.domain.model.ProcessedChapter
import com.irm.domain.model.ProcessedSentence
import com.irm.domain.model.ProcessorConfig
import com.irm.domain.model.ProcessingDiagnostic
import com.irm.domain.model.SentenceText
import com.irm.domain.model.TextBlock
import com.irm.domain.model.TextOffset
import com.irm.domain.model.Token
import com.irm.domain.model.TokenFlag
import com.irm.domain.ports.TextProcessor
import com.irm.textprocessing.segment.SentenceSegmenter
import com.irm.textprocessing.tokenize.Tokenizer

/**
 * 文本处理器端口的默认实现（IRM-010）。
 *
 * 处理流程：
 * 1. 依据各 [TextBlock.startOffset] 把块文本重建为章节纯文本（块间空隙用空格填充，保证可回定位）。
 * 2. 对整个章节做确定性断句，得到带绝对 offset 的句子区间。
 * 3. 句子区间内做分词与归一化，token 携带绝对 offset 与形态标记。
 * 4. 超长句（> [SentenceText.MAX_LENGTH]）不崩溃：截断为 [SentenceText] 并追加 typed diagnostic。
 *
 * 任何结构问题都以 [ProcessingDiagnostic] 返回，绝不抛出导致 reader 崩溃。
 */
class DefaultTextProcessor : TextProcessor {

    override fun processChapter(input: ChapterText, config: ProcessorConfig): ProcessedChapter {
        val diagnostics = mutableListOf<ProcessingDiagnostic>()

        // 1. 重建章节纯文本：以各 block 的 startOffset 为基准放置文本，空隙填空格
        val maxEnd = input.blocks.maxOfOrNull { it.startOffset.value + it.text.length } ?: 0
        val full = CharArray(maxEnd) { ' ' }.also { arr ->
            for (b in input.blocks) {
                b.text.forEachIndexed { i, c -> arr[b.startOffset.value + i] = c }
            }
        }.let { String(it) }

        // 2. 断句
        val spans = SentenceSegmenter.segment(full)

        val sentences = mutableListOf<ProcessedSentence>()
        val tokens = mutableListOf<Token>()
        var tokenIndex = 0

        spans.forEachIndexed { si, span ->
            var slice = full.substring(span.start, span.end)
            var textEnd = span.end

            // 4. 异常长句 fallback：截断并记录诊断，不抛异常
            if (slice.length > SentenceText.MAX_LENGTH) {
                diagnostics += ProcessingDiagnostic(
                    code = "SENTENCE_TRUNCATED",
                    message = "句子长度 ${slice.length} 超过上限 ${SentenceText.MAX_LENGTH}，已截断（仅影响上下文展示，token 偏移仍指向原文）",
                    context = "start=${span.start}",
                )
                textEnd = span.start + SentenceText.MAX_LENGTH
                slice = slice.take(SentenceText.MAX_LENGTH)
            }

            val sentenceText = SentenceText.truncate(slice) // 安全工厂，双重保险
            sentences += ProcessedSentence(
                index = si,
                text = sentenceText,
                textStart = TextOffset(span.start),
                textEnd = TextOffset(textEnd),
            )

            // 3. 分词（绝对 offset 落在 [span.start, span.end) 内）
            val toks = Tokenizer.tokenize(full, span.start, span.end, si, config, tokenIndex).toMutableList()
            if (toks.isNotEmpty()) {
                val first = toks.first()
                toks[0] = first.copy(flags = first.flags + TokenFlag.SENTENCE_START)
            }
            tokens += toks
            tokenIndex += toks.size
        }

        return ProcessedChapter(
            chapterId = input.chapterId,
            processorVersion = config.processorVersion,
            sentences = sentences,
            tokens = tokens,
            diagnostics = diagnostics,
        )
    }
}
