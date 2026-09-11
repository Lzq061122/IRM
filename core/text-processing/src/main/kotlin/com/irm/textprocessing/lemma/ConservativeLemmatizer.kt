package com.irm.textprocessing.lemma

import com.irm.domain.model.Lemma
import com.irm.domain.model.LemmaCandidate
import com.irm.domain.model.LemmaReason
import com.irm.domain.model.Token
import com.irm.domain.model.TokenFlag
import com.irm.domain.ports.Lemmatizer
import com.irm.textprocessing.LEMMA_CONFIDENCE_CONTRACTION
import com.irm.textprocessing.LEMMA_CONFIDENCE_EXACT
import com.irm.textprocessing.LEMMA_CONFIDENCE_IRREGULAR
import com.irm.textprocessing.LEMMA_CONFIDENCE_POSSESSIVE
import com.irm.textprocessing.LEMMA_CONFIDENCE_SUFFIX
import java.text.Normalizer
import java.util.Locale

/**
 * 保守英文词形还原 v0（IRM-011）。
 *
 * 哲学：宁可漏配，不可大量误配。无 POS 消歧、无 WSD、无 LLM。
 * 候选先经不规则词表命中；否则对“看起来规则变化”的词形施加保守后缀规则，
 * 且候选 stem 必须经过 base 词表存在性验证才被采信。
 *
 * 每个候选带 [LemmaReason] 与 confidence（0..1）：
 * - [LemmaReason.IRREGULAR_MAP]：命中不规则表，高置信。
 * - [LemmaReason.POSSESSIVE]：剥离 's / ' 所有格。
 * - [LemmaReason.CONTRACTION]：还原缩写（don't → do）。
 * - [LemmaReason.SUFFIX_RULE]：保守后缀规则（经 base 验证）。
 * - [LemmaReason.EXACT] / [LemmaReason.CASE_FOLDED]：原形即 lemma。
 *
 * surface 永远保留（来自 [Token.surface]），本类不改动。
 */
class ConservativeLemmatizer : Lemmatizer {

    private val contractionMap = CONTRACTION_MAP

    override fun candidates(token: Token): List<LemmaCandidate> {
        // 含数字的词不还原（如 "2024"、"3.14" 被拆成数字 token），返回空候选。
        if (TokenFlag.DIGITS in token.flags) return emptyList()

        val raw = normalize(token.normalized.value)

        // 缩写（内部撇号且非所有格）：don't → do
        if (raw in contractionMap) {
            return listOf(LemmaCandidate(Lemma.of(contractionMap.getValue(raw)), LemmaReason.CONTRACTION, LEMMA_CONFIDENCE_CONTRACTION))
        }

        // 所有格：children's → child；cat's → cat
        if (raw.endsWith("'s") || raw.endsWith("'")) {
            val stripped = raw.removeSuffix("'s").removeSuffix("'")
            if (stripped != raw && stripped.isNotBlank()) {
                val lemma = computeLemma(stripped)?.first ?: stripped
                return listOf(
                    LemmaCandidate(Lemma.of(lemma), LemmaReason.POSSESSIVE, LEMMA_CONFIDENCE_POSSESSIVE),
                    LemmaCandidate(Lemma.of(raw), LemmaReason.CASE_FOLDED, 0.2),
                )
            }
        }

        // 其它含内部撇号的词（如 o'clock）：保守地当作原形
        if (raw.contains('\'')) {
            return listOf(LemmaCandidate(Lemma.of(raw), LemmaReason.EXACT, 0.9))
        }

        // 常规路径
        val primary = computeLemma(raw)
        return if (primary != null) {
            listOf(
                LemmaCandidate(Lemma.of(primary.first), primary.second, LEMMA_CONFIDENCE_SUFFIX),
                LemmaCandidate(Lemma.of(raw), LemmaReason.CASE_FOLDED, 0.2),
            )
        } else {
            listOf(LemmaCandidate(Lemma.of(raw), LemmaReason.EXACT, LEMMA_CONFIDENCE_EXACT))
        }
    }

