package com.irm.textprocessing

import com.irm.domain.model.AlgorithmVersion
import com.irm.domain.model.ProcessorVersion

/**
 * 文本处理内核的版本常量。
 *
 * - [TEXT_PROCESSOR_VERSION]：断句/分词/归一化算法版本。任何影响 occurrence 产出的变更都需 +1，
 *   编排层据此判断是否需要重建缓存（ADR-0005）。
 * - [LEMMATIZER_ALGORITHM]：保守词形还原算法版本，对应 domain 的 [com.irm.domain.model.IrmVersions.LEMMATIZER_V0]。
 *
 * 算法变更必须记录在模块根目录的 CHANGELOG.md。
 */
const val TEXT_PROCESSOR_VERSION = "irm-text-1.1.0"

val DEFAULT_PROCESSOR_VERSION: ProcessorVersion = ProcessorVersion(TEXT_PROCESSOR_VERSION)

/** 保守词形还原算法版本（与 domain 契约 IrmVersions.LEMMATIZER_V0 保持一致）。 */
val LEMMATIZER_ALGORITHM: AlgorithmVersion = AlgorithmVersion("lemma-en-v0")

/** Lemmatizer 各候选理由的默认置信度（均须落在 0..1）。 */
const val LEMMA_CONFIDENCE_IRREGULAR = 0.98
const val LEMMA_CONFIDENCE_CONTRACTION = 0.95
const val LEMMA_CONFIDENCE_POSSESSIVE = 0.9
const val LEMMA_CONFIDENCE_EXACT = 1.0
const val LEMMA_CONFIDENCE_SUFFIX = 0.85
