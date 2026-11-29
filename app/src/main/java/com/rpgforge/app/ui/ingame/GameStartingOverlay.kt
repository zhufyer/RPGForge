package com.rpgforge.app.ui.ingame

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rpgforge.app.R
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.ui.components.ModuleHybridIcon
import java.io.File

/**
 * GameFusion-inspired full-screen blurred cover launch screen used across RPGForge engines:
 * - Soft blurred game cover background + obsidian vignette
 * - Center hero: [Module Hybrid Icon]  ⇄  [Game Cover Icon]
 * - "Game starting..." status + glowing animated cyan segmented pill bar
 * - Bottom-right "Powered by RPGFORGE" brand mark
 */
@Composable
fun GameStartingOverlay(
    gameTitle: String,
    statusText: String = "Game starting...",
    moduleId: EngineModuleId = EngineModuleId.RPGMAKER,
    coverImagePath: String? = null
) {
    val coverFile = coverImagePath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.isFile }
    val infinite = rememberInfiniteTransition(label = "rf_boot_bar")
    val sweep by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rf_boot_sweep"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF05070B))
    ) {
        // Blurred ambient cover backdrop
        if (coverFile != null) {
            AsyncImage(
                model = coverFile,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(38.dp)
                    .alpha(0.36f)
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.rpgforge_emblem),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(46.dp)
                    .alpha(0.18f)
            )
        }

        // Deep cinematic radial vignette
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0x990B0E15), Color(0xEE040508))
                    )
                )
        )

        // Center launch hero
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                ModuleHybridIcon(module = moduleId, size = 56.dp, showVersionBadge = true)

                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    tint = Color(0xFFB8C4D4),
                    modifier = Modifier.size(22.dp)
                )

                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF141923))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (coverFile != null) {
                        AsyncImage(
                            model = coverFile,
                            contentDescription = gameTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.rpgforge_emblem),
                            contentDescription = gameTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            Spacer(Modifier.height(28.dp))

            Text(
                text = statusText,
                color = Color(0xFFE6ECF5),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.2.sp
            )

            Spacer(Modifier.height(14.dp))

            // Animated cyan segmented pill progress bar
            Canvas(
                modifier = Modifier
                    .width(230.dp)
                    .height(6.dp)
            ) {
                val r = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = Color(0xFF2B313C),
                    cornerRadius = r
                )
                val seg1W = size.width * 0.28f
                val seg2W = size.width * 0.14f
                val x1 = ((sweep * (size.width + seg1W)) - seg1W)
                val x2 = (((sweep + 0.52f) % 1f) * (size.width + seg2W) - seg2W)

                fun drawClampedSeg(startX: Float, segW: Float) {
                    val left = startX.coerceIn(0f, size.width)
                    val right = (startX + segW).coerceIn(0f, size.width)
                    if (right - left > 2f) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(listOf(Color(0xFF06B6D4), Color(0xFF22E5FF))),
                            topLeft = Offset(left, 0f),
                            size = Size(right - left, size.height),
                            cornerRadius = r
                        )
                    }
                }
                drawClampedSeg(x1, seg1W)
                drawClampedSeg(x2, seg2W)
            }
        }

        // Bottom-right "Powered by RPGFORGE" watermark
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 22.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = "Powered by",
                color = Color(0xFF8C96A6),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "RPGFORGE",
                color = Color(0xFFF0F4FA),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.6.sp
            )
        }
    }
}
