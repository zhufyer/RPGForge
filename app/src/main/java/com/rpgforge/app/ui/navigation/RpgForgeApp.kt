package com.rpgforge.app.ui.navigation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeButtonShape
import com.rpgforge.app.ui.theme.ForgeCardSmallShape
import com.rpgforge.app.ui.theme.ForgeDialogShape
import com.rpgforge.app.ui.theme.ForgeDiamondShape
import com.rpgforge.app.ui.theme.ForgeSharpRect
import com.rpgforge.app.ui.theme.JetBrainsMonoFamily
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rpgforge.app.core.detector.DetectedGame
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.model.GameEntry
import com.rpgforge.app.core.model.LibrarySortMode
import com.rpgforge.app.core.storage.AppPreferences
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.GameRepository
import com.rpgforge.app.core.storage.ModuleInstallPhase
import com.rpgforge.app.core.storage.ModuleManager
import com.rpgforge.app.core.storage.RtpPackageStatus
import com.rpgforge.app.core.storage.SafPathResolver
import com.rpgforge.app.core.storage.SettingsStore
import com.rpgforge.app.core.storage.ShortcutHelper
import com.rpgforge.app.engine.easyrpg.EasyRpgPlayerActivity
import com.rpgforge.app.engine.godot.GodotRuntimeBridge
import com.rpgforge.app.engine.renpy.RenpyCrashReport
import com.rpgforge.app.engine.renpy.RenpyLaunchOptions
import com.rpgforge.app.engine.renpy.RenpyRuntimeBridge
import com.rpgforge.app.engine.renpy.RenpySessionTracker
import com.rpgforge.app.engine.rgss.RgssPlayerActivity
import com.rpgforge.app.engine.web.WebRuntimeActivity
import com.rpgforge.app.ui.components.ModuleAutoInstallDialog
import com.rpgforge.app.ui.components.RpgForgeSplashOverlay
import com.rpgforge.app.ui.screens.LibraryScreen
import com.rpgforge.app.ui.screens.ModulesScreen
import com.rpgforge.app.ui.screens.PendingManualPick
import com.rpgforge.app.ui.screens.SettingsScreen
import com.rpgforge.app.ui.screens.StorageBrowseMode
import com.rpgforge.app.ui.screens.StorageBrowserDialog
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.ForgeAmber
import com.rpgforge.app.ui.theme.ForgeAmberBorder
import com.rpgforge.app.ui.theme.ForgeAmberContainer
import com.rpgforge.app.ui.theme.ForgeEmerald
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnSurface
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.SurfaceContainer
import com.rpgforge.app.ui.theme.SurfaceContainerLow
import com.rpgforge.app.ui.theme.SurfaceContainerLowest
import kotlinx.coroutines.launch
import java.io.File

private enum class RootTab(val label: String, val icon: ImageVector) {
    LIBRARY("Library", Icons.Rounded.GridView),
    MODULES("Modules", Icons.Rounded.Extension),
    SETTINGS("Settings", Icons.Rounded.Tune)
}

