package com.irm.irm.spike

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * IRM-005 / V01 的**本机**口径核实（不跑设备、不跑 instrumentation）。
 *
 * 存在的唯一理由与 `Irm005AccountingTest` 相同（iron-rules 三.5）：子 Agent 报"全绿"时，
 * 编排层必须能脱离设备复核判定口径。这里锁死三件事：
 *
 * 1. **oracle 没有被改动**（sha256 钉子 + 条数 + 预注册分母自洽）。
 * 2. **F01 的判定不放过任何一种"看起来对但没证明对"的情形**：
 *    只认证装饰 id（CALLBACK_ONLY）、歧义（AMBIGUOUS）、漂移（TAP_DRIFT）、
 *    无事件（NO_EVENT）、无法测量（ORACLE_UNMEASURABLE）都**不许**记 VERIFIED。
 * 3. **F02 的两处分母/反向控制口径**：漏测不缩小分母；"误中另一个词"和
 *    "只解析出装饰但没点中"都不算干净拒绝。
 */
class Irm005OracleTallyTest {

    // ---------------------------------------------------------------- oracle 钉子与自洽

    @Test
    fun oracle_assetMatchesPinAndIsSelfConsistent() {
        val raw = Irm005TestFiles.read(Irm005TestFiles.ORACLE_ASSET)
        println("[evidence] oracle sha256=${Irm005TestFiles.sha256(raw)} pin=${Irm005TruthPins.ORACLE_SHA256}")

        // 钉子必须真的能拦住漂移：多一个空白字符就得硬失败。
        Irm005TruthPins.verifyOracle(raw)
        val drifted = runCatching { Irm005TruthPins.verifyOracle(raw + " ") }.exceptionOrNull()
        println("[evidence] oracle pin drift -> ${drifted?.message?.take(120)}")
        assertTrue("oracle 漂移时必须硬失败", drifted is IllegalStateException)

        val table = OracleParser.parse(raw)
        assertEquals(Irm005TruthPins.ORACLE_ENTRY_COUNT, table.entries.size)
        val inBlock = table.entries.count { it.isInBlock }
        val cross = table.entries.count { it.isCrossBlockOnly }
        println("[evidence] oracle inBlock=$inBlock crossBlockOnly=$cross v01main=${table.v01.mainDenominator}")
        assertEquals(96, inBlock)
        assertEquals(4, cross)
        assertEquals("预注册主分母必须等于 IN_BLOCK 条数", 96, table.v01.mainDenominator)
        assertEquals(4, table.v01.controlDenominator)
        assertEquals(setOf("s033", "s034", "s035", "s036"), table.v01.controlSet.toSet())

        // 跨块控制项必须点明"surface 被劈开的两块"，否则"正文里不存在"这个结论没有依据。
        table.v01.controlSet.forEach { id ->
            val entry = table.byId(id)!!
            assertNotNull("$id 缺少 boundaryBlocks", entry.boundaryBlocks)
            assertNotNull("$id 缺少 splitIndexInSurface", entry.splitIndexInSurface)
            assertNull("$id 不应有块内偏移", entry.blockIndex)
        }
        // 主分母条目必须都有块内字符区间。
        table.v01.mainSet.forEach { id ->
            val entry = table.byId(id)!!
            assertTrue("$id 应当是 IN_BLOCK", entry.isInBlock)
            assertNotNull(entry.blockIndex)
            assertNotNull(entry.charStart)
            assertEquals("$id 的源切片必须与 surface 逐字符一致", entry.surface, entry.sourceSlice)
        }
    }

    @Test
    fun oracle_mainSetMatchesTruthTableDenominator() {
        val oracle = OracleParser.parse(Irm005TestFiles.read(Irm005TestFiles.ORACLE_ASSET))
        val synthetic = ExpectedWordsParser.parse(Irm005TestFiles.read(Irm005TestFiles.CORPUS_SYNTHETIC))
        val baseline = ExpectedWordsParser.parse(Irm005TestFiles.read(Irm005TestFiles.CORPUS_BASELINE))

        val syntheticMain = oracle.v01.mainSet.filter { it.startsWith("s") }
        val baselineMain = oracle.v01.mainSet.filter { it.startsWith("w") }
        println("[evidence] v01 synthetic=${syntheticMain.size} baseline=${baselineMain.size}")

        assertEquals(
            "synthetic 主分母必须与真值表分母（现有效门槛的 N=32）一致",
            synthetic.denominator.map { it.id }.toSet(),
            syntheticMain.toSet(),
        )
        assertEquals(64, baselineMain.size)
        assertEquals(baseline.denominator.map { it.id }.toSet(), baselineMain.toSet())
    }

