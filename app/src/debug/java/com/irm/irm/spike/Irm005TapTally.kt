package com.irm.irm.spike

/**
 * R4/A1 的点击统计口径 —— **纯 JVM**，与 [Irm005ProbeState] 一样刻意不引用 android.*，
 * 这样编排层可以脱离设备、只用本机 unit test 复核"有没有放水"。
 *
 * 口径（与编排层派单一致，任何一条都不许松动）：
 * 1. **分母 = 真正施测成功的点击**（[TapOutcome.EXACT] + [TapOutcome.MISMATCH] + [TapOutcome.NO_EVENT]）。
 *    [TapOutcome.NO_EVENT] 是"点击确实注入了、但 Readium 没回传任何 decoration"，
 *    这属于**施测成功但映射失败**，必须在分母里，否则漏报会被洗成高分。
 * 2. **[TapOutcome.NOT_PROBED] 既不在分子也不在分母**，单独点名。
 *    "词没定位到"、"坐标在视口外"、"点击注入本身失败"都归这一类。
 *    少测几个绝不能提高准确率。
 * 3. `expectedToFail == true` 的条目**不进**主分母，单独按越界探针统计，判据取反。
 * 4. 同一个词重复登记只认第一次，重复次数单独记账（防止刷分）。
 * 5. 分母为 0 时准确率返回 `null`，**绝不返回 100%**。
 *
 * F02（2026-09-16 L1 审计）后的两处修正：
 * - 对外报的准确率一律用 [Tally.accuracyFixed]（**预注册固定分母**）；
 *   [Tally.accuracy] 降级为"施测内条件口径"，只作诊断 —— 它会把漏测排除在分母外。
 * - 越界探针只有"**完全没有激活**"才算 [ExpectedFailTally.correctRejections]；
 *   回传了另一个 id 现在是 [ExpectedFailTally.misMatchedOther]（旧实现把它算成干净拒绝）。
 */
class Irm005TapTally(private val words: List<ExpectedWord>) {

    enum class TapOutcome {
        /** 点击回传的 id == 预期 id。 */
        EXACT,

        /** 点击注入成功，但回传了另一个 id（或回传了越界探针的 id）。 */
        MISMATCH,

        /** 点击注入成功，但 Readium 没有回传任何 decoration activation。 */
        NO_EVENT,

        /** 压根没施测成功：不进分子也不进分母。 */
        NOT_PROBED,
    }

    data class TapProbeRecord(
        val wordId: String,
        val outcome: TapOutcome,
        /** NOT_PROBED 的具体原因（NOT_LOCATED / OFF_VIEWPORT / INJECT_FAILED / ...）。 */
        val reason: String,
        /** 回传的 decoration id；NO_EVENT / NOT_PROBED 时为 null。 */
        val actualId: String?,
        val tapCssX: Double?,
        val tapCssY: Double?,
    )

    private val expectedToFailIds = words.filter { it.expectedToFail }.mapTo(mutableSetOf()) { it.id }

    private val records = LinkedHashMap<String, TapProbeRecord>()
    private val duplicates = ArrayList<String>()

    /** 登记一次施测结果。同一词重复登记只保留第一次，重复另外记账。 */
    fun record(record: TapProbeRecord) {
        if (records.containsKey(record.wordId)) {
            duplicates += "${record.wordId}(第二次=${record.outcome})"
            return
        }
        records[record.wordId] = record
    }

    fun recordExact(id: String, cssX: Double, cssY: Double) =
        record(TapProbeRecord(id, TapOutcome.EXACT, "", id, cssX, cssY))

    fun recordMismatch(id: String, actualId: String, cssX: Double, cssY: Double) =
        record(TapProbeRecord(id, TapOutcome.MISMATCH, "actual=$actualId", actualId, cssX, cssY))

    fun recordNoEvent(id: String, cssX: Double, cssY: Double) =
        record(TapProbeRecord(id, TapOutcome.NO_EVENT, "无 onDecorationActivated 回调", null, cssX, cssY))

    fun recordNotProbed(id: String, reason: String) =
        record(TapProbeRecord(id, TapOutcome.NOT_PROBED, reason, null, null, null))

    fun isExpectedToFail(id: String): Boolean = id in expectedToFailIds

    private fun tallyOf(ids: List<String>, label: String): Tally {
        var exact = 0
        var mismatch = 0
        var noEvent = 0
        val notProbed = ArrayList<String>()
        val mismatchDetail = ArrayList<String>()
        val noEventIds = ArrayList<String>()
        ids.forEach { id ->
            val rec = records[id]
            when {
                rec == null -> notProbed += "$id(无记录)"
                rec.outcome == TapOutcome.EXACT -> exact += 1
                rec.outcome == TapOutcome.MISMATCH -> {
                    mismatch += 1
                    mismatchDetail += "$id->${rec.actualId}"
                }
                rec.outcome == TapOutcome.NO_EVENT -> {
                    noEvent += 1
                    noEventIds += id
                }
                else -> notProbed += "$id(${rec.reason})"
            }
        }
        val probed = exact + mismatch + noEvent
        return Tally(
            label = label,
            denominatorExpected = ids.size,
            probed = probed,
            exact = exact,
            mismatch = mismatch,
            mismatchDetail = mismatchDetail,
            noEvent = noEvent,
            noEventIds = noEventIds,
            notProbed = notProbed.size,
            notProbedIds = notProbed,
        )
    }

