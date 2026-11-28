package com.rpgforge.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgforge.app.BuildConfig
import com.rpgforge.app.R
import com.rpgforge.app.core.model.LibraryViewMode
import com.rpgforge.app.core.storage.AppPreferences
import com.rpgforge.app.core.storage.RtpPackageStatus
import com.rpgforge.app.engine.easyrpg.EasyRpgNativeBridge
import com.rpgforge.app.engine.renpy.RenpyRuntimeBridge
import com.rpgforge.app.engine.rgss.RgssNativeBridge
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnPrimaryContainer
import com.rpgforge.app.ui.theme.M3OnSurface
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.M3PrimaryContainer
import com.rpgforge.app.ui.theme.M3Tertiary
import com.rpgforge.app.ui.theme.M3TertiaryContainer
import com.rpgforge.app.ui.theme.SurfaceContainer
import com.rpgforge.app.ui.theme.SurfaceContainerLow

private const val DEV_DISPLAY_NAME = "ZhuFyer"
private const val DEV_GITHUB_HANDLE = "@zhufyer"
private const val DEV_GITHUB_URL = "https://github.com/zhufyer"
private const val REPO_GITHUB_URL = "https://github.com/zhufyer/RPGForge"

/**
 * Hierarchical tree nodes for RPGForge Settings (Engine-First architecture).
 * Structured cleanly so Godot & Ren'Py become full active branches alongside RPG Maker.
 */
sealed class SettingsNode(
    val title: String,
    val parent: SettingsNode?
) {
    data object Root : SettingsNode("Settings", null)

    // Level 1: Engine-First Branch
    data object Engines : SettingsNode("Engines", Root)
    data object Controls : SettingsNode("Controls & Input", Root)
    data object LibraryStorage : SettingsNode("Library & Storage", Root)
    data object Appearance : SettingsNode("Appearance", Root)
    data object AboutInfo : SettingsNode("About & Info", Root)

    // Level 2: Under Engines
    data object EngineRpgMaker : SettingsNode("RPG Maker", Engines)
    data object EngineGodot : SettingsNode("Godot Engine", Engines)
    data object EngineRenpy : SettingsNode("Ren'Py Engine", Engines)

    // Level 3: Under RPG Maker
    data object RpgMakerWeb : SettingsNode("MV & MZ (WebRuntime)", EngineRpgMaker)
    data object RpgMakerRgss : SettingsNode("XP / VX / VX Ace (mkxp-z)", EngineRpgMaker)
    data object RpgMakerClassic : SettingsNode("2000 / 2003 (EasyRPG)", EngineRpgMaker)
    data object RpgMakerIsolation : SettingsNode("Process Isolation & Memory", EngineRpgMaker)

    fun breadcrumbs(): List<String> {
        val chain = mutableListOf<String>()
        var cur: SettingsNode? = this
        while (cur != null) {
            chain.add(cur.title)
            cur = cur.parent
        }
        return chain.reversed()
    }
}