    // ---------------------------------------------------------------- F01：判定

    @Test
    fun verifiedRequiresOracleCaretAndCallbackToAgree() {
        val tally = tally()
        // 全部一致 → VERIFIED
        tally.record(observation("s001", actualId = "s001"))
        assertEquals(Irm005OracleTally.Verdict.VERIFIED, tally.classify(tally.observation("s001")!!))
    }

    @Test
    fun callbackIdAloneIsNotEnough() {
        val tally = tally()
        // 回传 id 正确，但施测点没被独立证明落在目标字符区间上 → 旧口径的盲区
        tally.record(observation("s001", actualId = "s001", caretBlock = 99))
        assertEquals(Irm005OracleTally.Verdict.TAP_DRIFT, tally.classify(tally.observation("s001")!!))

        val tally2 = tally()
        tally2.record(observation("s001", actualId = "s001", caretSupported = false))
        assertEquals(Irm005OracleTally.Verdict.ORACLE_UNMEASURABLE, tally2.classify(tally2.observation("s001")!!))
    }

    @Test
    fun ambiguousPointNeverCountsAsVerified() {
        val tally = tally()
        // 就算回传 id 正确，只要施测点同时落在两个真实目标的字符区间里，也必须显式失败
        tally.record(observation("s001", actualId = "s001", ambiguous = listOf("s001", "s002")))
        assertEquals(Irm005OracleTally.Verdict.AMBIGUOUS, tally.classify(tally.observation("s001")!!))
    }

    @Test
    fun wrongTargetAndNoEventAreExplicitFailures() {
        val tally = tally()
        tally.record(observation("s001", actualId = "s018"))
        assertEquals(Irm005OracleTally.Verdict.WRONG_TARGET, tally.classify(tally.observation("s001")!!))

        val tally2 = tally()
        tally2.record(observation("s001", actualId = null))
        assertEquals(Irm005OracleTally.Verdict.NO_EVENT, tally2.classify(tally2.observation("s001")!!))
    }

    @Test
    fun unmeasurableOracleAndTapDriftAreSeparated() {
        val tally = tally()
        tally.record(observation("s001", actualId = "s001", matchKind = "UNRESOLVED"))
        assertEquals(Irm005OracleTally.Verdict.ORACLE_UNMEASURABLE, tally.classify(tally.observation("s001")!!))

        val tally2 = tally()
        tally2.record(observation("s001", actualId = "s001", contextOk = false))
        assertEquals(Irm005OracleTally.Verdict.ORACLE_UNMEASURABLE, tally2.classify(tally2.observation("s001")!!))

        // 页面报回的点击点与 oracle 点差得很远 → 标定问题，显式失败而不是算命中
        val tally3 = tally()
        tally3.record(observation("s001", actualId = "s001", tapX = 500.0))
        assertEquals(Irm005OracleTally.Verdict.TAP_DRIFT, tally3.classify(tally3.observation("s001")!!))
    }

    @Test
    fun notProbedIsListedAndNeverBecomesAFailureOrAPass() {
        val tally = tally()
        tally.record(observation("s001", actualId = "s001", notProbedReason = "OFF_VIEWPORT"))
        val report = tally.report("high-risk")
        println("[evidence] ${report.overall.oneLine()}")
        // 固定分母下：1 条点名未测 + 31 条无记录，**全部**记未测，且不算失败也不算通过
        assertEquals(32, report.overall.notProbed)
        assertEquals(0, report.overall.verified)
        assertEquals(0, report.overall.explicitFailures)
        assertTrue(report.overall.detail.any { it.contains("s001") && it.contains("OFF_VIEWPORT") })
    }

    // ---------------------------------------------------------------- F02：分母

    @Test
    fun fixedDenominatorDoesNotShrinkWhenSamplesAreMissing() {
        val tally = tally()
        tally.record(observation("s001", actualId = "s001"))
        tally.record(observation("s002", actualId = null, notProbedReason = "OFF_VIEWPORT"))

        val report = tally.report("high-risk")
        println("[evidence] fixed denominator -> ${report.overall.oneLine()}")

        // 固定分母 = 预注册 32，漏测**不缩分母**：所以 1/32 而不是 1/1
        assertEquals(32, report.overall.denominatorExpected)
        assertEquals(1.0 / 32.0, report.overall.accuracyFixed()!!, 1e-9)
        assertEquals("条件口径只作诊断，不能当门槛", 1.0, report.overall.accuracyWithinProbed()!!, 1e-9)
    }

