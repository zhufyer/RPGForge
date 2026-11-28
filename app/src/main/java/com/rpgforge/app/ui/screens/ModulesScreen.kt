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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.rpgforge.app.core.storage.ModuleInstallPhase
import com.rpgforge.app.core.storage.ModuleManager
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.ForgeAccent
import com.rpgforge.app.ui.theme.ForgeAccentContainer
import com.rpgforge.app.ui.theme.ForgeEmerald
import com.rpgforge.app.ui.theme.ForgeEmeraldContainer
import com.rpgforge.app.ui.theme.M3Error
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnSurface
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.SurfaceContainer
import com.rpgforge.app.ui.theme.SurfaceContainerHigh
import com.rpgforge.app.ui.theme.SurfaceContainerLow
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
                Text("Engine Modules", color = M3OnSurface, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("$installedCount of ${EngineModuleId.entries.size} modules installed locally", color = M3OnSurfaceVariant, fontSize = 12.5.sp)
            }

            if (installedCount < EngineModuleId.entries.size) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (anyBusy) SurfaceContainerHigh else M3Primary)
                        .clickable(enabled = !anyBusy) {
                            scope.launch {
                                for (mod in EngineModuleId.entries) {
                                    if (!ModuleManager.isInstalled(context, mod)) {
                                        ModuleManager.installModule(context, mod)
                                    }
                                }
                                onStatusMessage("Engine modules sync complete")
                            }
                        }
                        .padding(horizontal = 13.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DownloadForOffline, null, tint = if (anyBusy) M3OnSurfaceVariant else M3OnPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (anyBusy) "Installing…" else "Install All", color = if (anyBusy) M3OnSurfaceVariant else M3OnPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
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
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceContainerLow)
                        .border(1.dp, M3OutlineVariant, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(ForgeAccentContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Extension, null, tint = ForgeAccent, modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Single-APK Modular Architecture", color = M3OnSurface, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "No external plugin APKs needed. When you launch any game, RPGForge auto-detects its engine and downloads missing modules automatically.",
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
                                onSuccess = { ver -> onStatusMessage("Installed module $ver") },
                                onFailure = { err -> onStatusMessage("Failed ${mod.targetVersion}: ${err.message}") }
                            )
                        }
                    },
                    onDelete = {
                        scope.launch {
                            ModuleManager.deleteModule(context, mod)
                            onStatusMessage("Removed module ${mod.targetVersion}")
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

    val accentColor = when (module) {
        EngineModuleId.RENPY_8 -> Color(0xFFF472B6)
        EngineModuleId.RENPY_7 -> Color(0xFFD8B4FE)
        EngineModuleId.RPGMAKER -> Color(0xFF93C5FD)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, M3OutlineVariant, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.14f))
                    .border(1.dp, accentColor.copy(alpha = 0.30f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when (module) {
                        EngineModuleId.RENPY_8 -> "RP8"
                        EngineModuleId.RENPY_7 -> "RP7"
                        EngineModuleId.RPGMAKER -> "RPG"
                    },
                    color = accentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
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
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceContainer)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            when (phase) {
                                is ModuleInstallPhase.Installed -> ForgeEmerald
                                is ModuleInstallPhase.Failed -> M3Error
                                is ModuleInstallPhase.Downloading, is ModuleInstallPhase.Extracting -> ForgeAccent
                                ModuleInstallPhase.NotInstalled -> M3OnSurfaceVariant.copy(alpha = 0.45f)
                            }
                        )
                )
                Spacer(Modifier.width(8.dp))
                Text(module.targetVersion, color = M3OnSurface, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }

            Text(
                text = when (phase) {
                    is ModuleInstallPhase.Installed -> "Installed · ${ModuleManager.formatBytes(phase.sizeBytes)}"
                    is ModuleInstallPhase.Downloading -> if (phase.fraction >= 0f) "${(phase.fraction * 100).toInt()}%" else "Connecting…"
                    is ModuleInstallPhase.Extracting -> "Extracting (${phase.filesExtracted})…"
                    is ModuleInstallPhase.Failed -> "Failed"
                    ModuleInstallPhase.NotInstalled -> "Download · ${module.approxSizeLabel}"
                },
                color = when (phase) {
                    is ModuleInstallPhase.Installed -> ForgeEmerald
                    is ModuleInstallPhase.Failed -> M3Error
                    is ModuleInstallPhase.Downloading, is ModuleInstallPhase.Extracting -> ForgeAccent
                    ModuleInstallPhase.NotInstalled -> M3OnSurfaceVariant
                },
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
        }

        when (phase) {
            is ModuleInstallPhase.Downloading -> {
                if (phase.fraction >= 0f) {
                    LinearProgressIndicator(
                        progress = { phase.fraction },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = ForgeAccent,
                        trackColor = Color(0xFF252834)
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = ForgeAccent,
                        trackColor = Color(0xFF252834)
                    )
                }
            }
            is ModuleInstallPhase.Extracting -> {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                    color = ForgeEmerald,
                    trackColor = Color(0xFF252834)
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
                    shape = RoundedCornerShape(10.dp),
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
                    Text(if (isBusy) "Installing…" else "Download & Install", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Box(
                    modifier = Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(ForgeEmeraldContainer).padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = ForgeEmerald, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ready to Play", color = ForgeEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    modifier = Modifier.height(36.dp).clip(RoundedCornerShape(10.dp)).background(SurfaceContainerHigh).clickable(enabled = !isBusy, onClick = onInstall).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Refresh, "Reinstall", tint = M3OnSurface, modifier = Modifier.size(16.dp))
                }
                Box(
                    modifier = Modifier.height(36.dp).clip(RoundedCornerShape(10.dp)).background(SurfaceContainerHigh).clickable(enabled = !isBusy, onClick = onDelete).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.DeleteOutline, "Remove", tint = M3Error, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
