package com.rpgforge.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.rpgforge.app.core.model.EngineType

/**
 * Monochrome Obsidian, Layered Metallic Shadow & Specular White Palette
 * directly derived from the Isometric Hex Engine & Blade SVG icon.
 */
val AmoledBackground = Color(0xFF060609)
val AmoledSurface = Color(0xFF060609)
val SurfaceContainerLowest = Color(0xFF09090E)
val SurfaceContainerLow = Color(0xFF0E0E14)
val SurfaceContainer = Color(0xFF14141C)
val SurfaceContainerHigh = Color(0xFF1C1C26)
val SurfaceContainerHighest = Color(0xFF262633)

val M3Primary = Color(0xFFFFFFFF)
val M3OnPrimary = Color(0xFF060609)
val M3PrimaryContainer = Color(0xFF1E1E28)
val M3OnPrimaryContainer = Color(0xFFFFFFFF)

// Monochrome architectural hierarchy (zero neon colors)
val ForgeAccent = Color(0xFFFFFFFF)
val ForgeAccentBlue = Color(0xFFA6A6B4)
val ForgeAccentContainer = Color(0xFF181822)
val ForgeEmerald = Color(0xFFEAEAF2)
val ForgeEmeraldContainer = Color(0xFF16161F)
val ForgeAmber = Color(0xFFD0D0DC)
val ForgeAmberContainer = Color(0xFF16161F)
val ForgeAmberBorder = Color(0xFF565666)

val M3Secondary = Color(0xFFA6A6B4)
val M3SecondaryContainer = Color(0xFF181822)
val M3OnSecondaryContainer = Color(0xFFE8E8F0)

val M3Tertiary = Color(0xFFD4D4DE)
val M3TertiaryContainer = Color(0xFF16161F)
val M3OnTertiaryContainer = Color(0xFFF0F0F6)

val M3Error = Color(0xFFEF4444)
val M3ErrorContainer = Color(0xFF261214)
val M3OnErrorContainer = Color(0xFFFECACA)

val M3OnSurface = Color(0xFFF6F6FA)
val M3OnSurfaceVariant = Color(0xFF8E8E9C)
val M3Outline = Color(0xFF4A4A56)
val M3OutlineVariant = Color(0xFF23232E)

/** Sleek monochrome layered-graphite engine badge planes. */
fun EngineType.badgeColors(): Pair<Color, Color> = when (this) {
    EngineType.RMMZ -> Color(0xFF191922) to Color(0xFFFFFFFF)
    EngineType.RMMV -> Color(0xFF171720) to Color(0xFFE4E4EE)
    EngineType.RMVXA -> Color(0xFF15151E) to Color(0xFFD4D4DE)
    EngineType.RMVX -> Color(0xFF14141C) to Color(0xFFC8C8D4)
    EngineType.RMXP -> Color(0xFF13131B) to Color(0xFFDCDCE6)
    EngineType.RM2003 -> Color(0xFF15151E) to Color(0xFFC4C4D0)
    EngineType.RM2000 -> Color(0xFF12121A) to Color(0xFFB8B8C6)
    EngineType.RENPY_8 -> Color(0xFF1A1A24) to Color(0xFFFFFFFF)
    EngineType.RENPY_7 -> Color(0xFF161620) to Color(0xFFD8D8E4)
    EngineType.GODOT_4 -> Color(0xFF1B1B25) to Color(0xFFFFFFFF)
    EngineType.GODOT_3 -> Color(0xFF161620) to Color(0xFFD4D4DE)
}
