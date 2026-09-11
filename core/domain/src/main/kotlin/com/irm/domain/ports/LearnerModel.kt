package com.irm.domain.ports

import com.irm.domain.model.LearningEvent
import com.irm.domain.model.ProjectionResult
import com.irm.domain.model.UserWordState
import com.irm.domain.policy.FamiliarityPolicy

/**
 * 把有序事件投影为 UserWordState（规格 K）。
 *
 * 两条硬性要求：
 * 1. 增量 apply 的结果必须与按事件重放 rebuild 的结果一致（确定性）；
 * 2. 无证据时为 score = null，不是 0 分。
 *
 * LearnerModel 不得调用 InterventionEngine，二者由用例编排（规格 H2）。
 */
interface LearnerModel {

    fun apply(
        previous: UserWordState?,
        event: LearningEvent,
        policy: FamiliarityPolicy,
    ): ProjectionResult

    /** 全量重放：用于删除后重建、版本迁移与测试核对。 */
    fun rebuild(
        events: List<LearningEvent>,
        policy: FamiliarityPolicy,
    ): UserWordState
}