    @Test
    fun noSamplesAtAllReportNullNotHundredPercent() {
        val report = tally().report("high-risk")
        println("[evidence] empty -> ${report.overall.oneLine()}")
        assertEquals(32, report.overall.denominatorExpected)
        assertEquals(32, report.overall.notProbed)
        assertEquals(0.0, report.overall.accuracyFixed()!!, 1e-9)
        assertNull(report.overall.accuracyWithinProbed())
    }

    // ---------------------------------------------------------------- F02：反向控制

    @Test
    fun crossBlockControlOnlyCleanRejectWhenNothingWasResolvedOrActivated() {
        val tally = tally()
        // s033：既没解析出装饰也没激活 → 唯一算通过的情形
        tally.record(control("s033", actualId = null, decorationPresent = false))
        // s034：解析出了装饰，但这次没点中 → 仍是缺陷（旧口径会漏掉）
        tally.record(control("s034", actualId = null, decorationPresent = true))
        // s035：自己的装饰被激活
        tally.record(control("s035", actualId = "s035"))
        // s036：误中另一个词
        tally.record(control("s036", actualId = "s027"))

        val report = tally.report("high-risk")
        println("[evidence] control -> ${report.control.oneLine()}")
        println("[evidence] controlDetail -> ${report.control.detail}")

        assertEquals(4, report.control.denominatorExpected)
        assertEquals(1, report.control.cleanReject)
        assertEquals(1, report.control.falseMatchResolved)
        assertEquals(1, report.control.falseMatchSelf)
        assertEquals(1, report.control.falseMatchOther)
        assertEquals(0.25, report.control.cleanRejectRate()!!, 1e-9)
    }

    @Test
    fun controlNotProbedIsNeitherPassNorFail() {
        val tally = tally()
        val report = tally.report("high-risk")
        assertEquals(4, report.control.notProbed)
        assertEquals(0, report.control.cleanReject)
        assertEquals(listOf("s033", "s034", "s035", "s036"), report.control.detail.map { it.substringBefore('(') })
    }

    // ---------------------------------------------------------------- F02：能力分栏

    @Test
    fun capabilitySectionsAreSeparateAndNoSingleGo() {
        val tally = tally()
        tally.record(observation("s001", actualId = "s001"))
        val capability = tally.report("high-risk").capability
        capability.forEach { println("[evidence] capability [${it.status}] ${it.capability}") }

        assertEquals(5, capability.size)
        val callback = capability.first { it.capability.contains("装饰回调") }
        val occurrence = capability.first { it.capability.contains("occurrence") }
        val crossLayout = capability.first { it.capability.contains("跨排版") }
        val visibility = capability.first { it.capability.contains("可见性") }
        val ux = capability.first { it.capability.contains("UX") }

        assertEquals("PASS", callback.status)
        assertEquals("PARTIAL", occurrence.status)
        // 跨排版必须**独立成栏**：本轮没有任何列数信息 → 显式"未测"，
        // **不许**用 occurrence 那一栏的数字冒充跨排版结论。
        assertEquals("NOT_MEASURED_IN_V01", crossLayout.status)
        assertNull(crossLayout.numerator)
        assertNull(crossLayout.denominator)
        // 可见性与 UX/性能在 V01 里必须是显式的"未测"，不能用别的栏覆盖
        assertEquals("NOT_MEASURED_IN_V01", visibility.status)
        assertEquals("NOT_MEASURED_IN_V01", ux.status)
        assertNull(visibility.numerator)
        assertNull(ux.denominator)
    }

    // ---------------------------------------------------------------- 标定退化 vs reader 漂移

    /**
     * 2026-09-16 真机复跑的直接教训：complex-markup 全组 10 条被判 `TAP_DRIFT`，
     * 真因是标定采了一次坏样（`offset=(-31.0,44.5)`）。若继续记成 DRIFT，
     * 报告会把**测试工具的问题**写成**产品缺陷**。这里锁死两者必须分开。
     */
    @Test
    fun suspectCalibrationDowngradesTapDriftInsteadOfBlamingReader() {
        // (1) 同样的坐标失配，标定健康 → 仍是 TAP_DRIFT（不能借标定名义洗掉真实漂移）
        val healthy = tally()
        healthy.record(
            observation("s001", actualId = "s001", tapX = 500.0, calibration = CALIB_HEALTHY),
        )
        assertEquals(Irm005OracleTally.Verdict.TAP_DRIFT, healthy.classify(healthy.observation("s001")!!))

        // (2) 同一条观测，标定可疑 → 降级为 CALIBRATION_SUSPECT，不算产品失败
        val suspect = tally()
        suspect.record(
            observation("s001", actualId = "s001", tapX = 500.0, calibration = CALIB_BAD),
        )
        assertEquals(
            Irm005OracleTally.Verdict.CALIBRATION_SUSPECT,
            suspect.classify(suspect.observation("s001")!!),
        )

        // (3) 报告层面：单列、不进 explicitFailures、且整体结论被标为"不可引用"
        val report = suspect.report("high-risk")
        println("[evidence] calib-suspect -> ${report.overall.oneLine()}")
        assertEquals(1, report.overall.calibrationSuspect)
        assertEquals(0, report.overall.tapDrift)
        assertEquals("标定疑似不是产品失败", 0, report.overall.explicitFailures)
        assertTrue(report.overall.invalidatedByCalibration)
        assertTrue(report.overall.detail.any { it.contains("CALIBRATION_SUSPECT") })
    }

