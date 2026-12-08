package com.rpgforge.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import com.rpgforge.app.ui.theme.ForgeActiveBevelBrush
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeButtonShape
import com.rpgforge.app.ui.theme.ForgeCardShape
import com.rpgforge.app.ui.theme.ForgeCardSmallShape
import com.rpgforge.app.ui.theme.ForgeChipShape
import com.rpgforge.app.ui.theme.ForgeDialogShape
import com.rpgforge.app.ui.theme.ForgeDiamondShape
import com.rpgforge.app.ui.theme.ForgeFacetCardBrush
import com.rpgforge.app.ui.theme.ForgeMicroCutShape
import com.rpgforge.app.ui.theme.ForgeSharpRect
import com.rpgforge.app.ui.theme.ForgeSubtleBevelBrush
import com.rpgforge.app.ui.theme.JetBrainsMonoFamily
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rpgforge.app.core.detector.DetectedGame
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.model.GameEntry
import com.rpgforge.app.core.model.LibrarySortMode
import com.rpgforge.app.core.model.LibraryViewMode
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.ModuleInstallPhase
import com.rpgforge.app.core.storage.PluginManager
import com.rpgforge.app.core.storage.RpgPluginItem
import com.rpgforge.app.ui.components.EngineHybridBadgeIcon
import com.rpgforge.app.ui.components.ModuleHybridIcon
import com.rpgforge.app.ui.components.RpgForgeBrandEmblem
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.ForgeAccent
import com.rpgforge.app.ui.theme.ForgeAmber
import com.rpgforge.app.ui.theme.ForgeAmberBorder
import com.rpgforge.app.ui.theme.ForgeAmberContainer
import com.rpgforge.app.ui.theme.ForgeEmerald
import com.rpgforge.app.ui.theme.M3Error
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnSurface
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.SurfaceContainer
import com.rpgforge.app.ui.theme.SurfaceContainerHigh
import com.rpgforge.app.ui.theme.SurfaceContainerLow
import com.rpgforge.app.ui.theme.badgeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PendingManualPick(
    val rootPath: String,
    val entryFile: String,
    val suggestedTitle: String,
    val titleAutoDetected: Boolean,
    val suggestedEngine: EngineType,
    val detectedIconPath: String?
)