@Composable
fun RpgForgeApp(
    shortcutLaunchGameId: Long? = null,
    onShortcutLaunchConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val repo = remember { GameRepository(context) }
    val settingsStore = remember { SettingsStore(context) }

    val games by repo.observeGamesByRecent().collectAsState(initial = emptyList())
    val prefs by settingsStore.preferencesFlow.collectAsState(initial = AppPreferences())
    val moduleStates by ModuleManager.states.collectAsState()

    var showSplash by remember { mutableStateOf(shortcutLaunchGameId == null) }
    var activeTab by remember { mutableStateOf(RootTab.LIBRARY) }
    var sortMode by remember { mutableStateOf(LibrarySortMode.RECENT) }
    var searchQuery by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var hasStoragePerm by remember { mutableStateOf(SafPathResolver.hasFullStorageAccess(context)) }
    var pendingScanResults by remember { mutableStateOf<List<DetectedGame>?>(null) }
    var pendingManualPick by remember { mutableStateOf<PendingManualPick?>(null) }
    var activeBrowserMode by remember { mutableStateOf<StorageBrowseMode?>(null) }
    var pendingAutoInstallLaunch by remember { mutableStateOf<GameEntry?>(null) }
    var renpyCrashReport by remember { mutableStateOf<RenpyCrashReport?>(null) }

    var iconPickCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var rtpStatuses by remember { mutableStateOf<List<RtpPackageStatus>>(emptyList()) }
    var pendingRtpId by remember { mutableStateOf<String?>(null) }

    fun requestSmartLaunch(game: GameEntry) {
        val required = game.engineType.requiredModule
        if (ModuleManager.isInstalled(context, required)) {
            if (game.engineType.isRenpyEngine) {
                RenpySessionTracker.startSession(
                    context = context,
                    gameId = game.id,
                    gameTitle = game.title,
                    gameDir = game.rootPath,
                    engineType = game.engineType,
                    moduleLabel = required.targetVersion
                )
            }
            scope.launch { repo.recordSession(game.id, 60) }
            launchGameActivity(context, game, prefs, repo.savesDirFor(game).absolutePath)
        } else {
            pendingAutoInstallLaunch = game
        }
    }

    LaunchedEffect(Unit) { ModuleManager.refreshAll(context) }

    LaunchedEffect(shortcutLaunchGameId) {
        val targetId = shortcutLaunchGameId ?: return@LaunchedEffect
        onShortcutLaunchConsumed()
        val game = repo.getGame(targetId)
        if (game != null) requestSmartLaunch(game)
        else statusBanner = "Shortcut game was not found in library."
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasStoragePerm = SafPathResolver.hasFullStorageAccess(context)
                ModuleManager.refreshAll(context)
                val report = RenpySessionTracker.consumeAbnormalExitReport(context)
                if (report != null) {
                    renpyCrashReport = report
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == RootTab.SETTINGS) rtpStatuses = repo.getRtpStatuses()
    }

    LaunchedEffect(games.size, hasStoragePerm) {
        if (hasStoragePerm && games.isNotEmpty()) repo.backfillMissingIconsOnce(games)
    }

    val customIconPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val cb = iconPickCallback
        iconPickCallback = null
        if (uri != null && cb != null) {
            scope.launch {
                val savedPath = repo.copyCustomIconFromUri(uri)
                if (savedPath != null) cb(savedPath)
                else statusBanner = "Could not load selected icon image."
            }
        }
    }

    val folderScanAllPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri: Uri? ->
        if (treeUri != null) {
            val resolvedPath = SafPathResolver.resolveTreeUriToPath(treeUri)
            if (resolvedPath == null) {
                statusBanner = "Could not resolve selected folder path."
                return@rememberLauncherForActivityResult
            }
            statusBanner = "Scanning subfolders in ${File(resolvedPath).name}…"
            scope.launch {
                val res = repo.scanAllInFolder(resolvedPath)
                res.fold(
                    onSuccess = { list ->
                        if (list.isEmpty()) {
                            statusBanner = "No RPG Maker, Ren'Py, or Godot projects detected in ${File(resolvedPath).name}. Add manually:"
                            pendingManualPick = PendingManualPick(resolvedPath, resolvedPath, "", false, EngineType.RMMZ, null)
                        } else {
                            statusBanner = "Found ${list.size} game(s) in ${File(resolvedPath).name}"
                            pendingScanResults = list
                        }
                    },
                    onFailure = { statusBanner = "Scan failed: ${it.message}" }
                )
            }
        }
    }

    val folderDirectPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri: Uri? ->
        if (treeUri != null) {
            val resolvedPath = SafPathResolver.resolveTreeUriToPath(treeUri)
            if (resolvedPath == null) {
                statusBanner = "Could not resolve folder path."
                return@rememberLauncherForActivityResult
            }
            scope.launch {
                val detected = repo.detectDirectFile(resolvedPath)
                pendingManualPick = PendingManualPick(
                    rootPath = detected?.rootDir?.absolutePath ?: resolvedPath,
                    entryFile = detected?.entryFile?.absolutePath ?: resolvedPath,
                    suggestedTitle = if (detected?.titleAutoDetected == true) detected.title else "",
                    titleAutoDetected = detected?.titleAutoDetected == true,
                    suggestedEngine = detected?.engineType ?: EngineType.RMMZ,
                    detectedIconPath = detected?.coverImagePath
                )
            }
        }
    }

    val fileDirectPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { docUri: Uri? ->
        if (docUri != null) {
            val resolvedFile = SafPathResolver.resolveDocumentUriToPath(docUri)
            if (resolvedFile == null) {
                statusBanner = "Could not resolve file path. Try selecting its folder directly."
                return@rememberLauncherForActivityResult
            }
            scope.launch {
                val file = File(resolvedFile)
                val detected = repo.detectDirectFile(resolvedFile)
                val parent = file.parentFile ?: file
                pendingManualPick = PendingManualPick(
                    rootPath = detected?.rootDir?.absolutePath ?: parent.absolutePath,
                    entryFile = detected?.entryFile?.absolutePath ?: file.absolutePath,
                    suggestedTitle = if (detected?.titleAutoDetected == true) detected.title else "",
                    titleAutoDetected = detected?.titleAutoDetected == true,
                    suggestedEngine = detected?.engineType ?: EngineType.RMMZ,
                    detectedIconPath = detected?.coverImagePath
                )
            }
        }
    }

    val zipGamePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            statusBanner = "Extracting & scanning ZIP archive…"
            scope.launch {
                val res = repo.importFromZipUri(uri, "imported_${System.currentTimeMillis()}.zip")
                statusBanner = res.fold(
                    onSuccess = { list -> "Added ${list.size} game(s) from ZIP" },
                    onFailure = { "Import failed: ${it.message}" }
                )
            }
        }
    }

    val zipRtpPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val rtpId = pendingRtpId ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                repo.importRtpZip(rtpId, uri)
                rtpStatuses = repo.getRtpStatuses()
            }
        }
    }

    val installedModulesCount = EngineModuleId.entries.count { moduleStates[it] is ModuleInstallPhase.Installed }

    Box(modifier = Modifier.fillMaxSize().background(AmoledBackground)) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Box(modifier = Modifier.weight(1f)) {
                when (activeTab) {
                    RootTab.LIBRARY -> LibraryScreen(
                        games = games,
                        viewMode = prefs.viewMode,
                        sortMode = sortMode,
                        searchQuery = searchQuery,
                        statusBanner = statusBanner,
                        hasStoragePermission = hasStoragePerm,
                        moduleStates = moduleStates,
                        pendingScanResults = pendingScanResults,
                        pendingManualPick = pendingManualPick,
                        resolveDeletableFolderPath = { game -> repo.resolveDeletableFolder(game).absolutePath },
                        onRequestStoragePermission = { context.startActivity(SafPathResolver.createAllFilesPermissionIntent(context)) },
                        onViewModeChange = { mode -> scope.launch { settingsStore.setViewMode(mode) } },
                        onToggleSort = { sortMode = if (sortMode == LibrarySortMode.RECENT) LibrarySortMode.NAME_ASC else LibrarySortMode.RECENT },
                        onSearchChange = { searchQuery = it },
                        onLaunchGame = { game -> requestSmartLaunch(game) },
                        onUpdateGame = { updated ->
                            scope.launch { repo.updateGame(updated); statusBanner = "Updated \"${updated.title}\"" }
                        },
                        onDeleteGame = { game, deleteFiles ->
                            scope.launch {
                                val res = repo.deleteGame(game, deleteFiles, deleteSaves = deleteFiles)
                                statusBanner = if (deleteFiles) {
                                    res.fold(
                                        onSuccess = { removed ->
                                            if (removed != null) "Deleted \"${game.title}\" and its files + saves"
                                            else "Kept \"${game.title}\": nothing was deleted (check storage permission)"
                                        },
                                        onFailure = { "Delete failed: ${it.message}" }
                                    )
                                } else "Removed \"${game.title}\" from library (files kept)"
                            }
                        },
                        onCreateShortcut = { game ->
                            val res = ShortcutHelper.pinGameShortcut(context, game)
                            statusBanner = res.fold(onSuccess = { it }, onFailure = { "Shortcut failed: ${it.message}" })
                        },
                        onOpenSavesFolder = { game ->
                            val saves = repo.savesDirFor(game).apply { mkdirs() }
                            val opened = openFolderInFileManager(context, saves)
                            statusBanner = if (opened) "Opened saves: ${saves.absolutePath}"
                            else { copyToClipboard(context, saves.absolutePath); "Saves path: ${saves.absolutePath}" }
                        },
                        onExtractPatchData = { game ->
                            scope.launch {
                                statusBanner = "Extracting game data…"
                                val res = com.rpgforge.app.core.patch.GamePatchEngine.extract(
                                    context, game.title, game.rootPath, game.engineType.displayName
                                )
                                statusBanner = res.fold(
                                    onSuccess = { s -> s.notes.firstOrNull() ?: "Extracted ${s.extractedStrings} strings" },
                                    onFailure = { "Extract failed: ${it.message}" }
                                )
                            }
                        },
                        onApplyPatch = { game ->
                            scope.launch {
                                val res = com.rpgforge.app.core.patch.GamePatchEngine.apply(context, game.title, game.rootPath)
                                statusBanner = res.fold(
                                    onSuccess = { s -> s.notes.firstOrNull() ?: "Patch applied" },
                                    onFailure = { "Apply failed: ${it.message}" }
                                )
                            }
                        },
                        onClearPatch = { game ->
                            scope.launch {
                                com.rpgforge.app.core.patch.GamePatchEngine.clearPatch(context, game.title, game.rootPath)
                                statusBanner = "Patch removed for \"${game.title}\""
                            }
                        },
                        patchStatusLine = { game ->
                            val dir = com.rpgforge.app.core.patch.GamePatchEngine
                                .patchesDir(context, game.title, game.rootPath)
                            val manifest = java.io.File(dir, "manifest.json")
                            if (!manifest.exists()) "No patch yet"
                            else runCatching {
                                val o = org.json.JSONObject(manifest.readText())
                                val strings = o.optInt("strings", 0)
                                val applied = o.optInt("applied", 0)
                                val translated = java.io.File(dir, "strings.fa.json").let { if (it.exists()) it.length() / 1024 else 0 }
                                "strings: $strings · applied: $applied · strings.fa.json: ${translated} KB"
                            }.getOrDefault("No patch yet")
                        },
                        onOpenGameFolder = { game ->
                            val folder = repo.resolveDeletableFolder(game)
                            val opened = openFolderInFileManager(context, folder)
                            statusBanner = if (opened) "Opened folder: ${folder.name}"
                            else { copyToClipboard(context, folder.absolutePath); "Copied folder path: ${folder.absolutePath}" }
                        },
                        onPickCustomIcon = { onPicked -> iconPickCallback = onPicked; customIconPicker.launch("image/*") },
                        onPickFolderScanAll = { if (hasStoragePerm) activeBrowserMode = StorageBrowseMode.SCAN_FOLDER else folderScanAllPicker.launch(null) },
                        onPickFolderDirectManual = { if (hasStoragePerm) activeBrowserMode = StorageBrowseMode.PICK_SINGLE_FOLDER else folderDirectPicker.launch(null) },
                        onPickFileDirect = { if (hasStoragePerm) activeBrowserMode = StorageBrowseMode.PICK_GAME_FILE else fileDirectPicker.launch(arrayOf("*/*")) },
                        onPickZip = { zipGamePicker.launch(arrayOf("application/zip", "application/octet-stream")) },
                        onConfirmScanSelection = { chosen ->
                            pendingScanResults = null
                            scope.launch { val added = repo.registerDetectedGames(chosen); statusBanner = "Added $added new game(s) to library" }
                        },
                        onDismissScanSelection = { pendingScanResults = null },
                        onConfirmManualPick = { title, rootPath, entryFile, engine, iconPath ->
                            pendingManualPick = null
                            scope.launch {
                                val res = repo.registerManualGame(title, rootPath, entryFile, engine, iconPath)
                                statusBanner = res.fold(onSuccess = { "Added ${it.title} (${it.engineType.coreName})" }, onFailure = { "Error: ${it.message}" })
                            }
                        },
                        onDismissManualPick = { pendingManualPick = null },
                        onStatusMessage = { statusBanner = it },
                        onOpenModulesTab = { activeTab = RootTab.MODULES }
                    )

                    RootTab.MODULES -> ModulesScreen(onStatusMessage = { statusBanner = it })

                    RootTab.SETTINGS -> SettingsScreen(
                        prefs = prefs,
                        rtpPackages = rtpStatuses,
                        hasStoragePermission = hasStoragePerm,
                        gameCount = games.size,
                        installedModuleCount = installedModulesCount,
                        onTogglePreference = { key, value -> scope.launch { settingsStore.updateBoolean(key, value) } },
                        onViewModeChange = { mode -> scope.launch { settingsStore.setViewMode(mode) } },
                        onRenpyRendererChange = { renderer -> scope.launch { settingsStore.setRenpyRenderer(renderer) } },
                        onFrameGenModeChange = { mode -> scope.launch { settingsStore.setFrameGenMode(mode) } },
                        onImportRtp = { rtpId -> pendingRtpId = rtpId; zipRtpPicker.launch(arrayOf("application/zip", "application/octet-stream")) },
                        onRequestStoragePermission = { context.startActivity(SafPathResolver.createAllFilesPermissionIntent(context)) },
                        onOpenModulesTab = { activeTab = RootTab.MODULES }
                    )
                }
            }

            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(ForgeBevelBorderBrush))
            Row(
                modifier = Modifier.fillMaxWidth().height(62.dp).background(SurfaceContainerLowest).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RootTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { activeTab = tab },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(2.5.dp)
                                .clip(ForgeSharpRect)
                                .background(if (selected) Color.White else Color.Transparent)
                        )
                        Spacer(Modifier.height(7.dp))
                        Box {
                            Icon(tab.icon, tab.label, tint = if (selected) Color.White else M3OnSurfaceVariant, modifier = Modifier.size(22.dp))
                            if (tab == RootTab.MODULES && installedModulesCount > 0) {
                                Box(modifier = Modifier.align(Alignment.TopEnd).size(6.dp).clip(ForgeDiamondShape).background(Color.White))
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            tab.label.uppercase(),
                            color = if (selected) Color.White else M3OnSurfaceVariant,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 0.8.sp
                        )
                    }
                }
            }
        }

        pendingAutoInstallLaunch?.let { game ->
            ModuleAutoInstallDialog(
                game = game,
                module = game.engineType.requiredModule,
                onReadyToLaunch = {
                    val target = pendingAutoInstallLaunch
                    pendingAutoInstallLaunch = null
                    if (target != null) {
                        scope.launch { repo.recordSession(target.id, 60) }
                        launchGameActivity(context, target, prefs, repo.savesDirFor(target).absolutePath)
                    }
                },
                onDismiss = { pendingAutoInstallLaunch = null }
            )
        }

        activeBrowserMode?.let { browseMode ->
            StorageBrowserDialog(
                mode = browseMode,
                onSelectFolder = { chosenDir ->
                    activeBrowserMode = null
                    if (browseMode == StorageBrowseMode.SCAN_FOLDER) {
                        statusBanner = "Scanning subfolders in ${chosenDir.name}…"
                        scope.launch {
                            val res = repo.scanAllInFolder(chosenDir.absolutePath)
                            res.fold(
                                onSuccess = { list ->
                                    if (list.isEmpty()) {
                                        statusBanner = "No RPG Maker, Ren'Py, or Godot projects found in ${chosenDir.name}. Add manually:"
                                        pendingManualPick = PendingManualPick(chosenDir.absolutePath, chosenDir.absolutePath, "", false, EngineType.RMMZ, null)
                                    } else {
                                        statusBanner = "Found ${list.size} game(s) in ${chosenDir.name}"
                                        pendingScanResults = list
                                    }
                                },
                                onFailure = { statusBanner = "Scan failed: ${it.message}" }
                            )
                        }
                    } else {
                        scope.launch {
                            val detected = repo.detectDirectFile(chosenDir.absolutePath)
                            pendingManualPick = PendingManualPick(
                                rootPath = detected?.rootDir?.absolutePath ?: chosenDir.absolutePath,
                                entryFile = detected?.entryFile?.absolutePath ?: chosenDir.absolutePath,
                                suggestedTitle = if (detected?.titleAutoDetected == true) detected.title else "",
                                titleAutoDetected = detected?.titleAutoDetected == true,
                                suggestedEngine = detected?.engineType ?: EngineType.RMMZ,
                                detectedIconPath = detected?.coverImagePath
                            )
                        }
                    }
                },
                onSelectDirectGame = { detected ->
                    activeBrowserMode = null
                    pendingManualPick = PendingManualPick(
                        detected.rootDir.absolutePath,
                        detected.entryFile.absolutePath,
                        if (detected.titleAutoDetected) detected.title else "",
                        detected.titleAutoDetected,
                        detected.engineType,
                        detected.coverImagePath
                    )
                },
                onSelectFile = { chosenFile ->
                    activeBrowserMode = null
                    scope.launch {
                        val detected = repo.detectDirectFile(chosenFile.absolutePath)
                        val parent = chosenFile.parentFile ?: chosenFile
                        pendingManualPick = PendingManualPick(
                            rootPath = detected?.rootDir?.absolutePath ?: parent.absolutePath,
                            entryFile = detected?.entryFile?.absolutePath ?: chosenFile.absolutePath,
                            suggestedTitle = if (detected?.titleAutoDetected == true) detected.title else "",
                            titleAutoDetected = detected?.titleAutoDetected == true,
                            suggestedEngine = detected?.engineType ?: EngineType.RMMZ,
                            detectedIconPath = detected?.coverImagePath
                        )
                    }
                },
                onDismiss = { activeBrowserMode = null }
            )
        }

        renpyCrashReport?.let { report ->
            val altEngine = if (report.engineType == EngineType.RENPY_8) EngineType.RENPY_7 else EngineType.RENPY_8
            AlertDialog(
                onDismissRequest = { renpyCrashReport = null },
                containerColor = SurfaceContainerLow,
                shape = ForgeDialogShape,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = ForgeAmber,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                "Game Closed Unexpectedly",
                                color = M3OnSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${report.gameTitle}  ·  ${report.engineType.displayName}",
                                color = M3OnSurfaceVariant,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ForgeCardSmallShape)
                                .background(ForgeAmberContainer)
                                .border(1.dp, ForgeAmberBorder, ForgeCardSmallShape)
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "Why it closed",
                                    color = ForgeAmber,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    report.likelyReason,
                                    color = Color(0xFFE4E4EE),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = 280.dp)
                                .clip(ForgeCardSmallShape)
                                .background(SurfaceContainer)
                                .border(1.dp, M3OutlineVariant, ForgeCardSmallShape)
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            SelectionContainer {
                                Text(
                                    text = report.fullLog,
                                    color = Color(0xFFE0E4EC),
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    copyToClipboard(context, report.fullLog)
                                    statusBanner = "Crash log copied to clipboard"
                                },
                                modifier = Modifier.weight(1f),
                                shape = ForgeButtonShape
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Copy Log", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = {
                                    renpyCrashReport = null
                                    val matchingGame = games.firstOrNull {
                                        (report.gameId > 0L && it.id == report.gameId) ||
                                            it.rootPath == report.gameDir
                                    }
                                    if (matchingGame != null) {
                                        val updated = matchingGame.copy(engineType = altEngine)
                                        scope.launch {
                                            repo.updateGame(updated)
                                            requestSmartLaunch(updated)
                                        }
                                    } else {
                                        requestSmartLaunch(
                                            GameEntry(
                                                title = report.gameTitle,
                                                rootPath = report.gameDir,
                                                entryFile = report.gameDir,
                                                engineType = altEngine
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                                shape = ForgeButtonShape
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Try ${altEngine.displayName}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { renpyCrashReport = null }) {
                        Text("Close", color = M3OnSurfaceVariant)
                    }
                }
            )
        }

        if (showSplash) {
            RpgForgeSplashOverlay(onFinished = { showSplash = false })
        }
    }
}

