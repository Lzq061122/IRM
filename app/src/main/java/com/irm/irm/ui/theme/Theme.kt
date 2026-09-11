package com.irm.irm.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = IrmPrimary,
    onPrimary = IrmOnPrimary,
    primaryContainer = IrmPrimaryContainer,
    onPrimaryContainer = IrmOnPrimaryContainer,
    secondary = IrmSecondary,
    onSecondary = IrmOnSecondary,
    secondaryContainer = IrmSecondaryContainer,
    onSecondaryContainer = IrmOnSecondaryContainer,
    tertiary = IrmTertiary,
    onTertiary = IrmOnTertiary,
    tertiaryContainer = IrmTertiaryContainer,
    onTertiaryContainer = IrmOnTertiaryContainer,
    error = IrmError,
    onError = IrmOnError,
    errorContainer = IrmErrorContainer,
    onErrorContainer = IrmOnErrorContainer,
    background = IrmBackground,
    onBackground = IrmOnBackground,
    surface = IrmSurface,
    onSurface = IrmOnSurface,
    surfaceVariant = IrmSurfaceVariant,
    onSurfaceVariant = IrmOnSurfaceVariant,
    outline = IrmOutline,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9CCBEA),
    onPrimary = Color(0xFF00344E),
    primaryContainer = Color(0xFF134A6B),
    onPrimaryContainer = IrmPrimaryContainer,
    secondary = Color(0xFFC0C7D2),
    onSecondary = Color(0xFF2A3039),
    secondaryContainer = Color(0xFF414852),
    onSecondaryContainer = IrmSecondaryContainer,
    tertiary = Color(0xFFD9B6E8),
    onTertiary = Color(0xFF452659),
    tertiaryContainer = Color(0xFF5E3C72),
    onTertiaryContainer = IrmTertiaryContainer,
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = IrmErrorContainer,
    background = Color(0xFF121417),
    onBackground = Color(0xFFE2E5E9),
    surface = Color(0xFF121417),
    onSurface = Color(0xFFE2E5E9),
    surfaceVariant = Color(0xFF3A4048),
    onSurfaceVariant = Color(0xFFC0C7D2),
    outline = Color(0xFF8B919B),
)

@Composable
fun IrmTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = IrmTypography,
        content = content,
    )
}
