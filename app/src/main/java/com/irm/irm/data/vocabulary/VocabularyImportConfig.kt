package com.irm.irm.data.vocabulary

/**
 * IRM-012 的硬上限与阈值集中在此，便于测试与文档引用。
 *
 * - [MAX_LEMMA_LENGTH]：单词 lemma 的字符上限。MVP 仅支持 SINGLE_WORD，
 *   超长通常是用户把整句粘进了 lemma 列，必须拒收而不是截断（截断会污染匹配）。
 * - [MAX_ROWS]：单份词表的行上限。超过则整份拒绝，绝不 OOM 也不静默截断——
 *   给用户可读原因，请拆分后重试。2 万行对 MVP 已绰绰有余。
 */
object VocabularyImportConfig {
    const val MAX_LEMMA_LENGTH = 80
    const val MAX_ROWS = 20_000
}
