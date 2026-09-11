package com.irm.domain.ports

import com.irm.domain.model.ChapterText
import com.irm.domain.model.LemmaCandidate
import com.irm.domain.model.ProcessedChapter
import com.irm.domain.model.ProcessorConfig
import com.irm.domain.model.Token
import com.irm.domain.model.VocabularyMatch
import com.irm.domain.model.VocabularySnapshot

/** 纯函数式文本处理：不知道 UI，不知道数据库（规格 H2）。 */
interface TextProcessor {
    fun processChapter(input: ChapterText, config: ProcessorConfig): ProcessedChapter
}

/** 保守词形还原：只给候选，不做 POS 消歧。 */
interface Lemmatizer {
    fun candidates(token: Token): List<LemmaCandidate>
}

/**
 * 词表匹配。
 *
 * 输入 token 流与当前启用词表快照，输出匹配；
 * occurrence 的生成与缓存属于 IRM-013。
 */
interface VocabularyMatcher {
    fun match(tokens: List<Token>, activeVocabulary: VocabularySnapshot): List<VocabularyMatch>
}