    /**
     * 计算一个无撇号小写词的 lemma 候选（String）与理由。
     * 返回 null 表示该词无需还原（原形即 lemma）。
     * 所有后缀规则产出的 stem 必须经 base 词表验证，否则不采信。
     */
    private fun computeLemma(w: String): Pair<String, LemmaReason>? {
        val map = LemmaData.irregularMap
        if (w in map) return map.getValue(w) to LemmaReason.IRREGULAR_MAP
        if (w in INVARIANT) return w to LemmaReason.EXACT

        val base = LemmaData.baseWords

        // -ied → -y：tried → try, carried → carry
        if (w.endsWith("ied") && w.length > 3) {
            val s = w.substring(0, w.length - 3) + "y"
            if (s in base) return s to LemmaReason.SUFFIX_RULE
        }
        // -ies → -y：parties → party, babies → baby
        if (w.endsWith("ies") && w.length > 4) {
            val s = w.substring(0, w.length - 3) + "y"
            if (s in base) return s to LemmaReason.SUFFIX_RULE
        }
        // -ves → -f / -fe：leaves → leaf, knives → knife
        if (w.endsWith("ves")) {
            val s = vesToStem(w)
            if (s in base) return s to LemmaReason.SUFFIX_RULE
        }
        // 咝音后 -es：boxes → box, churches → church
        if (endsWithSibilantEs(w)) {
            val s = w.removeSuffix("es")
            if (s in base) return s to LemmaReason.SUFFIX_RULE
            val dc = doubleConsonantStem(s)
            if (dc != null) return dc to LemmaReason.SUFFIX_RULE
        }
        // 其它 -es（动词三单等）：describes → describe, makes → make
        if (w.endsWith("es") && !endsWithSibilantEs(w)) {
            val dropS = w.removeSuffix("s")
            if (dropS.endsWith("e") && dropS in base) return dropS to LemmaReason.SUFFIX_RULE
            val dropEs = w.removeSuffix("es")
            if (dropEs in base) return dropEs to LemmaReason.SUFFIX_RULE
            val dc = doubleConsonantStem(dropEs)
            if (dc != null) return dc to LemmaReason.SUFFIX_RULE
        }
        // 常规 -s（复数 / 三单）：cats → cat, walks → walk
        if (w.endsWith("s") && w.length > 2) {
            val s = w.removeSuffix("s")
            if (s in base) return s to LemmaReason.SUFFIX_RULE
        }
        // -ed（过去式）：walked → walk, loved → love, needed → need, planned → plan（双写尾辅音）
        if (w.endsWith("ed") && w.length > 3) {
            val se = w.removeSuffix("ed")
            if (se in base) return se to LemmaReason.SUFFIX_RULE
            val sd = w.removeSuffix("d")
            if (sd in base) return sd to LemmaReason.SUFFIX_RULE
            val dc = doubleConsonantStem(se)
            if (dc != null) return dc to LemmaReason.SUFFIX_RULE
        }
        // -ing（进行时）：walking → walk, making → make, running → run
        if (w.endsWith("ing") && w.length > 4) {
            val s = w.removeSuffix("ing")
            if (s in base) return s to LemmaReason.SUFFIX_RULE
            val se = s + "e"
            if (se in base) return se to LemmaReason.SUFFIX_RULE
            // 双写尾辅音：stopping → stop, running(已命中) / swimming → swim
            if (s.length >= 3 && s[s.length - 1] == s[s.length - 2]) {
                val sd = s.substring(0, s.length - 1)
                if (sd in base) return sd to LemmaReason.SUFFIX_RULE
            }
        }
        // -ier → -y：happier → happy, easier → easy
        if (w.endsWith("ier")) {
            val s = w.substring(0, w.length - 3) + "y"
            if (s in base) return s to LemmaReason.SUFFIX_RULE
        }
        // -er（比较级）：faster → fast, bigger → big, closer → close（去 e 后补回）
        if (w.endsWith("er") && w.length > 3) {
            val s = w.removeSuffix("er")
            if (s in base) return s to LemmaReason.SUFFIX_RULE
            val se = s + "e"
            if (se in base) return se to LemmaReason.SUFFIX_RULE
            if (s.length >= 3 && s[s.length - 1] == s[s.length - 2]) {
                val sd = s.substring(0, s.length - 1)
                if (sd in base) return sd to LemmaReason.SUFFIX_RULE
            }
        }
        // -iest → -y：happiest → happy
        if (w.endsWith("iest")) {
            val s = w.substring(0, w.length - 4) + "y"
            if (s in base) return s to LemmaReason.SUFFIX_RULE
        }
        // -est（最高级）：fastest → fast, biggest → big, largest → large（去 e 后补回）
        if (w.endsWith("est") && w.length > 4) {
            val s = w.removeSuffix("est")
            if (s in base) return s to LemmaReason.SUFFIX_RULE
            val se = s + "e"
            if (se in base) return se to LemmaReason.SUFFIX_RULE
            if (s.length >= 3 && s[s.length - 1] == s[s.length - 2]) {
                val sd = s.substring(0, s.length - 1)
                if (sd in base) return sd to LemmaReason.SUFFIX_RULE
            }
        }
        return null
    }

    private fun vesToStem(w: String): String {
        // leaves→leaf, knives→knife, wolves→wolf
        val stem = w.substring(0, w.length - 3) // 去掉 "ves"
        val before = if (w.length >= 4) w[w.length - 4] else ' '
        return if (before == 'i' || before == 'e') stem + "fe" else stem + "f"
    }

