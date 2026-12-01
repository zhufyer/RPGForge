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
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeCardShape
import com.rpgforge.app.ui.theme.JetBrainsMonoFamily
import java.io.File

/**
 * Monochrome obsidian angular launch screen synchronized with the Isometric Hex Engine & Blade style.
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
            .background(Color(0xFF060609))
    ) {
        if (coverFile != null) {
            AsyncImage(
                model = coverFile,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(38.dp)
                    .alpha(0.30f)
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.rpgforge_emblem),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(46.dp)
                    .alpha(0.16f)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0x990A0A0F), Color(0xF0050508))
                    )
                )
        )

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                ModuleHybridIcon(module = moduleId, size = 58.dp, showVersionBadge = true)

                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    tint = Color(0xFFA6A6B4),
                    modifier = Modifier.size(22.dp)
                )

                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(ForgeCardShape)
                        .background(Color(0xFF101016))
                        .border(1.2.dp, ForgeBevelBorderBrush, ForgeCardShape),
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
                text = statusText.uppercase(),
                color = Color(0xFFF0F0F6),
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )

            Spacer(Modifier.height(14.dp))

            // Razor-sharp unrounded monochrome white/silver sweeping progress bar
            Canvas(
                modifier = Modifier
                    .width(230.dp)
                    .height(4.dp)
            ) {
                drawRect(color = Color(0xFF23232E))
                val seg1W = size.width * 0.28f
                val seg2W = size.width * 0.14f
                val x1 = ((sweep * (size.width + seg1W)) - seg1W)
                val x2 = (((sweep + 0.52f) % 1f) * (size.width + seg2W) - seg2W)

                fun drawClampedSeg(startX: Float, segW: Float) {
                    val left = startX.coerceIn(0f, size.width)
                    val right = (startX + segW).coerceIn(0f, size.width)
                    if (right - left > 2f) {
                        drawRect(
                            brush = Brush.horizontalGradient(listOf(Color(0xFF8E8E9C), Color(0xFFFFFFFF))),
                            topLeft = Offset(left, 0f),
                            size = Size(right - left, size.height)
                        )
                    }
                }
                drawClampedSeg(x1, seg1W)
                drawClampedSeg(x2, seg2W)
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 22.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = "POWERED BY",
                color = Color(0xFF8E8E9C),
                fontFamily = JetBrainsMonoFamily,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.2.sp
            )
            Text(
                text = "RPGFORGE",
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.4.sp
            )
        }
    }
}
