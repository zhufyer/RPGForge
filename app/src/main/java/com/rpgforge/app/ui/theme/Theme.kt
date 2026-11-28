package com.rpgforge.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val PureAmoledColorScheme = darkColorScheme(
    primary = M3Primary,
    onPrimary = M3OnPrimary,
    primaryContainer = M3PrimaryContainer,
    onPrimaryContainer = M3OnPrimaryContainer,
    secondary = M3Secondary,
    secondaryContainer = M3SecondaryContainer,
    onSecondaryContainer = M3OnSecondaryContainer,
    tertiary = M3Tertiary,
    tertiaryContainer = M3TertiaryContainer,
    onTertiaryContainer = M3OnTertiaryContainer,
    error = M3Error,
    errorContainer = M3ErrorContainer,
    onErrorContainer = M3OnErrorContainer,
    background = AmoledBackground,
    onBackground = M3OnSurface,
    surface = AmoledSurface,
    onSurface = M3OnSurface,
    surfaceVariant = SurfaceContainer,
    onSurfaceVariant = M3OnSurfaceVariant,
    surfaceContainerLowest = SurfaceContainerLowest,
    surfaceContainerLow = SurfaceContainerLow,
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = SurfaceContainerHigh,
    surfaceContainerHighest = SurfaceContainerHighest,
    outline = M3Outline,
    outlineVariant = M3OutlineVariant
)

/**
 * Single Pure AMOLED Black Material Design 3 Theme (m3.material.io).
 */
@Composable
fun RpgForgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PureAmoledColorScheme,
        typography = RpgForgeTypography,
        shapes = RpgForgeShapes,
        content = content
    )
}
