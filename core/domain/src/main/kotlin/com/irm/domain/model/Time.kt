package com.irm.domain.model

import kotlinx.serialization.Serializable

/**
 * 时间统一为 UTC epoch milliseconds（ADR-0004）。
 *
 * 会话时长例外：用单调时钟计算出的毫秒数，不表示为 IrmInstant。
 * Wall clock 可能被用户/网络改写，因此负间隔一律按 0 处理（规格 N）。
 */
@Serializable
@JvmInline
value class IrmInstant(val epochMillis: Long) {
    init {
        require(epochMillis >= 0L) { "IrmInstant 不能为负: $epochMillis" }
    }

    /** 到 [other] 的间隔；[other] 早于自身时返回 0（时钟回拨不做负间隔）。 */
    fun millisUntil(other: IrmInstant): Long = (other.epochMillis - epochMillis).coerceAtLeast(0L)

    fun isAfter(other: IrmInstant): Boolean = epochMillis > other.epochMillis

    fun plusMillis(millis: Long): IrmInstant = IrmInstant(epochMillis + millis)

    companion object {
        val EPOCH: IrmInstant = IrmInstant(0L)
    }
}

/**
 * 注入式时钟：测试必须能控制时间，否则 familiarity/encounter 的
 * "重放确定性"验收项无法证明。
 */
fun interface Clock {
    fun now(): IrmInstant
}
