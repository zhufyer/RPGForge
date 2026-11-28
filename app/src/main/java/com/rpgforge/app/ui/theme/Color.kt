package com.rpgforge.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.rpgforge.app.core.model.EngineType

// Official Material Design 3 — Pure AMOLED Black Single Theme
val AmoledBackground = Color(0xFF000000)
val AmoledSurface = Color(0xFF000000)
val SurfaceContainerLowest = Color(0xFF050507)
val SurfaceContainerLow = Color(0xFF0B0B0E)
val SurfaceContainer = Color(0xFF111115)
val SurfaceContainerHigh = Color(0xFF18181E)
val SurfaceContainerHighest = Color(0xFF22222A)

val M3Primary = Color(0xFFD0BCFF)
val M3OnPrimary = Color(0xFF1F1147)
val M3PrimaryContainer = Color(0xFF2B214A)
val M3OnPrimaryContainer = Color(0xFFEADDFF)

val M3Secondary = Color(0xFFC8C2D6)
val M3SecondaryContainer = Color(0xFF1E1C28)
val M3OnSecondaryContainer = Color(0xFFE4DFF0)

val M3Tertiary = Color(0xFF7DD8C8)
val M3TertiaryContainer = Color(0xFF112A26)
val M3OnTertiaryContainer = Color(0xFFB5F3E8)

val M3Error = Color(0xFFF2B8B5)
val M3ErrorContainer = Color(0xFF381818)
val M3OnErrorContainer = Color(0xFFFFDAD6)

val M3OnSurface = Color(0xFFEFEFF4)
val M3OnSurfaceVariant = Color(0xFF93929E)
val M3Outline = Color(0xFF3A3A44)
val M3OutlineVariant = Color(0xFF1B1B22)

fun EngineType.badgeColors(): Pair<Color, Color> = when (this) {
    EngineType.RMMZ -> Color(0xFF261E45) to Color(0xFFD0BCFF)
    EngineType.RMMV -> Color(0xFF15283C) to Color(0xFF90CAF9)
    EngineType.RMVXA -> Color(0xFF2D2212) to Color(0xFFFFCC80)
    EngineType.RMVX -> Color(0xFF2B1A26) to Color(0xFFF48FB1)
    EngineType.RMXP -> Color(0xFF132A22) to Color(0xFF80CBC4)
    EngineType.RM2003 -> Color(0xFF2B1B18) to Color(0xFFFFAB91)
    EngineType.RM2000 -> Color(0xFF1E242B) to Color(0xFFB0BEC5)
    EngineType.RENPY_8 -> Color(0xFF2C152B) to Color(0xFFFF80AB)
    EngineType.RENPY_7 -> Color(0xFF241A33) to Color(0xFFCE93D8)
}
