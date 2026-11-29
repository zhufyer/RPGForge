package com.rpgforge.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.rpgforge.app.core.model.EngineType

val AmoledBackground = Color(0xFF0A0B0D)
val AmoledSurface = Color(0xFF0A0B0D)
val SurfaceContainerLowest = Color(0xFF0E0F12)
val SurfaceContainerLow = Color(0xFF141519)
val SurfaceContainer = Color(0xFF18191E)
val SurfaceContainerHigh = Color(0xFF1F2128)
val SurfaceContainerHighest = Color(0xFF282B34)

val M3Primary = Color(0xFFF4F6FA)
val M3OnPrimary = Color(0xFF0D0E12)
val M3PrimaryContainer = Color(0xFF23252E)
val M3OnPrimaryContainer = Color(0xFFF4F6FA)

val ForgeAccent = Color(0xFF22D3EE)
val ForgeAccentBlue = Color(0xFF1D8EF7)
val ForgeAccentContainer = Color(0xFF0E2530)
val ForgeEmerald = Color(0xFF34D399)
val ForgeEmeraldContainer = Color(0xFF102A22)
val ForgeAmber = Color(0xFFF59E0B)
val ForgeAmberContainer = Color(0xFF2D1E0F)
val ForgeAmberBorder = Color(0xFF6B4518)

val M3Secondary = Color(0xFFB5B9C6)
val M3SecondaryContainer = Color(0xFF1C1E25)
val M3OnSecondaryContainer = Color(0xFFE6E9F2)

val M3Tertiary = Color(0xFF34D399)
val M3TertiaryContainer = Color(0xFF102A22)
val M3OnTertiaryContainer = Color(0xFFA7F3D0)

val M3Error = Color(0xFFF87171)
val M3ErrorContainer = Color(0xFF331618)
val M3OnErrorContainer = Color(0xFFFECACA)

val M3OnSurface = Color(0xFFF5F6FA)
val M3OnSurfaceVariant = Color(0xFF8C909E)
val M3Outline = Color(0xFF353844)
val M3OutlineVariant = Color(0xFF23252D)

fun EngineType.badgeColors(): Pair<Color, Color> = when (this) {
    EngineType.RMMZ -> Color(0xFF19243B) to Color(0xFF60A5FA)
    EngineType.RMMV -> Color(0xFF152538) to Color(0xFF93C5FD)
    EngineType.RMVXA -> Color(0xFF2B2112) to Color(0xFFFCD34D)
    EngineType.RMVX -> Color(0xFF2B1825) to Color(0xFFF9A8D4)
    EngineType.RMXP -> Color(0xFF122922) to Color(0xFF6EE7B7)
    EngineType.RM2003 -> Color(0xFF2C1B16) to Color(0xFFFDBA74)
    EngineType.RM2000 -> Color(0xFF1C222B) to Color(0xFFCBD5E1)
    EngineType.RENPY_8 -> Color(0xFF2D152C) to Color(0xFFF472B6)
    EngineType.RENPY_7 -> Color(0xFF231833) to Color(0xFFD8B4FE)
    EngineType.GODOT_4 -> Color(0xFF0E2638) to Color(0xFF38BDF8)
    EngineType.GODOT_3 -> Color(0xFF142836) to Color(0xFF67E8F9)
}
