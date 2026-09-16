package com.irm.irm.spike

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

/**
 * IRM-005 / V01 —— **判定与统计口径**（纯 JVM）。
 *
 * 这个文件回答审计的两条 P1：
 *
 * * **F01**：`actualId == word.id` 不再作为"命中了正确正文 occurrence"的充分证明。
 *   判定必须同时成立：(a) 施测点来自**预注册正文 oracle**（设备侧字符 Range 的几何）；
 *   (b) 该点下的正文字符由 `caretRangeFromPoint` 独立测出、且属于目标字符区间；
 *   (c) 回传 id 等于目标。缺 (b) 时即使 (c) 成立也只记 [Verdict.CALLBACK_ONLY] ——
 *   这正是旧口径的盲区；歧义（施测点同时落在多个真实目标的字符区间里）一律显式失败。
 *
 * * **F02**：准确率用**预注册固定分母**（[Bucket.accuracyFixed]），`NOT_PROBED` 单列且
 *   不改变分母；反向控制只把"**完全没有激活**"算正确拒绝（误中另一个词单列）；
 *   并把"装饰回调是否工作 / occurrence 是否正确 / 可见性 / UX 与性能"拆成四栏独立结论，
 *   不再用一个总 GO 覆盖。
 *
 * 本文件不引用 android.* / androidx.* / org.readium.*，编排层可脱离设备复核口径。
 */
