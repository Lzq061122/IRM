package com.irm.irm.spike

import java.util.concurrent.CopyOnWriteArrayList

/**
 * IRM-005 的进程内观测面。
 *
 * 只存在于 debug 源集：
 * - [probe] 保存所有原始证据与派生统计（R4 的 androidTest 会直接断言这里的数据）。
 * - [log] 是一条可回放的时间线。卡住的设备一眼能从最后一行看出卡在哪。
 * - [intendedTapId] 是 A1 的"意图登记位"：施测方在注入点击前写入打算点哪个词，
 *   点击回调发生时用它和回传 id 比对。施测方没登记意图的点击**不计入**准确率分母。
 */
object SpikeRuntime {

    val probe = Irm005ProbeState()

    private val timeline = CopyOnWriteArrayList<String>()

    @Volatile
    var lastError: String? = null

    @Volatile
    var intendedTapId: String? = null

    /** A5：Readium 通过 `onJumpToLocator` 通知跳转的次数。 */
    @Volatile
    var jumpToLocatorCount: Int = 0

    /** A5：`onTap` 次数（点击没命中装饰时 Readium 会调它）。 */
    @Volatile
    var onTapCount: Int = 0

    private val startedAtMs = System.currentTimeMillis()

    @Volatile
    var bridge = Irm005VisibilityBridge(probe)
        private set

    fun reset() {
        probe.reset()
        timeline.clear()
        lastError = null
        intendedTapId = null
        jumpToLocatorCount = 0
        onTapCount = 0
        bridge = Irm005VisibilityBridge(probe)
    }

    fun log(message: String) {
        val line = "+${System.currentTimeMillis() - startedAtMs}ms $message"
        timeline += line
        probe.note(line)
    }

    fun timeline(): List<String> = timeline.toList()

    /** 最近 N 行日志，给偶发失败时看现场。 */
    fun tail(n: Int = 40): String = timeline.takeLast(n).joinToString("\n")
}
