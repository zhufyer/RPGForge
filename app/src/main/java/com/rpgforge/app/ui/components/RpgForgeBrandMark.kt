package com.rpgforge.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgforge.app.R
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeDiamondShape
import com.rpgforge.app.ui.theme.ForgeHexagonShape
import com.rpgforge.app.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Razor-sharp faceted Isometric Hex + Forged Blade brand emblem matching the monochrome SVG icon.
 */
@Composable
fun RpgForgeBrandEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    tint: Color = Color.White
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.45f
        val strokeW = (w * 0.085f).coerceAtLeast(1.6f)

        val hex = Path().apply {
            for (i in 0..5) {
                val a = Math.toRadians((60 * i - 90).toDouble())
                val x = cx + r * kotlin.math.cos(a).toFloat()
                val y = cy + r * kotlin.math.sin(a).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(hex, color = tint, style = Stroke(width = strokeW, join = StrokeJoin.Miter))

        // Sharp forged longsword silhouette
        val blade = Path().apply {
            moveTo(cx, h * 0.21f)
            lineTo(cx - w * 0.09f, h * 0.57f)
            lineTo(cx, h * 0.62f)
            lineTo(cx + w * 0.09f, h * 0.57f)
            close()
        }
        drawPath(blade, color = tint)

        // Winged crossguard
        drawLine(
            color = tint,
            start = Offset(w * 0.28f, h * 0.59f),
            end = Offset(w * 0.72f, h * 0.59f),
            strokeWidth = strokeW * 0.85f,
            cap = StrokeCap.Butt
        )
        // Grip & pommel
        drawLine(
            color = tint.copy(alpha = 0.75f),
            start = Offset(cx, h * 0.61f),
            end = Offset(cx, h * 0.78f),
            strokeWidth = strokeW * 0.8f,
            cap = StrokeCap.Butt
        )
    }
}

@Composable
fun RpgForgeSplashOverlay(onFinished: () -> Unit) {
    val emblemScale = remember { Animatable(0.76f) }
    val emblemAlpha = remember { Animatable(0f) }
    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkOffsetY = remember { Animatable(14f) }
    val glowAlpha = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch { emblemAlpha.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing)) }
        launch {
            emblemScale.animateTo(
                1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
            )
        }
        launch { glowAlpha.animateTo(0.42f, animationSpec = tween(540, easing = FastOutSlowInEasing)) }
        delay(260L)
        launch { wordmarkAlpha.animateTo(1f, animationSpec = tween(380, easing = FastOutSlowInEasing)) }
        launch { wordmarkOffsetY.animateTo(0f, animationSpec = tween(400, easing = FastOutSlowInEasing)) }
        delay(820L)
        launch { glowAlpha.animateTo(0f, animationSpec = tween(260, easing = LinearEasing)) }
        overlayAlpha.animateTo(0f, animationSpec = tween(280, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(overlayAlpha.value)
            .background(AmoledBackground)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onFinished() },
        contentAlignment = Alignment.Center
    ) {
        // Subtle architectural diagonal light beam across obsidian void
        Canvas(modifier = Modifier.fillMaxSize().alpha(glowAlpha.value * 0.4f)) {
            drawLine(
                brush = Brush.linearGradient(listOf(Color.Transparent, Color(0x33FFFFFF), Color.Transparent)),
                start = Offset(0f, size.height * 0.2f),
                end = Offset(size.width, size.height * 0.8f),
                strokeWidth = 1.5f
            )
            drawLine(
                brush = Brush.linearGradient(listOf(Color.Transparent, Color(0x22FFFFFF), Color.Transparent)),
                start = Offset(size.width, size.height * 0.2f),
                end = Offset(0f, size.height * 0.8f),
                strokeWidth = 1.5f
            )
        }

        Box(
            modifier = Modifier
                .size(280.dp)
                .alpha(glowAlpha.value)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.22f), Color(0xFF9A9AA8).copy(alpha = 0.10f), Color.Transparent)
                    )
                )
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .scale(emblemScale.value)
                    .alpha(emblemAlpha.value)
                    .clip(ForgeHexagonShape)
                    .border(1.5.dp, ForgeBevelBorderBrush, ForgeHexagonShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.rpgforge_emblem),
                    contentDescription = "RPGForge",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "RPGFORGE",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 5.0.sp,
                modifier = Modifier
                    .alpha(wordmarkAlpha.value)
                    .offset(y = wordmarkOffsetY.value.dp)
            )
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.alpha(wordmarkAlpha.value * 0.85f)
            ) {
                Box(Modifier.width(16.dp).height(1.dp).background(Color(0xFF4A4A56)))
                Box(Modifier.size(5.dp).clip(ForgeDiamondShape).background(Color.White))
                Text(
                    text = "RPG MAKER // REN'PY // GODOT",
                    color = Color(0xFF8E8E9C),
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.4.sp
                )
                Box(Modifier.size(5.dp).clip(ForgeDiamondShape).background(Color.White))
                Box(Modifier.width(16.dp).height(1.dp).background(Color(0xFF4A4A56)))
            }
        }
    }
}