class Irm005OracleTally(
    private val oracle: OracleTable,
    private val expectedTable: ExpectedWordsTable,
) {

    // ------------------------------------------------------------------ 枚举

    enum class Verdict {
        /** 施测点落在目标字符区间内、caret 独立确认、且回传 id 正确。 */
        VERIFIED,

        /** 回传 id 正确，但施测点没有被独立证明落在目标字符区间上（旧口径的盲区）。 */
        CALLBACK_ONLY,

        /** 回传了另一个真实词（或未落在目标区间）—— 显式失败。 */
        WRONG_TARGET,

        /** 施测点同时落在 ≥2 个真实目标的字符区间内 —— 显式失败，绝不冒充 EXACT。 */
        AMBIGUOUS,

        /** 施测点没落在目标字符区间上（标定漂移 / 页面与 oracle 不一致）—— 显式失败。 */
        TAP_DRIFT,

        /**
         * **输入保真失败**：页面收到回来的点与我们请求的点差了超过 [TAP_POINT_TOLERANCE_CSS]，
         * 且该次施测所用的**标定本身就是可疑的**（见 [CalibrationEvidence.suspect]）。
         *
         * 与 [TAP_DRIFT] 的区别是本轮真机复跑逼出来的：
         * - [TAP_DRIFT] = 标定可信，但点仍然没落到目标字符上 → **被测对象/几何行为问题**；
         * - `CALIBRATION_SUSPECT` = 标定退化导致整组同向偏移 → **测试工具问题**。
         *
         * 两者必须能分开，否则"标定坏了"会被写成"reader 漂移了"，真机报告会指错方向。
         * 这一类比 [CALLBACK_ONLY] 更彻底：它连"动作是否命中目标"都还没被证明。
         */
        CALIBRATION_SUSPECT,

        /** 施测点正确，但 Readium 没有回传任何装饰激活 —— 显式失败。 */
        NO_EVENT,

        /** oracle 在当前 DOM 上无法建立目标字符区间（含 caret 探针不可用）—— 无法测量，单列。 */
        ORACLE_UNMEASURABLE,

        /** 压根没测（未定位到 / 点击注入失败 / 视口外 / 没有 click 事件）—— 单列。 */
        NOT_PROBED,
    }

    enum class ControlVerdict {
        /** 正文里不存在这个词，Readium **既没有解析出装饰也没有激活** —— 唯一算"正确拒绝"的情形。 */
        CLEAN_REJECT,

        /**
         * 正文里不存在这个词，但 Readium **解析出了装饰**（只是这次触摸没激活它）。
         *
         * 这仍然是缺陷：按 ADR-0009（块边界=硬词边界），跨块拼出来的词不该被判定为可定位。
         * 旧口径只看"有没有被点中"，会把这个漏掉。
         */
        FALSE_MATCH_RESOLVED,

        /** 正文里不存在这个词，但该越界探针自己的装饰被激活了（读到了"不存在的词"）。 */
        FALSE_MATCH_SELF,

        /** 正文里不存在这个词，但点到了**另一个词**的装饰 —— 也没干净拒绝，显式失败。 */
        FALSE_MATCH_OTHER,

        NOT_PROBED,
    }

    // ------------------------------------------------------------------ 原始观测

    data class IrmRect(
        val left: Double,
        val top: Double,
        val right: Double,
        val bottom: Double,
        val width: Double,
        val height: Double,
        val centerX: Double,
        val centerY: Double,
    ) {
        fun contains(x: Double, y: Double, tolerance: Double = 0.5): Boolean =
            x >= left - tolerance && x <= right + tolerance &&
                y >= top - tolerance && y <= bottom + tolerance

        fun intersects(other: IrmRect): Boolean =
            left < other.right && other.left < right && top < other.bottom && other.top < bottom

        val isValid: Boolean get() = width > 0 && height > 0

        fun short(): String =
            "(%.1f,%.1f-%.1f,%.1f)".format(left, top, right, bottom)
    }

    /** 设备侧 `__irm005o.locate` 的结果。 */
    data class OracleLocate(
        val id: String,
        val matchKind: String,
        val reason: String?,
        val blockIndex: Int?,
        val blockTag: String?,
        val charStart: Int?,
        val charEnd: Int?,
        val surfaceInDom: String?,
        val contextOk: Boolean,
        /** `RAW` / `NORMALIZED` / `FAILED` —— 上下文是逐字符对上的还是靠空白规范化对上的。 */
        val contextMode: String?,
        val rects: List<IrmRect>,
        val point: Pair<Double, Double>?,
        val tapCharIndex: Int?,
        val blockCount: Int,
    ) {
        val measurable: Boolean get() = matchKind != "UNRESOLVED" && contextOk
    }

    /** 设备侧 `__irm005o.caretAt` 的结果。 */
    data class CaretProbe(
        val supported: Boolean,
        val blockIndex: Int?,
        val charOffset: Int?,
        val charText: String?,
    )

    /**
     * 本次施测所用的**屏幕坐标标定**证据（诊断 + 判定输入）。
     *
     * 为什么把它带进判定：2026-09-16 真机复跑里，complex-markup 一组 10 条全部被判 `TAP_DRIFT`，
     * 但真因是**标定采了一次坏样**（`offset=(-31.0,44.5)`，其余书全为 `offset=(1.0,61.4)`）
     * → 整组同向偏 `d≈(+12,+5)` CSS px。当时只能靠人工比对 logcat 的 `calib` 行才分清
     * "标定坏了" vs "reader 漂移了"。把它结构化带进 `Observation` 后，判定可以自动区分。
     *
     * [suspect] 的判据刻意保守：只在**标定采样退化**时才置位，不用"偏差大"来反推 ——
     * 否则会用结论去解释前提（循环论证）。`scale` 与 `offset` 都偏离其它组的经验值时才可疑。
     */
    data class CalibrationEvidence(
        /** 标定换算出的横向/纵向比例（屏幕 px / CSS px）。 */
        val scaleX: Double,
        val scaleY: Double,
        /** 标定换算出的偏移（屏幕 px）。 */
        val offsetX: Double,
        val offsetY: Double,
        /** AVD/真机正常标定都接近 `dpr`（2.25 或 2.75）—— 供人工核对。 */
        val guessDprX: Double,
        val guessDprY: Double,
        val cssViewportWidth: Double,
        val cssViewportHeight: Double,
        val devicePixelRatio: Double,
        /** 该次标定是否被判为可疑（见 [suspectReasons]）。 */
        val suspect: Boolean,
        val suspectReasons: List<String> = emptyList(),
    ) {
        fun short(): String =
            "scale=%.4fx%.4f offset=(%.1f,%.1f)".format(scaleX, scaleY, offsetX, offsetY) +
                (if (suspect) " SUSPECT[${suspectReasons.joinToString(",")}]" else "")

        companion object {
            /**
             * 标定自洽性检查：`scale` 必须接近 `dpr`，且 `offset` 必须是非负的合理小量
             * （webView 在窗口内的左上角位置，正常为个位数到数十 px）。
             *
             * 判据来源（真机实测，2026-09-16）：
             * - 正常：`scale=2.2500 offset=(1.0,61.4)`（横屏）/ `offset=(1.8,60.8)`（竖屏）；
             * - 异常：`scale=2.2903 offset=(-31.0,44.5)` —— scale 偏离 dpr 约 1.8%，且 offset 深度为负。
             *
             * **offset 阈值为什么是 -8 而不是 -1**（2026-09-16 fault-injection 实测修正）：
             * 初版写 `offset < -1`，结果一组**完全健康**的标定算出 `offsetX=-1.1`（scale 只偏 0.16%），
             * 被误判成可疑 —— 那是浮点/取整噪声，不是物理不可能。
             * 真机真实坏样是 `-31.0`，与噪声差一个数量级。
             * 阈值取 -8：既能抓住真实的深度负偏移，又不会把 ±几 px 的取整误差当成工具故障。
             *
             * **宁可多报可疑，也不要漏**——可疑只是单列，不影响分子分母。
             */
            fun of(
                scaleX: Double,
                scaleY: Double,
                offsetX: Double,
                offsetY: Double,
                guessDprX: Double,
                guessDprY: Double,
                cssViewportWidth: Double,
                cssViewportHeight: Double,
                devicePixelRatio: Double,
            ): CalibrationEvidence {
                val reasons = ArrayList<String>()
                val scaleTol = 0.01
                if (guessDprX > 0 && abs(scaleX - guessDprX) / guessDprX > scaleTol) {
                    reasons += "scaleX偏离dpr(%.4f vs %.4f)".format(scaleX, guessDprX)
                }
                if (guessDprY > 0 && abs(scaleY - guessDprY) / guessDprY > scaleTol) {
                    reasons += "scaleY偏离dpr(%.4f vs %.4f)".format(scaleY, guessDprY)
                }
                // webView 左上角不可能在窗口左上角之外。阈值 -8 而非 -1：
                // 几 px 的负值是取整噪声（实测健康组出现过 -1.1），数十 px 才是采样失败。
                if (offsetX < OFFSET_SUSPECT_THRESHOLD) reasons += "offsetX深度为负(%.1f)".format(offsetX)
                if (offsetY < OFFSET_SUSPECT_THRESHOLD) reasons += "offsetY深度为负(%.1f)".format(offsetY)
                return CalibrationEvidence(
                    scaleX = scaleX, scaleY = scaleY,
                    offsetX = offsetX, offsetY = offsetY,
                    guessDprX = guessDprX, guessDprY = guessDprY,
                    cssViewportWidth = cssViewportWidth,
                    cssViewportHeight = cssViewportHeight,
                    devicePixelRatio = devicePixelRatio,
                    suspect = reasons.isNotEmpty(),
                    suspectReasons = reasons,
                )
            }
        }
    }

    data class Observation(
        val id: String,
        /** 非 null 表示"压根没施测成功"，原因点名。 */
        val notProbedReason: String?,
        val oracleLocate: OracleLocate?,
        /** 我们请求注入的 CSS 点（由 oracle 给出）。 */
        val requestedCssX: Double?,
        val requestedCssY: Double?,
        /** 页面自己在 capture 阶段记到的 click 坐标（CSS px）—— 证明这个点真的被页面收到。 */
        val tapCssX: Double?,
        val tapCssY: Double?,
        val caret: CaretProbe?,
        val actualId: String?,
        /** 施测点同时落在哪些**真实目标**的字符矩形内（含目标自己）。 */
        val ambiguousIds: List<String>,
        /** Readium 回传的 event.point（已按 dpr 换算成 CSS px），诊断用。 */
        val eventPointCss: Pair<Double, Double>?,
        /** 该目标的装饰自身矩形（CSS px）—— 只作诊断，绝不参与真值。 */
        val decorationRects: List<IrmRect>,
        /**
         * 该 id 的装饰元素是否真的出现在 DOM 里。
         *
         * 对越界控制项这是独立于"有没有被点中"的证据：
         * Readium 只要解析出了装饰，就已经把跨块拼词当成可定位词了。
         */
        val decorationPresent: Boolean = false,
        /**
         * 本次施测所用的屏幕坐标标定。**null 表示该次施测没做标定**（例如控制项直接取装饰中心）。
         *
         * 加这个字段是为了让判定能区分"标定退化"（测试工具问题）与"tap 漂移"（几何行为问题）——
         * 真机复跑证明这两者混在一起会把报告指错方向。
         */
        val calibration: CalibrationEvidence? = null,
        /**
         * 施测当时的排版列数（`column-count`）—— 本轮真机复跑的唯一自变量。
         *
         * 判据不依赖它，但**统计必须按它分列**：同一份代码在 1 列下达标、2 列下不达标，
         * 只报合并数字会给出虚假的安全感。
         */
        val columnCount: Int? = null,
    ) {
        val decorationOverlapsOracle: Boolean
            get() {
                val rects = oracleLocate?.rects.orEmpty()
                return decorationRects.any { d -> rects.any { o -> d.intersects(o) } }
            }
    }

    private val records = LinkedHashMap<String, Observation>()
    private val duplicates = ArrayList<String>()

    fun record(observation: Observation) {
        if (records.containsKey(observation.id)) {
            duplicates += "${observation.id}(第二次)"
            return
        }
        records[observation.id] = observation
    }

    fun observation(id: String): Observation? = records[id]

    fun observations(): List<Observation> = records.values.toList()

    // ------------------------------------------------------------------ 单点判定

    /** 判定一个 `IN_BLOCK` 目标。"先证伪、再认证"，缺任何一环都不给 [Verdict.VERIFIED]。 */
    fun classify(observation: Observation): Verdict {
        if (observation.notProbedReason != null) return Verdict.NOT_PROBED

        val locate = observation.oracleLocate ?: return Verdict.ORACLE_UNMEASURABLE
        if (!locate.measurable) return Verdict.ORACLE_UNMEASURABLE
        val point = locate.point ?: return Verdict.ORACLE_UNMEASURABLE

        // (a) 页面必须真的收到了我们请求的那个点（否则是标定/注入问题，不是 reader 问题）
        val tapX = observation.tapCssX
        val tapY = observation.tapCssY
        if (tapX == null || tapY == null) return Verdict.NOT_PROBED
        if (abs(tapX - point.first) > TAP_POINT_TOLERANCE_CSS ||
            abs(tapY - point.second) > TAP_POINT_TOLERANCE_CSS
        ) {
            // 区分两种"输入不保真"：
            //  - 标定本身可疑 → 这是**测试工具**的问题，不该记成被测对象的漂移；
            //  - 标定可信但点仍偏 → 才是真正的几何/tap 漂移。
            // 真机复跑（2026-09-16）complex-markup 全组 10 条 TD 的真因就是前者。
            val calib = observation.calibration
            return if (calib != null && calib.suspect) {
                Verdict.CALIBRATION_SUSPECT
            } else {
                Verdict.TAP_DRIFT
            }
        }

        // (b) 歧义：施测点同时落在多个真实目标的字符区间内 —— 显式失败，不允许记 VERIFIED
        if (observation.ambiguousIds.size > 1) return Verdict.AMBIGUOUS
        if (observation.ambiguousIds.size == 1 && observation.ambiguousIds.first() != observation.id) {
            return Verdict.WRONG_TARGET
        }

        // (c) 独立 caret 探针：浏览器说这个 CSS 点下面是哪个块的哪个字符？
        val caret = observation.caret
        if (caret == null || !caret.supported) return Verdict.ORACLE_UNMEASURABLE
        val caretOk = caret.blockIndex != null &&
            locate.blockIndex != null &&
            locate.charStart != null &&
            locate.charEnd != null &&
            caret.blockIndex == locate.blockIndex &&
            caret.charOffset != null &&
            caret.charOffset in locate.charStart..locate.charEnd
        if (!caretOk) return Verdict.TAP_DRIFT

        // (d) 到这里"动作命中了指定正文 occurrence"成立；再看回传身份
        return when (val actualId = observation.actualId) {
            null -> Verdict.NO_EVENT
            observation.id -> Verdict.VERIFIED
            else -> Verdict.WRONG_TARGET
        }
    }

    /**
     * 判定一个越界控制项（正文里不存在该 surface）。
     *
     * **只有"既没解析出装饰、也没有激活"才算正确拒绝** ——
     * 误中另一个词、乃至"解析出来了但这次没点中"，都不算干净拒绝（F01/F02 点名的那两处放水）。
     */
    fun classifyControl(observation: Observation): ControlVerdict {
        if (observation.notProbedReason != null) return ControlVerdict.NOT_PROBED
        val actual = observation.actualId
        return when {
            actual != null && actual == observation.id -> ControlVerdict.FALSE_MATCH_SELF
            actual != null -> ControlVerdict.FALSE_MATCH_OTHER
            observation.decorationPresent -> ControlVerdict.FALSE_MATCH_RESOLVED
            else -> ControlVerdict.CLEAN_REJECT
        }
    }

    // ------------------------------------------------------------------ 报告

    data class Bucket(
        val label: String,
        val denominatorExpected: Int,
        val verified: Int,
        val callbackOnly: Int,
        val wrongTarget: Int,
        val ambiguous: Int,
        val tapDrift: Int,
        val noEvent: Int,
        val oracleUnmeasurable: Int,
        val notProbed: Int,
        val detail: List<String>,
        /**
         * **输入保真失败（标定可疑）**：整组因标定退化而偏移 —— 测试工具问题，不是被测对象问题。
         *
         * 单列且**不进 `explicitFailures`**：它既不算被测对象的失败，也不算通过，
         * 而是"这一组的结论因工具问题作废"。若把它并进 DRIFT，真机报告会把测试工具的问题
         * 写成产品缺陷（2026-09-16 complex-markup 全组 10 条就是这样被误读的）。
         */
        val calibrationSuspect: Int = 0,
        /**
         * **按排版列数分列**（`column-count`）。空 map 表示本轮没有列数信息。
         *
         * 这是 2026-09-16 真机复跑逼出来的硬要求：同一份代码、同一份 APK、同一个 oracle，
         * `column-count=1` 时 softHyphen 4/4、`=2` 时 2/4，且**失败位置会换人**。
         * 合并报一个数字会给出虚假的安全感 —— 达标的那一列掩盖了不达标的那一列。
         */
        val perColumnCount: Map<String, Bucket> = emptyMap(),
    ) {
        /** **预注册固定分母**口径 —— 唯一可以对外报的准确率；分母不随漏测缩小。 */
        fun accuracyFixed(): Double? =
            if (denominatorExpected == 0) null else verified.toDouble() / denominatorExpected

        /** 条件口径（只在真正施测成功的样本里算），仅用于诊断，**不作为门槛**。 */
        fun accuracyWithinProbed(): Double? {
            val denom = verified + callbackOnly + wrongTarget + ambiguous + tapDrift + noEvent
            return if (denom == 0) null else verified.toDouble() / denom
        }

        val probed: Int get() = verified + callbackOnly + wrongTarget + ambiguous + tapDrift + noEvent

        /**
         * 显式失败的项数（歧义 / 错目标 / 漂移 / 无事件 / 只认证了装饰 id）。
         *
         * **不含 [calibrationSuspect]** —— 那一类是"工具坏了所以这组结论作废"，不是被测对象的失败。
         */
        val explicitFailures: Int get() = callbackOnly + wrongTarget + ambiguous + tapDrift + noEvent

        /** 这一组的结论是否因标定退化而**整体不可用**。 */
        val invalidatedByCalibration: Boolean get() = calibrationSuspect > 0

        fun oneLine(): String =
            "$label 分母=$denominatorExpected 施测=$probed VERIFIED=$verified " +
                "CALLBACK_ONLY=$callbackOnly WRONG=$wrongTarget AMBIGUOUS=$ambiguous " +
                "DRIFT=$tapDrift CALIB_SUSPECT=$calibrationSuspect NO_EVENT=$noEvent " +
                "无法测量=$oracleUnmeasurable 未测=$notProbed " +
                "accFixed=${fmt(accuracyFixed())} accProbed=${fmt(accuracyWithinProbed())}"
    }

    data class ControlBucket(
        val label: String,
        val denominatorExpected: Int,
        val cleanReject: Int,
        val falseMatchResolved: Int,
        val falseMatchSelf: Int,
        val falseMatchOther: Int,
        val notProbed: Int,
        val detail: List<String>,
    ) {
        /** 干净拒绝率：只有"既没解析出装饰、也没有激活"才算通过。 */
        fun cleanRejectRate(): Double? =
            if (denominatorExpected == 0) null else cleanReject.toDouble() / denominatorExpected

        fun oneLine(): String =
            "$label 分母=$denominatorExpected 干净拒绝=$cleanReject " +
                "仅解析出装饰=$falseMatchResolved 误中自身=$falseMatchSelf 误中他词=$falseMatchOther " +
                "未测=$notProbed cleanRejectRate=${fmt(cleanRejectRate())}"
    }

    /** 能力分栏：**不要用一栏覆盖另一栏**（F02 直接要求）。 */
    data class CapabilityFinding(
        val capability: String,
        /** `PASS` / `PARTIAL` / `FAIL` / `NOT_MEASURED_IN_V01` / `INCONCLUSIVE` */
        val status: String,
        val numerator: Int?,
        val denominator: Int?,
        val note: String,
    )

    data class Report(
        val overall: Bucket,
        val perBook: Map<String, Bucket>,
        val perRiskCategory: Map<String, Bucket>,
        val control: ControlBucket,
        val capability: List<CapabilityFinding>,
        val duplicates: List<String>,
    )

    fun report(scope: String?): Report {
        val ids = scopeIds(scope)
        val overall = bucket(scope ?: "ALL", ids)
        val perBook = ids.groupBy { oracle.byId(it)?.bookId ?: "?" }
            .mapValues { (book, list) -> bucket(book, list) }
        val perRisk = ids.groupBy { expectedTable.byId(it)?.riskCategory ?: "?" }
            .mapValues { (risk, list) -> bucket(risk, list) }
        val controlIds = oracle.v01.controlSet.filter { scope == null || oracle.byId(it)?.bookId == scope }
        val control = controlBucket(scope ?: "ALL", controlIds)

        val capability = listOf(
            CapabilityFinding(
                capability = "装饰回调是否工作（真实触摸 → onDecorationActivated）",
                status = if (overall.probed > 0) "PASS" else "INCONCLUSIVE",
                numerator = overall.probed,
                denominator = overall.denominatorExpected + overall.notProbed,
                note = "只回答\"有没有拿到 Readium 回调\"，与 occurrence 是否正确互相独立；不得用作 occurrence 结论",
            ),
            CapabilityFinding(
                capability = "正确 occurrence 是否命中（预注册正文 oracle + caret 探针）",
                status = when {
                    overall.probed == 0 -> "INCONCLUSIVE"
                    // 标定退化会让整组结论作废 → 不能报 PASS/PARTIAL，只能报 INCONCLUSIVE 并点名原因。
                    overall.invalidatedByCalibration && overall.verified == 0 -> "INCONCLUSIVE"
                    overall.verified == 0 -> "FAIL"
                    overall.explicitFailures > 0 || overall.oracleUnmeasurable > 0 || overall.notProbed > 0 -> "PARTIAL"
                    else -> "PASS"
                },
                numerator = overall.verified,
                denominator = overall.denominatorExpected,
                note = buildString {
                    append("分子=VERIFIED；分母=预注册固定分母。本栏不构成 GO/NO-GO 结论")
                    if (overall.calibrationSuspect > 0) {
                        append("。⚠️ 其中 ")
                        append(overall.calibrationSuspect)
                        append(" 条因**标定退化**被判 CALIB_SUSPECT（测试工具问题，不计入被测对象的失败），")
                        append("该组结论应视为不可用而非失败")
                    }
                },
            ),
            CapabilityFinding(
                capability = "跨排版（column-count）是否一致达标",
                status = when {
                    overall.perColumnCount.isEmpty() -> "NOT_MEASURED_IN_V01"
                    overall.perColumnCount.size < 2 -> "INCONCLUSIVE"
                    // 只要有任一列不达标（存在显式失败、漏测、或整列被标定作废），就不给 PASS。
                    overall.perColumnCount.values.any {
                        it.explicitFailures > 0 || it.notProbed > 0 ||
                            it.oracleUnmeasurable > 0 || it.invalidatedByCalibration
                    } -> "FAIL"
                    else -> "PASS"
                },
                // 没测到就必须是 null，**不是 0** —— 与 `UNOBSERVED = score == null` 同一条铁律：
                // 把"没有数据"写成 0 会被下游读成"0 列达标"。
                numerator = if (overall.perColumnCount.isEmpty()) {
                    null
                } else {
                    overall.perColumnCount.values.count { it.accuracyFixed() == 1.0 }
                },
                denominator = if (overall.perColumnCount.isEmpty()) null else overall.perColumnCount.size,
                note = buildString {
                    append("分子=accuracyFixed 恰好 1.0 的列数。")
                    overall.perColumnCount.forEach { (col, b) ->
                        append("\n     col=").append(col).append(" ").append(b.oneLine())
                    }
                    if (overall.perColumnCount.size < 2) {
                        append("\n     ⚠️ 只有一列或没有列数信息 → 无法判断跨排版是否一致，不可外推。")
                    }
                    append("\n     ⚠️ 本栏是 2026-09-16 真机复跑新增：单列达标会掩盖双列不达标。")
                },
            ),
            CapabilityFinding(
                capability = "被动可见性是否合格（enter / ratio change / exit / 连续 dwell）",
                status = "NOT_MEASURED_IN_V01",
                numerator = null,
                denominator = null,
                note = "V01 不测可见性；该能力待 V02，不得用本轮结果代替",
            ),
            CapabilityFinding(
                capability = "UX 与性能是否合格（链接/复制/内存/长章可交互时延）",
                status = "NOT_MEASURED_IN_V01",
                numerator = null,
                denominator = null,
                note = "V01 不测 UX/性能；该能力待 V03，不得用本轮结果代替",
            ),
        )

        return Report(
            overall = overall,
            perBook = perBook,
            perRiskCategory = perRisk,
            control = control,
            capability = capability,
            duplicates = duplicates.toList(),
        )
    }

    private fun scopeIds(scope: String?): List<String> {
        val main = oracle.v01.mainSet
        return if (scope == null) main else main.filter { oracle.byId(it)?.bookId == scope }
    }

    private fun bucket(label: String, ids: List<String>): Bucket {
        var verified = 0
        var callbackOnly = 0
        var wrong = 0
        var ambiguous = 0
        var drift = 0
        var calibSuspect = 0
        var noEvent = 0
        var unmeasurable = 0
        var notProbed = 0
        val detail = ArrayList<String>()
        ids.forEach { id ->
            val obs = records[id]
            if (obs == null) {
                notProbed += 1
                detail += "$id(无记录)"
                return@forEach
            }
            when (classify(obs)) {
                Verdict.VERIFIED -> verified += 1
                Verdict.CALLBACK_ONLY -> { callbackOnly += 1; detail += "$id(CALLBACK_ONLY actual=${obs.actualId})" }
                Verdict.WRONG_TARGET -> { wrong += 1; detail += "$id(WRONG_TARGET actual=${obs.actualId} amb=${obs.ambiguousIds})" }
                Verdict.AMBIGUOUS -> { ambiguous += 1; detail += "$id(AMBIGUOUS ${obs.ambiguousIds})" }
                Verdict.TAP_DRIFT -> {
                    drift += 1
                    detail += "$id(TAP_DRIFT tap=(${obs.tapCssX},${obs.tapCssY}) " +
                        "point=${obs.oracleLocate?.point} caret=[${obs.caret?.blockIndex}:${obs.caret?.charOffset}] " +
                        "oracle=[${obs.oracleLocate?.blockIndex}:${obs.oracleLocate?.charStart}-${obs.oracleLocate?.charEnd}] " +
                        "calib=${obs.calibration?.short()})"
                }
                Verdict.CALIBRATION_SUSPECT -> {
                    calibSuspect += 1
                    detail += "$id(CALIBRATION_SUSPECT calib=${obs.calibration?.short()} " +
                        "reasons=${obs.calibration?.suspectReasons} tap=(${obs.tapCssX},${obs.tapCssY}) " +
                        "point=${obs.oracleLocate?.point})"
                }
                Verdict.NO_EVENT -> { noEvent += 1; detail += "$id(NO_EVENT)" }
                Verdict.ORACLE_UNMEASURABLE -> {
                    unmeasurable += 1
                    detail += "$id(UNMEASURABLE kind=${obs.oracleLocate?.matchKind} reason=${obs.oracleLocate?.reason} " +
                        "ctx=${obs.oracleLocate?.contextOk} caretSupported=${obs.caret?.supported})"
                }
                Verdict.NOT_PROBED -> { notProbed += 1; detail += "$id(NOT_PROBED ${obs.notProbedReason})" }
            }
        }
        // 按排版列数分列 —— 不传 columnCount 的项归入 "?"，不隐藏。
        val byColumn = ids.groupBy { records[it]?.columnCount?.toString() ?: "?" }
            .filterKeys { it != "?" }
            .mapValues { (col, list) -> bucketByColumn("${label}@col$col", list) }
        return Bucket(
            label = label,
            denominatorExpected = ids.size,
            verified = verified,
            callbackOnly = callbackOnly,
            wrongTarget = wrong,
            ambiguous = ambiguous,
            tapDrift = drift,
            noEvent = noEvent,
            oracleUnmeasurable = unmeasurable,
            notProbed = notProbed,
            detail = detail,
            calibrationSuspect = calibSuspect,
            perColumnCount = byColumn,
        )
    }

    /**
     * 单列分组用：与 [bucket] 同样的累加，但**不再递归分列**（避免自引用）。
     *
     * 抽出来是因为 [bucket] 现在会调它，两者必须保持同一套判定口径 ——
     * 复制一份 if 链最容易腐烂成两套口径。
     */
    private fun bucketByColumn(label: String, ids: List<String>): Bucket {
        var verified = 0
        var callbackOnly = 0
        var wrong = 0
        var ambiguous = 0
        var drift = 0
        var calibSuspect = 0
        var noEvent = 0
        var unmeasurable = 0
        var notProbed = 0
        ids.forEach { id ->
            val obs = records[id]
            if (obs == null) { notProbed += 1; return@forEach }
            when (classify(obs)) {
                Verdict.VERIFIED -> verified += 1
                Verdict.CALLBACK_ONLY -> callbackOnly += 1
                Verdict.WRONG_TARGET -> wrong += 1
                Verdict.AMBIGUOUS -> ambiguous += 1
                Verdict.TAP_DRIFT -> drift += 1
                Verdict.CALIBRATION_SUSPECT -> calibSuspect += 1
                Verdict.NO_EVENT -> noEvent += 1
                Verdict.ORACLE_UNMEASURABLE -> unmeasurable += 1
                Verdict.NOT_PROBED -> notProbed += 1
            }
        }
        return Bucket(
            label = label,
            denominatorExpected = ids.size,
            verified = verified,
            callbackOnly = callbackOnly,
            wrongTarget = wrong,
            ambiguous = ambiguous,
            tapDrift = drift,
            noEvent = noEvent,
            oracleUnmeasurable = unmeasurable,
            notProbed = notProbed,
            detail = emptyList(),
            calibrationSuspect = calibSuspect,
        )
    }

    private fun controlBucket(label: String, ids: List<String>): ControlBucket {
        var clean = 0
        var resolved = 0
        var self = 0
        var other = 0
        var notProbed = 0
        val detail = ArrayList<String>()
        ids.forEach { id ->
            val obs = records[id]
            if (obs == null) {
                notProbed += 1
                detail += "$id(无记录)"
                return@forEach
            }
            when (classifyControl(obs)) {
                ControlVerdict.CLEAN_REJECT -> clean += 1
                ControlVerdict.FALSE_MATCH_RESOLVED -> { resolved += 1; detail += "$id(FALSE_MATCH_RESOLVED 装饰存在但本次未激活)" }
                ControlVerdict.FALSE_MATCH_SELF -> { self += 1; detail += "$id(FALSE_MATCH_SELF)" }
                ControlVerdict.FALSE_MATCH_OTHER -> { other += 1; detail += "$id(FALSE_MATCH_OTHER actual=${obs.actualId})" }
                ControlVerdict.NOT_PROBED -> { notProbed += 1; detail += "$id(NOT_PROBED ${obs.notProbedReason})" }
            }
        }
        return ControlBucket(
            label = label,
            denominatorExpected = ids.size,
            cleanReject = clean,
            falseMatchResolved = resolved,
            falseMatchSelf = self,
            falseMatchOther = other,
            notProbed = notProbed,
            detail = detail,
        )
    }

    companion object {
        /** 页面报回的点击点与 oracle 点的允许偏差（CSS px）。超了就是标定问题，不是 reader 问题。 */
        const val TAP_POINT_TOLERANCE_CSS = 3.0

        /**
         * `offset` 低于此值即判"标定采样失败"（屏幕 px）。
         *
         * 为什么是 -8 而不是 -1（2026-09-16 fault-injection 实测修正）：
         * 一组**完全健康**的标定（`scale` 只偏离 dpr 0.16%）算出了 `offsetX=-1.1` ——
         * 那是采样点的取整/浮点噪声，不是"webView 跑到窗口外面去了"。
         * 真机真实坏样是 `-31.0`，与噪声差一个数量级。取 -8 兼顾两者。
         */
        const val OFFSET_SUSPECT_THRESHOLD = -8.0

        fun fmt(value: Double?): String = if (value == null) "null" else "%.4f".format(value)
    }
}