    data class Tally(
        val label: String,
        /** 真值表口径下"应该被施测"的条目数。 */
        val denominatorExpected: Int,
        /** 真正进入分母的条目数 = exact + mismatch + noEvent。 */
        val probed: Int,
        val exact: Int,
        val mismatch: Int,
        val mismatchDetail: List<String>,
        val noEvent: Int,
        val noEventIds: List<String>,
        val notProbed: Int,
        val notProbedIds: List<String>,
    ) {
        /**
         * **条件**准确率：把 NO_EVENT 记失败，分母只算"真正施测成功"的条目。
         *
         * ⚠️ F02 之后这**不是**对外报的门槛口径：它会让漏测（NOT_PROBED）不进分母，
         * 于是"少测几个词"反而让百分比变好看。对外只报 [accuracyFixed]。
         */
        fun accuracy(): Double? = if (probed == 0) null else exact.toDouble() / probed

        /**
         * **预注册固定分母**口径 —— 对外的唯一准确率（F02 要求的修正）。
         *
         * 分母恒为 [denominatorExpected]：`NOT_PROBED` 既不进分子也**不缩小分母**，
         * 所以漏测只会拉低这个数，不会把它抬上去。
         */
        fun accuracyFixed(): Double? =
            if (denominatorExpected == 0) null else exact.toDouble() / denominatorExpected

        /** 宽松准确率：把 NO_EVENT 排除（用于判断"NO_EVENT 是不是注入装置本身的问题"）。 */
        fun accuracyExcludingNoEvent(): Double? {
            val denom = exact + mismatch
            return if (denom == 0) null else exact.toDouble() / denom
        }
    }

    data class ExpectedFailTally(
        val total: Int,
        /** 越界探针被"成功定位并点中"—— 这是缺陷。 */
        val falseMatched: Int,
        val falseMatchedIds: List<String>,
        /**
         * 施测过、且**完全没有激活任何装饰** —— 唯一算"正确拒绝"的情形。
         *
         * 注意（F02）：旧实现把 MISMATCH 也归到这里，等于"误中另一个词"被算成干净拒绝。
         * 现在 MISMATCH 单独进 [misMatchedOther]。
         */
        val correctRejections: Int,
        /** 施测过、但回传了**另一个** id —— 不是干净拒绝，单列。 */
        val misMatchedOther: Int,
        val misMatchedOtherDetail: List<String>,
        /** 从未施测 —— 既不算缺陷也不算通过。 */
        val notProbed: Int,
        val notProbedIds: List<String>,
    )

    data class Report(
        val bookId: String,
        val overall: Tally,
        val perBook: Map<String, Tally>,
        val perRiskCategory: Map<String, Tally>,
        val expectedFail: ExpectedFailTally,
        /** before 或 after 为空串的词（真值表里的特殊条目），单独列出来不混进普通词。 */
        val degenerateContextWords: List<Pair<String, TapOutcome?>>,
        val duplicates: List<String>,
    )

    /**
     * 出报告。
     *
     * @param bookScope 只统计该 bookId 的词；传 null 表示统计全表（合成表是单 book，两种等价）。
     */
    fun report(bookScope: String? = null): Report {
        val scoped = words.filter { bookScope == null || it.bookId == bookScope }
        val denominatorWords = scoped.filter { !it.expectedToFail }
        val overall = tallyOf(denominatorWords.map { it.id }, bookScope ?: "ALL")

        val perBook = denominatorWords.groupBy { it.bookId }
            .mapValues { (book, list) -> tallyOf(list.map { it.id }, book) }

        val perRisk = denominatorWords.groupBy { it.riskCategory }
            .mapValues { (risk, list) -> tallyOf(list.map { it.id }, risk) }

        // expectedToFail：判据取反。点中了 = 缺陷；**完全没有激活** = 正确拒绝；没施测 = 单列。
        // F02：回传了"另一个 id"不算干净拒绝（旧实现把它算成 correctRejections）。
        val expectedFailWords = scoped.filter { it.expectedToFail }
        var falseMatched = 0
        val falseMatchedIds = ArrayList<String>()
        var correctRejections = 0
        var misMatchedOther = 0
        val misMatchedOtherDetail = ArrayList<String>()
        val efNotProbed = ArrayList<String>()
        expectedFailWords.forEach { word ->
            val rec = records[word.id]
            when {
                rec == null -> efNotProbed += "${word.id}(无记录)"
                rec.outcome == TapOutcome.NOT_PROBED -> efNotProbed += "${word.id}(${rec.reason})"
                rec.outcome == TapOutcome.EXACT -> {
                    falseMatched += 1
                    falseMatchedIds += word.id
                }
                rec.outcome == TapOutcome.NO_EVENT -> correctRejections += 1
                else -> {
                    misMatchedOther += 1
                    misMatchedOtherDetail += "${word.id}->${rec.actualId}"
                }
            }
        }

        val degenerate = scoped.filter { it.before.isEmpty() || it.after.isEmpty() }
            .map { it.id to records[it.id]?.outcome }

        return Report(
            bookId = bookScope ?: "ALL",
            overall = overall,
            perBook = perBook,
            perRiskCategory = perRisk,
            expectedFail = ExpectedFailTally(
                total = expectedFailWords.size,
                falseMatched = falseMatched,
                falseMatchedIds = falseMatchedIds,
                correctRejections = correctRejections,
                misMatchedOther = misMatchedOther,
                misMatchedOtherDetail = misMatchedOtherDetail,
                notProbed = efNotProbed.size,
                notProbedIds = efNotProbed,
            ),
            degenerateContextWords = degenerate,
            duplicates = duplicates.toList(),
        )
    }
}
