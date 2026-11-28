package com.rpgforge.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.ForgeAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RpgForgeBrandEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    tint: Color = Color.White,
    traceProgress: Float = 1f,
    controlsAlpha: Float = 1f
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = (w * 0.095f).coerceAtLeast(1.8f)

        val fullPath = Path().apply {
            moveTo(w * 0.30f, h * 0.16f)
            lineTo(w * 0.14f, h * 0.42f)
            lineTo(w * 0.28f, h * 0.80f)
            lineTo(w * 0.66f, h * 0.80f)
            lineTo(w * 0.86f, h * 0.50f)
            lineTo(w * 0.72f, h * 0.22f)
            lineTo(w * 0.42f, h * 0.22f)
        }

        val measure = PathMeasure()
        measure.setPath(fullPath, false)
        val drawn = Path()
        measure.getSegment(0f, measure.length * traceProgress.coerceIn(0f, 1f), drawn, true)

        drawPath(
            path = drawn,
            color = tint,
            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        if (controlsAlpha > 0.01f) {
            val cColor = tint.copy(alpha = controlsAlpha)
            val dCx = w * 0.36f
            val dCy = h * 0.51f
            val arm = w * 0.085f
            drawLine(cColor, Offset(dCx - arm, dCy), Offset(dCx + arm, dCy), strokeWidth = strokeW * 0.82f, cap = StrokeCap.Round)
            drawLine(cColor, Offset(dCx, dCy - arm), Offset(dCx, dCy + arm), strokeWidth = strokeW * 0.82f, cap = StrokeCap.Round)
            val dotR = w * 0.056f
            drawCircle(cColor, radius = dotR, center = Offset(w * 0.57f, h * 0.51f))
            drawCircle(cColor, radius = dotR, center = Offset(w * 0.71f, h * 0.51f))
        }
    }
}

@Composable
fun RpgForgeSplashOverlay(onFinished: () -> Unit) {
    val trace = remember { Animatable(0f) }
    val emblemScale = remember { Animatable(0.84f) }
    val controlsAlpha = remember { Animatable(0f) }
    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkOffsetX = remember { Animatable(18f) }
    val glowAlpha = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch { trace.animateTo(1f, animationSpec = tween(520, easing = FastOutSlowInEasing)) }
        launch { emblemScale.animateTo(1f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
        launch { glowAlpha.animateTo(0.28f, animationSpec = tween(560, easing = FastOutSlowInEasing)) }
        delay(320L)
        launch { controlsAlpha.animateTo(1f, animationSpec = tween(260, easing = FastOutSlowInEasing)) }
        launch { wordmarkAlpha.animateTo(1f, animationSpec = tween(380, easing = FastOutSlowInEasing)) }
        launch { wordmarkOffsetX.animateTo(0f, animationSpec = tween(420, easing = FastOutSlowInEasing)) }
        delay(760L)
        launch { glowAlpha.animateTo(0f, animationSpec = tween(260, easing = LinearEasing)) }
        overlayAlpha.animateTo(0f, animationSpec = tween(300, easing = FastOutSlowInEasing))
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
                .size(260.dp)
                .alpha(glowAlpha.value)
                .background(Brush.radialGradient(colors = listOf(ForgeAccent.copy(alpha = 0.45f), Color.Transparent)))
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                RpgForgeBrandEmblem(
                    size = 46.dp,
                    tint = Color.White,
                    traceProgress = trace.value,
                    controlsAlpha = controlsAlpha.value,
                    modifier = Modifier.scale(emblemScale.value)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "RPGFORGE",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.4.sp,
                    modifier = Modifier.alpha(wordmarkAlpha.value).offset(x = wordmarkOffsetX.value.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "MODULAR ENGINE RUNTIME  •  v3.0",
                color = Color(0xFF6B7080),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.0.sp,
                modifier = Modifier.alpha(wordmarkAlpha.value * 0.85f)
            )
        }
    }
}
