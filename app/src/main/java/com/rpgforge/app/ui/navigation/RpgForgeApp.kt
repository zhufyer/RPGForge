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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rpgforge.app.core.detector.DetectedGame
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.model.GameEntry
import com.rpgforge.app.core.model.LibrarySortMode
import com.rpgforge.app.core.storage.AppPreferences
import com.rpgforge.app.core.storage.GameRepository
import com.rpgforge.app.core.storage.RtpPackageStatus
import com.rpgforge.app.core.storage.SafPathResolver
import com.rpgforge.app.core.storage.SettingsStore
import com.rpgforge.app.core.storage.ShortcutHelper
import com.rpgforge.app.engine.easyrpg.EasyRpgPlayerActivity
import com.rpgforge.app.engine.renpy.RenpyLaunchOptions
import com.rpgforge.app.engine.renpy.RenpyLauncherActivity
import com.rpgforge.app.engine.rgss.RgssPlayerActivity
import com.rpgforge.app.engine.web.WebRuntimeActivity
import com.rpgforge.app.ui.screens.LibraryScreen
import com.rpgforge.app.ui.screens.PendingManualPick
import com.rpgforge.app.ui.screens.SettingsScreen
import com.rpgforge.app.ui.screens.StorageBrowseMode
import com.rpgforge.app.ui.screens.StorageBrowserDialog
import com.rpgforge.app.ui.theme.AmoledBackground
import kotlinx.coroutines.launch
import java.io.File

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

    var showSettings by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(LibrarySortMode.RECENT) }
    var selectedFilter by remember { mutableStateOf<EngineType?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var hasStoragePerm by remember { mutableStateOf(SafPathResolver.hasFullStorageAccess(context)) }
    var pendingScanResults by remember { mutableStateOf<List<DetectedGame>?>(null) }
    var pendingManualPick by remember { mutableStateOf<PendingManualPick?>(null) }
    var activeBrowserMode by remember { mutableStateOf<StorageBrowseMode?>(null) }

    // Callback target for Android image picker (picking a custom game icon)
    var iconPickCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }

    var rtpStatuses by remember { mutableStateOf<List<RtpPackageStatus>>(emptyList()) }
    var pendingRtpId by remember { mutableStateOf<String?>(null) }

    // Launch game immediately if opened via a Home Screen Shortcut
    LaunchedEffect(shortcutLaunchGameId) {
        val targetId = shortcutLaunchGameId ?: return@LaunchedEffect
        onShortcutLaunchConsumed()
        val game = repo.getGame(targetId)
        if (game != null) {
            repo.recordSession(game.id, 60)
            launchGameActivity(context, game, prefs)
        } else {
            statusBanner = "Shortcut game was not found in library."
        }
    }

    // Refresh storage permission status whenever user returns from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasStoragePerm = SafPathResolver.hasFullStorageAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Load RTP package statuses whenever user enters hierarchical Settings -> Engines
    LaunchedEffect(showSettings) {
        if (showSettings) {
            rtpStatuses = repo.getRtpStatuses()
        }
    }

    // One-time PE (.exe) & .ico icon backfill for existing library games missing an icon
    LaunchedEffect(games.size, hasStoragePerm) {
        if (hasStoragePerm && games.isNotEmpty()) {
            repo.backfillMissingIconsOnce(games)
        }
    }

    // Image picker for custom game icon
    val customIconPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val cb = iconPickCallback
        iconPickCallback = null
        if (uri != null && cb != null) {
            scope.launch {
                val savedPath = repo.copyCustomIconFromUri(uri)
                if (savedPath != null) {
                    cb(savedPath)
                } else {
                    statusBanner = "Could not load selected icon image."
                }
            }
        }
    }

    // 1. Visual Folder Picker -> Scan ALL RPG Maker games recursively
    val folderScanAllPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            val resolvedPath = SafPathResolver.resolveTreeUriToPath(treeUri)
            if (resolvedPath == null) {
                statusBanner = "Could not resolve selected folder path."
                return@rememberLauncherForActivityResult
            }
            statusBanner = "Scanning all subfolders in ${File(resolvedPath).name}..."
            scope.launch {
                val res = repo.scanAllInFolder(resolvedPath)
                res.fold(
                    onSuccess = { list ->
                        if (list.isEmpty()) {
                            statusBanner = "No standard RPG Maker projects detected in ${File(resolvedPath).name}. Set name & icon manually."
                            pendingManualPick = PendingManualPick(
                                rootPath = resolvedPath,
                                entryFile = resolvedPath,
                                suggestedTitle = "",
                                titleAutoDetected = false,
                                suggestedEngine = EngineType.RMMZ,
                                detectedIconPath = null
                            )
                        } else {
                            statusBanner = "Found ${list.size} game(s) in ${File(resolvedPath).name}"
                            pendingScanResults = list
                        }
                    },
                    onFailure = {
                        statusBanner = "Scan failed: ${it.message}"
                    }
                )
            }
        }
    }

    // 2. Visual Folder Picker -> Direct Single Game Folder
    val folderDirectPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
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

    // 3. Direct Game File Picker (index.html, Game.exe, Game.ini, RPG_RT.ldb, etc.)
    val fileDirectPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { docUri: Uri? ->
        if (docUri != null) {
            val resolvedFile = SafPathResolver.resolveDocumentUriToPath(docUri)
            if (resolvedFile == null) {
                statusBanner = "Could not resolve file path. Try picking its folder directly."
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

    // 4. ZIP Archive Importer
    val zipGamePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            statusBanner = "Extracting & scanning ZIP archive..."
            scope.launch {
                val res = repo.importFromZipUri(uri, "imported_${System.currentTimeMillis()}.zip")
                statusBanner = res.fold(
                    onSuccess = { list -> "Added ${list.size} game(s) from ZIP" },
                    onFailure = { "Import failed: ${it.message}" }
                )
            }
        }
    }

    val zipRtpPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val rtpId = pendingRtpId ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                repo.importRtpZip(rtpId, uri)
                rtpStatuses = repo.getRtpStatuses()
            }
        }
    }

    // Clean full-screen pure AMOLED root: single statusBarsPadding() + navigationBarsPadding()
    // ZERO bottom navigation bar, ZERO duplicated top inset gap!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (showSettings) {
            SettingsScreen(
                prefs = prefs,
                rtpPackages = rtpStatuses,
                hasStoragePermission = hasStoragePerm,
                gameCount = games.size,
                onTogglePreference = { key, value ->
                    scope.launch { settingsStore.updateBoolean(key, value) }
                },
                onViewModeChange = { mode ->
                    scope.launch { settingsStore.setViewMode(mode) }
                },
                onRenpyRendererChange = { renderer ->
                    scope.launch { settingsStore.setRenpyRenderer(renderer) }
                },
                onImportRtp = { rtpId ->
                    pendingRtpId = rtpId
                    zipRtpPicker.launch(arrayOf("application/zip", "application/octet-stream"))
                },
                onRequestStoragePermission = {
                    context.startActivity(SafPathResolver.createAllFilesPermissionIntent(context))
                },
                onCloseToLibrary = { showSettings = false }
            )
        } else {
            LibraryScreen(
                games = games,
                viewMode = prefs.viewMode,
                sortMode = sortMode,
                selectedFilter = selectedFilter,
                searchQuery = searchQuery,
                statusBanner = statusBanner,
                hasStoragePermission = hasStoragePerm,
                pendingScanResults = pendingScanResults,
                pendingManualPick = pendingManualPick,
                resolveDeletableFolderPath = { game -> repo.resolveDeletableFolder(game).absolutePath },
                onRequestStoragePermission = {
                    context.startActivity(SafPathResolver.createAllFilesPermissionIntent(context))
                },
                onViewModeChange = { mode -> scope.launch { settingsStore.setViewMode(mode) } },
                onToggleSort = {
                    sortMode = if (sortMode == LibrarySortMode.RECENT) LibrarySortMode.NAME_ASC else LibrarySortMode.RECENT
                },
                onSelectFilter = { selectedFilter = it },
                onSearchChange = { searchQuery = it },
                onLaunchGame = { game ->
                    scope.launch { repo.recordSession(game.id, 60) }
                    launchGameActivity(context, game, prefs)
                },
                onUpdateGame = { updated ->
                    scope.launch {
                        repo.updateGame(updated)
                        statusBanner = "Updated \"${updated.title}\""
                    }
                },
                onDeleteGame = { game, deleteFiles ->
                    scope.launch {
                        val res = repo.deleteGame(game, deleteFiles)
                        statusBanner = if (deleteFiles) {
                            res.fold(
                                onSuccess = { deleted ->
                                    if (deleted) "Deleted \"${game.title}\" and its folder from storage"
                                    else "Removed \"${game.title}\" (folder could not be fully deleted)"
                                },
                                onFailure = { "Removed from library, folder delete error: ${it.message}" }
                            )
                        } else {
                            "Removed \"${game.title}\" from library"
                        }
                    }
                },
                onCreateShortcut = { game ->
                    val res = ShortcutHelper.pinGameShortcut(context, game)
                    statusBanner = res.fold(
                        onSuccess = { it },
                        onFailure = { "Shortcut failed: ${it.message}" }
                    )
                },
                onOpenGameFolder = { game ->
                    val folder = repo.resolveDeletableFolder(game)
                    val opened = openFolderInFileManager(context, folder)
                    statusBanner = if (opened) {
                        "Opened folder: ${folder.name}"
                    } else {
                        copyToClipboard(context, folder.absolutePath)
                        "Copied folder path: ${folder.absolutePath}"
                    }
                },
                onPickCustomIcon = { onPicked ->
                    iconPickCallback = onPicked
                    customIconPicker.launch("image/*")
                },
                onPickFolderScanAll = {
                    if (hasStoragePerm) activeBrowserMode = StorageBrowseMode.SCAN_FOLDER
                    else folderScanAllPicker.launch(null)
                },
                onPickFolderDirectManual = {
                    if (hasStoragePerm) activeBrowserMode = StorageBrowseMode.PICK_SINGLE_FOLDER
                    else folderDirectPicker.launch(null)
                },
                onPickFileDirect = {
                    if (hasStoragePerm) activeBrowserMode = StorageBrowseMode.PICK_GAME_FILE
                    else fileDirectPicker.launch(arrayOf("*/*"))
                },
                onPickZip = { zipGamePicker.launch(arrayOf("application/zip", "application/octet-stream")) },
                onConfirmScanSelection = { chosen ->
                    pendingScanResults = null
                    scope.launch {
                        val added = repo.registerDetectedGames(chosen)
                        statusBanner = "Added $added new game(s) to library"
                    }
                },
                onDismissScanSelection = { pendingScanResults = null },
                onConfirmManualPick = { title, rootPath, entryFile, engine, iconPath ->
                    pendingManualPick = null
                    scope.launch {
                        val res = repo.registerManualGame(title, rootPath, entryFile, engine, iconPath)
                        statusBanner = res.fold(
                            onSuccess = { "Added ${it.title} (${it.engineType.shortLabel})" },
                            onFailure = { "Error: ${it.message}" }
                        )
                    }
                },
                onDismissManualPick = { pendingManualPick = null },
                onStatusMessage = { statusBanner = it },
                onOpenSettings = { showSettings = true }
            )
        }

        // Smart In-App RPG Storage Browser with highlighted Gamepad-Folder icons
        activeBrowserMode?.let { browseMode ->
            StorageBrowserDialog(
                mode = browseMode,
                onSelectFolder = { chosenDir ->
                    activeBrowserMode = null
                    if (browseMode == StorageBrowseMode.SCAN_FOLDER) {
                        statusBanner = "Scanning all subfolders in ${chosenDir.name}..."
                        scope.launch {
                            val res = repo.scanAllInFolder(chosenDir.absolutePath)
                            res.fold(
                                onSuccess = { list ->
                                    if (list.isEmpty()) {
                                        statusBanner = "No standard RPG Maker projects found in ${chosenDir.name}. Add manually:"
                                        pendingManualPick = PendingManualPick(
                                            rootPath = chosenDir.absolutePath,
                                            entryFile = chosenDir.absolutePath,
                                            suggestedTitle = "",
                                            titleAutoDetected = false,
                                            suggestedEngine = EngineType.RMMZ,
                                            detectedIconPath = null
                                        )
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
                        rootPath = detected.rootDir.absolutePath,
                        entryFile = detected.entryFile.absolutePath,
                        suggestedTitle = if (detected.titleAutoDetected) detected.title else "",
                        titleAutoDetected = detected.titleAutoDetected,
                        suggestedEngine = detected.engineType,
                        detectedIconPath = detected.coverImagePath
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
    }
}

private fun openFolderInFileManager(context: Context, folder: File): Boolean {
    return runCatching {
        val rel = folder.absolutePath
            .removePrefix("/storage/emulated/0/")
            .removePrefix("/sdcard/")
        val docUri = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents",
            "primary:$rel"
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("RPGForge Path", text))
}

private fun launchGameActivity(context: Context, game: GameEntry, prefs: AppPreferences) {
    val intent = when {
        game.engineType.isWebEngine -> WebRuntimeActivity.createIntent(
            context = context,
            title = game.title,
            rootPath = game.rootPath,
            engineLabel = game.engineType.shortLabel,
            nwjsShim = prefs.nwjsShimEnabled,
            showGamepad = prefs.showVirtualGamepadByDefault,
            errorGuard = prefs.errorGuardEnabled,
            missingAssetGuard = prefs.missingAssetGuardEnabled,
            forceCanvas = prefs.forceCanvasDefault
        )
        game.engineType.isRgssEngine -> RgssPlayerActivity.createIntent(
            context = context,
            title = game.title,
            rootPath = game.rootPath,
            engineLabel = game.engineType.shortLabel,
            showGamepad = prefs.showVirtualGamepadByDefault
        )
        game.engineType.isRenpyEngine -> RenpyLauncherActivity.createIntent(
            context = context,
            title = game.title,
            rootPath = game.rootPath,
            engineType = game.engineType,
            options = RenpyLaunchOptions(
                renderer = prefs.renpyRenderer,
                hardwareVideo = prefs.renpyHardwareVideo,
                devConsoleCheats = prefs.renpyDevConsole,
                autoSaveOnPause = prefs.renpyAutoSaveOnPause,
                isolatedSaves = prefs.renpyIsolatedSaves
            )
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
