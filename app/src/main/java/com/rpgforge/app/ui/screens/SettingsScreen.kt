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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgforge.app.BuildConfig
import com.rpgforge.app.core.model.LibraryViewMode
import com.rpgforge.app.core.storage.AppPreferences
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.ModuleManager
import com.rpgforge.app.core.storage.RtpPackageStatus
import com.rpgforge.app.ui.components.RpgForgeBrandEmblem
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.ForgeAmber
import com.rpgforge.app.ui.theme.ForgeAmberBorder
import com.rpgforge.app.ui.theme.ForgeAmberContainer
import com.rpgforge.app.ui.theme.ForgeEmerald
import com.rpgforge.app.ui.theme.ForgeEmeraldContainer
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.SurfaceContainer
import com.rpgforge.app.ui.theme.SurfaceContainerHigh
import com.rpgforge.app.ui.theme.SurfaceContainerLow

@Composable
fun SettingsScreen(
    prefs: AppPreferences,
    rtpPackages: List<RtpPackageStatus>,
    hasStoragePermission: Boolean,
    gameCount: Int,
    installedModuleCount: Int,
    onTogglePreference: (String, Boolean) -> Unit,
    onViewModeChange: (LibraryViewMode) -> Unit,
    onRenpyRendererChange: (String) -> Unit,
    onImportRtp: (String) -> Unit,
    onRequestStoragePermission: () -> Unit,
    onOpenModulesTab: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(AmoledBackground)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Settings", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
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
                        .clip(RoundedCornerShape(18.dp))
                        .background(SurfaceContainerLow)
                        .border(1.dp, M3OutlineVariant, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(SurfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) { RpgForgeBrandEmblem(size = 30.dp, tint = Color.White) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("RPGForge", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        Text("v${BuildConfig.VERSION_NAME}  ·  $gameCount Games  ·  $installedModuleCount/${EngineModuleId.entries.size} Modules", color = M3OnSurfaceVariant, fontSize = 12.sp)
                    }
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(SurfaceContainerHigh).clickable(onClick = onOpenModulesTab).padding(horizontal = 10.dp, vertical = 6.dp)
                    ) { Text("Modules", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (hasStoragePermission) ForgeEmeraldContainer else ForgeAmberContainer)
                        .border(1.dp, if (hasStoragePermission) ForgeEmerald.copy(alpha = 0.35f) else ForgeAmberBorder, RoundedCornerShape(14.dp))
                        .clickable(onClick = onRequestStoragePermission)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (hasStoragePermission) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber, null, tint = if (hasStoragePermission) ForgeEmerald else ForgeAmber, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (hasStoragePermission) "All Files Storage Granted" else "Storage Access Required", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (hasStoragePermission) "Full directory access enabled for saves & game scanning"
                            else "Tap to grant MANAGE_EXTERNAL_STORAGE permission",
                            color = if (hasStoragePermission) Color(0xFFA7F3D0) else Color(0xFFFDE68A),
                            fontSize = 11.sp
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = M3OnSurfaceVariant)
                }
            }

            item {
                SettingsGroupCard(title = "Ren'Py Engine (Ren'Py 8.5 · Ren'Py 7.7)") {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Graphics Renderer", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("auto" to "Auto (GLES2)", "gles2" to "GLES2").forEach { (key, label) ->
                                val active = prefs.renpyRenderer.equals(key, ignoreCase = true) ||
                                    (key == "auto" && !prefs.renpyRenderer.equals("gles2", ignoreCase = true))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) M3Primary else SurfaceContainer)
                                        .border(1.dp, if (active) M3Primary else M3OutlineVariant, RoundedCornerShape(10.dp))
                                        .clickable { onRenpyRendererChange(key) }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(label, color = if (active) M3OnPrimary else M3OnSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    CardDivider()
                    SettingsSwitchRow("Hardware Video Decoding", "Accelerate WebM/MP4 cutscenes in visual novels", prefs.renpyHardwareVideo) { onTogglePreference("renpy_hw_video", it) }
                    CardDivider()
                    SettingsSwitchRow("Isolated Per-Game Saves", "Store saves inside each game's game/saves folder", prefs.renpyIsolatedSaves) { onTogglePreference("renpy_isolated_saves", it) }
                    CardDivider()
                    SettingsSwitchRow("Developer Console (Shift+O)", "Enable built-in Ren'Py console accessible from RF Menu", prefs.renpyDevConsole) { onTogglePreference("renpy_dev_console", it) }
                }
            }

            item {
                SettingsGroupCard(title = "RPG Maker Runtime (v1.0.0)") {
                    SettingsSwitchRow("Case-Insensitive VFS", "Resolve Windows asset casing & Unicode differences", prefs.caseInsensitiveVfs) { onTogglePreference("case_insensitive_vfs", it) }
                    CardDivider()
                    SettingsSwitchRow("NW.js & Node.js Compatibility Shim", "Emulates fs, path, nw.App & DKTools_Localization", prefs.nwjsShimEnabled) { onTogglePreference("nwjs_shim", it) }
                    CardDivider()
                    SettingsSwitchRow("Runtime Error & Missing Asset Guard", "Prevents black-screen crashes on missing PNG/OGG assets", prefs.errorGuardEnabled) {
                        onTogglePreference("error_guard", it)
                        onTogglePreference("missing_asset_guard", it)
                    }
                    CardDivider()
                    SettingsSwitchRow("Force Canvas2D Renderer", "Fallback for GPUs with WebGL shader glitches", prefs.forceCanvasDefault) { onTogglePreference("force_canvas", it) }
                    CardDivider()
                    SettingsSwitchRow("Show Virtual Gamepad by Default", "Overlay customizable touch D-pad & action buttons", prefs.showVirtualGamepadByDefault) { onTogglePreference("virtual_gamepad", it) }
                }
            }

            item {
                SettingsGroupCard(title = "Library Layout") {
                    Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(LibraryViewMode.GRID_5 to "5-Col Grid", LibraryViewMode.LIST to "List").forEach { (mode, label) ->
                            val active = if (mode == LibraryViewMode.LIST) prefs.viewMode == LibraryViewMode.LIST else prefs.viewMode != LibraryViewMode.LIST
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) M3Primary else SurfaceContainer)
                                    .border(1.dp, if (active) M3Primary else M3OutlineVariant, RoundedCornerShape(10.dp))
                                    .clickable { onViewModeChange(mode) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(label, color = if (active) M3OnPrimary else M3OnSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (rtpPackages.isNotEmpty()) {
                item {
                    SettingsGroupCard(title = "Classic RPG Maker RTP Packages") {
                        rtpPackages.forEachIndexed { idx, pkg ->
                            if (idx > 0) CardDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { onImportRtp(pkg.id) }.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.FolderZip, null, tint = if (pkg.installed) ForgeEmerald else M3OnSurfaceVariant, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(pkg.label, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (pkg.installed) "Installed (${ModuleManager.formatBytes(pkg.sizeBytes)})" else "Tap to import ZIP package",
                                        color = if (pkg.installed) ForgeEmerald else M3OnSurfaceVariant,
                                        fontSize = 11.5.sp
                                    )
                                }
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = M3OnSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SettingsGroupCard(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = M3OnSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceContainerLow)
                .border(1.dp, M3OutlineVariant, RoundedCornerShape(16.dp))
        ) { content() }
    }
}

@Composable
private fun SettingsSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = M3OnSurfaceVariant, fontSize = 11.5.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = M3OnPrimary,
                checkedTrackColor = M3Primary,
                uncheckedThumbColor = M3OnSurfaceVariant,
                uncheckedTrackColor = SurfaceContainerHigh
            )
        )
    }
}

@Composable
private fun CardDivider() {
    HorizontalDivider(color = M3OutlineVariant, thickness = 1.dp, modifier = Modifier.padding(horizontal = 14.dp))
}