private fun openFolderInFileManager(context: Context, folder: File): Boolean = runCatching {
    val rel = folder.absolutePath.removePrefix("/storage/emulated/0/").removePrefix("/sdcard/")
    val docUri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$rel")
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(intent)
    true
}.getOrDefault(false)

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("RPGForge Path", text))
}

private fun launchGameActivity(
    context: Context,
    game: GameEntry,
    prefs: AppPreferences,
    saveDir: String? = null
) {
    val intent = when {
        game.engineType.isWebEngine -> WebRuntimeActivity.createIntent(
            context = context,
            title = game.title,
            rootPath = game.rootPath,
            engineLabel = game.engineType.shortLabel,
            coverPath = game.coverImagePath,
            nwjsShim = prefs.nwjsShimEnabled,
            showGamepad = prefs.showVirtualGamepadByDefault,
            errorGuard = prefs.errorGuardEnabled,
            missingAssetGuard = prefs.missingAssetGuardEnabled,
            forceCanvas = prefs.forceCanvasDefault,
            saveDir = saveDir
        )
        game.engineType.isRgssEngine -> RgssPlayerActivity.createIntent(
            context = context,
            title = game.title,
            rootPath = game.rootPath,
            engineLabel = game.engineType.shortLabel,
            showGamepad = prefs.showVirtualGamepadByDefault
        )
        game.engineType.isRenpyEngine -> RenpyRuntimeBridge.createEmbeddedLaunchIntent(
            context = context,
            engineType = game.engineType,
            gameTitle = game.title,
            gameRootPath = game.rootPath,
            coverPath = game.coverImagePath,
            options = RenpyLaunchOptions(
                renderer = prefs.renpyRenderer,
                hardwareVideo = prefs.renpyHardwareVideo,
                devConsoleCheats = prefs.renpyDevConsole,
                autoSaveOnPause = prefs.renpyAutoSaveOnPause,
                isolatedSaves = prefs.renpyIsolatedSaves
            )
        )
        game.engineType.isGodotEngine -> GodotRuntimeBridge.createLaunchIntent(
            context = context,
            game = game
        )
        else -> EasyRpgPlayerActivity.createIntent(
            context = context,
            title = game.title,
            rootPath = game.rootPath,
            engineLabel = game.engineType.shortLabel,
            showGamepad = prefs.showVirtualGamepadByDefault
        )
    }
    context.startActivity(intent)
}
