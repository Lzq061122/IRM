package com.irm.domain.ports

import com.irm.domain.model.InterventionContext
import com.irm.domain.model.InterventionDecision
import com.irm.domain.policy.InterventionPolicy

/**
 * Discovery 决策引擎：纯函数，不显示 UI、不写库（规格 H2）。
 *
 * 输出只有 Show / Batch / Suppress(reason)；
 * 展示成功后由调用方补写 DISCOVERY_SHOWN，带上 policyVersion 与 reason。
 */
interface InterventionEngine {
    fun evaluate(
        context: InterventionContext,
        policy: InterventionPolicy,
    ): InterventionDecision
}
