package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val GeoGebraLightColorScheme = lightColorScheme(
    primary = ClassicActiveBorder,
    onPrimary = Color.White,
    primaryContainer = ClassicActiveFill,
    onPrimaryContainer = Color(0xFF0D2B45),
    secondary = GgbFreePointBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCEBF9),
    onSecondaryContainer = Color(0xFF0B2E59),
    tertiary = GgbPointOnObjectTeal,
    onTertiary = Color.White,
    background = ClassicSurfaceLow,
    onBackground = ClassicTextPrimary,
    surface = ClassicSurface,
    onSurface = ClassicTextPrimary,
    surfaceVariant = ClassicMenuBarBg,
    onSurfaceVariant = ClassicTextSecondary,
    surfaceContainerLowest = ClassicSurface,
    surfaceContainerLow = ClassicSurfaceLow,
    surfaceContainer = ClassicToolbarTop,
    surfaceContainerHigh = ClassicToolbarBottom,
    outline = ClassicBorder,
    outlineVariant = Color(0xFFD9DEE3),
    error = GgbHighlightRed,
    onError = Color.White
)

@Composable
fun GeoGebraClassicTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = GeoGebraLightColorScheme,
        typography = AppTypography,
        content = content
    )
}
