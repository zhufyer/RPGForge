package com.rpgforge.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.storage.EngineModuleId

/**
 * Bespoke hybrid vector icons fusing RPGForge's forged titanium hexagon + cyan/blue forge anvil
 * with each individual engine's signature visual motif (RPG Maker, Ren'Py 8/7, Godot 4/3).
 */
@Composable
fun ModuleHybridIcon(
    module: EngineModuleId,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    showVersionBadge: Boolean = true
) {
    val primaryColor = when (module) {
        EngineModuleId.RPGMAKER -> Color(0xFF38BDF8)
        EngineModuleId.RENPY_8 -> Color(0xFFF472B6)
        EngineModuleId.RENPY_7 -> Color(0xFFC084FC)
        EngineModuleId.GODOT_4 -> Color(0xFF478CBF)
        EngineModuleId.GODOT_3 -> Color(0xFF2DD4BF)
    }
    val secondaryColor = Color(0xFF22E5FF)
    val versionTag = when (module) {
        EngineModuleId.RENPY_8 -> "8"
        EngineModuleId.RENPY_7 -> "7"
        EngineModuleId.GODOT_4 -> "4"
        EngineModuleId.GODOT_3 -> "3"
        EngineModuleId.RPGMAKER -> null
    }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            drawForgedHexBase(primaryColor, secondaryColor)
            when (module) {
                EngineModuleId.RPGMAKER -> drawRpgMakerForgeGlyph(primaryColor, secondaryColor)
                EngineModuleId.RENPY_8, EngineModuleId.RENPY_7 -> drawRenpyForgeGlyph(primaryColor, secondaryColor)
                EngineModuleId.GODOT_4, EngineModuleId.GODOT_3 -> drawGodotForgeGlyph(primaryColor, secondaryColor)
            }
        }

        if (showVersionBadge && versionTag != null && size >= 28.dp) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF0C1018))
                    .padding(horizontal = 3.5.dp, vertical = 0.5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = versionTag,
                    color = primaryColor,
                    fontSize = if (size >= 40.dp) 9.sp else 7.5.sp,
                    fontWeight = FontWeight.Black,
                    lineHeight = 10.sp
                )
            }
        }
    }
}

@Composable
fun EngineHybridBadgeIcon(
    engineType: EngineType,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    ModuleHybridIcon(
        module = engineType.requiredModule,
        modifier = modifier,
        size = size,
        showVersionBadge = size >= 28.dp
    )
}