@Composable
fun SettingsScreen(
    prefs: AppPreferences,
    rtpPackages: List<RtpPackageStatus>,
    hasStoragePermission: Boolean,
    gameCount: Int,
    onTogglePreference: (key: String, value: Boolean) -> Unit,
    onViewModeChange: (LibraryViewMode) -> Unit,
    onRenpyRendererChange: (String) -> Unit,
    onImportRtp: (rtpId: String) -> Unit,
    onRequestStoragePermission: () -> Unit,
    onCloseToLibrary: () -> Unit
) {
    val context = LocalContext.current
    var currentNode by remember { mutableStateOf<SettingsNode>(SettingsNode.Root) }
    var copiedNotice by remember { mutableStateOf<String?>(null) }

    val navigateUp: () -> Unit = {
        val parent = currentNode.parent
        if (parent != null) {
            currentNode = parent
        } else {
            onCloseToLibrary()
        }
    }

    // Android Back button & edge swipe cleanly traverse up the settings tree
    BackHandler(enabled = true) { navigateUp() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBackground)
    ) {
        // Sleek M3 Tree Top App Bar (sits flush beneath status bar with zero extra gap)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = navigateUp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = M3OnSurface,
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = currentNode.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = M3OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val crumbs = currentNode.breadcrumbs()
                if (crumbs.size > 1) {
                    Text(
                        text = crumbs.dropLast(1).joinToString(" › "),
                        fontSize = 11.sp,
                        color = M3OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (currentNode == SettingsNode.Root) {
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceContainer)
                        .border(1.dp, M3OutlineVariant, RoundedCornerShape(8.dp))
                        .clickable { currentNode = SettingsNode.AboutInfo }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = DEV_GITHUB_HANDLE,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = M3Primary
                    )
                }
            }
        }

        HorizontalDivider(color = M3OutlineVariant, thickness = 0.6.dp)

        // Scrollable Node Content
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            when (currentNode) {
                SettingsNode.Root -> RootSettingsBranch(
                    prefs = prefs,
                    hasStoragePermission = hasStoragePermission,
                    gameCount = gameCount,
                    onNavigate = { currentNode = it }
                )

                SettingsNode.Engines -> EnginesHubBranch(
                    rtpPackages = rtpPackages,
                    onNavigate = { currentNode = it }
                )

                SettingsNode.EngineRpgMaker -> RpgMakerBranch(
                    prefs = prefs,
                    rtpPackages = rtpPackages,
                    onNavigate = { currentNode = it }
                )

                SettingsNode.RpgMakerWeb -> RpgMakerWebLeaf(
                    prefs = prefs,
                    onTogglePreference = onTogglePreference
                )

                SettingsNode.RpgMakerRgss -> RpgMakerRgssLeaf(
                    prefs = prefs,
                    rtpPackages = rtpPackages.filter { it.id.contains("xp") || it.id.contains("vx") },
                    onTogglePreference = onTogglePreference,
                    onImportRtp = onImportRtp
                )

                SettingsNode.RpgMakerClassic -> RpgMakerClassicLeaf(
                    rtpPackages = rtpPackages.filter { it.id.contains("2000") || it.id.contains("2003") },
                    onImportRtp = onImportRtp
                )

                SettingsNode.RpgMakerIsolation -> RpgMakerIsolationLeaf(
                    prefs = prefs,
                    onTogglePreference = onTogglePreference
                )

                SettingsNode.EngineGodot -> PlannedEngineLeaf(
                    engineName = "Godot Engine",
                    tagline = "Native Android PCK / APK Runner (Planned)",
                    icon = Icons.Rounded.AutoAwesome,
                    plannedFeatures = listOf(
                        "Godot 3.x & 4.x runtime selection per game",
                        "GLES3 / Vulkan hardware rendering backend switcher",
                        "PCK / ZIP project auto-detection & icon extraction",
                        "Custom touch & virtual gamepad mapping per title",
                        "Isolated process & per-game save sandboxing"
                    )
                )

                SettingsNode.EngineRenpy -> RenpyEngineLeaf(
                    prefs = prefs,
                    onTogglePreference = onTogglePreference,
                    onRenpyRendererChange = onRenpyRendererChange
                )

                SettingsNode.Controls -> ControlsLeaf(
                    prefs = prefs,
                    onTogglePreference = onTogglePreference
                )

                SettingsNode.LibraryStorage -> LibraryStorageLeaf(
                    prefs = prefs,
                    hasStoragePermission = hasStoragePermission,
                    gameCount = gameCount,
                    onViewModeChange = onViewModeChange,
                    onRequestStoragePermission = onRequestStoragePermission
                )

                SettingsNode.Appearance -> AppearanceLeaf()

                SettingsNode.AboutInfo -> AboutInfoLeaf(
                    copiedNotice = copiedNotice,
                    onOpenUrl = { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                    onCopyText = { label, value ->
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
                        copiedNotice = "Copied $label: $value"
                    }
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ============================================================================
// LEVEL 0: ROOT SETTINGS TREE (ENGINE-FIRST)
// ============================================================================

@Composable
private fun RootSettingsBranch(
    prefs: AppPreferences,
    hasStoragePermission: Boolean,
    gameCount: Int,
    onNavigate: (SettingsNode) -> Unit
) {
    SettingsSectionTitle("ENGINES & RUNTIMES")
    SettingsCard {
        TreeNavRow(
            icon = Icons.Rounded.Memory,
            iconTint = M3Primary,
            title = "Engines",
            subtitle = "RPG Maker & Ren'Py 7/8 (Active) · Godot (Planned)",
            badge = "3",
            badgeActive = true,
            onClick = { onNavigate(SettingsNode.Engines) }
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("EXPERIENCE & SYSTEM")
    SettingsCard {
        TreeNavRow(
            icon = Icons.Rounded.Gamepad,
            iconTint = M3Tertiary,
            title = "Controls & Input",
            subtitle = if (prefs.showVirtualGamepadByDefault) {
                "Gamepad shown on launch · Direct-Touch Mouse active"
            } else {
                "Gamepad hidden by default · 2-finger Back/Right-Click"
            },
            onClick = { onNavigate(SettingsNode.Controls) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        TreeNavRow(
            icon = Icons.Rounded.Storage,
            iconTint = M3Primary,
            title = "Library & Storage",
            subtitle = "$gameCount game(s) · ${if (hasStoragePermission) "Full storage access" else "Permission needed"}",
            onClick = { onNavigate(SettingsNode.LibraryStorage) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        TreeNavRow(
            icon = Icons.Rounded.Palette,
            iconTint = M3Tertiary,
            title = "Appearance",
            subtitle = "Material Design 3 · Pure AMOLED Black (#000000)",
            onClick = { onNavigate(SettingsNode.Appearance) }
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("APPLICATION")
    SettingsCard {
        TreeNavRow(
            icon = Icons.Rounded.Info,
            iconTint = M3Primary,
            title = "About & Info",
            subtitle = "RPGForge v${BuildConfig.VERSION_NAME} · Developer $DEV_GITHUB_HANDLE · Proprietary License",
            onClick = { onNavigate(SettingsNode.AboutInfo) }
        )
    }
}

// ============================================================================
// LEVEL 1: ENGINES HUB (RPG MAKER + FUTURE GODOT & REN'PY)
// ============================================================================

@Composable
private fun EnginesHubBranch(
    rtpPackages: List<RtpPackageStatus>,
    onNavigate: (SettingsNode) -> Unit
) {
    val installedRtpCount = rtpPackages.count { it.installed }

    val context = LocalContext.current
    val rp8Ready = remember { RenpyRuntimeBridge.isRenpy8Installed(context) }
    val rp7Ready = remember { RenpyRuntimeBridge.isRenpy7Installed(context) }

    SettingsSectionTitle("ACTIVE ENGINES")
    SettingsCard {
        TreeNavRow(
            icon = Icons.Rounded.SportsEsports,
            iconTint = M3Tertiary,
            title = "RPG Maker",
            subtitle = "MV, MZ, XP, VX, VX Ace, 2000 & 2003 · $installedRtpCount/${rtpPackages.size} RTPs",
            badge = "Active",
            badgeActive = true,
            onClick = { onNavigate(SettingsNode.EngineRpgMaker) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        TreeNavRow(
            icon = Icons.Rounded.MenuBook,
            iconTint = M3Tertiary,
            title = "Ren'Py Engine (7 & 8)",
            subtitle = "Ren'Py 8: ${if (rp8Ready) "Installed" else "Plugin needed"} · Ren'Py 7: ${if (rp7Ready) "Installed" else "Plugin needed"}",
            badge = if (rp8Ready || rp7Ready) "Ready" else "Active",
            badgeActive = true,
            onClick = { onNavigate(SettingsNode.EngineRenpy) }
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("UPCOMING MULTI-ENGINE ROADMAP")
    SettingsCard {
        TreeNavRow(
            icon = Icons.Rounded.AutoAwesome,
            iconTint = M3Primary,
            title = "Godot Engine",
            subtitle = "Godot 3 & 4 Android PCK runner · Architecture reserved",
            badge = "Planned",
            badgeActive = false,
            onClick = { onNavigate(SettingsNode.EngineGodot) }
        )
    }
}

// ============================================================================
// LEVEL 2: RPG MAKER BRANCH
// ============================================================================

@Composable
private fun RpgMakerBranch(
    prefs: AppPreferences,
    rtpPackages: List<RtpPackageStatus>,
    onNavigate: (SettingsNode) -> Unit
) {
    val mkxpReady = RgssNativeBridge.isCoreAvailable()
    val easyRpgReady = EasyRpgNativeBridge.isCoreAvailable()
    val rgssRtps = rtpPackages.filter { it.id.contains("xp") || it.id.contains("vx") }
    val classicRtps = rtpPackages.filter { it.id.contains("2000") || it.id.contains("2003") }

    SettingsSectionTitle("RPG MAKER RUNTIME CORES")
    SettingsCard {
        TreeNavRow(
            icon = Icons.Rounded.Code,
            iconTint = M3Tertiary,
            title = "MV & MZ (WebRuntime)",
            subtitle = buildString {
                append(if (prefs.nwjsShimEnabled) "NW.js ON" else "NW.js OFF")
                append(" · ")
                append(if (prefs.errorGuardEnabled) "Error Guard ON" else "Error Guard OFF")
                if (prefs.forceCanvasDefault) append(" · Canvas 2D")
            },
            badge = "Ready",
            badgeActive = true,
            onClick = { onNavigate(SettingsNode.RpgMakerWeb) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        TreeNavRow(
            icon = Icons.Rounded.Terminal,
            iconTint = M3Primary,
            title = "XP / VX / VX Ace (mkxp-z)",
            subtitle = "Win32API Shim ${if (prefs.win32ApiShimEnabled) "ON" else "OFF"} · ${rgssRtps.count { it.installed }}/${rgssRtps.size} RTPs",
            badge = if (mkxpReady) "Ready" else "Add .so",
            badgeActive = mkxpReady,
            onClick = { onNavigate(SettingsNode.RpgMakerRgss) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        TreeNavRow(
            icon = Icons.Rounded.Layers,
            iconTint = M3Primary,
            title = "2000 / 2003 (EasyRPG)",
            subtitle = "liblcf · Auto-Encoding · ${classicRtps.count { it.installed }}/${classicRtps.size} RTPs",
            badge = if (easyRpgReady) "Ready" else "Add .so",
            badgeActive = easyRpgReady,
            onClick = { onNavigate(SettingsNode.RpgMakerClassic) }
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("SYSTEM & SAFETY")
    SettingsCard {
        TreeNavRow(
            icon = Icons.Rounded.Shield,
            iconTint = M3Tertiary,
            title = "Process Isolation & Memory",
            subtitle = if (prefs.isolatedProcessCleanup) {
                "Isolated multi-process runtimes · Clean RAM reclaim"
            } else {
                "Standard process cleanup"
            },
            onClick = { onNavigate(SettingsNode.RpgMakerIsolation) }
        )
    }
}

// ============================================================================
// LEVEL 3: RPG MAKER LEAF PAGES
// ============================================================================

@Composable
private fun RpgMakerWebLeaf(
    prefs: AppPreferences,
    onTogglePreference: (String, Boolean) -> Unit
) {
    SettingsSectionTitle("ENGINE CORE STATUS")
    SettingsCard {
        InfoStatusRow(
            title = "WebRuntime Core (MV / MZ)",
            subtitle = "Isolated HTTPS VFS · Node Buffer/path.posix/fs · Direct-Touch Mouse",
            badge = "Ready",
            active = true
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("COMPATIBILITY & ANTI-BUG DEFAULTS")
    SettingsCard {
        SettingsToggleRow(
            title = "NW.js / Node.js fs Sandbox Shim",
            subtitle = "Emulates desktop fs, path, Buffer & NW.js APIs (fixes DKTools, Yanfly, VisuStella)",
            checked = prefs.nwjsShimEnabled,
            onCheckedChange = { onTogglePreference("nwjs_shim", it) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        SettingsToggleRow(
            title = "Case-Insensitive Path Resolver (VFS)",
            subtitle = "Resolves Windows uppercase/lowercase & Unicode NFC/NFD files and folders",
            checked = prefs.caseInsensitiveVfs,
            onCheckedChange = { onTogglePreference("case_insensitive_vfs", it) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        SettingsToggleRow(
            title = "Plugin Error Guard",
            subtitle = "Absorbs non-fatal transient plugin TypeErrors with a 40/4s circuit breaker",
            checked = prefs.errorGuardEnabled,
            onCheckedChange = { onTogglePreference("error_guard", it) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        SettingsToggleRow(
            title = "Missing Asset Guard",
            subtitle = "Substitutes missing PNG/audio with 1×1 transparent PNG or silent WAV",
            checked = prefs.missingAssetGuardEnabled,
            onCheckedChange = { onTogglePreference("missing_asset_guard", it) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        SettingsToggleRow(
            title = "Force Canvas 2D Renderer",
            subtitle = "Fallback for devices with WebGL black screens or GPU shader glitches",
            checked = prefs.forceCanvasDefault,
            onCheckedChange = { onTogglePreference("force_canvas", it) }
        )
    }

    Spacer(Modifier.height(12.dp))
    Text(
        text = "Tip: These settings apply as global defaults. You can still override Compatibility per game from the in-game gamepad menu.",
        fontSize = 11.5.sp,
        color = M3OnSurfaceVariant,
        lineHeight = 16.sp,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun RpgMakerRgssLeaf(
    prefs: AppPreferences,
    rtpPackages: List<RtpPackageStatus>,
    onTogglePreference: (String, Boolean) -> Unit,
    onImportRtp: (String) -> Unit
) {
    val mkxpReady = RgssNativeBridge.isCoreAvailable()

    SettingsSectionTitle("NATIVE CORE STATUS")
    SettingsCard {
        InfoStatusRow(
            title = "mkxp-z Native Core (XP / VX / VX Ace)",
            subtitle = "Ruby 3.1 · SDL2 · OpenAL · Isolated :engine_rgss process",
            badge = if (mkxpReady) "Ready" else "Add .so",
            active = mkxpReady
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("COMPATIBILITY")
    SettingsCard {
        SettingsToggleRow(
            title = "Win32API Ruby Shim",
            subtitle = "Prevents PC Windows DLL script crashes inside mkxp-z",
            checked = prefs.win32ApiShimEnabled,
            onCheckedChange = { onTogglePreference("win32_shim", it) }
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("RTP PACKAGES (TAP TO IMPORT ZIP)")
    RtpPackageListCard(rtpPackages = rtpPackages, onImportRtp = onImportRtp)
}

@Composable
private fun RpgMakerClassicLeaf(
    rtpPackages: List<RtpPackageStatus>,
    onImportRtp: (String) -> Unit
) {
    val easyRpgReady = EasyRpgNativeBridge.isCoreAvailable()

    SettingsSectionTitle("NATIVE CORE STATUS")
    SettingsCard {
        InfoStatusRow(
            title = "EasyRPG Core (2000 / 2003)",
            subtitle = "liblcf · Auto-Encoding (Shift-JIS / CP1252 / UTF-8) · Maniac Patch",
            badge = if (easyRpgReady) "Ready" else "Add .so",
            active = easyRpgReady
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("RTP PACKAGES (TAP TO IMPORT ZIP)")
    RtpPackageListCard(rtpPackages = rtpPackages, onImportRtp = onImportRtp)
}

@Composable
private fun RpgMakerIsolationLeaf(
    prefs: AppPreferences,
    onTogglePreference: (String, Boolean) -> Unit
) {
    SettingsSectionTitle("PROCESS ARCHITECTURE")
    SettingsCard {
        SettingsToggleRow(
            title = "Isolated Engine Processes",
            subtitle = "Runs MV/MZ, RGSS & EasyRPG in separate Android processes so exiting reclaims 100% RAM",
            checked = prefs.isolatedProcessCleanup,
            onCheckedChange = { onTogglePreference("isolated_process", it) }
        )
    }
}

@Composable
private fun RenpyEngineLeaf(
    prefs: AppPreferences,
    onTogglePreference: (String, Boolean) -> Unit,
    onRenpyRendererChange: (String) -> Unit
) {
    val context = LocalContext.current
    val rp8Plugin = remember { RenpyRuntimeBridge.findPluginFor(context, com.rpgforge.app.core.model.EngineType.RENPY_8) }
    val rp7Plugin = remember { RenpyRuntimeBridge.findPluginFor(context, com.rpgforge.app.core.model.EngineType.RENPY_7) }

    SettingsSectionTitle("INSTALLED REN'PY RUNTIME CORES")
    SettingsCard {
        InfoStatusRow(
            title = "Ren'Py 8 Core (Python 3.9 · SDL2)",
            subtitle = if (rp8Plugin != null) "${rp8Plugin.label} · v${rp8Plugin.versionName}" else "Install RPGForge-RenPy8-Plugin.apk (official RAPT 8.3.6)",
            badge = if (rp8Plugin != null) "Installed" else "Install APK",
            active = rp8Plugin != null
        )
        HorizontalDivider(color = M3OutlineVariant)
        InfoStatusRow(
            title = "Ren'Py 7 Core (Python 2.7 · SDL2)",
            subtitle = if (rp7Plugin != null) "${rp7Plugin.label} · v${rp7Plugin.versionName}" else "Install RPGForge-RenPy7-Plugin.apk (official RAPT 7.7.1)",
            badge = if (rp7Plugin != null) "Installed" else "Install APK",
            active = rp7Plugin != null
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("GRAPHICS & RENDERER")
    SettingsCard {
        val renderers = listOf(
            "auto" to "Auto (Recommended GLES2)",
            "gles2" to "Force OpenGL ES 2.0",
            "angle" to "ANGLE / Software Fallback"
        )
        renderers.forEachIndexed { idx, (key, label) ->
            val selected = prefs.renpyRenderer == key
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onRenpyRendererChange(key) }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(label, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(M3Primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = M3OnPrimary, modifier = Modifier.size(13.dp))
                    }
                }
            }
            if (idx < renderers.lastIndex) HorizontalDivider(color = M3OutlineVariant)
        }
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("RUNTIME & COMPATIBILITY OPTIONS")
    SettingsCard {
        SettingsToggleRow(
            title = "Hardware Video Decoding",
            subtitle = "Uses Android MediaCodec for smoother .webm / .mp4 cutscenes",
            checked = prefs.renpyHardwareVideo,
            onCheckedChange = { onTogglePreference("renpy_hw_video", it) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        SettingsToggleRow(
            title = "Developer Console & Live Cheats",
            subtitle = "Enables Ren'Py developer console (Shift+O / live variable editing) on launch",
            checked = prefs.renpyDevConsole,
            onCheckedChange = { onTogglePreference("renpy_dev_console", it) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        SettingsToggleRow(
            title = "Auto-Save on Background (Pause Fix)",
            subtitle = "Prevents progress loss when switching apps on Android",
            checked = prefs.renpyAutoSaveOnPause,
            onCheckedChange = { onTogglePreference("renpy_autosave_pause", it) }
        )
        HorizontalDivider(color = M3OutlineVariant)
        SettingsToggleRow(
            title = "Per-Game Isolated Save Folders",
            subtitle = "Stores each visual novel's saves cleanly inside its own directory",
            checked = prefs.renpyIsolatedSaves,
            onCheckedChange = { onTogglePreference("renpy_isolated_saves", it) }
        )
    }
}

@Composable
private fun PlannedEngineLeaf(
    engineName: String,
    tagline: String,
    icon: ImageVector,
    plannedFeatures: List<String>
) {
    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(M3PrimaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = M3OnPrimaryContainer, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(engineName, style = MaterialTheme.typography.titleMedium, color = M3OnSurface)
                    StatusPill("Planned", active = false)
                }
                Spacer(Modifier.height(2.dp))
                Text(tagline, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("PLANNED CAPABILITIES")
    SettingsCard {
        plannedFeatures.forEachIndexed { idx, feature ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = null, tint = M3Primary, modifier = Modifier.size(16.dp))
                Text(feature, style = MaterialTheme.typography.bodySmall, color = M3OnSurface)
            }
            if (idx < plannedFeatures.lastIndex) HorizontalDivider(color = M3OutlineVariant)
        }
    }
}

// ============================================================================
// LEVEL 1 LEAF PAGES: CONTROLS, LIBRARY & STORAGE, APPEARANCE, ABOUT & INFO
// ============================================================================

@Composable
private fun ControlsLeaf(
    prefs: AppPreferences,
    onTogglePreference: (String, Boolean) -> Unit
) {
    SettingsSectionTitle("IN-GAME OVERLAY")
    SettingsCard {
        SettingsToggleRow(
            title = "Show Virtual Gamepad on Launch",
            subtitle = "Can always be toggled & customized per game from the right-corner gamepad menu",
            checked = prefs.showVirtualGamepadByDefault,
            onCheckedChange = { onTogglePreference("virtual_gamepad", it) }
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("DIRECT-TOUCH & GESTURE ENGINE")
    SettingsCard {
        InfoStatusRow(
            title = "Direct-Touch Mouse Pointer",
            subtitle = "Single-finger taps & drags act directly as mouse clicks at your fingertip (no cursor clutter)",
            badge = "Active",
            active = true
        )
        HorizontalDivider(color = M3OutlineVariant)
        InfoStatusRow(
            title = "2-Finger Tap -> Back / Right-Click",
            subtitle = "Tap anywhere with two fingers to cancel menus or trigger right-click cleanly",
            badge = "Active",
            active = true
        )
        HorizontalDivider(color = M3OutlineVariant)
        InfoStatusRow(
            title = "Per-Game Keymap Profiles",
            subtitle = "Button positions, sizes, custom keys & deletions are saved independently per game",
            badge = "Per-Game",
            active = true
        )
    }
}

@Composable
private fun LibraryStorageLeaf(
    prefs: AppPreferences,
    hasStoragePermission: Boolean,
    gameCount: Int,
    onViewModeChange: (LibraryViewMode) -> Unit,
    onRequestStoragePermission: () -> Unit
) {
    SettingsSectionTitle("LIBRARY LAYOUT")
    SettingsCard {
        val modes = listOf(
            Triple(LibraryViewMode.GRID_COMPACT_3, "Compact 4-Column Grid", "JoiPlay-clean square icons with titles below"),
            Triple(LibraryViewMode.GRID_2, "2-Column Grid", "Larger artwork cards with quick launch"),
            Triple(LibraryViewMode.LIST, "Compact List", "Detailed single-column rows with engine tags")
        )
        modes.forEachIndexed { idx, (mode, label, desc) ->
            val selected = prefs.viewMode == mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onViewModeChange(mode) }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(label, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(M3Primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = M3OnPrimary, modifier = Modifier.size(14.dp))
                    }
                }
            }
            if (idx < modes.lastIndex) HorizontalDivider(color = M3OutlineVariant)
        }
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("STORAGE & SCANNING")
    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !hasStoragePermission, onClick = onRequestStoragePermission)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = M3Primary, modifier = Modifier.size(20.dp))
                Column {
                    Text("All-Files Storage Access", style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                    Text(
                        if (hasStoragePermission) "Granted · Smart folder scanner & icon extraction active ($gameCount games)"
                        else "Tap to grant permission for scanning device folders",
                        style = MaterialTheme.typography.bodySmall,
                        color = M3OnSurfaceVariant
                    )
                }
            }
            StatusPill(if (hasStoragePermission) "Granted" else "Grant", active = hasStoragePermission)
        }
    }
}

@Composable
private fun AppearanceLeaf() {
    SettingsSectionTitle("THEME · MATERIAL DESIGN 3")
    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.DarkMode, contentDescription = null, tint = M3Primary, modifier = Modifier.size(20.dp))
                Column {
                    Text("Pure AMOLED Black (#000000)", style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                    Text("Single high-contrast M3 dark theme · Locked for OLED efficiency", style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
                }
            }
            Switch(
                checked = true,
                enabled = false,
                onCheckedChange = {},
                colors = SwitchDefaults.colors(
                    checkedThumbColor = M3OnPrimary,
                    checkedTrackColor = M3Primary
                )
            )
        }
    }
}

@Composable
private fun AboutInfoLeaf(
    copiedNotice: String?,
    onOpenUrl: (String) -> Unit,
    onCopyText: (label: String, value: String) -> Unit
) {
    // App Hero Identity Card
    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF100C1C))
                    .border(1.dp, M3OutlineVariant, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                    contentDescription = "RPGForge Logo",
                    modifier = Modifier.size(66.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("RPGForge", style = MaterialTheme.typography.titleLarge, color = M3OnSurface)
                Text(
                    "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodySmall,
                    color = M3Primary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Multi-Engine Android RPG Launcher & Live Runtime",
                    fontSize = 11.5.sp,
                    color = M3OnSurfaceVariant
                )
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("DEVELOPER & AUTHOR")
    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCopyText("GitHub", DEV_GITHUB_HANDLE) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                IconBox(Icons.Rounded.Person, M3Primary)
                Column {
                    Text(DEV_DISPLAY_NAME, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                    Text("GitHub: $DEV_GITHUB_HANDLE · Tap to copy", style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
                }
            }
            StatusPill(DEV_GITHUB_HANDLE, active = true)
        }
        HorizontalDivider(color = M3OutlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenUrl(REPO_GITHUB_URL) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                IconBox(Icons.Rounded.Code, M3Tertiary)
                Column {
                    Text("GitHub Repository", style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                    Text("github.com/zhufyer/RPGForge", style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
                }
            }
            Icon(Icons.Rounded.OpenInNew, contentDescription = "Open GitHub", tint = M3OnSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }

    if (copiedNotice != null) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = copiedNotice,
            fontSize = 11.5.sp,
            color = M3Tertiary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }

    Spacer(Modifier.height(16.dp))
    SettingsSectionTitle("LICENSE & LEGAL RIGHTS")
    SettingsCard {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconBox(Icons.Rounded.Gavel, M3Primary)
                Column {
                    Text("Proprietary — Personal Use Only", style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                    Text("Copyright © 2026 $DEV_DISPLAY_NAME ($DEV_GITHUB_HANDLE)", fontSize = 11.5.sp, color = M3OnSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = M3OutlineVariant)
            Spacer(Modifier.height(10.dp))
            Text(
                text = "All Rights Reserved. End users are granted a strictly limited, non-exclusive, revocable license to install and run the official unmodified RPGForge application for personal use only.\n\n" +
                    "Copying, reproducing, redistributing, modifying, adapting, reverse-engineering, decompiling, or creating derivative works from any portion of RPGForge's source code, assets, or binaries is strictly prohibited without prior written permission from $DEV_DISPLAY_NAME ($DEV_GITHUB_HANDLE).",
                fontSize = 12.sp,
                lineHeight = 17.5.sp,
                color = M3OnSurfaceVariant
            )
        }
    }
}

// ============================================================================
// SHARED M3 PURE-AMOLED COMPONENTS
// ============================================================================

@Composable
private fun RtpPackageListCard(
    rtpPackages: List<RtpPackageStatus>,
    onImportRtp: (String) -> Unit
) {
    SettingsCard {
        if (rtpPackages.isEmpty()) {
            Text(
                text = "No RTP packages configured for this engine.",
                style = MaterialTheme.typography.bodySmall,
                color = M3OnSurfaceVariant,
                modifier = Modifier.padding(14.dp)
            )
        } else {
            rtpPackages.forEachIndexed { idx, pkg ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onImportRtp(pkg.id) }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(pkg.label, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                        val detail = if (pkg.installed) {
                            "${pkg.sizeBytes / (1024 * 1024)} MB · Verified"
                        } else {
                            "Not installed · Tap to import ZIP"
                        }
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
                    }
                    StatusPill(if (pkg.installed) "Installed" else "Install", pkg.installed)
                }
                if (idx < rtpPackages.lastIndex) HorizontalDivider(color = M3OutlineVariant)
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, M3OutlineVariant, RoundedCornerShape(14.dp))
    ) {
        content()
    }
}

@Composable
private fun IconBox(icon: ImageVector, tint: Color) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun TreeNavRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    badge: String? = null,
    badgeActive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        IconBox(icon, iconTint)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = M3OnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (badge != null) {
            StatusPill(badge, active = badgeActive)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = M3OnSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun InfoStatusRow(
    title: String,
    subtitle: String,
    badge: String,
    active: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
        }
        StatusPill(badge, active = active)
    }
}

@Composable
private fun StatusPill(text: String, active: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) M3TertiaryContainer else M3PrimaryContainer)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) M3Tertiary else M3Primary
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = M3OnPrimary,
                checkedTrackColor = M3Primary
            )
        )
    }
}

@Composable
private fun SettingsSectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Medium,
        color = Color(0xFF777684),
        letterSpacing = 0.7.sp,
        modifier = Modifier.padding(start = 2.dp, bottom = 7.dp)
    )
}
