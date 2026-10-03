package com.irm.irm.feature.reader

import com.irm.domain.model.Lemma
import com.irm.domain.model.LemmaCandidate
import com.irm.domain.model.LemmaReason
import com.irm.domain.model.ProcessorConfig
import com.irm.domain.model.ResolutionFailureStage
import com.irm.irm.reader.readium.navigator.RawWordInteraction
import com.irm.textprocessing.DEFAULT_PROCESSOR_VERSION
import com.irm.textprocessing.lemma.ConservativeLemmatizer
import com.irm.textprocessing.tokenize.Tokenizer

/**
 * 点击词的词法解析入口（RWI-11 第一切片，验收裁决 2026-09-25）。
 *
 * **输入只有真实可取得的数据**：`RawWordInteraction` 提供 surface、href、blockPath、
 * 块内偏移与**有限上下文**，**没有完整 blockText**。因此本接口：
 * - 只对**被点击的那一个词**做词法解析，不假定整块/整句文本可用；
 * - **不**做 locator / sentence / occurrence 映射（那些属 IRM-013/014，未接通）。
 *
 * 注入入口放在 `feature/reader`（裁决第 3 条）：生产实现由本模块独占，
 * QA 在自己的测试包注入 fake，且 fake 必须经过真实点击到落库的同一条调用链。
 */
interface WordLexicalResolver {
    /**
     * 对一次真实点击做词法解析。
     *
     * @return [LexicalResolution.Resolved] 仅当**被核验的 lemma 事实确实可取**；
     *         [LexicalResolution.Unresolved] 表示未产出失败也未产出 lemma（不代表"未尝试"）；
     *         确已尝试且失败时为 [LexicalResolution.Failed]。
     */
    fun resolve(tap: RawWordInteraction): LexicalResolution
}

/**
 * 词法解析结果：取得可核验 lemma、未产出 lemma 且未报告故障、明确失败。
 * `Unresolved` 不表示“未尝试”；失败阶段由 `ResolutionFailureStage` 表达。
 */
sealed interface LexicalResolution {
    /** 取到了被核验的 lemma（分词 + 词形还原通过）。 */
    data class Resolved(val lemma: Lemma, val reason: LemmaReason) : LexicalResolution

    /** 没有可用的解析输入或分词无候选：**未产出失败**、也未产出可核验 lemma。 */
    data object Unresolved : LexicalResolution

    /** **确已尝试**且失败，[stage] 指出失败阶段。 */
    data class Failed(val stage: ResolutionFailureStage) : LexicalResolution
}

/**
 * 生产实现：复用已 DONE 的 IRM-010/011（[Tokenizer] + [ConservativeLemmatizer]）。
 *
 * 边界（裁决第 2 条）：**只做词法**，不建 occurrence、不查词表、不碰 locator/sentence。
 *
 * 走真实 [Tokenizer.tokenize] 而不是手工构造 Token：
 * 分词负责规范化（NFC + ROOT 小写 + 弯撇转直撇）与 TokenFlag（DIGITS / 内部撇号等）。
 */
object TokenizingLexicalResolver : WordLexicalResolver {

    private val lemmatizer = ConservativeLemmatizer()
    private val config = ProcessorConfig(processorVersion = DEFAULT_PROCESSOR_VERSION)

    override fun resolve(tap: RawWordInteraction): LexicalResolution {
        val surface = tap.surface
        if (surface.isBlank()) return LexicalResolution.Unresolved
        return try {
            val candidates = lemmatize(surface)
            when {
                candidates.isEmpty() -> LexicalResolution.Unresolved
                else -> {
                    // 保守策略（IRM-011）：取置信度最高者；同分时按 lemma 字典序稳定取，
                    // 避免结果依赖候选顺序。
                    val best = candidates.maxWithOrNull(
                        compareBy<LemmaCandidate> { it.confidence }.thenByDescending { it.lemma.value },
                    )!!
                    LexicalResolution.Resolved(best.lemma, best.reason)
                }
            }
        } catch (e: RuntimeException) {
            // 真实故障（如规范化异常）才算"尝试后失败"。
            LexicalResolution.Failed(ResolutionFailureStage.LEXICAL)
        }
    }

    /**
     * 用真实 [Tokenizer] 切出点击词对应的 token，再交给 lemmatizer。
     *
     * surface 是单个词，tokenize 结果取**第一个** token。
     */
    private fun lemmatize(surface: String): List<LemmaCandidate> {
        val tokens = Tokenizer.tokenize(
            text = surface,
            regionStart = 0,
            regionEnd = surface.length,
            sentenceIndex = 0,
            config = config,
            startIndex = 0,
        )
        val token = tokens.firstOrNull() ?: return emptyList()
        return lemmatizer.candidates(token)
    }
}
