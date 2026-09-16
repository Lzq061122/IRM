package com.irm.irm.spike

/**
 * IRM-005 V01：**装饰包围盒的独立几何测量通道**。
 *
 * 存在理由（接 2026-09-16 的未解决缺陷 ①）：
 * "装饰包围盒重叠导致错目标"至今只有**观察结论**（换排版就换一组词中招，恒 2/32），
 * 没有任何**不依赖施测结果**的几何证据。本通道直接量两件事：
 *
 * 1. 目标词**自身字符矩形**（来自预注册正文 oracle，**不来自装饰**）与
 *    各个装饰矩形（`__irm005.rects()`，DOM 序）的**相交面积 / IoU**；
 * 2. 目标词字形中心点被**几个**装饰矩形覆盖 —— 被 ≥2 个覆盖即"重叠"的客观定义。
 *
 * 并且按 Readium 的命中规则（对每组 `items.reverse()` 逐个做矩形包含、**第一个命中者胜出**）
 * 推出 `predictedWinner` = 覆盖者中 **DOM 序最大**的那个。
 * 若 `predictedWinner != 目标 id`，则"重叠 + 命中规则"**足以解释**错目标，
 * 不必再依赖"这次点击到底命中了没有"。
 *
 * 口径（与语义铁律同源）：
 * - **"没测到"一律 `null`，绝不落成 `0`**：无对手时 `maxRivalIou == null`（0 会被读成"完全不重叠"，
 *   那是"量出来是零"而不是"没量"）；无目标时 `multiCoveredRatio == null`。
 * - 本通道**只测量、不下 GO 结论**，也不参与 [Irm005OracleTally] 的判定。
 */
object Irm005Geometry {

    /** 一个装饰矩形。`domOrder` 即它在 DOM 中的先后（JS 侧 `querySelectorAll` 的顺序）。 */
    data class DecoBox(
        val id: String,
        val rect: Irm005OracleTally.IrmRect,
        val domOrder: Int,
    )

    /** 目标词矩形与某个"别人家"装饰矩形的重叠量。 */
    data class RivalOverlap(
        val id: String,
        val intersectArea: Double,
        val iou: Double?,
    )

    data class WordGeometry(
        val id: String,
        /** 施测点：目标词自身的字形中心（由 oracle 字符矩形推出，与装饰无关）。 */
        val probe: Pair<Double, Double>?,
        val targetRect: Irm005OracleTally.IrmRect?,
        /** 覆盖 [probe] 的装饰 id，按 DOM 序。 */
        val covering: List<String>,
        /** Readium 规则下的预期命中者（覆盖者中 DOM 序最大者）。无覆盖者 = null。 */
        val predictedWinner: String?,
        /** 与别人家装饰的最大 IoU。无对手 = **null**（不是 0）。 */
        val maxRivalIou: Double?,
        /** 重叠最多的前若干个对手（按相交面积降序）。 */
        val rivals: List<RivalOverlap>,
    ) {
        val multiCovered: Boolean get() = covering.size > 1
        val predictedMismatch: Boolean get() = predictedWinner != null && predictedWinner != id
    }

    data class Report(
        val href: String,
        val columnCount: Int?,
        val words: List<WordGeometry>,
    ) {
        /** 施测点被 ≥2 个装饰覆盖的目标 —— "装饰包围盒重叠"的客观证据集。 */
        val multiCoveredIds: List<String> get() = words.filter { it.multiCovered }.map { it.id }

        /** 几何上预期会错目标的目标集。 */
        val mismatchIds: List<String> get() = words.filter { it.predictedMismatch }.map { it.id }

        /** 有几何数据的目标数（分母）。 */
        val measuredCount: Int get() = words.count { it.targetRect != null }

        /** 多重覆盖率；**没有可测目标时为 null**，不猜 0。 */
        val multiCoveredRatio: Double? get() {
            val den = measuredCount
            return if (den == 0) null else multiCoveredIds.size.toDouble() / den.toDouble()
        }

        /** 报告成多行文本（设备侧打 logcat 用）。 */
        fun lines(): List<String> {
            val ratioText = multiCoveredRatio?.let { "%.4f".format(it) } ?: "null"
            val head = "-- V01 GEO | href=$href col=$columnCount measured=$measuredCount/${words.size}" +
                " multiCovered=${multiCoveredIds.size} ratio=$ratioText" +
                " predictedMismatch=${mismatchIds.size}"
            val body = words.map { w ->
                buildString {
                    append("   geo id=").append(w.id)
                    append(" probe=(")
                        .append(w.probe?.let { "%.1f,%.1f".format(it.first, it.second) } ?: "null").append(')')
                    append(" rect=").append(w.targetRect?.short() ?: "null")
                    append(" covering=[").append(w.covering.joinToString(",")).append(']')
                    append(" winner=").append(w.predictedWinner ?: "null")
                    append(" mismatch=").append(w.predictedMismatch)
                    append(" maxRivalIou=").append(w.maxRivalIou?.let { "%.4f".format(it) } ?: "null")
                    append(" rivals=").append(
                        w.rivals.joinToString(",") { r ->
                            "${r.id}(a=${"%.1f".format(r.intersectArea)},iou=${r.iou?.let { "%.3f".format(it) } ?: "null"})"
                        },
                    )
                }
            }
            return listOf(head) + body
        }
    }