// --------------------------------------------------------------------------- 设备侧 JSON 解析

/**
 * 把设备侧 JS 的返回值解析成纯 JVM 模型。
 *
 * 放在这里，是为了让 androidTest **只施测、不判定**：判定口径全部集中在
 * [Irm005OracleTally]，可在本机单测里复核。
 */
object OracleJsParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parseElements(raw: String?): List<JsonElement> {
        if (raw == null) return emptyList()
        return runCatching { json.parseToJsonElement(raw).jsonArray.toList() }.getOrElse { emptyList() }
    }

    fun rects(element: JsonElement?): List<Irm005OracleTally.IrmRect> {
        if (element == null || element is JsonNull) return emptyList()
        return runCatching { element.jsonArray }.getOrElse { return emptyList() }.mapNotNull { e ->
            runCatching {
                val o = e.jsonObject
                Irm005OracleTally.IrmRect(
                    left = o.dbl("left"),
                    top = o.dbl("top"),
                    right = o.dbl("right"),
                    bottom = o.dbl("bottom"),
                    width = o.dbl("width"),
                    height = o.dbl("height"),
                    centerX = o.dbl("centerX"),
                    centerY = o.dbl("centerY"),
                )
            }.getOrNull()
        }
    }

    fun locate(raw: String?): Irm005OracleTally.OracleLocate? {
        if (raw == null) return null
        return runCatching {
            val o = json.parseToJsonElement(raw).jsonObject
            val pointObj = o["point"]?.let { if (it is JsonNull) null else it.jsonObject }
            Irm005OracleTally.OracleLocate(
                id = o.str("id").orEmpty(),
                matchKind = o.str("matchKind").orEmpty(),
                reason = o.str("reason"),
                blockIndex = o["blockIndex"]?.jsonPrimitive?.intOrNull,
                blockTag = o.str("blockTag"),
                charStart = o["charStart"]?.jsonPrimitive?.intOrNull,
                charEnd = o["charEnd"]?.jsonPrimitive?.intOrNull,
                surfaceInDom = o.str("surfaceInDom"),
                contextOk = o.str("contextOk")?.toBoolean() ?: false,
                contextMode = o.str("contextMode"),
                rects = rects(o["rects"]),
                point = if (pointObj == null) null
                else (pointObj.dbl("x")) to (pointObj.dbl("y")),
                tapCharIndex = o["tapCharIndex"]?.jsonPrimitive?.intOrNull,
                blockCount = o["blockCount"]?.jsonPrimitive?.intOrNull ?: 0,
            )
        }.getOrNull()
    }

    fun caret(raw: String?): Irm005OracleTally.CaretProbe? {
        if (raw == null) return null
        return runCatching {
            val o = json.parseToJsonElement(raw).jsonObject
            Irm005OracleTally.CaretProbe(
                supported = o.str("supported")?.toBoolean() ?: false,
                blockIndex = o["blockIndex"]?.jsonPrimitive?.intOrNull,
                charOffset = o["charOffset"]?.jsonPrimitive?.intOrNull,
                charText = o.str("charText"),
            )
        }.getOrNull()
    }

    /**
     * `viewportInfo()` 的返回 —— 只取判定/分列需要的那几项。
     *
     * `columnCount` 是 `window.getComputedStyle(document.documentElement)` 的
     * `column-count`（字符串形式，可能是 `"auto"` / `"1"` / `"2"`），
     * 解析失败时给 `null`，**不要猜 1**（猜了会把"不知道"伪装成"单列"）。
     */
    data class ViewportInfo(
        val innerWidth: Double?,
        val innerHeight: Double?,
        val devicePixelRatio: Double?,
        val columnCount: Int?,
        val rawColumnCount: String?,
        val blockCount: Int?,
    )

    fun viewportInfo(raw: String?): ViewportInfo? {
        if (raw == null) return null
        return runCatching {
            val o = json.parseToJsonElement(raw).jsonObject
            val ccRaw = o.str("columnCount")
            ViewportInfo(
                innerWidth = o["innerWidth"]?.jsonPrimitive?.doubleOrNull,
                innerHeight = o["innerHeight"]?.jsonPrimitive?.doubleOrNull,
                devicePixelRatio = o["devicePixelRatio"]?.jsonPrimitive?.doubleOrNull,
                // 只接受纯数字；"auto" 或多列时浏览器可能返回 "auto"（见 report §9.1）。
                columnCount = ccRaw?.trim()?.toIntOrNull(),
                rawColumnCount = ccRaw,
                blockCount = o["blockCount"]?.jsonPrimitive?.intOrNull,
            )
        }.getOrNull()
    }

    /** `oracleRects` 的返回：id -> 字符矩形列表。 */
    fun oracleRectsById(raw: String?): Map<String, List<Irm005OracleTally.IrmRect>> {
        if (raw == null) return emptyMap()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray.associate { e ->
                val o = e.jsonObject
                o.str("id").orEmpty() to rects(o["rects"])
            }
        }.getOrElse { emptyMap() }
    }

    /** `blocks()` 的返回，只用于诊断（块索引对不上时定位差异）。 */
    fun blockInventory(raw: String?): String {
        if (raw == null) return "null"
        return runCatching {
            val arr = json.parseToJsonElement(raw).jsonArray
            arr.joinToString(" | ") { e ->
                val o = e.jsonObject
                "[${o["i"]?.jsonPrimitive?.intOrNull}]${o.str("tag")}:${o["rawLen"]?.jsonPrimitive?.intOrNull}=" +
                    (o.str("prefix") ?: "")
            }
        }.getOrElse { raw.take(300) }
    }

    private fun JsonObject.str(key: String): String? {
        val v = this[key] ?: return null
        if (v is JsonNull) return null
        return runCatching { v.jsonPrimitive.content }.getOrNull()
    }

    private fun JsonObject.dbl(key: String): Double =
        this[key]?.jsonPrimitive?.doubleOrNull ?: Double.NaN
}