enum class LibraryCategoryTab(val label: String) {
    ALL("All"),
    RPG_MAKER("RPG Maker"),
    RENPY("Ren'Py"),
    GODOT("Godot")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    games: List<GameEntry>,
    viewMode: LibraryViewMode,
    sortMode: LibrarySortMode,
    searchQuery: String,
    statusBanner: String?,
    hasStoragePermission: Boolean,
    moduleStates: Map<EngineModuleId, ModuleInstallPhase>,
    pendingScanResults: List<DetectedGame>?,
    pendingManualPick: PendingManualPick?,
    resolveDeletableFolderPath: (GameEntry) -> String,
    onRequestStoragePermission: () -> Unit,
    onViewModeChange: (LibraryViewMode) -> Unit,
    onToggleSort: () -> Unit,
    onSearchChange: (String) -> Unit,
    onLaunchGame: (GameEntry) -> Unit,
    onUpdateGame: (GameEntry) -> Unit,
    onDeleteGame: (GameEntry, Boolean) -> Unit,
    onCreateShortcut: (GameEntry) -> Unit,
    onOpenGameFolder: (GameEntry) -> Unit,
    onOpenSavesFolder: (GameEntry) -> Unit = {},
    onExtractPatchData: (GameEntry) -> Unit = {},
    onApplyPatch: (GameEntry) -> Unit = {},
    onClearPatch: (GameEntry) -> Unit = {},
    patchStatusLine: (GameEntry) -> String = { "" },
    onPickCustomIcon: ((String) -> Unit) -> Unit,
    onPickFolderScanAll: () -> Unit,
    onPickFolderDirectManual: () -> Unit,
    onPickFileDirect: () -> Unit,
    onPickZip: () -> Unit,
    onConfirmScanSelection: (List<DetectedGame>) -> Unit,
    onDismissScanSelection: () -> Unit,
    onConfirmManualPick: (String, String, String, EngineType, String?) -> Unit,
    onDismissManualPick: () -> Unit,
    onStatusMessage: (String) -> Unit,
    onOpenModulesTab: () -> Unit
) {
    var activeCategory by remember { mutableStateOf(LibraryCategoryTab.ALL) }
    var showSearchBar by remember { mutableStateOf(false) }
    var showImportSheet by remember { mutableStateOf(false) }

    var actionMenuGame by remember { mutableStateOf<GameEntry?>(null) }
    var patchGameTarget by remember { mutableStateOf<GameEntry?>(null) }
    var editGameTarget by remember { mutableStateOf<GameEntry?>(null) }
    var pluginsGameTarget by remember { mutableStateOf<GameEntry?>(null) }
    var deleteGameTarget by remember { mutableStateOf<GameEntry?>(null) }

    val installedModuleCount = remember(moduleStates) {
        EngineModuleId.entries.count { moduleStates[it] is ModuleInstallPhase.Installed }
    }

    val filtered = remember(games, activeCategory, searchQuery, sortMode) {
        val base = games.filter { g ->
            val catOk = when (activeCategory) {
                LibraryCategoryTab.ALL -> true
                LibraryCategoryTab.RPG_MAKER -> !g.engineType.isRenpyEngine && !g.engineType.isGodotEngine
                LibraryCategoryTab.RENPY -> g.engineType.isRenpyEngine
                LibraryCategoryTab.GODOT -> g.engineType.isGodotEngine
            }
            val queryOk = searchQuery.isBlank() ||
                g.title.contains(searchQuery, ignoreCase = true) ||
                g.engineType.displayName.contains(searchQuery, ignoreCase = true) ||
                g.engineType.coreName.contains(searchQuery, ignoreCase = true)
            catOk && queryOk
        }
        when (sortMode) {
            LibrarySortMode.RECENT -> base.sortedByDescending { maxOf(it.lastPlayedAt, it.addedAt) }
            LibrarySortMode.NAME_ASC -> base.sortedBy { it.title.lowercase() }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(AmoledBackground)) {
        // Clean Top Category Bar + Single Compact "+" Import Trigger (zero clutter, zero clipping)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LibraryCategoryTab.entries.forEach { tab ->
                    val selected = activeCategory == tab
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { activeCategory = tab }
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            text = tab.label,
                            color = if (selected) Color.White else M3OnSurfaceVariant,
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(Modifier.height(5.dp))
                        Box(
                            modifier = Modifier
                                .width(20.dp)
                                .height(2.dp)
                                .clip(ForgeSharpRect)
                                .background(if (selected) Color.White else Color.Transparent)
                        )
                    }
                }
            }

            Spacer(Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(ForgeChipShape)
                    .background(Color.White)
                    .clickable { showImportSheet = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add or Scan Games", tint = M3OnPrimary, modifier = Modifier.size(20.dp))
            }
        }

        if (!hasStoragePermission) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(ForgeCardSmallShape)
                    .background(ForgeAmberContainer)
                    .border(1.dp, ForgeAmberBorder, ForgeCardSmallShape)
                    .clickable(onClick = onRequestStoragePermission)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.WarningAmber, null, tint = ForgeAmber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(9.dp))
                Text("Grant All Files access to scan & launch games smoothly", color = Color(0xFFE4E4EE), fontSize = 12.sp, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = ForgeAmber, modifier = Modifier.size(18.dp))
            }
        }

        AnimatedVisibility(visible = !statusBanner.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(ForgeButtonShape)
                    .background(SurfaceContainer)
                    .border(1.dp, M3OutlineVariant, ForgeButtonShape)
                    .padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(statusBanner.orEmpty(), color = M3OnSurfaceVariant, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }

        // Compact Library Control Strip (zero clipping on narrow screens)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "LIBRARY",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.2.sp
            )
            Spacer(Modifier.width(7.dp))
            Box(
                modifier = Modifier
                    .clip(ForgeMicroCutShape)
                    .background(SurfaceContainerHigh)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    "${filtered.size}",
                    color = M3OnSurfaceVariant,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.weight(1f))

            SmallPillIconButton(
                icon = if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                active = showSearchBar || searchQuery.isNotBlank(),
                onClick = {
                    showSearchBar = !showSearchBar
                    if (!showSearchBar) onSearchChange("")
                }
            )
            Spacer(Modifier.width(6.dp))

            SmallPillIconButton(
                icon = if (viewMode == LibraryViewMode.LIST) {
                    Icons.AutoMirrored.Rounded.FormatListBulleted
                } else {
                    Icons.Rounded.GridView
                },
                active = false,
                onClick = {
                    onViewModeChange(
                        if (viewMode == LibraryViewMode.LIST) LibraryViewMode.GRID_5 else LibraryViewMode.LIST
                    )
                }
            )
            Spacer(Modifier.width(6.dp))

            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(ForgeButtonShape)
                    .background(SurfaceContainer)
                    .border(1.dp, M3OutlineVariant, ForgeButtonShape)
                    .clickable(onClick = onToggleSort)
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Rounded.Sort, null, tint = M3OnSurfaceVariant, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (sortMode == LibrarySortMode.RECENT) "RECENT" else "A–Z",
                    color = M3OnSurface,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        AnimatedVisibility(visible = showSearchBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                    .height(40.dp)
                    .clip(ForgeCardSmallShape)
                    .background(SurfaceContainer)
                    .border(1.dp, ForgeSubtleBevelBrush, ForgeCardSmallShape)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = M3OnSurfaceVariant, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) Text("Search titles or engines…", color = M3OnSurfaceVariant, fontSize = 13.sp)
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                        cursorBrush = SolidColor(ForgeAccent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(Icons.Rounded.Close, null, tint = M3OnSurfaceVariant, modifier = Modifier.size(16.dp).clickable { onSearchChange("") })
                }
            }
        }

        if (filtered.isEmpty()) {
            EmptyLibraryState(hasAnyGames = games.isNotEmpty(), onScanFolder = onPickFolderScanAll, onImportGame = { showImportSheet = true })
        } else {
            when (viewMode) {
                LibraryViewMode.LIST -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        items(filtered, key = { it.id }) { game ->
                            val modReady = moduleStates[game.engineType.requiredModule] is ModuleInstallPhase.Installed
                            GameHubListRow(game, modReady, { onLaunchGame(game) }, { actionMenuGame = game })
                        }
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(filtered, key = { it.id }) { game ->
                            val modReady = moduleStates[game.engineType.requiredModule] is ModuleInstallPhase.Installed
                            GameHubGrid5Card(game, modReady, { onLaunchGame(game) }, { actionMenuGame = game })
                        }
                    }
                }
            }
        }
    }

    if (showImportSheet) {
        AlertDialog(
            onDismissRequest = { showImportSheet = false },
            containerColor = SurfaceContainerLow,
            shape = ForgeDialogShape,
            title = { Text("Import Game", color = M3OnSurface, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImportOptionRow(Icons.Rounded.TravelExplore, "Auto-Scan Directory", "Detect all RPG Maker, Ren'Py & Godot games in a folder") {
                        showImportSheet = false; onPickFolderScanAll()
                    }
                    ImportOptionRow(Icons.Rounded.CreateNewFolder, "Select Single Game Folder", "Pick a game directory directly (auto-detects engine)") {
                        showImportSheet = false; onPickFolderDirectManual()
                    }
                    ImportOptionRow(Icons.AutoMirrored.Rounded.InsertDriveFile, "Select Game File / Package", "Pick .pck, Game.exe, index.html, .rpa, or project.godot") {
                        showImportSheet = false; onPickFileDirect()
                    }
                    ImportOptionRow(Icons.Rounded.FolderZip, "Import from ZIP Archive", "Extract & register a compressed game package") {
                        showImportSheet = false; onPickZip()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showImportSheet = false }) { Text("Close", color = M3OnSurfaceVariant) } }
        )
    }

    pendingScanResults?.let { detectedList ->
        val selectedMap = remember(detectedList) {
            mutableStateMapOf<String, Boolean>().apply { detectedList.forEach { put(it.rootDir.absolutePath, true) } }
        }
        AlertDialog(
            onDismissRequest = onDismissScanSelection,
            containerColor = SurfaceContainerLow,
            shape = ForgeDialogShape,
            title = {
                Column {
                    Text("Detected Games (${detectedList.size})", color = M3OnSurface, fontWeight = FontWeight.Bold)
                    Text("Choose games to add to your library", color = M3OnSurfaceVariant, fontSize = 12.sp)
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    detectedList.forEach { det ->
                        val checked = selectedMap[det.rootDir.absolutePath] == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ForgeCardSmallShape)
                                .background(SurfaceContainer)
                                .border(1.dp, ForgeSubtleBevelBrush, ForgeCardSmallShape)
                                .clickable { selectedMap[det.rootDir.absolutePath] = !checked }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { selectedMap[det.rootDir.absolutePath] = it },
                                colors = CheckboxDefaults.colors(checkedColor = M3Primary, checkmarkColor = M3OnPrimary)
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(Modifier.weight(1f)) {
                                Text(det.title, color = M3OnSurface, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${det.engineType.displayName}  ·  ${det.engineType.coreName}", color = M3OnSurfaceVariant, fontSize = 11.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val chosen = detectedList.filter { selectedMap[it.rootDir.absolutePath] == true }
                Button(
                    enabled = chosen.isNotEmpty(),
                    onClick = { onConfirmScanSelection(chosen) },
                    colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                    shape = ForgeButtonShape
                ) { Text("Add (${chosen.size})", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = onDismissScanSelection) { Text("Cancel", color = M3OnSurfaceVariant) } }
        )
    }

    pendingManualPick?.let { pick ->
        var titleText by remember(pick) { mutableStateOf(pick.suggestedTitle.ifBlank { File(pick.rootPath).name }) }
        var selectedEngine by remember(pick) { mutableStateOf(pick.suggestedEngine) }
        var iconPath by remember(pick) { mutableStateOf(pick.detectedIconPath) }

        AlertDialog(
            onDismissRequest = onDismissManualPick,
            containerColor = SurfaceContainerLow,
            shape = ForgeDialogShape,
            title = { Text("Add Game", color = M3OnSurface, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(ForgeCardSmallShape)
                                .background(SurfaceContainer)
                                .border(1.dp, ForgeSubtleBevelBrush, ForgeCardSmallShape)
                                .clickable { onPickCustomIcon { iconPath = it } },
                            contentAlignment = Alignment.Center
                        ) {
                            if (!iconPath.isNullOrBlank()) {
                                AsyncImage(model = File(iconPath!!), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(Icons.Rounded.AddPhotoAlternate, null, tint = M3OnSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Detected Module: ${selectedEngine.coreName}", color = ForgeAccent, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(pick.rootPath, color = M3OnSurfaceVariant, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    OutlinedTextField(value = titleText, onValueChange = { titleText = it }, label = { Text("Game Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    Text("Engine Runtime", color = M3OnSurfaceVariant, fontSize = 12.sp)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EngineType.entries.forEach { eng ->
                            val active = selectedEngine == eng
                            Box(
                                modifier = Modifier
                                    .clip(ForgeChipShape)
                                    .background(if (active) M3Primary else SurfaceContainer)
                                    .border(1.dp, if (active) M3Primary else M3OutlineVariant, ForgeChipShape)
                                    .clickable { selectedEngine = eng }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(eng.shortLabel, color = if (active) M3OnPrimary else M3OnSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = titleText.trim().isNotEmpty(),
                    onClick = { onConfirmManualPick(titleText.trim(), pick.rootPath, pick.entryFile, selectedEngine, iconPath) },
                    colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                    shape = ForgeButtonShape
                ) { Text("Add Game", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = onDismissManualPick) { Text("Cancel", color = M3OnSurfaceVariant) } }
        )
    }

    actionMenuGame?.let { target ->
        AlertDialog(
            onDismissRequest = { actionMenuGame = null },
            containerColor = SurfaceContainerLow,
            shape = ForgeDialogShape,
            title = {
                Column {
                    Text(target.title, color = M3OnSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${target.engineType.displayName}  ·  ${target.engineType.coreName}", color = M3OnSurfaceVariant, fontSize = 12.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ImportOptionRow(Icons.Rounded.PlayArrow, "Launch Game", "Auto-verifies ${target.engineType.coreName} module") {
                        actionMenuGame = null; onLaunchGame(target)
                    }
                    ImportOptionRow(Icons.Rounded.Edit, "Edit Title & Cover", "Customize game name or cover artwork") {
                        actionMenuGame = null; editGameTarget = target
                    }
                    if (target.engineType.isRenpyEngine) {
                        val altEngine = if (target.engineType == EngineType.RENPY_8) EngineType.RENPY_7 else EngineType.RENPY_8
                        ImportOptionRow(
                            Icons.Rounded.SwapHoriz,
                            "Switch to ${altEngine.displayName}",
                            "Use ${altEngine.coreName} if this game targets ${altEngine.displayName}"
                        ) {
                            onUpdateGame(target.copy(engineType = altEngine))
                            actionMenuGame = null
                        }
                    }
                    if (target.engineType.isWebEngine) {
                        ImportOptionRow(Icons.Rounded.Extension, "Manage RPG Maker Plugins", "Toggle js/plugins.js entries") {
                            actionMenuGame = null; pluginsGameTarget = target
                        }
                    }
                    ImportOptionRow(Icons.AutoMirrored.Rounded.AddToHomeScreen, "Pin Home Screen Shortcut", "Launch directly from Android home") {
                        actionMenuGame = null; onCreateShortcut(target)
                    }
                    ImportOptionRow(Icons.Rounded.FolderOpen, "Open Game Folder", target.rootPath) {
                        actionMenuGame = null; onOpenGameFolder(target)
                    }
                    if (target.engineType.isWebEngine) {
                        ImportOptionRow(
                            Icons.Rounded.Translate,
                            "Persian Patch / Translation",
                            "Extract game text into RPGForge/Patches/${target.title}"
                        ) {
                            actionMenuGame = null; patchGameTarget = target
                        }
                    }
                    ImportOptionRow(
                        Icons.Rounded.Save,
                        "Open Saves Folder",
                        "RPGForge/Saves/${target.title}"
                    ) {
                        actionMenuGame = null; onOpenSavesFolder(target)
                    }
                    ImportOptionRow(Icons.Rounded.DeleteOutline, "Remove / Delete Game", "Remove from library or delete files", danger = true) {
                        actionMenuGame = null; deleteGameTarget = target
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionMenuGame = null }) { Text("Close", color = M3OnSurfaceVariant) } }
        )
    }


    patchGameTarget?.let { target ->
        val status = patchStatusLine(target)
        AlertDialog(
            onDismissRequest = { patchGameTarget = null },
            containerColor = SurfaceContainerLow,
            shape = ForgeDialogShape,
            title = { Text("Persian patch — ${target.title}", color = M3OnSurface, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Everything lives inside RPGForge/Patches/${target.title}/ so the game itself is never modified.",
                        color = M3OnSurfaceVariant, fontSize = 12.sp
                    )
                    if (status.isNotBlank()) {
                        Text(status, color = M3OnSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "1) Extract: writes strings.json (every translatable line, keyed by file + JSON path).\n" +
                            "2) Translate: fill the values and save as strings.fa.json in the same folder.\n" +
                            "3) Apply: writes patched data into patch/ and the game loads it automatically.",
                        color = M3OnSurfaceVariant, fontSize = 11.5.sp
                    )
                }
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { onExtractPatchData(target); patchGameTarget = null },
                        colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                        shape = ForgeButtonShape
                    ) { Text("Extract game data", fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { onApplyPatch(target); patchGameTarget = null },
                        colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                        shape = ForgeButtonShape
                    ) { Text("Apply patch", fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { onClearPatch(target); patchGameTarget = null }) {
                        Text("Remove patch", color = M3Error)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { patchGameTarget = null }) { Text("Close", color = M3OnSurfaceVariant) }
            }
        )
    }

    editGameTarget?.let { target ->
        var editTitle by remember(target) { mutableStateOf(target.title) }
        var editIconPath by remember(target) { mutableStateOf(target.coverImagePath) }

        AlertDialog(
            onDismissRequest = { editGameTarget = null },
            containerColor = SurfaceContainerLow,
            shape = ForgeDialogShape,
            title = { Text("Edit Game", color = M3OnSurface, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(ForgeCardShape)
                                .background(SurfaceContainer)
                                .border(1.dp, ForgeSubtleBevelBrush, ForgeCardShape)
                                .clickable { onPickCustomIcon { editIconPath = it } },
                            contentAlignment = Alignment.Center
                        ) {
                            if (!editIconPath.isNullOrBlank()) {
                                AsyncImage(model = File(editIconPath!!), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(Icons.Rounded.AddPhotoAlternate, null, tint = M3OnSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            TextButton(
                                onClick = { onPickCustomIcon { editIconPath = it } },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) { Text("Change Cover / Icon", color = ForgeAccent, fontWeight = FontWeight.SemiBold) }
                            Text("Tap artwork to pick a custom image", color = M3OnSurfaceVariant, fontSize = 11.sp)
                        }
                    }

                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Game Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Read-only detected engine & runtime module (not editable)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ForgeCardSmallShape)
                            .background(SurfaceContainer)
                            .border(1.dp, ForgeSubtleBevelBrush, ForgeCardSmallShape)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModuleHybridIcon(module = target.engineType.requiredModule, size = 34.dp, showVersionBadge = false)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(target.engineType.displayName, color = M3OnSurface, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("Module: ${target.engineType.coreName} (auto-detected)", color = M3OnSurfaceVariant, fontSize = 11.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = editTitle.trim().isNotEmpty(),
                    onClick = {
                        onUpdateGame(target.copy(title = editTitle.trim(), coverImagePath = editIconPath))
                        editGameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                    shape = ForgeButtonShape
                ) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { editGameTarget = null }) { Text("Cancel", color = M3OnSurfaceVariant) } }
        )
    }

    pluginsGameTarget?.let { target ->
        val pluginsList = remember(target) { mutableStateListOf<RpgPluginItem>() }
        var loadError by remember(target) { mutableStateOf<String?>(null) }

        LaunchedEffect(target) {
            val res = withContext(Dispatchers.IO) { PluginManager.loadPlugins(target.rootPath) }
            res.fold(
                onSuccess = { pluginsList.clear(); pluginsList.addAll(it) },
                onFailure = { loadError = it.message }
            )
        }

        AlertDialog(
            onDismissRequest = { pluginsGameTarget = null },
            containerColor = SurfaceContainerLow,
            shape = ForgeDialogShape,
            title = {
                Column {
                    Text("RPG Maker Plugins", color = M3OnSurface, fontWeight = FontWeight.Bold)
                    Text("${target.title} (${pluginsList.size} entries)", color = M3OnSurfaceVariant, fontSize = 12.sp)
                }
            },
            text = {
                if (loadError != null) {
                    Text(loadError.orEmpty(), color = M3Error, fontSize = 12.sp)
                } else if (pluginsList.isEmpty()) {
                    Text("No plugins found in js/plugins.js", color = M3OnSurfaceVariant, fontSize = 12.sp)
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pluginsList.forEachIndexed { idx, plugin ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ForgeButtonShape)
                                    .background(SurfaceContainer)
                                    .border(1.dp, M3OutlineVariant, ForgeButtonShape)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(plugin.name, color = M3OnSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (plugin.description.isNotBlank()) {
                                        Text(plugin.description, color = M3OnSurfaceVariant, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Switch(
                                    checked = plugin.status,
                                    onCheckedChange = { pluginsList[idx] = plugin.copy(status = it) },
                                    colors = SwitchDefaults.colors(checkedThumbColor = M3OnPrimary, checkedTrackColor = M3Primary)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (loadError == null && pluginsList.isNotEmpty()) {
                    Button(
                        onClick = {
                            val saveRes = PluginManager.savePlugins(target.rootPath, pluginsList.toList())
                            onStatusMessage(
                                saveRes.fold(
                                    onSuccess = { "Saved ${pluginsList.size} plugin states for \"${target.title}\"" },
                                    onFailure = { "Failed to save plugins.js: ${it.message}" }
                                )
                            )
                            pluginsGameTarget = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                        shape = ForgeButtonShape
                    ) { Text("Save", fontWeight = FontWeight.Bold) }
                }
            },
            dismissButton = { TextButton(onClick = { pluginsGameTarget = null }) { Text("Close", color = M3OnSurfaceVariant) } }
        )
    }

    deleteGameTarget?.let { target ->
        var alsoDeleteFiles by remember(target) { mutableStateOf(false) }
        val folderPath = remember(target) { resolveDeletableFolderPath(target) }

        AlertDialog(
            onDismissRequest = { deleteGameTarget = null },
            containerColor = SurfaceContainerLow,
            shape = ForgeDialogShape,
            title = { Text("Remove \"${target.title}\"?", color = M3OnSurface, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("You can remove this entry from RPGForge only, or permanently delete its storage folder.", color = M3OnSurfaceVariant, fontSize = 12.5.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(ForgeButtonShape).background(SurfaceContainer).clickable { alsoDeleteFiles = !alsoDeleteFiles }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = alsoDeleteFiles, onCheckedChange = { alsoDeleteFiles = it }, colors = CheckboxDefaults.colors(checkedColor = M3Error, checkmarkColor = Color.White))
                        Column(Modifier.weight(1f)) {
                            Text("Also delete game files from storage", color = if (alsoDeleteFiles) M3Error else M3OnSurface, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(folderPath, color = M3OnSurfaceVariant, fontSize = 10.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onDeleteGame(target, alsoDeleteFiles); deleteGameTarget = null },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (alsoDeleteFiles) M3Error else M3Primary,
                        contentColor = if (alsoDeleteFiles) Color.White else M3OnPrimary
                    ),
                    shape = ForgeButtonShape
                ) { Text(if (alsoDeleteFiles) "Delete Files" else "Remove", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { deleteGameTarget = null }) { Text("Cancel", color = M3OnSurfaceVariant) } }
        )
    }
}

@Composable
private fun GameHubActionTile(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    iconTint: Color,
    label: String,
    badge: String?,
    badgeReady: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(74.dp)
            .clip(ForgeCardShape)
            .background(ForgeFacetCardBrush)
            .border(1.dp, ForgeBevelBorderBrush, ForgeCardShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        if (badge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(ForgeMicroCutShape)
                    .background(if (badgeReady) Color.White else SurfaceContainerHigh)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    badge,
                    color = if (badgeReady) M3OnPrimary else M3OnSurfaceVariant,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Column(modifier = Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                label.uppercase(),
                color = Color.White,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SmallPillIconButton(icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(ForgeButtonShape)
            .background(if (active) SurfaceContainerHigh else SurfaceContainer)
            .border(1.dp, if (active) ForgeActiveBevelBrush else ForgeSubtleBevelBrush, ForgeButtonShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = if (active) Color.White else M3OnSurfaceVariant, modifier = Modifier.size(16.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GameHubGrid5Card(
    game: GameEntry,
    moduleInstalled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val (badgeBg, badgeFg) = game.engineType.badgeColors()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeCardSmallShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(ForgeCardSmallShape)
                .background(Brush.linearGradient(colors = listOf(badgeBg, Color(0xFF0A0A10))))
                .border(1.dp, ForgeSubtleBevelBrush, ForgeCardSmallShape)
        ) {
            val coverFile = game.coverImagePath?.let { File(it) }?.takeIf { it.isFile }
            if (coverFile != null) {
                AsyncImage(
                    model = coverFile,
                    contentDescription = game.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ModuleHybridIcon(module = game.engineType.requiredModule, size = 26.dp, showVersionBadge = false)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        game.engineType.shortLabel,
                        color = badgeFg,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }

            if (!moduleInstalled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(7.dp)
                        .clip(ForgeDiamondShape)
                        .background(ForgeAmber)
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(ForgeMicroCutShape)
                    .background(Color(0xDD060609))
                    .padding(2.dp)
            ) {
                EngineHybridBadgeIcon(engineType = game.engineType, size = 14.dp)
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = game.title.replace('_', ' ').replace(Regex("\\s+"), " ").trim(),
            color = Color.White,
            fontSize = 11.sp,
            lineHeight = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 1.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GameHubCard(
    game: GameEntry,
    compact: Boolean,
    moduleInstalled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    val (badgeBg, badgeFg) = game.engineType.badgeColors()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeCardShape)
            .background(SurfaceContainerLow)
            .border(1.dp, ForgeSubtleBevelBrush, ForgeCardShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(if (compact) 6.dp else 7.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (compact) 1.15f else 1.48f)
                .clip(ForgeCardSmallShape)
                .background(Brush.linearGradient(colors = listOf(badgeBg, Color(0xFF0A0A10))))
        ) {
            val coverFile = game.coverImagePath?.let { File(it) }?.takeIf { it.isFile }
            if (coverFile != null) {
                AsyncImage(model = coverFile, contentDescription = game.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Column(modifier = Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    ModuleHybridIcon(module = game.engineType.requiredModule, size = if (compact) 34.dp else 44.dp, showVersionBadge = false)
                    Spacer(Modifier.height(4.dp))
                    Text(game.engineType.shortLabel, color = badgeFg, fontSize = if (compact) 10.sp else 11.5.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(24.dp).clip(ForgeDiamondShape).background(Color(0x990A0B0E)).clickable(onClick = onMenuClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.MoreVert, "Options", tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }

        Spacer(Modifier.height(if (compact) 6.dp else 7.dp))

        Text(
            text = game.title,
            color = Color.White,
            fontSize = if (compact) 12.sp else 13.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 3.dp)
        )

        Spacer(Modifier.height(2.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EngineHybridBadgeIcon(engineType = game.engineType, size = 14.dp)
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (compact) game.engineType.shortLabel else game.engineType.displayName,
                color = M3OnSurfaceVariant,
                fontSize = if (compact) 10.sp else 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier.size(6.dp).clip(ForgeDiamondShape)
                    .background(if (moduleInstalled) ForgeEmerald else M3OnSurfaceVariant.copy(alpha = 0.35f))
            )
        }
    }
}

@Composable
private fun GameHubListRow(game: GameEntry, moduleInstalled: Boolean, onClick: () -> Unit, onMenuClick: () -> Unit) {
    val (badgeBg, _) = game.engineType.badgeColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeCardShape)
            .background(SurfaceContainerLow)
            .border(1.dp, ForgeSubtleBevelBrush, ForgeCardShape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(54.dp).clip(ForgeCardSmallShape).background(badgeBg), contentAlignment = Alignment.Center) {
            val coverFile = game.coverImagePath?.let { File(it) }?.takeIf { it.isFile }
            if (coverFile != null) {
                AsyncImage(model = coverFile, contentDescription = game.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                ModuleHybridIcon(module = game.engineType.requiredModule, size = 34.dp, showVersionBadge = false)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(game.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                EngineHybridBadgeIcon(engineType = game.engineType, size = 14.dp)
                Spacer(Modifier.width(6.dp))
                Text(game.engineType.displayName, color = M3OnSurfaceVariant, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(6.dp))
                Box(modifier = Modifier.size(6.dp).clip(ForgeDiamondShape).background(if (moduleInstalled) ForgeEmerald else M3OnSurfaceVariant.copy(alpha = 0.4f)))
            }
        }
        Box(modifier = Modifier.size(34.dp).clip(ForgeButtonShape).clickable(onClick = onMenuClick), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MoreVert, "Menu", tint = M3OnSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun EmptyLibraryState(hasAnyGames: Boolean, onScanFolder: () -> Unit, onImportGame: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ForgeDialogShape)
                .background(SurfaceContainerLow)
                .border(1.dp, M3OutlineVariant, ForgeDialogShape)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            RpgForgeBrandEmblem(size = 48.dp, tint = M3OnSurfaceVariant.copy(alpha = 0.65f))
            Spacer(Modifier.height(14.dp))
            Text(if (hasAnyGames) "No matching games" else "Your library is empty", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                if (hasAnyGames) "Try switching tabs or clearing your search filter."
                else "Scan a directory or import any RPG Maker, Ren'Py, or Godot game — required engine modules download automatically.",
                color = M3OnSurfaceVariant,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
            if (!hasAnyGames) {
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onScanFolder,
                        colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary),
                        shape = ForgeCardSmallShape
                    ) { Text("Auto-Scan", fontWeight = FontWeight.Bold) }
                    OutlinedButton(onClick = onImportGame, shape = ForgeCardSmallShape) { Text("Import", color = Color.White) }
                }
            }
        }
    }
}

@Composable
private fun ImportOptionRow(icon: ImageVector, title: String, subtitle: String, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeCardSmallShape)
            .background(SurfaceContainer)
            .border(1.dp, ForgeSubtleBevelBrush, ForgeCardSmallShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (danger) M3Error else Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) M3Error else Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = M3OnSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
