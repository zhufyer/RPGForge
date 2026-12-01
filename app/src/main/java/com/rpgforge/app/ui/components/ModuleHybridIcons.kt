package com.rpgforge.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rpgforge.app.R
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.ui.theme.ForgeHexagonShape

/**
 * Monochrome Isometric Hexagonal Engine Module Vector Icon matching the RPGForge brand geometry.
 */
@Composable
fun ModuleHybridIcon(
    module: EngineModuleId,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    @Suppress("UNUSED_PARAMETER") showVersionBadge: Boolean = true
) {
    val resId = when (module) {
        EngineModuleId.RPGMAKER -> R.drawable.ic_module_rpgmaker
        EngineModuleId.RENPY_8 -> R.drawable.ic_module_renpy8
        EngineModuleId.RENPY_7 -> R.drawable.ic_module_renpy7
        EngineModuleId.GODOT_4 -> R.drawable.ic_module_godot4
        EngineModuleId.GODOT_3 -> R.drawable.ic_module_godot3
    }
    Image(
        painter = painterResource(id = resId),
        contentDescription = module.displayName,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(size)
            .clip(ForgeHexagonShape)
    )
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
        showVersionBadge = false
    )
}
