package com.rpgforge.app.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * RPGForge Angular Faceted Geometry System ("Isometric Blade & Hex"):
 * Every surface uses sharp 45-degree chamfered cuts, hexagonal crests,
 * diamond status indicators, and monochrome specular bevels matching the app icon.
 */
val ForgeCardShape = CutCornerShape(topStart = 14.dp, topEnd = 3.dp, bottomEnd = 14.dp, bottomStart = 3.dp)
val ForgeCardSymmetricShape = CutCornerShape(10.dp)
val ForgeCardSmallShape = CutCornerShape(topStart = 9.dp, topEnd = 2.dp, bottomEnd = 9.dp, bottomStart = 2.dp)
val ForgeChipShape = CutCornerShape(topStart = 7.dp, topEnd = 2.dp, bottomEnd = 7.dp, bottomStart = 2.dp)
val ForgeButtonShape = CutCornerShape(topStart = 10.dp, topEnd = 2.dp, bottomEnd = 10.dp, bottomStart = 2.dp)
val ForgeDialogShape = CutCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomEnd = 18.dp, bottomStart = 4.dp)
val ForgeMicroCutShape = CutCornerShape(4.dp)
val ForgeSharpRect = CutCornerShape(0.dp)

/** Pointy-top 6-sided vertical hexagon matching the RPGForge launcher icon. */
val ForgeHexagonShape = GenericShape { size, _ ->
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val rx = size.width * 0.49f
    val ry = size.height * 0.49f
    for (i in 0..5) {
        val angle = Math.toRadians((60 * i - 90).toDouble())
        val x = cx + rx * cos(angle).toFloat()
        val y = cy + ry * sin(angle).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Razor 4-point diamond used for status markers & geometric accents. */
val ForgeDiamondShape = GenericShape { size, _ ->
    moveTo(size.width * 0.5f, 0f)
    lineTo(size.width, size.height * 0.5f)
    lineTo(size.width * 0.5f, size.height)
    lineTo(0f, size.height * 0.5f)
    close()
}

/** 3-plane isometric monochrome bevel border (top-left specular white -> graphite -> shadow). */
val ForgeBevelBorderBrush = Brush.linearGradient(
    colors = listOf(
        Color(0x48FFFFFF),
        Color(0xFF42424E),
        Color(0xFF1D1D26)
    )
)

val ForgeSubtleBevelBrush = Brush.linearGradient(
    colors = listOf(
        Color(0x28FFFFFF),
        Color(0xFF2B2B36),
        Color(0xFF181820)
    )
)

val ForgeActiveBevelBrush = Brush.linearGradient(
    colors = listOf(
        Color(0xFFFFFFFF),
        Color(0xFFA6A6B4),
        Color(0xFF4A4A56)
    )
)

val ForgeFacetCardBrush = Brush.linearGradient(
    colors = listOf(
        Color(0xFF15151E),
        Color(0xFF0C0C12),
        Color(0xFF09090E)
    )
)