    @Test
    fun calibrationEvidenceSuspectRulesAreConservativeAndPhysical() {
        // 正常样本（真机实测口径）：scale≈dpr、offset 为正的小量 → 不可疑
        assertFalse("正常标定不得报可疑", CALIB_HEALTHY.suspect)
        assertTrue(CALIB_HEALTHY.suspectReasons.isEmpty())

        // 坏样本：scale 偏离 dpr + offset 深度为负
        assertTrue(CALIB_BAD.suspect)
        println("[evidence] bad calib reasons=${CALIB_BAD.suspectReasons}")
        assertTrue(CALIB_BAD.suspectReasons.any { it.contains("深度为负") })
        assertTrue(CALIB_BAD.suspectReasons.any { it.contains("远离dpr") || it.contains("偏离dpr") })

        // scale 偏离 dpr 超 1% 即可疑（不要求 offset 也坏）
        val scaleOnly = calib(scaleX = 2.31, scaleY = 2.25)
        assertTrue(scaleOnly.suspect)

        // 边界：恰好 1% 不报警，1.01% 报警 —— 阈值不能靠"感觉"
        assertFalse("0.9% 不得触发", calib(scaleX = 2.25 * 1.009, scaleY = 2.25).suspect)
        assertTrue("1.1% 必须触发", calib(scaleX = 2.25 * 1.011, scaleY = 2.25).suspect)

        // 无 dpr 信息（guess<=0）时不拿 scale 判可疑，但深度负 offset 仍要抓
        val noDpr = calib(scaleX = 9.99, scaleY = 9.99, guessDprX = 0.0, guessDprY = 0.0)
        assertFalse("拿不到 dpr 就不能反推 scale 有问题（避免循环论证）", noDpr.suspect)
        assertTrue("深度负 offset 与 dpr 无关，仍须抓", calib(offsetX = -31.0, guessDprX = 0.0, guessDprY = 0.0).suspect)

        // ---- offset 阈值边界（fault-injection 实测修正后钉死）----
        // 教训：阈值曾是 -1，结果一组健康标定算出 offsetX=-1.1 被误判成工具故障。
        // 现在阈值 -8：几 px 的负值是取整噪声，数十 px 才是采样失败。
        assertFalse("offsetX=-1.1（取整噪声）不得判可疑", calib(offsetX = -1.1).suspect)
        assertFalse("offsetX=-2.0 仍在噪声范围", calib(offsetX = -2.0).suspect)
        assertTrue("offsetX=-8.1 越过阈值必须判可疑", calib(offsetX = -8.1).suspect)
        assertTrue("真机坏样 -31.0 必须判可疑", calib(offsetX = -31.0).suspect)
        // scale 健康 + offset 只是浅负 → 整体不可疑（不能因为 offset 有一点点负就整组作废）
        val shallow = calib(scaleX = 2.2535, scaleY = 2.25, offsetX = -1.1)
        assertFalse("scale 健康 + offset 浅负 → 不可疑", shallow.suspect)
        println("[evidence] shallow offsets suspect=${shallow.suspect} reasons=${shallow.suspectReasons}")
    }

