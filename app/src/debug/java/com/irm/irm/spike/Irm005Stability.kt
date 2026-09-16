package com.irm.irm.spike

/**
 * IRM-005 / V01 —— **重排 / 旋转 / 切章往返** 的身份稳定性口径（纯 JVM）。
 *
 * 原 A3 的判据是"locator 字符串没变"（`href/position/progression/totalProgression`），
 * 审计（F01、I03/I12）指出这不够：它既不校验**同一正文 occurrence**，也不覆盖旋转与跨章往返。
 *
 * 本文件的判据换成：**同一个 id 在各个相位下，由正文 oracle 现算的字符区间必须完全一致**
 * `(blockIndex, charStart, charEnd, surfaceInDom)` 四元组逐项相等，
 * 并且每次真实触摸之后回传的 decoration id 仍然相等。
 * 相位内的"几何"由设备侧从 DOM Range 现算，与屏幕坐标、与装饰 rect 都无关。
 */
class Irm005StabilityTally {

    /** 一次相位内的 探针结果。 */
    data class Probe(
        val id: String,
        /** 相位名，如 `FONT_1.0` / `FONT_1.5` / `FONT_1.0_BACK` / `LANDSCAPE` / `CH01_BACK`。 */
        val phase: String,
        val blockIndex: Int?,
        val charStart: Int?,
        val charEnd: Int?,
        val surfaceInDom: String?,
        val matchKind: String,
        val contextOk: Boolean,
        /** 该相位真实触摸后 Readium 回传的 id；null = 没有回调。 */
        val actualId: String?,
        /** 非 null 表示这一相位没测成（原因点名）。 */
        val notProbedReason: String?,
    )

    data class Row(
        val id: String,
        val referencePhase: String,
        val referenceCell: String,
        val cells: List<String>,
        val verdict: Verdict,
        val detail: String,
    )

    enum class Verdict {
        /** 所有相位都测到，且四元组完全一致 + 每次回传 id 都等于目标。 */
        IDENTITY_STABLE_AND_TAP_OK,

        /** 四元组一致，但至少一次触摸没回传目标 id。 */
        IDENTITY_STABLE_TAP_FAILED,

        /** 重排/旋转/跨章后落到了**另一段正文** —— 显式失败。 */
        IDENTITY_CHANGED,

        /** 有相位无法测量（oracle 建不出区间 / 未测到）—— 单列，不算通过。 */
        UNMEASURABLE,
    }

    private val probes = ArrayList<Probe>()

    fun record(probe: Probe) {
        probes += probe
    }

    fun recordedCount(): Int = probes.size

    fun rows(): List<Row> {
        val byId = probes.groupBy { it.id }
        return byId.keys.sorted().map { id ->
            val list = byId.getValue(id)
            val reference = list.first()
            val cells = list.map { p ->
                p.notProbedReason?.let { "notProbed($it)" }
                    ?: "${p.phase}:${cellOf(p)} tap=${p.actualId ?: "none"}"
            }
            val verdict = verdictOf(list)
            Row(
                id = id,
                referencePhase = reference.phase,
                referenceCell = cellOf(reference),
                cells = cells,
                verdict = verdict,
                detail = list.joinToString(" ; ") { p ->
                    "${p.phase}{kind=${p.matchKind} ctx=${p.contextOk} " +
                        "block=${p.blockIndex} char=${p.charStart}-${p.charEnd} tap=${p.actualId ?: "none"}}"
                },
            )
        }
    }

    fun summary(): Map<Verdict, Int> = rows().groupingBy { it.verdict }.eachCount()

    private fun cellOf(p: Probe): String =
        "${p.blockIndex}:${p.charStart}-${p.charEnd}:${p.surfaceInDom}"

    private fun verdictOf(list: List<Probe>): Verdict {
        if (list.any { it.notProbedReason != null }) return Verdict.UNMEASURABLE
        if (list.any { !it.contextOk || it.matchKind == "UNRESOLVED" || it.blockIndex == null }) {
            return Verdict.UNMEASURABLE
        }
        val reference = cellOf(list.first())
        if (list.any { cellOf(it) != reference }) return Verdict.IDENTITY_CHANGED
        if (list.any { it.actualId != it.id }) return Verdict.IDENTITY_STABLE_TAP_FAILED
        return Verdict.IDENTITY_STABLE_AND_TAP_OK
    }
}
