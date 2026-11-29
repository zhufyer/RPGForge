package com.rpgforge.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgforge.app.core.model.GameEntry
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.ModuleDeliveryType
import com.rpgforge.app.core.storage.ModuleInstallPhase
import com.rpgforge.app.core.storage.ModuleManager
import com.rpgforge.app.ui.theme.ForgeAccent
import com.rpgforge.app.ui.theme.ForgeEmerald
import com.rpgforge.app.ui.theme.M3Error
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnSurface
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.SurfaceContainer
import com.rpgforge.app.ui.theme.SurfaceContainerLow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ModuleAutoInstallDialog(
    game: GameEntry,
    module: EngineModuleId,
    onReadyToLaunch: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val states by ModuleManager.states.collectAsState()
    val phase = states[module] ?: ModuleInstallPhase.NotInstalled
    var started by remember(module) { mutableStateOf(false) }

    LaunchedEffect(module) {
        if (!started) {
            started = true
            if (ModuleManager.isInstalled(context, module)) {
                onReadyToLaunch()
            } else {
                val res = ModuleManager.installModule(context, module)
                if (res.isSuccess && module.deliveryType == ModuleDeliveryType.ARCHIVE_TAR_GZ) {
                    delay(260L)
                    onReadyToLaunch()
                }
            }
        }
    }

    // Automatically launch as soon as Android package installer finishes for Godot modules!
    LaunchedEffect(phase) {
        if (phase is ModuleInstallPhase.Installed && module.deliveryType == ModuleDeliveryType.NATIVE_APK) {
            delay(220L)
            onReadyToLaunch()
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (phase !is ModuleInstallPhase.Downloading && phase !is ModuleInstallPhase.Extracting) {
                onDismiss()
            }
        },
        containerColor = SurfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModuleHybridIcon(module = module, size = 44.dp, showVersionBadge = true)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = when (phase) {
                            is ModuleInstallPhase.Installed -> "Module Ready"
                            is ModuleInstallPhase.Failed -> "Module Install Failed"
                            is ModuleInstallPhase.AwaitingInstaller -> "Confirm Installation"
                            else -> "Preparing Engine Module"
                        },
                        color = M3OnSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${module.targetVersion}  ·  ${game.title}",
                        color = M3OnSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceContainer)
                        .border(1.dp, M3OutlineVariant, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(module.displayName, color = M3OnSurface, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(module.engineDetail, color = M3OnSurfaceVariant, fontSize = 11.5.sp)

                        when (phase) {
                            is ModuleInstallPhase.Downloading -> {
                                val pct = if (phase.fraction >= 0f) "${(phase.fraction * 100).toInt()}%" else "Connecting…"
                                val detail = if (phase.totalBytes > 0L) {
                                    "${ModuleManager.formatBytes(phase.bytesDownloaded)} / ${ModuleManager.formatBytes(phase.totalBytes)}"
                                } else {
                                    ModuleManager.formatBytes(phase.bytesDownloaded)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Downloading ${module.archiveFile}…", color = ForgeAccent, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    Text(pct, color = M3OnSurface, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                                if (phase.fraction >= 0f) {
                                    LinearProgressIndicator(
                                        progress = { phase.fraction },
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                        color = ForgeAccent,
                                        trackColor = Color(0xFF252834)
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                        color = ForgeAccent,
                                        trackColor = Color(0xFF252834)
                                    )
                                }
                                Text(detail, color = M3OnSurfaceVariant, fontSize = 11.sp)
                            }
                            is ModuleInstallPhase.Extracting -> {
                                Text("Installing runtime files (${phase.filesExtracted} extracted)…", color = ForgeEmerald, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                    color = ForgeEmerald,
                                    trackColor = Color(0xFF252834)
                                )
                            }
                            is ModuleInstallPhase.AwaitingInstaller -> {
                                Text(
                                    "Tap Install in the Android prompt to register ${module.targetVersion}. Your game will launch automatically once installed.",
                                    color = ForgeAccent,
                                    fontSize = 12.sp
                                )
                            }
                            is ModuleInstallPhase.Installed -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = ForgeEmerald, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Installed ${phase.version} — launching game…", color = ForgeEmerald, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            is ModuleInstallPhase.Failed -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.ErrorOutline, null, tint = M3Error, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(phase.message, color = M3Error, fontSize = 12.sp)
                                }
                            }
                            ModuleInstallPhase.NotInstalled -> {
                                Text("Preparing download (${module.approxSizeLabel})…", color = M3OnSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (phase is ModuleInstallPhase.Failed) {
                Button(
                    onClick = {
                        scope.launch {
                            val res = ModuleManager.installModule(context, module)
                            if (res.isSuccess && module.deliveryType == ModuleDeliveryType.ARCHIVE_TAR_GZ) onReadyToLaunch()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Retry Download", fontWeight = FontWeight.Bold) }
            } else if (phase is ModuleInstallPhase.AwaitingInstaller) {
                Button(
                    onClick = {
                        ModuleManager.refreshAll(context)
                        if (ModuleManager.isInstalled(context, module)) onReadyToLaunch()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Launch Now", fontWeight = FontWeight.Bold) }
            }
        },
        dismissButton = {
            if (phase !is ModuleInstallPhase.Downloading && phase !is ModuleInstallPhase.Extracting) {
                TextButton(onClick = onDismiss) { Text("Cancel", color = M3OnSurfaceVariant) }
            }
        }
    )
}
