package com.rpgforge.app.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgforge.app.BuildConfig
import com.rpgforge.app.R
import com.rpgforge.app.core.model.LibraryViewMode
import com.rpgforge.app.core.storage.AppPreferences
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.ModuleManager
import com.rpgforge.app.core.storage.RtpPackageStatus
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.ForgeActiveBevelBrush
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeButtonShape
import com.rpgforge.app.ui.theme.ForgeCardShape
import com.rpgforge.app.ui.theme.ForgeCardSmallShape
import com.rpgforge.app.ui.theme.ForgeDiamondShape
import com.rpgforge.app.ui.theme.ForgeFacetCardBrush
import com.rpgforge.app.ui.theme.ForgeHexagonShape
import com.rpgforge.app.ui.theme.ForgeSubtleBevelBrush
import com.rpgforge.app.ui.theme.JetBrainsMonoFamily
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3Outline
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.SurfaceContainer
import com.rpgforge.app.ui.theme.SurfaceContainerHigh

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
    onFrameGenModeChange: (Int) -> Unit = {},
    onImportRtp: (String) -> Unit,
    onRequestStoragePermission: () -> Unit,
    onOpenModulesTab: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(modifier = Modifier.fillMaxSize().background(AmoledBackground)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "SETTINGS",
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.6.sp
            )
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
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(ForgeHexagonShape)
                            .border(1.2.dp, ForgeBevelBorderBrush, ForgeHexagonShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.rpgforge_emblem),
                            contentDescription = "RPGForge",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("RPGFORGE", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black, letterSpacing = 1.6.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "v${BuildConfig.VERSION_NAME} // $gameCount GAMES // $installedModuleCount/${EngineModuleId.entries.size} CORES",
                            color = M3OnSurfaceVariant,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.5.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(ForgeButtonShape)
                            .background(Color.White)
                            .clickable(onClick = onOpenModulesTab)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("MODULES", color = M3OnPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Black, letterSpacing = 0.6.sp)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ForgeCardSmallShape)
                        .background(if (hasStoragePermission) SurfaceContainer else Color(0xFF1A1A24))
                        .border(1.dp, if (hasStoragePermission) ForgeBevelBorderBrush else ForgeActiveBevelBrush, ForgeCardSmallShape)
                        .clickable(onClick = onRequestStoragePermission)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (hasStoragePermission) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (hasStoragePermission) "ALL FILES STORAGE GRANTED" else "STORAGE ACCESS REQUIRED",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            if (hasStoragePermission) "Full directory access enabled for saves & game scanning"
                            else "Tap to grant MANAGE_EXTERNAL_STORAGE permission",
                            color = M3OnSurfaceVariant,
                            fontSize = 11.sp
                        )
                        val root = com.rpgforge.app.core.storage.RpgForgeStorage.root(context)
                        Text(
                            "RPGForge root: ${root.absolutePath}",
                            color = M3OnSurfaceVariant,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            "Saves/ · Patches/ · Games/ — every engine writes here",
                            color = M3OnSurfaceVariant,
                            fontSize = 10.5.sp
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White)
                }
            }

            item {
                SettingsGroupCard(title = "FRAME GENERATION // OPTICAL FLOW") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Default Interpolation Mode",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Synthesizes motion-compensated intermediate frames & unlocks 90/120Hz display refresh",
                            color = M3OnSurfaceVariant,
                            fontSize = 11.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "OFF", 1 to "2× GEN", 2 to "120HZ MAX").forEach { (code, label) ->
                                val active = prefs.frameGenMode == code
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(ForgeButtonShape)
                                        .background(if (active) M3Primary else SurfaceContainer)
                                        .border(1.dp, if (active) Color.White else M3OutlineVariant, ForgeButtonShape)
                                        .clickable { onFrameGenModeChange(code) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label,
                                        color = if (active) M3OnPrimary else M3OnSurfaceVariant,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    CardDivider()
                    SettingsSwitchRow(
                        "Live FPS & Frame-Gen HUD",
                        "Display real BASE → OUTPUT FPS telemetry counter in-game",
                        prefs.showFpsHud
                    ) { onTogglePreference("show_fps_hud", it) }
                }
            }

            item {
                SettingsGroupCard(title = "REN'PY ENGINE // 8.5 · 7.7") {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Graphics Renderer", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("auto" to "AUTO (GLES2)", "gles2" to "GLES2").forEach { (key, label) ->
                                val active = prefs.renpyRenderer.equals(key, ignoreCase = true) ||
                                    (key == "auto" && !prefs.renpyRenderer.equals("gles2", ignoreCase = true))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(ForgeButtonShape)
                                        .background(if (active) M3Primary else SurfaceContainer)
                                        .border(1.dp, if (active) Color.White else M3OutlineVariant, ForgeButtonShape)
                                        .clickable { onRenpyRendererChange(key) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label,
                                        color = if (active) M3OnPrimary else M3OnSurfaceVariant,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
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
                SettingsGroupCard(title = "RPG MAKER RUNTIME // v1.1.0") {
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
                SettingsGroupCard(title = "LIBRARY LAYOUT") {
                    Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(LibraryViewMode.GRID_5 to "4-COL GRID", LibraryViewMode.LIST to "LIST VIEW").forEach { (mode, label) ->
                            val active = if (mode == LibraryViewMode.LIST) prefs.viewMode == LibraryViewMode.LIST else prefs.viewMode != LibraryViewMode.LIST
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(ForgeButtonShape)
                                    .background(if (active) M3Primary else SurfaceContainer)
                                    .border(1.dp, if (active) Color.White else M3OutlineVariant, ForgeButtonShape)
                                    .clickable { onViewModeChange(mode) }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    color = if (active) M3OnPrimary else M3OnSurfaceVariant,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            if (rtpPackages.isNotEmpty()) {
                item {
                    SettingsGroupCard(title = "CLASSIC RPG MAKER RTP PACKAGES") {
                        rtpPackages.forEachIndexed { idx, pkg ->
                            if (idx > 0) CardDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { onImportRtp(pkg.id) }.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.FolderZip, null, tint = if (pkg.installed) Color.White else M3OnSurfaceVariant, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(pkg.label, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (pkg.installed) "INSTALLED (${ModuleManager.formatBytes(pkg.sizeBytes)})" else "Tap to import ZIP package",
                                        color = if (pkg.installed) Color(0xFFD4D4DE) else M3OnSurfaceVariant,
                                        fontFamily = if (pkg.installed) JetBrainsMonoFamily else null,
                                        fontSize = 11.sp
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
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 2.dp)) {
            Box(Modifier.size(5.dp).clip(ForgeDiamondShape).background(Color(0xFFA6A6B4)))
            Text(title, color = M3OnSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ForgeCardShape)
                .background(ForgeFacetCardBrush)
                .border(1.dp, ForgeSubtleBevelBrush, ForgeCardShape)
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
                uncheckedTrackColor = SurfaceContainerHigh,
                uncheckedBorderColor = M3Outline
            )
        )
    }
}

@Composable
private fun CardDivider() {
    HorizontalDivider(color = M3OutlineVariant, thickness = 1.dp, modifier = Modifier.padding(horizontal = 14.dp))
}
