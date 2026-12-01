package com.rpgforge.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.ModuleDeliveryType
import com.rpgforge.app.core.storage.ModuleInstallPhase
import com.rpgforge.app.core.storage.ModuleManager
import com.rpgforge.app.ui.components.ModuleHybridIcon
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeButtonShape
import com.rpgforge.app.ui.theme.ForgeCardShape
import com.rpgforge.app.ui.theme.ForgeCardSmallShape
import com.rpgforge.app.ui.theme.ForgeDiamondShape
import com.rpgforge.app.ui.theme.ForgeFacetCardBrush
import com.rpgforge.app.ui.theme.ForgeHexagonShape
import com.rpgforge.app.ui.theme.ForgeSharpRect
import com.rpgforge.app.ui.theme.ForgeSubtleBevelBrush
import com.rpgforge.app.ui.theme.JetBrainsMonoFamily
import com.rpgforge.app.ui.theme.M3Error
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnSurface
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.SurfaceContainer
import com.rpgforge.app.ui.theme.SurfaceContainerHigh
import kotlinx.coroutines.launch

@Composable
fun ModulesScreen(onStatusMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val states by ModuleManager.states.collectAsState()

    LaunchedEffect(Unit) { ModuleManager.refreshAll(context) }

    val installedCount = EngineModuleId.entries.count { states[it] is ModuleInstallPhase.Installed }
    val anyBusy = EngineModuleId.entries.any {
        val p = states[it]
        p is ModuleInstallPhase.Downloading || p is ModuleInstallPhase.Extracting
    }

    Column(modifier = Modifier.fillMaxSize().background(AmoledBackground)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    "ENGINE MODULES",
                    color = M3OnSurface,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.6.sp
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(5.dp).clip(ForgeDiamondShape).background(Color.White))
                    Text(
                        "$installedCount / ${EngineModuleId.entries.size} CORES READY",
                        color = M3OnSurfaceVariant,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        letterSpacing = 0.6.sp
                    )
                }
            }

            val missingInApp = EngineModuleId.entries.filter {
                it.deliveryType == ModuleDeliveryType.ARCHIVE_TAR_GZ && states[it] !is ModuleInstallPhase.Installed
            }
            if (missingInApp.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(ForgeButtonShape)
                        .background(if (anyBusy) SurfaceContainerHigh else M3Primary)
                        .border(1.dp, if (anyBusy) M3OutlineVariant else Color.White, ForgeButtonShape)
                        .clickable(enabled = !anyBusy) {
                            scope.launch {
                                for (mod in missingInApp) {
                                    ModuleManager.installModule(context, mod)
                                }
                                onStatusMessage("Core runtime modules installed")
                            }
                        }
                        .padding(horizontal = 13.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DownloadForOffline, null, tint = if (anyBusy) M3OnSurfaceVariant else M3OnPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (anyBusy) "SYNCING..." else "SYNC CORES",
                            color = if (anyBusy) M3OnSurfaceVariant else M3OnPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.6.sp
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ForgeCardShape)
                        .background(ForgeFacetCardBrush)
                        .border(1.dp, ForgeBevelBorderBrush, ForgeCardShape)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(ForgeHexagonShape)
                            .background(SurfaceContainerHigh)
                            .border(1.dp, ForgeBevelBorderBrush, ForgeHexagonShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Extension, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("MODULAR MULTI-ENGINE CORE", color = M3OnSurface, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.7.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "RPG Maker, Ren'Py 8/7 & Godot 4/3 runtimes download on demand with SHA-256 verification.",
                            color = M3OnSurfaceVariant,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            items(EngineModuleId.entries, key = { it.id }) { mod ->
                val phase = states[mod] ?: ModuleInstallPhase.NotInstalled
                ModuleCard(
                    module = mod,
                    phase = phase,
                    onInstall = {
                        scope.launch {
                            val res = ModuleManager.installModule(context, mod)
                            res.fold(
                                onSuccess = { ver ->
                                    if (mod.deliveryType == ModuleDeliveryType.NATIVE_APK) {
                                        onStatusMessage("Confirm Android install for $ver")
                                    } else {
                                        onStatusMessage("Installed module $ver")
                                    }
                                },
                                onFailure = { err -> onStatusMessage("Failed ${mod.targetVersion}: ${err.message}") }
                            )
                        }
                    },
                    onDelete = {
                        scope.launch {
                            ModuleManager.deleteModule(context, mod)
                            if (mod.deliveryType == ModuleDeliveryType.ARCHIVE_TAR_GZ) {
                                onStatusMessage("Removed module ${mod.targetVersion}")
                            }
                        }
                    }
                )
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ModuleCard(
    module: EngineModuleId,
    phase: ModuleInstallPhase,
    onInstall: () -> Unit,
    onDelete: () -> Unit
) {
    val isInstalled = phase is ModuleInstallPhase.Installed
    val isBusy = phase is ModuleInstallPhase.Downloading || phase is ModuleInstallPhase.Extracting

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeCardShape)
            .background(ForgeFacetCardBrush)
            .border(1.dp, if (isInstalled) ForgeBevelBorderBrush else ForgeSubtleBevelBrush, ForgeCardShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ModuleHybridIcon(module = module, size = 48.dp, showVersionBadge = true)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(module.displayName, color = M3OnSurface, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(module.engineDetail, color = M3OnSurfaceVariant, fontSize = 11.5.sp)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ForgeCardSmallShape)
                .background(SurfaceContainer)
                .border(1.dp, M3OutlineVariant, ForgeCardSmallShape)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(ForgeDiamondShape)
                        .background(
                            when (phase) {
                                is ModuleInstallPhase.Installed -> Color.White
                                is ModuleInstallPhase.Failed -> M3Error
                                is ModuleInstallPhase.Downloading, is ModuleInstallPhase.Extracting, is ModuleInstallPhase.AwaitingInstaller -> Color(0xFFD4D4DE)
                                ModuleInstallPhase.NotInstalled -> M3OnSurfaceVariant.copy(alpha = 0.4f)
                            }
                        )
                )
                Spacer(Modifier.width(8.dp))
                Text(module.targetVersion, color = M3OnSurface, fontFamily = JetBrainsMonoFamily, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }

            Text(
                text = when (phase) {
                    is ModuleInstallPhase.Installed -> if (phase.sizeBytes > 0L) "READY · ${ModuleManager.formatBytes(phase.sizeBytes)}" else "READY"
                    is ModuleInstallPhase.Downloading -> if (phase.fraction >= 0f) "${(phase.fraction * 100).toInt()}%" else "CONNECTING..."
                    is ModuleInstallPhase.Extracting -> "EXTRACTING (${phase.filesExtracted})..."
                    is ModuleInstallPhase.AwaitingInstaller -> "CONFIRM INSTALL..."
                    is ModuleInstallPhase.Failed -> "FAILED"
                    ModuleInstallPhase.NotInstalled -> "GET · ${module.approxSizeLabel}"
                },
                color = when (phase) {
                    is ModuleInstallPhase.Installed -> Color.White
                    is ModuleInstallPhase.Failed -> M3Error
                    is ModuleInstallPhase.Downloading, is ModuleInstallPhase.Extracting, is ModuleInstallPhase.AwaitingInstaller -> Color(0xFFE0E0EA)
                    ModuleInstallPhase.NotInstalled -> M3OnSurfaceVariant
                },
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold
            )
        }

        when (phase) {
            is ModuleInstallPhase.Downloading -> {
                if (phase.fraction >= 0f) {
                    LinearProgressIndicator(
                        progress = { phase.fraction },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(ForgeSharpRect),
                        color = Color.White,
                        trackColor = Color(0xFF262632)
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(ForgeSharpRect),
                        color = Color.White,
                        trackColor = Color(0xFF262632)
                    )
                }
            }
            is ModuleInstallPhase.Extracting, is ModuleInstallPhase.AwaitingInstaller -> {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(ForgeSharpRect),
                    color = Color(0xFFD4D4DE),
                    trackColor = Color(0xFF262632)
                )
            }
            is ModuleInstallPhase.Failed -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = M3Error, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(phase.message, color = M3Error, fontSize = 11.5.sp)
                }
            }
            else -> {}
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!isInstalled) {
                Button(
                    enabled = !isBusy,
                    onClick = onInstall,
                    modifier = Modifier.weight(1f).height(38.dp),
                    shape = ForgeButtonShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = M3Primary,
                        contentColor = M3OnPrimary,
                        disabledContainerColor = SurfaceContainerHigh,
                        disabledContentColor = M3OnSurfaceVariant
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Rounded.CloudDownload, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBusy) "INSTALLING..." else "DOWNLOAD & INSTALL", fontSize = 11.5.sp, fontWeight = FontWeight.Black, letterSpacing = 0.6.sp)
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(ForgeButtonShape)
                        .background(SurfaceContainerHigh)
                        .border(1.dp, ForgeBevelBorderBrush, ForgeButtonShape)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = Color.White, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("READY TO PLAY", color = Color.White, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                    }
                }
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(ForgeButtonShape)
                        .background(SurfaceContainer)
                        .border(1.dp, M3OutlineVariant, ForgeButtonShape)
                        .clickable(enabled = !isBusy, onClick = onInstall)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Refresh, "Reinstall", tint = M3OnSurface, modifier = Modifier.size(16.dp))
                }
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(ForgeButtonShape)
                        .background(SurfaceContainer)
                        .border(1.dp, M3Error.copy(alpha = 0.35f), ForgeButtonShape)
                        .clickable(enabled = !isBusy, onClick = onDelete)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.DeleteOutline, "Remove", tint = M3Error, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