private fun DrawScope.drawForgedHexBase(accent: Color, forgeCyan: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    val r = minOf(w, h) * 0.47f

    val hexPath = Path().apply {
        for (i in 0..5) {
            val angle = Math.toRadians((60 * i - 90).toDouble())
            val px = cx + r * kotlin.math.cos(angle).toFloat()
            val py = cy + r * kotlin.math.sin(angle).toFloat()
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }

    // Obsidian forged interior with subtle engine-tinted radial glow
    drawPath(
        path = hexPath,
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.24f), Color(0xFF0D111A)),
            center = Offset(cx, cy),
            radius = r * 1.15f
        )
    )

    // Titanium-to-cyan metallic beveled hex frame
    drawPath(
        path = hexPath,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFAEB8C7), forgeCyan.copy(alpha = 0.72f), Color(0xFF3E4756)),
            start = Offset(w * 0.15f, 0f),
            end = Offset(w * 0.85f, h)
        ),
        style = Stroke(width = (w * 0.068f).coerceAtLeast(1.4f), join = StrokeJoin.Round)
    )

    // Subtle anvil horn baseline at bottom interior (RPGForge signature)
    val anvilY = h * 0.75f
    drawLine(
        brush = Brush.horizontalGradient(listOf(Color.Transparent, forgeCyan.copy(alpha = 0.65f), Color.Transparent)),
        start = Offset(w * 0.24f, anvilY),
        end = Offset(w * 0.76f, anvilY),
        strokeWidth = (w * 0.045f).coerceAtLeast(1.0f),
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawRpgMakerForgeGlyph(accent: Color, forgeCyan: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // Forged RPG Diamond Sword + Anvil Crossguard
    val blade = Path().apply {
        moveTo(cx, h * 0.20f)
        lineTo(cx + w * 0.085f, h * 0.34f)
        lineTo(cx + w * 0.065f, h * 0.68f)
        lineTo(cx, h * 0.75f)
        lineTo(cx - w * 0.065f, h * 0.68f)
        lineTo(cx - w * 0.085f, h * 0.34f)
        close()
    }
    drawPath(
        path = blade,
        brush = Brush.verticalGradient(listOf(forgeCyan, accent, Color(0xFF1D4ED8)))
    )

    // Winged Anvil Crossguard (RPGForge × RPG Maker crest)
    val guard = Path().apply {
        moveTo(w * 0.23f, h * 0.49f)
        lineTo(w * 0.77f, h * 0.49f)
        lineTo(w * 0.69f, h * 0.58f)
        lineTo(w * 0.31f, h * 0.58f)
        close()
    }
    drawPath(path = guard, brush = Brush.horizontalGradient(listOf(accent, forgeCyan, accent)))

    // RPG pixel gem spark
    drawCircle(Color.White, radius = (w * 0.038f).coerceAtLeast(1.1f), center = Offset(cx, h * 0.36f))
}

private fun DrawScope.drawRenpyForgeGlyph(accent: Color, forgeCyan: Color) {
    val w = size.width
    val h = size.height

    // Stylized Visual Novel Dialogue Card / Book Page fused with Forge Blade tip
    val bubbleW = w * 0.48f
    val bubbleH = h * 0.32f
    val left = (w - bubbleW) * 0.5f
    val top = h * 0.27f

    drawRoundRect(
        brush = Brush.linearGradient(listOf(accent, forgeCyan)),
        topLeft = Offset(left, top),
        size = Size(bubbleW, bubbleH),
        cornerRadius = CornerRadius(w * 0.09f, w * 0.09f),
        style = Stroke(width = (w * 0.062f).coerceAtLeast(1.3f))
    )

    // Dialogue tail / forged quill nib
    val nib = Path().apply {
        moveTo(w * 0.44f, top + bubbleH)
        lineTo(w * 0.50f, h * 0.72f)
        lineTo(w * 0.58f, top + bubbleH)
        close()
    }
    drawPath(nib, brush = Brush.verticalGradient(listOf(forgeCyan, accent)))

    // Dialogue story lines inside bubble
    val lineStroke = (w * 0.045f).coerceAtLeast(1.0f)
    drawLine(
        color = Color.White.copy(alpha = 0.92f),
        start = Offset(left + bubbleW * 0.22f, top + bubbleH * 0.38f),
        end = Offset(left + bubbleW * 0.78f, top + bubbleH * 0.38f),
        strokeWidth = lineStroke,
        cap = StrokeCap.Round
    )
    drawLine(
        color = forgeCyan,
        start = Offset(left + bubbleW * 0.22f, top + bubbleH * 0.66f),
        end = Offset(left + bubbleW * 0.62f, top + bubbleH * 0.66f),
        strokeWidth = lineStroke,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawGodotForgeGlyph(accent: Color, forgeCyan: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // Stylized Godot Robot Head Silhouette fused with RPGForge cyan glow
    val headW = w * 0.50f
    val headH = h * 0.36f
    val left = cx - headW * 0.5f
    val top = h * 0.32f

    // 3 iconic top gear notches (Godot crown)
    val notchW = headW * 0.20f
    val notchH = h * 0.09f
    for (dx in listOf(-0.33f, 0f, 0.33f)) {
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(forgeCyan, accent)),
            topLeft = Offset(cx + headW * dx - notchW * 0.5f, top - notchH * 0.75f),
            size = Size(notchW, notchH),
            cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
        )
    }

    // Main robot faceplate
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(forgeCyan, accent)),
        topLeft = Offset(left, top),
        size = Size(headW, headH),
        cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
    )

    // Bright circular Godot eyes
    val eyeR = (w * 0.058f).coerceAtLeast(1.3f)
    val eyeY = top + headH * 0.44f
    drawCircle(Color(0xFF0A0F18), radius = eyeR * 1.25f, center = Offset(cx - headW * 0.24f, eyeY))
    drawCircle(Color(0xFF0A0F18), radius = eyeR * 1.25f, center = Offset(cx + headW * 0.24f, eyeY))
    drawCircle(Color.White, radius = eyeR * 0.72f, center = Offset(cx - headW * 0.24f, eyeY))
    drawCircle(Color.White, radius = eyeR * 0.72f, center = Offset(cx + headW * 0.24f, eyeY))

    // Iconic Godot jaw/mouth bar
    drawLine(
        color = Color(0xFF0A0F18),
        start = Offset(left + headW * 0.20f, top + headH * 0.78f),
        end = Offset(left + headW * 0.80f, top + headH * 0.78f),
        strokeWidth = (w * 0.045f).coerceAtLeast(1.1f),
        cap = StrokeCap.Round
    )
}
