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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.rpgforge.app.ui.theme.ForgeAccent
import com.rpgforge.app.ui.theme.ForgeAccentBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Crisp forged hex + sword-and-anvil brand emblem synchronized with the v4.0 launcher icon.
 */
@Composable
fun RpgForgeBrandEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    tint: Color = ForgeAccent
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.45f
        val strokeW = (w * 0.082f).coerceAtLeast(1.5f)

        val hex = Path().apply {
            for (i in 0..5) {
                val a = Math.toRadians((60 * i - 90).toDouble())
                val x = cx + r * kotlin.math.cos(a).toFloat()
                val y = cy + r * kotlin.math.sin(a).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(hex, color = tint, style = Stroke(width = strokeW, join = StrokeJoin.Round))

        // Central forged blade
        drawLine(
            color = tint,
            start = Offset(cx, h * 0.24f),
            end = Offset(cx, h * 0.76f),
            strokeWidth = strokeW * 0.95f,
            cap = StrokeCap.Round
        )
        // Anvil wings
        drawLine(
            color = tint,
            start = Offset(w * 0.27f, h * 0.52f),
            end = Offset(w * 0.73f, h * 0.52f),
            strokeWidth = strokeW * 0.85f,
            cap = StrokeCap.Round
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
        Box(
            modifier = Modifier
                .size(280.dp)
                .alpha(glowAlpha.value)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.24f), Color(0xFF9A9AA8).copy(alpha = 0.12f), Color.Transparent)
                    )
                )
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Image(
                painter = painterResource(id = R.drawable.rpgforge_emblem),
                contentDescription = "RPGForge",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(96.dp)
                    .scale(emblemScale.value)
                    .alpha(emblemAlpha.value)
                    .clip(RoundedCornerShape(24.dp))
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "RPGFORGE",
                color = Color.White,
                fontSize = 25.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 3.0.sp,
                modifier = Modifier
                    .alpha(wordmarkAlpha.value)
                    .offset(y = wordmarkOffsetY.value.dp)
            )
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.alpha(wordmarkAlpha.value * 0.85f)
            ) {
                Text(
                    text = "RPG MAKER  •  REN'PY  •  GODOT",
                    color = Color(0xFF7B8798),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.8.sp
                )
            }
        }
    }
}
