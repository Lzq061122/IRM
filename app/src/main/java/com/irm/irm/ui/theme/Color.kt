package com.irm.irm.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * MVP 只提供浅色/深色两套有限配色，不自建主题系统（规格 D/MUST）。
 * 阅读器内的字号/行距/主题由 IRM-007 的 ReaderPreferences 控制，与 App 主题解耦。
 */
val IrmPrimary = Color(0xFF1B5E8C)
val IrmOnPrimary = Color(0xFFFFFFFF)
val IrmPrimaryContainer = Color(0xFFCFE8F7)
val IrmOnPrimaryContainer = Color(0xFF0B3A55)

val IrmSecondary = Color(0xFF5A6472)
val IrmOnSecondary = Color(0xFFFFFFFF)
val IrmSecondaryContainer = Color(0xFFDDE3EA)
val IrmOnSecondaryContainer = Color(0xFF1A2027)

val IrmTertiary = Color(0xFF7A4F8D)
val IrmOnTertiary = Color(0xFFFFFFFF)
val IrmTertiaryContainer = Color(0xFFF3DAFA)
val IrmOnTertiaryContainer = Color(0xFF2F1140)

val IrmError = Color(0xFFB3261E)
val IrmOnError = Color(0xFFFFFFFF)
val IrmErrorContainer = Color(0xFFF9DEDC)
val IrmOnErrorContainer = Color(0xFF410E0B)

val IrmBackground = Color(0xFFF7F9FB)
val IrmOnBackground = Color(0xFF1A1C1E)
val IrmSurface = Color(0xFFFFFFFF)
val IrmOnSurface = Color(0xFF1A1C1E)
val IrmSurfaceVariant = Color(0xFFEFF2F5)
val IrmOnSurfaceVariant = Color(0xFF42474E)
val IrmOutline = Color(0xFFC3C7CF)
