package com.irm.irm.spike

/**
 * IRM-005 的探测状态与统计口径。
 *
 * **这里是全部 A1/A2 数字的法定口径**，故意做成纯 JVM 类，
 * 这样编排层可以脱离设备、只用本机 unit test 独立复核统计是否放水
 * （iron-rules 三.5：子 Agent 报"全绿"时编排层必须独立核验统计口径）。
 *
 * 所有可变状态都在 `@Synchronized` 下读写：JS bridge 的回调跑在 WebView 线程，
 * 而注入/查询跑在 main 线程。
 */
class Irm005ProbeState {

    data class TapRecord(
        /** 施测方打算点的词 id；未知（如自由点击）时为 null，这部分**不计入**准确率分母。 */
        val intendedId: String?,
        /** Readium 通过 `onDecorationActivated` 回传的 decoration id。 */
        val actualId: String,
        val group: String,
        /**
         * Readium 回传的 `event.point` 换算成 **CSS px** 后的值（`point / devicePixelRatio`）。
         *
         * 保留它是为了留证：Readium 自己认为"这次激活发生在哪个 CSS 点"。
         * 该值与页面 capture 阶段记到的 click 坐标应当一致 —— 不一致就说明回调与本次触摸
         * 对不上，属于必须暴露的异常，而不是可以忽略的细节。
         */
        val pointCssX: Double? = null,
        val pointCssY: Double? = null,
    )

    /** 某一(pi)资源被实际探测后，DOM 里真正存在（即 Readium 成功定位）的 decoration id 集合。 */
    private val locatedIdsByHref = LinkedHashMap<String, Set<String>>()

    private val rawBatches = ArrayList<String>()
    private val batches = ArrayList<VisibleBatch>()
    private val parseErrors = ArrayList<String>()
    private val taps = ArrayList<TapRecord>()
    private val notes = ArrayList<String>()

    fun reset() = synchronized(this) {
        locatedIdsByHref.clear()
        rawBatches.clear()
        batches.clear()
        parseErrors.clear()
        taps.clear()
        notes.clear()
    }

    fun note(message: String) = synchronized(this) { notes += message }

    fun notes(): List<String> = synchronized(this) { notes.toList() }

    // ---------- 定位结果（R2） ----------

    /** 记录某个 spine 文档上真正Render成功的装饰 id。重复调用会 union（翻页后重新注入的场景）。 */
    fun recordLocated(href: String, ids: Collection<String>) = synchronized(this) {
        locatedIdsByHref[href] = locatedIdsByHref[href].orEmpty() + ids
    }

    fun probedHrefs(): Set<String> = synchronized(this) { locatedIdsByHref.keys.toSet() }

    fun locatedIds(href: String): Set<String> = synchronized(this) { locatedIdsByHref[href].orEmpty() }

    // ---------- 可见曝光批量（R3） ----------

    /** JS bridge 回传一条批量 JSON。格式非法时记录在案而不是静默丢弃。 */
    fun recordRawBatch(raw: String) = synchronized(this) {
        rawBatches += raw
        val parsed = VisibleBatchProtocol.parse(raw)
        if (parsed == null) {
            parseErrors += raw
        } else {
            batches += parsed
        }
    }

    fun batchCount(): Int = synchronized(this) { batches.size }

    fun batches(): List<VisibleBatch> = synchronized(this) { batches.toList() }

    fun rawBatchCount(): Int = synchronized(this) { rawBatches.size }

    fun parseErrorCount(): Int = synchronized(this) { parseErrors.size }

    // ---------- tap（A1） ----------

    fun recordTap(record: TapRecord) = synchronized(this) { taps += record }

    fun taps(): List<TapRecord> = synchronized(this) { taps.toList() }

    // ---------- 报告 ----------

