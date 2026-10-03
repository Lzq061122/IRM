package com.irm.domain.model

import kotlinx.serialization.Serializable

/**
 * 版本号策略（ADR-0005）：
 * - SchemaVersion：事件/导出结构，破坏性变更 +1；
 * - AlgorithmVersion：familiarity/lemmatizer 等算法标识，形如 `familiarity-v0`；
 * - PolicyVersion：阈值参数集标识，形如 `encounter-2026.09.v1`；
 * - ProcessorVersion：文本处理器版本，变化即重建 occurrence 缓存，但不改写历史事件；
 * - ProjectionVersion：投影代码版本，用于判断是否需要 rebuild。
 *
 * 任何算法/阈值变更都不得静默改变历史事件的解释。
 */
@Serializable
@JvmInline
value class SchemaVersion(val value: Int) {
    init { require(value > 0) { "SchemaVersion 必须为正整数" } }
}

@Serializable
@JvmInline
value class AlgorithmVersion(val value: String) {
    init { require(value.isNotBlank()) { "AlgorithmVersion 不能为空" } }
}

@Serializable
@JvmInline
value class PolicyVersion(val value: String) {
    init { require(value.isNotBlank()) { "PolicyVersion 不能为空" } }
}

@Serializable
@JvmInline
value class ProcessorVersion(val value: String) {
    init { require(value.isNotBlank()) { "ProcessorVersion 不能为空" } }
}

@Serializable
@JvmInline
value class ProjectionVersion(val value: String) {
    init { require(value.isNotBlank()) { "ProjectionVersion 不能为空" } }
}

object IrmVersions {
    /** 事件结构版本：IRM-002 定稿为 1。 */
    val EVENT_SCHEMA: SchemaVersion = SchemaVersion(1)

    /**
     * 含解析失败阶段字段（[ResolutionFailureStage]）的事件结构版本。
     *
     * 裁决 2026-09-25：新写事件递增 schema 版本；旧 payload 仍可解码
     * （新字段带默认值 `null`，不为此改 Room 表结构）。
     */
    val EVENT_SCHEMA_WITH_RESOLUTION_FAILURE: SchemaVersion = SchemaVersion(3)

    val FAMILIARITY_V0: AlgorithmVersion = AlgorithmVersion("familiarity-v0")
    val LEMMATIZER_V0: AlgorithmVersion = AlgorithmVersion("lemma-en-v0")
    val PROJECTION_V0: ProjectionVersion = ProjectionVersion("projection-v0")

    const val DOMAIN_CONTRACT: String = "IRM-002/2026-09-07"
}