    /**
     * **fault injection 的机制自检**（与设备侧 `v01_faultInjection_...` 用例对应）。
     *
     * 本用例用与设备侧**完全相同的一段算法**在纯 JVM 里复算，证明这套注入
     * **确实**会把标定压过 suspect 阈值 —— 否则设备侧的 `assertTrue(suspect > 0)`
     * 可能因为"注入根本没生效"而失败，而这种失败会被误读成"判定链坏了"。
     *
     * ## 注入点为什么必须是「页面自报坐标」而不是「注入点坐标」（AVD 实测教训）
     *
     * 2026-09-16 第一次实现时把 `s2`（第二次的**屏幕注入点**）沿两点连线挪 15%。
     * 结果 AVD 上 `calibSuspect=0`，被设备侧自检断言当场抓住。
     * 原因是**两点标定数学上恒等自洽**：
     * ```
     * o = (s - offset) / scale_true        // 页面自报坐标
     * dx = o2 - o1 = (s2 - s1) / scale_true // 分母
     * scale_fit = (s2 - s1) / dx ≡ scale_true
     * ```
     * 分子分母同比例变化 → `scale_fit` 与 `offset` 都**纹丝不动**。
     * 一句话：改注入点永远骗不过两点标定，因为它俩本来是同一件事的两面。
     *
     * 真实坏样（真机 `scale=2.2903 offset=(-31.0,44.5)`）的来源是
     * **采样点与页面落点对不上**（落点被记成了别的位置），
     * 所以注入必须落在"页面自报的那一半"上，让 `o2` 与真实落点脱钩。
     *
     * 本用例把这个恒等性**正面钉死**：同时断言"改注入点 = no-op" 与 "改自报点 = 生效"。
     */
    @Test
    fun faultInjectionMathActuallyExceedsSuspectThreshold() {
        val dpr = 2.25
        // 两次采样的**屏幕注入点**
        val s1x = 400.0
        val s2x = 1200.0
        // 页面自报的 CSS 点：o = (s - offset)/dpr，取 offsetX=1.0
        fun pageX(screenX: Double) = (screenX - 1.0) / dpr
        val o1x = pageX(s1x)
        val o2x = pageX(s2x)
        val dx = o2x - o1x

        fun fit(declaredS2: Double, reportedO2: Double): Irm005OracleTally.CalibrationEvidence {
            val scaleX = (declaredS2 - s1x) / (reportedO2 - o1x)
            return Irm005OracleTally.CalibrationEvidence.of(
                scaleX = scaleX, scaleY = dpr,
                offsetX = s1x - o1x * scaleX, offsetY = 61.4,
                guessDprX = dpr, guessDprY = dpr,
                cssViewportWidth = 800.0, cssViewportHeight = 1280.0, devicePixelRatio = dpr,
            )
        }

        // ---- 反面：改注入点 s2 是**数学上的 no-op**（这正是初版踩的坑）----
        // 关键在"物理一致性"：把注入点挪到 s2'，页面**必然**自报 o2'=pageX(s2')，
        // 分子分母同比例变化 → scale_fit 恒等于 dpr。
        // 设备上不存在"挪了注入点但自报点不动"这种组合，所以这里必须一起挪。
        val movedS2 = s2x - (s2x - s1x) * 15 / 100
        val movedTap = fit(movedS2, pageX(movedS2))
        println("[evidence] 改注入点15%% (物理一致) scaleX=%.4f suspect=%b".format(movedTap.scaleX, movedTap.suspect))
        assertFalse(
            "改注入点是 no-op：两点标定恒等自洽，scale 不该变（这正是初版注入失效的原因）",
            movedTap.suspect,
        )
        assertEquals("改注入点后 scale 必须仍等于 dpr", dpr, movedTap.scaleX, 1e-9)

        // 佐证"初版为什么错"：如果**错误地**只挪注入点、不挪自报点（设备上做不到），
        // 就能造出偏离 —— 初版注入在 AVD 上算出 0 可疑，正是因为设备侧是物理一致的，
        // 而这个不一致的 fixture 恰好掩盖了这一点。
        val inconsistent = fit(movedS2, o2x)
        println(
            "[evidence] 只挪注入点(物理不可能) scaleX=%.4f suspect=%b —— 说明'看着像生效'是 fixture 造出来的"
                .format(inconsistent.scaleX, inconsistent.suspect),
        )

        // ---- 正面：改**页面自报坐标** o2（与真机坏样同源）才真正生效 ----
        // 落点回撤 2.5%：dx 缩小 → scale_fit 放大 ≈ 1/0.975 = 1.0256 倍 → 偏 dpr 约 2.56%，跨过 1% 阈值
        val injectedO2 = o2x - (o2x - o1x) * 25 / 1000
        val injected = fit(s2x, injectedO2)
        println(
            "[evidence] 改自报点2.5%% scaleX=%.4f offsetX=%.1f suspect=%b %s".format(
                injected.scaleX, injected.offsetX, injected.suspect, injected.suspectReasons,
            ),
        )
        assertTrue(
            "坏自报点必须让 scale 偏离 dpr 超阈值（实际 scaleX=%.4f vs dpr=%.2f）".format(injected.scaleX, dpr),
            injected.suspect,
        )
        assertEquals("自报点回撤 2.5% 后 scale 应为 dpr/0.975", dpr / 0.975, injected.scaleX, 1e-9)

        // ---- 对照：完全干净的标定必须不可疑 ----
        val clean = fit(s2x, o2x)
        println("[evidence] clean scaleX=%.4f offsetX=%.1f suspect=%b".format(clean.scaleX, clean.offsetX, clean.suspect))
        assertFalse("不注入时必须不可疑（否则注入公式本身有问题）", clean.suspect)
        assertEquals("干净标定的 scale 必须正好是 dpr", dpr, clean.scaleX, 1e-9)
        assertTrue("dx 必须足够大，否则设备侧的 |dx|<20 守卫会提前 return", abs(dx) >= 20)
    }