    /** 两个矩形的相交面积（仅边/角相切记 0，不算相交）。 */
    fun intersectArea(a: Irm005OracleTally.IrmRect, b: Irm005OracleTally.IrmRect): Double {
        val w = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        return if (w <= 0.0 || h <= 0.0) 0.0 else w * h
    }

    /** IoU。两矩形并集面积为 0（都是零面积矩形）时返回 **null**（不可算，不猜 0）。 */
    fun iou(a: Irm005OracleTally.IrmRect, b: Irm005OracleTally.IrmRect): Double? {
        val inter = intersectArea(a, b)
        val union = a.area + b.area - inter
        return if (union <= 0.0) null else inter / union
    }

    val Irm005OracleTally.IrmRect.area: Double
        get() = if (width > 0.0 && height > 0.0) width * height else 0.0

    /** 一组矩形的包围盒；空组返回 null。 */
    fun boundingOf(rects: List<Irm005OracleTally.IrmRect>): Irm005OracleTally.IrmRect? {
        val valid = rects.filter { it.isValid }
        if (valid.isEmpty()) return null
        val left = valid.minOf { it.left }
        val top = valid.minOf { it.top }
        val right = valid.maxOf { it.right }
        val bottom = valid.maxOf { it.bottom }
        val width = right - left
        val height = bottom - top
        return Irm005OracleTally.IrmRect(
            left = left, top = top, right = right, bottom = bottom,
            width = width, height = height,
            centerX = left + width / 2.0, centerY = top + height / 2.0,
        )
    }

    /**
     * 一次测量。
     *
     * @param targets 目标 id -> 该目标的**字符级矩形**（oracle，非装饰）
     * @param decos   装饰矩形（**必须按 DOM 序**传入，DOM 序决定 Readium 的命中优先）
     */
    fun measure(
        href: String,
        columnCount: Int?,
        targets: Map<String, List<Irm005OracleTally.IrmRect>>,
        decos: List<DecoBox>,
    ): Report {
        val words = targets.entries.sortedBy { it.key }.map { (id, rects) ->
            val box = boundingOf(rects)
            if (box == null) {
                WordGeometry(id, null, null, emptyList(), null, null, emptyList())
            } else {
                val probe = box.centerX to box.centerY
                val covering = decos
                    .filter { it.rect.contains(probe.first, probe.second) }
                    .sortedBy { it.domOrder }
                    .map { it.id }
                    .distinct()
                val winner = decos
                    .filter { it.rect.contains(probe.first, probe.second) }
                    .maxByOrNull { it.domOrder }
                    ?.id
                val rivals = decos
                    .filter { it.id != id && intersectArea(box, it.rect) > 0.0 }
                    .map { RivalOverlap(it.id, intersectArea(box, it.rect), iou(box, it.rect)) }
                    .sortedByDescending { it.intersectArea }
                    .take(3)
                WordGeometry(
                    id = id,
                    probe = probe,
                    targetRect = box,
                    covering = covering,
                    predictedWinner = winner,
                    maxRivalIou = rivals.mapNotNull { it.iou }.maxOrNull(),
                    rivals = rivals,
                )
            }
        }
        return Report(href, columnCount, words)
    }
}