    /**
     * 定位（locate）报告。
     *
     * 口径：
     * - `notProbed`：该词所在 href **从未被探测**（例如 Activity 没走到那一章）。
     *   既不进分子也不进分母，单独列出 —— 否则"少测几个分母"会被伪装成高准确率。
     * - `expectedToFail == true` 的条目判据取反：定位到 = falseMatch（缺陷），
     *   定位不到 = correctlyRejected。
     * - **但还有一个陷阱**：`expectedToFail == true` 且该 href **从未被探测**，
     *   它既没"被拒绝"（压根没试过），也算不得通过。这类单独列为
     *   [LocateReport.expectedFailuresNotProbed] —— 否则"没跑到那一章"会被自动
     *   记成 4/4 越界探针全部正确拒绝，这正是最容易放水的地方。
     */
    fun locateReport(table: ExpectedWordsTable): LocateReport = synchronized(this) {
        val denominators = ArrayList<ExpectedWord>()
        val misses = ArrayList<ExpectedWord>()
        val notProbed = ArrayList<ExpectedWord>()
        val falseMatches = ArrayList<ExpectedWord>()
        val correctRejections = ArrayList<ExpectedWord>()
        val expectedFailuresNotProbed = ArrayList<ExpectedWord>()

        table.words.forEach { word ->
            val probed = word.href in locatedIdsByHref
            val located = locatedIds(word.href).contains(word.id)
            when {
                word.expectedToFail && !probed -> expectedFailuresNotProbed += word
                word.expectedToFail -> if (located) falseMatches += word else correctRejections += word
                !probed -> notProbed += word
                located -> denominators += word
                else -> misses += word
            }
        }

        val evaluated = denominators.size + misses.size
        LocateReport(
            totalWords = table.totalCount,
            denominatorTotal = table.denominator.size,
            expectedFailureTotal = table.expectedFailures.size,
            probedTotal = evaluated,
            located = denominators.size,
            missed = misses.size,
            missedIds = misses.map { it.id },
            notProbed = notProbed.size,
            notProbedIds = notProbed.map { it.id },
            falseMatches = falseMatches.size,
            falseMatchIds = falseMatches.map { it.id },
            correctRejections = correctRejections.size,
            expectedFailuresNotProbed = expectedFailuresNotProbed.size,
            expectedFailuresNotProbedIds = expectedFailuresNotProbed.map { it.id },
        )
    }

    data class LocateReport(
        val totalWords: Int,
        val denominatorTotal: Int,
        val expectedFailureTotal: Int,
        /** 真正把关的条目数 = denominatorTotal - notProbed，A1 的有效分母。 */
        val probedTotal: Int,
        /** expectedToFail=false 且成功定位。 */
        val located: Int,
        /** expectedToFail=false 且定位失败。 */
        val missed: Int,
        val missedIds: List<String>,
        /** 从未探测到，不计入任何比率。 */
        val notProbed: Int,
        val notProbedIds: List<String>,
        /** expectedToFail=true 却定位到了：越界误匹配缺陷。 */
        val falseMatches: Int,
        val falseMatchIds: List<String>,
        /** expectedToFail=true 且**确实探测过**、并且没定位到：正确拒绝。 */
        val correctRejections: Int,
        /**
         * expectedToFail=true 但该词所在的 href **从未被探测**。
         * 既不算缺陷也不算通过 —— 单独列出，防止"没跑到那一章"被记成 4/4 通过。
         */
        val expectedFailuresNotProbed: Int,
        val expectedFailuresNotProbedIds: List<String>,
    ) {
        /** A1 的 preparatory 指标：定位成功率 = located / probedTotal。null 表示分母为 0（不可算）。 */
        fun locateRate(): Double? = if (probedTotal == 0) null else located.toDouble() / probedTotal
    }

    /**
     * tap 映射准确率（A1）。
     *
     * 只统计**施测方明确知道意图**的点击（intendedId != null）。
     * 未知意图的点击单独计数并在报告里列出来，不混进分母。
     */
    fun tapAccuracy(): TapAccuracy = synchronized(this) {
        val known = taps.filter { it.intendedId != null }
        val exact = known.count { it.intendedId == it.actualId }
        val mismatched = known.filter { it.intendedId != it.actualId }.map { "${it.intendedId}->${it.actualId}" }
        TapAccuracy(
            totalTaps = taps.size,
            tapsWithKnownIntent = known.size,
            exactMatches = exact,
            mismatches = mismatched,
        )
    }

    data class TapAccuracy(
        val totalTaps: Int,
        val tapsWithKnownIntent: Int,
        val exactMatches: Int,
        val mismatches: List<String>,
    ) {
        fun accuracy(): Double? = if (tapsWithKnownIntent == 0) null else exactMatches.toDouble() / tapsWithKnownIntent
    }

    /** A2：批量上报的批次与每批条数。 */
    fun batchReport(): BatchReport = synchronized(this) {
        val sizes = batches.map { it.items.size }
        BatchReport(
            batchCount = batches.size,
            batchSizes = sizes,
            maxBatchSize = sizes.maxOrNull() ?: 0,
            minBatchSize = sizes.minOrNull() ?: 0,
            uniqueWordIds = batches.flatMapTo(mutableSetOf()) { it.items.map { item -> item.id } }.size,
            parseErrors = parseErrors.size,
        )
    }

    data class BatchReport(
        val batchCount: Int,
        val batchSizes: List<Int>,
        val maxBatchSize: Int,
        val minBatchSize: Int,
        /** 全批次去重后的词数，用于核对"批内条数是否覆盖该页所有 instrument 词"。 */
        val uniqueWordIds: Int,
        val parseErrors: Int,
    )
}