    /**
     * 双写尾辅音还原：planned→plan、stopped→stop、quizzes→quiz。
     * 候选 stem 末尾为双写辅音时，去掉一个再查 base 词表。
     */
    private fun doubleConsonantStem(s: String): String? {
        if (s.length >= 3 && s[s.length - 1] == s[s.length - 2] && s[s.length - 1].isLetter()) {
            val sd = s.substring(0, s.length - 1)
            if (sd in LemmaData.baseWords) return sd
        }
        return null
    }

    private fun endsWithSibilantEs(w: String): Boolean {
        if (!w.endsWith("es")) return false
        val n = w.length
        if (n < 4) return false
        val c1 = w[n - 3]
        val c0 = w[n - 4]
        return (c1 == 's' || c1 == 'x' || c1 == 'z') ||
            (c1 == 'h' && (c0 == 'c' || c0 == 's'))
    }

    private fun normalize(input: String): String =
        Normalizer.normalize(input, Normalizer.Form.NFC).lowercase(Locale.ROOT).replace('\u2019', '\'').replace('\u2018', '\'')

    companion object {
        /** 缩写 → lemma。元音/辅音缩写的保守映射。 */
        private val CONTRACTION_MAP = mapOf(
            "don't" to "do", "won't" to "will", "can't" to "can", "cannot" to "can",
            "isn't" to "is", "aren't" to "are", "wasn't" to "was", "weren't" to "were",
            "haven't" to "have", "hasn't" to "has", "hadn't" to "had",
            "doesn't" to "does", "didn't" to "did",
            "wouldn't" to "would", "shouldn't" to "should", "couldn't" to "could", "mustn't" to "must",
            "i'm" to "i", "you're" to "you", "they're" to "they", "we're" to "we",
            "he's" to "he", "she's" to "she", "it's" to "it", "that's" to "that",
            "what's" to "what", "who's" to "who", "there's" to "there", "here's" to "here",
            "let's" to "let",
            "i've" to "i", "you've" to "you", "they've" to "they", "we've" to "we",
            "i'll" to "i", "you'll" to "you", "he'll" to "he", "she'll" to "she",
            "we'll" to "we", "they'll" to "they", "it'll" to "it",
            "i'd" to "i", "you'd" to "you", "he'd" to "he", "she'd" to "she",
            "we'd" to "we", "they'd" to "they", "it'd" to "it",
            "o'clock" to "o'clock",
        )

        /**
         * 易受后缀规则误伤的“原形即 lemma”词（base 词表验证无法排除的陷阱）。
         * 例如 thing→the、outer→out 等，必须在后缀规则前短路返回原形。
         */
        private val INVARIANT = setOf(
            // 以 -ing 结尾却是原形的词
            "king", "ring", "sing", "wing", "thing", "bring", "swing", "sting", "string",
            "during", "evening", "morning", "nothing", "something", "everything", "anything",
            // 以 -er 结尾却是原形的词（避免被比较级规则误伤）
            "outer", "shower", "father", "mother", "brother", "sister", "rather", "weather",
            "whether", "letter", "never", "ever", "over", "under", "after", "together",
            "another", "other", "either", "neither", "upper", "inner", "proper", "summer",
            "winter", "finger", "hunger", "anger", "member", "number", "order", "border",
            "corner", "paper", "water", "daughter", "perhaps", "answer", "danger", "officer",
            "power", "flower", "laughter", "hammer", "dinner", "winner", "runner", "reader",
            "writer", "singer", "worker", "teacher", "leader", "finder", "keeper", "speaker",
            "maker", "baker", "cooker", "farmer", "painter", "thinker", "drinker", "walker",
            "helper", "player", "user", "loser", "buyer", "seller", "owner", "borrower",
            // 以 -s 结尾却是原形的词（避免被复数规则误伤）
            "news", "series", "species", "means", "this", "his", "us", "bus", "gas",
            // 复数型-only（pluralia tantum）：goods（商品）不能还原为 good
            "goods",
            "plus", "thus", "virus", "campus", "status", "success", "address", "glass",
            "class", "mass", "pass", "grass", "cross", "loss", "boss", "dress", "press",
            "stress", "less", "mess", "kiss", "miss", "gross", "toss", "bless", "guess",
            "always", "sometimes", "yes", "as", "is", "was", "basis", "oasis", "chaos",
            "focus", "genus", "bonus", "census", "verse", "curse", "nurse", "purse",
            "horse", "course", "force", "pause", "cause", "because", "please", "these",
            "those", "close", "nose", "rose", "pose", "case", "base", "phase", "price",
            "voice", "choice", "service", "practice", "notice", "advice", "device",
            // 以 -er/-est 结尾却是原形、且去掉后缀会误命中 base 词表的陷阱词
            "forest", "earnest", "tower", "cower", "bower", "mower", "sewer", "beer",
            "hear", "bear", "wear",
        )
    }
}
