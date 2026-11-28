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
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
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

@Composable
fun ModuleAutoInstallDialog(
    game: GameEntry,
    module: EngineModuleId,
    onReadyToLaunch: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val states by ModuleManager.states.collectAsState()
    val phase = states[module] ?: ModuleInstallPhase.NotInstalled
    var attempt by remember(module, game.id) { mutableIntStateOf(0) }

    LaunchedEffect(module, game.id, attempt) {
        if (ModuleManager.isInstalled(context, module)) {
            delay(250L)
            onReadyToLaunch()
            return@LaunchedEffect
        }
        val res = ModuleManager.installModule(context, module)
        if (res.isSuccess) {
            delay(380L)
            onReadyToLaunch()
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (phase !is ModuleInstallPhase.Downloading && phase !is ModuleInstallPhase.Extracting) onDismiss()
        },
        containerColor = SurfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (icon, tint) = when (phase) {
                    is ModuleInstallPhase.Installed -> Icons.Rounded.CheckCircle to ForgeEmerald
                    is ModuleInstallPhase.Failed -> Icons.Rounded.ErrorOutline to M3Error
                    else -> Icons.Rounded.CloudDownload to ForgeAccent
                }
                Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = when (phase) {
                            is ModuleInstallPhase.Installed -> "Module Ready"
                            is ModuleInstallPhase.Failed -> "Download Failed"
                            is ModuleInstallPhase.Extracting -> "Installing Module…"
                            else -> "Downloading Engine Module…"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = M3OnSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(game.title, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant, maxLines = 1)
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceContainer)
                        .border(1.dp, M3OutlineVariant, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(module.targetVersion, color = M3OnSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(module.engineDetail, color = M3OnSurfaceVariant, fontSize = 11.5.sp)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF23252E))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(module.approxSizeLabel, color = M3OnSurface, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                when (phase) {
                    is ModuleInstallPhase.Downloading -> {
                        val frac = phase.fraction
                        if (frac >= 0f) {
                            LinearProgressIndicator(
                                progress = { frac },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = ForgeAccent,
                                trackColor = Color(0xFF252834)
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${ModuleManager.formatBytes(phase.bytesDownloaded)} / ${ModuleManager.formatBytes(phase.totalBytes)}", fontSize = 11.5.sp, color = M3OnSurfaceVariant)
                                Text("${(frac * 100).toInt()}%", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = M3OnSurface)
                            }
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = ForgeAccent,
                                trackColor = Color(0xFF252834)
                            )
                            Text("Connecting to RPGForge module repository…", fontSize = 11.5.sp, color = M3OnSurfaceVariant)
                        }
                    }
                    is ModuleInstallPhase.Extracting -> {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = ForgeEmerald,
                            trackColor = Color(0xFF252834)
                        )
                        Text("Verifying & installing runtime files (${phase.filesExtracted} extracted)…", fontSize = 11.5.sp, color = M3OnSurfaceVariant)
                    }
                    is ModuleInstallPhase.Installed -> {
                        Text("Installed ${phase.version} (${ModuleManager.formatBytes(phase.sizeBytes)}). Launching game…", fontSize = 12.sp, color = ForgeEmerald, fontWeight = FontWeight.Medium)
                    }
                    is ModuleInstallPhase.Failed -> {
                        Text(phase.message, fontSize = 12.sp, color = M3Error)
                    }
                    ModuleInstallPhase.NotInstalled -> {
                        Text("Preparing download…", fontSize = 12.sp, color = M3OnSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            if (phase is ModuleInstallPhase.Failed) {
                Button(
                    onClick = { attempt++ },
                    colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Retry", fontWeight = FontWeight.Bold) }
            }
        },
        dismissButton = {
            if (phase is ModuleInstallPhase.Failed) {
                OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                    Text("Cancel", color = M3OnSurfaceVariant)
                }
            }
        }
    )
}
