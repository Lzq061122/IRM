package com.irm.domain.model

import kotlinx.serialization.Serializable

/** 书籍导入生命周期（规格 G2）。 */
@Serializable
enum class ImportStatus {
    IMPORTING,
    VALIDATING,
    READY,
    FAILED,
    DELETING,
    DELETED,
}

/** 导入失败原因分类，用于给用户可理解的提示（规格 F2）。 */
@Serializable
enum class ImportErrorCode {
    CONTAINER,
    PACKAGE,
    SPINE,
    RESOURCE,
    DRM,
    LAYOUT_UNSUPPORTED,
    IO,
    UNKNOWN,
}

@Serializable
enum class LayoutType {
    REFLOWABLE,
    FIXED,
    UNKNOWN,
}

@Serializable
enum class DrmStatus {
    NONE,
    UNKNOWN,
    DETECTED,
}

/** 章节文本处理状态；源书变化时回到 STALE 再重处理。 */
@Serializable
enum class ProcessingStatus {
    PENDING,
    PROCESSING,
    READY,
    STALE,
    FAILED,
}

/** MVP 只支持单 token 词项；MWE 的数据位先预留（规格 C）。 */
@Serializable
enum class VocabularyEntryType {
    SINGLE_WORD,
    MWE,
}

@Serializable
enum class VocabularyListSourceType {
    USER_IMPORT,
    BUILT_IN,
}

/** 用户人工纠正。优先级高于算法投影，但不删除事件（规格 E4）。 */
@Serializable
enum class ManualOverride {
    KNOWN,
    LEARNING,
}

/**
 * UI 状态投影。
 *
 * `UNOBSERVED` 表示"系统还没观察到证据"，**不是**"用户不认识"。
 * 底层是 `score == null && confidence == 0`，绝不能编码成 score = 0。
 */
@Serializable
enum class FamiliarityState {
    UNOBSERVED,
    ENCOUNTERED,
    LEARNING,
    FAMILIAR,
    MASTERED,
}

/** 事件类型。带 [reserved] 标记的为接口预留，MVP 不产生。 */
@Serializable
enum class LearningEventType(val reserved: Boolean) {
    ENCOUNTER_CONFIRMED(reserved = false),
    LOOKUP_OPENED(reserved = false),
    DISCOVERY_SHOWN(reserved = false),
    USER_WORD_OVERRIDE(reserved = false),
    DISCOVERY_SUPPRESSED(reserved = false),
    REVIEW_RESULT(reserved = true),
    ASSISTANCE_SHOWN(reserved = true),
}

/** encounter 的触发方式。点击跳过 dwell 阈值，但仍需记录质量。 */
@Serializable
enum class EncounterTrigger {
    DWELL,
    TAP,
}

/** lookup 的触发来源。Discovery 被动展示的意义不能冒充主动查询（规格 E3）。 */
@Serializable
enum class LookupTrigger {
    WORD_TAP,
    DISCOVERY_TAP,
    VOCABULARY_PROFILE,
}

/** 证据质量分级，研究分析不得把任意一档当作 ground truth（规格 E1）。 */
@Serializable
enum class EvidenceQualityTier {
    LOW,
    MEDIUM,
    HIGH,
}

/** 词形还原理由，用于解释"为什么匹配到这个词"（规格 J2）。 */
@Serializable
enum class LemmaReason {
    EXACT,
    CASE_FOLDED,
    CONTRACTION,
    POSSESSIVE,
    IRREGULAR_MAP,
    SUFFIX_RULE,
    HYPHEN_SPLIT,
}

/** token 的形态标记，供 matcher 决定是否跳过（专有名词等）。 */
@Serializable
enum class TokenFlag {
    SENTENCE_START,
    TITLE_CASE,
    ALL_CAPS,
    PROPER_NOUN_CANDIDATE,
    CONTAINS_INTERNAL_APOSTROPHE,
    CONTAINS_HYPHEN,
    DIGITS,
}

/** 阅读会话状态（规格 G2）。 */
@Serializable
enum class ReadingSessionState {
    STARTED,
    ACTIVE,
    PAUSED,
    ENDED,
    ABANDONED_RECOVERED,
}

/** 删除词表时对已产生学习记录的处置（规格 E5）。 */
@Serializable
enum class LearningDataPolicy {
    KEEP_HISTORY,
    DELETE_RELATED_LEARNING_DATA,
}

/** Discovery 被抑制的原因，只在研究模式抽样落库，避免事件爆炸（规格 G2）。 */
@Serializable
enum class SuppressionReason {
    COOLDOWN_ACTIVE,
    SESSION_LIMIT_REACHED,
    ALREADY_SHOWN,
    MANUALLY_MARKED_KNOWN,
    DISCOVERY_DISABLED,
    SESSION_PAUSED,
    NOT_TARGET_WORD,
    NOT_FIRST_ENCOUNTER,
}