    // ---------------------------------------------------------------- 跨排版（column-count）分列

    /**
     * 2026-09-16 真机铁证：同一份 APK，`column-count=1` 时失败是 `s023/s025→s026`，
     * `column-count=2` 时是 `s015/s017→s018` —— **失败会换人，数量恒定**。
     * 所以合并成一个数字就是"达标的那一列掩盖不达标的那一列"，必须分列报。
     */
    @Test
    fun perColumnBreakdownExposesThatSingleColumnPassDoesNotGeneralize() {
        val tally = tally()
        // 单列：全部正确
        for (id in listOf("s001", "s002")) {
            tally.record(observation(id, actualId = id, columnCount = 1))
        }
        // 双列：其中一条误中邻词 —— 合并口径会把它稀释
        tally.record(observation("s003", actualId = "s003", columnCount = 2))
        tally.record(observation("s004", actualId = "s018", columnCount = 2))

        val report = tally.report("high-risk")
        val perCol = report.overall.perColumnCount
        println("[evidence] perColumn keys=${perCol.keys}")
        perCol.forEach { (col, t) -> println("[evidence] col=$col ${t.oneLine()}") }

        assertEquals(setOf("1", "2"), perCol.keys)
        // 全局分母是**预注册固定值 32**（漏测不缩）；列内分母是该列**实际登记到的目标数**。
        // 两者口径不同，**不能互相套用**：列分母之和 ≤ 全局分母（本次 2+2=4 < 32）。
        assertEquals(32, report.overall.denominatorExpected)
        assertEquals(2, perCol.getValue("1").denominatorExpected)
        assertEquals("单列那 2 条全部 VERIFIED", 2, perCol.getValue("1").verified)
        assertEquals(1.0, perCol.getValue("1").accuracyFixed()!!, 1e-9)

        assertEquals(2, perCol.getValue("2").denominatorExpected)
        assertEquals(1, perCol.getValue("2").verified)
        assertEquals("双列那 2 条里 1 条真的错了", 1, perCol.getValue("2").wrongTarget)
        assertEquals(0.5, perCol.getValue("2").accuracyFixed()!!, 1e-9)

        // 合并口径会把 2/32 报成一个数 —— 看不出是哪一列出的问题
        assertEquals(3, report.overall.verified)

        // 分列后的门槛栏必须报 FAIL（任一列有显式失败/漏测/被标定作废就不给 PASS），
        // 而不是用合并口径报成"还行"。
        val crossLayout = report.capability.first { it.capability.contains("跨排版") }
        println("[evidence] crossLayout [${crossLayout.status}] ${crossLayout.note}")
        assertEquals("FAIL", crossLayout.status)
        assertEquals("分子=accuracyFixed 恰好 1.0 的列数", 1, crossLayout.numerator)
        assertEquals(2, crossLayout.denominator)
    }

    /**
     * 分列本身有个反直觉的口径陷阱，必须锁死：**列分母之和可以小于全局分母**。
     *
     * 若有人图省事把列分母当全局分母用，或反过来（拿 `verified/32` 去当某一列的准确率），
     * 都会得到系统偏小的假数字。这里用"有目标拿不到列数"的混合场景把这条钉住。
     */
    @Test
    fun columnDenominatorIsPerColumnAndNotTheGlobalFixedOne() {
        val tally = tally()
        // 3 条单列全对 + 1 条拿不到列数（列数解析失败）
        for (id in listOf("s001", "s002", "s003")) {
            tally.record(observation(id, actualId = id, columnCount = 1))
        }
        tally.record(observation("s004", actualId = "s004", columnCount = null))

        val report = tally.report("high-risk")
        println("[evidence] ${report.overall.oneLine()}")
        val col1 = report.overall.perColumnCount.getValue("1")
        // 列分母只算该列 3 条，**不是**全局 32
        assertEquals(3, col1.denominatorExpected)
        assertEquals(1.0, col1.accuracyFixed()!!, 1e-9)
        // 全局分母仍是预注册 32，其中 32 - 4 = 28 条是"无记录"→未测
        assertEquals(32, report.overall.denominatorExpected)
        assertEquals(28, report.overall.notProbed)
    }

