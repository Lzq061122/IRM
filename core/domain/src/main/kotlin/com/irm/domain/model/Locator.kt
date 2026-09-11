package com.irm.domain.model

import kotlinx.serialization.Serializable

/** Readium Locator 的 domain 投影：不含任何 Readium 类型（ADR-0002）。 */
@Serializable
data class LocatorText(
    val before: String? = null,
    val highlight: String? = null,
    val after: String? = null,
)

@Serializable
data class LocatorLocations(
    /** 资源内进度 0..1。会随排版变化，只用于 UI 展示，不参与身份识别。 */
    val progression: Double? = null,
    /** 全书进度 0..1。 */
    val totalProgression: Double? = null,
    /** 分页位置；同样随排版变化。 */
    val position: Int? = null,
) {
    init {
        require(progression == null || progression in 0.0..1.0) { "progression 必须在 0..1: $progression" }
        require(totalProgression == null || totalProgression in 0.0..1.0) { "totalProgression 必须在 0..1: $totalProgression" }
    }
}

/**
 * 稳定位置（ADR-0003）。
 *
 * 不使用屏幕页码：字号、设备、主题都会改变分页。
 * 恢复位置依赖 href + text context（before/highlight/after）。
 */
@Serializable
data class PublicationLocator(
    val href: ResourceHref,
    val mediaType: String,
    val title: String? = null,
    val language: LanguageCode? = null,
    val locations: LocatorLocations = LocatorLocations(),
    val text: LocatorText = LocatorText(),
) {
    fun hash(): LocatorHash = IrmHashes.locatorHash(this)
}
