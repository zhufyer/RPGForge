package com.rpgforge.app.ui.ingame

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeHexagonShape
import kotlin.math.roundToInt

/**
 * Hexagonal obsidian floating menu button matching the RPGForge isometric emblem.
 */
@Composable
fun BoxScope.FloatingGamepadButton(
    onClick: () -> Unit
) {
    var offsetY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 18.dp, end = 12.dp)
            .offset { IntOffset(0, offsetY.roundToInt()) }
            .size(44.dp)
            .clip(ForgeHexagonShape)
            .background(Color(0xFF09090E).copy(alpha = 0.72f))
            .border(
                width = 1.2.dp,
                brush = ForgeBevelBorderBrush,
                shape = ForgeHexagonShape
            )
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offsetY = (offsetY + dragAmount.y).coerceIn(0f, 1200f)
                }
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.SportsEsports,
            contentDescription = "Open Game Menu",
            tint = Color.White.copy(alpha = 0.90f),
            modifier = Modifier.size(20.dp)
        )
    }
}