    @Test
    fun perColumnSectionIsInconclusiveWhenColumnCountIsUnknown() {
        val tally = tally()
        // 列数解析失败 → 不许猜 1，也不许报"一致"
        tally.record(observation("s001", actualId = "s001", columnCount = null))
        tally.record(observation("s002", actualId = "s002", columnCount = 2))

        val report = tally.report("high-risk")
        println("[evidence] unknown-col ${report.overall.oneLine()}")
        // null 列不计入任何分列（不能把"不知道"伪装成某一列）
        assertEquals(setOf("2"), report.overall.perColumnCount.keys)

        val crossLayout = report.capability.first { it.capability.contains("跨排版") }
        assertEquals("INCONCLUSIVE", crossLayout.status)
    }

    // ---------------------------------------------------------------- Irm005TapTally 的口径修正

    @Test
    fun tapTallyExposesFixedDenominatorAndSeparatesReverseControl() {
        val words = listOf(
            word("a1"), word("a2"), word("a3"), word("f1", expectedToFail = true),
        )
        val tally = Irm005TapTally(words)
        tally.recordExact("a1", 0.0, 0.0)
        tally.recordNotProbed("a2", "OFF_VIEWPORT")
        tally.recordMismatch("a3", "a1", 0.0, 0.0)
        tally.recordMismatch("f1", "a1", 0.0, 0.0)

        val report = tally.report("bookA")
        println("[evidence] tapTally overall=${report.overall}")
        println("[evidence] tapTally expectedFail=${report.expectedFail}")

        assertEquals(3, report.overall.denominatorExpected)
        assertEquals("漏测不缩分母", 1.0 / 3.0, report.overall.accuracyFixed()!!, 1e-9)
        assertEquals("条件口径（仅诊断）", 0.5, report.overall.accuracy()!!, 1e-9)

        assertEquals("误中另一个词不算干净拒绝", 0, report.expectedFail.correctRejections)
        assertEquals(1, report.expectedFail.misMatchedOther)
        assertEquals(listOf("f1->a1"), report.expectedFail.misMatchedOtherDetail)
        assertFalse(report.expectedFail.falseMatchedIds.contains("f1"))
    }

    // ---------------------------------------------------------------- helpers

    private fun tally(): Irm005OracleTally {
        val oracle = OracleParser.parse(Irm005TestFiles.read(Irm005TestFiles.ORACLE_ASSET))
        val truth = ExpectedWordsParser.parse(Irm005TestFiles.read(Irm005TestFiles.CORPUS_SYNTHETIC))
        return Irm005OracleTally(oracle, truth)
    }

    /**
     * 造一条"一切正常"的观测，再按键值破坏其中一项 —— 这样每个用例只考验**一个**判据。
     * blockIndex/charStart 取该 id 在 oracle 里的真值；点取该目标区间的中间字符。
     */
    private fun observation(
        id: String,
        actualId: String?,
        notProbedReason: String? = null,
        matchKind: String = "EXACT",
        contextOk: Boolean = true,
        caretSupported: Boolean = true,
        caretBlock: Int? = null,
        ambiguous: List<String> = listOf(),
        tapX: Double? = null,
        calibration: Irm005OracleTally.CalibrationEvidence? = null,
        columnCount: Int? = null,
    ): Irm005OracleTally.Observation {
        val oracle = OracleParser.parse(Irm005TestFiles.read(Irm005TestFiles.ORACLE_ASSET))
        val entry = oracle.byId(id)!!
        val block = entry.blockIndex!!
        val start = entry.charStart!!
        val end = entry.charEnd!!
        val point = tripleOf(id).first to tripleOf(id).second
        val rect = Irm005OracleTally.IrmRect(
            left = point.first - 4, top = point.second - 4,
            right = point.first + 4, bottom = point.second + 4,
            width = 8.0, height = 8.0, centerX = point.first, centerY = point.second,
        )
        val locate = Irm005OracleTally.OracleLocate(
            id = id, matchKind = matchKind, reason = null, blockIndex = block,
            blockTag = entry.blockTag, charStart = start, charEnd = end,
            surfaceInDom = entry.surface, contextOk = contextOk, contextMode = "RAW",
            rects = listOf(rect), point = point, tapCharIndex = start,
            blockCount = 14,
        )
        return Irm005OracleTally.Observation(
            id = id,
            notProbedReason = notProbedReason,
            oracleLocate = locate,
            requestedCssX = point.first,
            requestedCssY = point.second,
            tapCssX = tapX ?: point.first,
            tapCssY = point.second,
            caret = Irm005OracleTally.CaretProbe(
                supported = caretSupported,
                blockIndex = caretBlock ?: block,
                charOffset = start + 2,
                charText = entry.surface.substring(2, 3),
            ),
            actualId = actualId,
            ambiguousIds = ambiguous,
            eventPointCss = point,
            decorationRects = listOf(rect),
            decorationPresent = true,
            calibration = calibration,
            columnCount = columnCount,
        )
    }

