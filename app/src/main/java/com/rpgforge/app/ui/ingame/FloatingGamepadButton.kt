package com.rpgforge.app.ui.ingame

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.rpgforge.app.ui.theme.ForgeHexagonShape
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure sharp monochrome isometric hexagonal floating menu handle with 3 crisp geometric lines (≡).
 * Matches the forged RPGForge monochrome theme — zero text clutter, draggable in X & Y.
 */
@Composable
fun BoxScope.FloatingGamepadButton(
    onClick: () -> Unit
) {
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 14.dp, end = 12.dp)
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .size(46.dp)
            .clip(ForgeHexagonShape)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offsetX = (offsetX + dragAmount.x).coerceIn(-1600f, 40f)
                    offsetY = (offsetY + dragAmount.y).coerceIn(-20f, 1200f)
                }
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f

            fun hexPath(radius: Float): Path {
                val p = Path()
                for (i in 0..5) {
                    val a = Math.toRadians((60 * i - 90).toDouble())
                    val x = cx + radius * cos(a).toFloat()
                    val y = cy + radius * sin(a).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                return p
            }

            val outerR = minOf(w, h) * 0.47f
            val innerR = minOf(w, h) * 0.39f
            val outerHex = hexPath(outerR)
            val innerHex = hexPath(innerR)

            // Obsidian faceted fill
            drawPath(
                path = outerHex,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xE816161F), Color(0xEC060609)),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )
            // Subtle inner geometric facet ring
            drawPath(
                path = innerHex,
                color = Color(0x38FFFFFF),
                style = Stroke(width = 1.dp.toPx())
            )
            // Razor metallic bevel border
            drawPath(
                path = outerHex,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFFFFFFF), Color(0xFF5A5A68), Color(0xFFC8C8D6)),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                ),
                style = Stroke(width = 1.6.dp.toPx())
            )

            // 3 sharp horizontal theme lines (≡) — clean, symmetrical, pure white
            val strokeW = 2.1.dp.toPx()
            val halfW = w * 0.19f
            val midHalfW = w * 0.22f
            val gap = h * 0.125f

            drawLine(
                color = Color.White,
                start = Offset(cx - halfW, cy - gap),
                end = Offset(cx + halfW, cy - gap),
                strokeWidth = strokeW,
                cap = StrokeCap.Butt
            )
            drawLine(
                color = Color.White,
                start = Offset(cx - midHalfW, cy),
                end = Offset(cx + midHalfW, cy),
                strokeWidth = strokeW,
                cap = StrokeCap.Butt
            )
            drawLine(
                color = Color.White,
                start = Offset(cx - halfW, cy + gap),
                end = Offset(cx + halfW, cy + gap),
                strokeWidth = strokeW,
                cap = StrokeCap.Butt
            )
        }
    }
}