    private fun control(
        id: String,
        actualId: String?,
        decorationPresent: Boolean = actualId != null,
    ): Irm005OracleTally.Observation {
        val oracle = OracleParser.parse(Irm005TestFiles.read(Irm005TestFiles.ORACLE_ASSET))
        val entry = oracle.byId(id)!!
        val locate = Irm005OracleTally.OracleLocate(
            id = id, matchKind = "UNRESOLVED", reason = "ORACLE_CROSS_BLOCK_ONLY",
            blockIndex = null, blockTag = null, charStart = null, charEnd = null,
            surfaceInDom = null, contextOk = false, contextMode = "FAILED", rects = listOf(),
            point = null, tapCharIndex = null, blockCount = 14,
        )
        val rect = Irm005OracleTally.IrmRect(0.0, 0.0, 8.0, 8.0, 8.0, 8.0, 4.0, 4.0)
        return Irm005OracleTally.Observation(
            id = id, notProbedReason = null, oracleLocate = locate,
            requestedCssX = 4.0, requestedCssY = 4.0, tapCssX = 4.0, tapCssY = 4.0,
            caret = null, actualId = actualId, ambiguousIds = emptyList(),
            eventPointCss = null,
            decorationRects = if (decorationPresent) listOf(rect) else emptyList(),
            decorationPresent = decorationPresent,
        ).also { require(entry.isCrossBlockOnly) { "控制项 $id 必须是 CROSS_BLOCK_ONLY" } }
    }

    /** 目标字符区间的"中点"（CSS px 无关，只要求请求点与 oracle 点一致）。 */
    private fun tripleOf(id: String): Triple<Double, Double, Int> {
        val oracle = OracleParser.parse(Irm005TestFiles.read(Irm005TestFiles.ORACLE_ASSET))
        val entry = oracle.byId(id)!!
        val mid = entry.blockIndex!! * 100.0 + entry.charStart!!
        return Triple(40.0 + entry.charStart!!, 60.0 + entry.blockIndex!!, mid.toInt())
    }

    private fun word(id: String, expectedToFail: Boolean = false) = ExpectedWord(
        id = id, bookId = "bookA", href = "ch1.xhtml", ordinalInHref = 0,
        surface = id, before = "xx ", highlight = id, after = " yy",
        crossesInlineTag = false,
        riskCategory = if (expectedToFail) "crossBlockFalseMatch" else "nbspInsideWord",
        expectedToFail = expectedToFail,
    )

    /** 标定证据的构造快捷方式（默认给真机实测的健康值）。 */
    private fun calib(
        scaleX: Double = 2.25,
        scaleY: Double = 2.25,
        offsetX: Double = 1.0,
        offsetY: Double = 61.4,
        guessDprX: Double = 2.25,
        guessDprY: Double = 2.25,
    ) = Irm005OracleTally.CalibrationEvidence.of(
        scaleX = scaleX, scaleY = scaleY,
        offsetX = offsetX, offsetY = offsetY,
        guessDprX = guessDprX, guessDprY = guessDprY,
        cssViewportWidth = 800.0, cssViewportHeight = 1280.0,
        devicePixelRatio = 2.25,
    )

    private companion object {
        /** 真机 2026-09-16 实测的健康标定：`scale=2.2500 offset=(1.0,61.4)`。 */
        val CALIB_HEALTHY = Irm005OracleTally.CalibrationEvidence.of(
            scaleX = 2.25, scaleY = 2.25, offsetX = 1.0, offsetY = 61.4,
            guessDprX = 2.25, guessDprY = 2.25,
            cssViewportWidth = 800.0, cssViewportHeight = 1280.0, devicePixelRatio = 2.25,
        )

        /** 真机 complex-markup 那组的坏标定：`scale=2.2903 offset=(-31.0,44.5)`。 */
        val CALIB_BAD = Irm005OracleTally.CalibrationEvidence.of(
            scaleX = 2.2903, scaleY = 2.25, offsetX = -31.0, offsetY = 44.5,
            guessDprX = 2.25, guessDprY = 2.25,
            cssViewportWidth = 800.0, cssViewportHeight = 1280.0, devicePixelRatio = 2.25,
        )
    }
}
