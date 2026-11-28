package com.rpgforge.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rpgforge.app.R
import com.rpgforge.app.core.detector.DetectedGame
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.model.GameEntry
import com.rpgforge.app.core.model.LibrarySortMode
import com.rpgforge.app.core.model.LibraryViewMode
import com.rpgforge.app.core.storage.PluginManager
import com.rpgforge.app.core.storage.RpgPluginItem
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.M3Error
import com.rpgforge.app.ui.theme.M3ErrorContainer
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

@Composable
fun LibraryScreen(
    games: List<GameEntry>,
    viewMode: LibraryViewMode,
    sortMode: LibrarySortMode,
    selectedFilter: EngineType?,
    searchQuery: String,
    statusBanner: String?,
    hasStoragePermission: Boolean,
    pendingScanResults: List<DetectedGame>?,
    pendingManualPick: PendingManualPick?,
    resolveDeletableFolderPath: (GameEntry) -> String,
    onRequestStoragePermission: () -> Unit,
    onViewModeChange: (LibraryViewMode) -> Unit,
    onToggleSort: () -> Unit,
    onSelectFilter: (EngineType?) -> Unit,
    onSearchChange: (String) -> Unit,
    onLaunchGame: (GameEntry) -> Unit,
    onUpdateGame: (GameEntry) -> Unit,
    onDeleteGame: (GameEntry, deleteFilesFromDisk: Boolean) -> Unit,
    onCreateShortcut: (GameEntry) -> Unit,
    onOpenGameFolder: (GameEntry) -> Unit,
    onPickCustomIcon: (onPicked: (String) -> Unit) -> Unit,
    onPickFolderScanAll: () -> Unit,
    onPickFolderDirectManual: () -> Unit,
    onPickFileDirect: () -> Unit,
    onPickZip: () -> Unit,
    onConfirmScanSelection: (List<DetectedGame>) -> Unit,
    onDismissScanSelection: () -> Unit,
    onConfirmManualPick: (title: String, rootPath: String, entryFile: String, engine: EngineType, iconPath: String?) -> Unit,
    onDismissManualPick: () -> Unit,
    onStatusMessage: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var searchExpanded by remember { mutableStateOf(false) }
    var filterExpanded by remember { mutableStateOf(false) }
    var actionMenuGame by remember { mutableStateOf<GameEntry?>(null) }
    var editGameTarget by remember { mutableStateOf<GameEntry?>(null) }
    var pluginsGameTarget by remember { mutableStateOf<GameEntry?>(null) }
    var aboutGameTarget by remember { mutableStateOf<GameEntry?>(null) }
    var deleteCandidate by remember { mutableStateOf<GameEntry?>(null) }

    val filtered = remember(games, selectedFilter, searchQuery, sortMode) {
        val base = games.filter { g ->
            (selectedFilter == null || g.engineType == selectedFilter) &&
                (searchQuery.isBlank() ||
                    g.title.contains(searchQuery, ignoreCase = true) ||
                    g.engineType.shortLabel.contains(searchQuery, ignoreCase = true))
        }
        when (sortMode) {
            LibrarySortMode.RECENT -> base.sortedByDescending { maxOf(it.lastPlayedAt, it.addedAt) }
            LibrarySortMode.NAME_ASC -> base.sortedBy { it.title.lowercase() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBackground)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Ultra-Clean Minimal M3 Top App Bar (JoiPlay-calm layout on pure AMOLED #000000)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0xFF100C1C)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_foreground),
                            contentDescription = "RPGForge Logo",
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text("RPGForge", style = MaterialTheme.typography.headlineSmall, color = M3OnSurface)
                }

                // Clean Top-Bar Action Icons (+, Search, Filter, Layout Cycle, Settings) — Zero Clutter!
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    TopActionIconBtn(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Add Game",
                        tint = M3Primary
                    ) { showAddDialog = true }

                    TopActionIconBtn(
                        icon = Icons.Rounded.Search,
                        contentDescription = "Search",
                        active = searchExpanded || searchQuery.isNotBlank()
                    ) {
                        searchExpanded = !searchExpanded
                        if (!searchExpanded && searchQuery.isNotEmpty()) onSearchChange("")
                    }

                    TopActionIconBtn(
                        icon = Icons.Rounded.FilterList,
                        contentDescription = "Filter & Sort",
                        active = filterExpanded || selectedFilter != null
                    ) { filterExpanded = !filterExpanded }

                    val nextMode = when (viewMode) {
                        LibraryViewMode.GRID_COMPACT_3 -> LibraryViewMode.GRID_2
                        LibraryViewMode.GRID_2 -> LibraryViewMode.LIST
                        LibraryViewMode.LIST -> LibraryViewMode.GRID_COMPACT_3
                    }
                    val modeIcon = when (viewMode) {
                        LibraryViewMode.GRID_COMPACT_3 -> Icons.Rounded.Apps
                        LibraryViewMode.GRID_2 -> Icons.Rounded.GridView
                        LibraryViewMode.LIST -> Icons.AutoMirrored.Rounded.FormatListBulleted
                    }
                    TopActionIconBtn(
                        icon = modeIcon,
                        contentDescription = "Switch Layout"
                    ) { onViewModeChange(nextMode) }

                    TopActionIconBtn(
                        icon = Icons.Rounded.Settings,
                        contentDescription = "Settings"
                    ) { onOpenSettings() }
                }
            }

            // Collapsible Slim Search Bar (hidden by default for calm uncluttered library)
            AnimatedVisibility(visible = searchExpanded || searchQuery.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(SurfaceContainerLow)
                        .border(1.dp, M3OutlineVariant, CircleShape)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = M3OnSurfaceVariant, modifier = Modifier.size(16.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text("Search games...", fontSize = 13.sp, color = Color(0xFF6B6A76))
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = TextStyle(color = M3OnSurface, fontSize = 13.sp),
                            cursorBrush = SolidColor(M3Primary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = M3OnSurfaceVariant,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onSearchChange("") }
                        )
                    }
                }
            }

            // Collapsible Engine Filter & Sort Bar (hidden by default)
            AnimatedVisibility(visible = filterExpanded || selectedFilter != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .height(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SurfaceContainerHigh)
                            .clickable(onClick = onToggleSort)
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, tint = M3Primary, modifier = Modifier.size(13.dp))
                        Text(if (sortMode == LibrarySortMode.RECENT) "Recent" else "A–Z", fontSize = 11.sp, color = M3OnSurface)
                    }
                    EngineFilterChip("All", selectedFilter == null) { onSelectFilter(null) }
                    EngineType.entries.forEach { eng ->
                        EngineFilterChip(eng.shortLabel, selectedFilter == eng) { onSelectFilter(eng) }
                    }
                }
            }

            // One-tap Storage Access Banner if not yet granted
            if (!hasStoragePermission) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(M3TertiaryContainer)
                        .border(1.dp, M3Tertiary.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onRequestStoragePermission)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = M3Tertiary, modifier = Modifier.size(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Allow Storage Access", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = M3OnSurface)
                        Text("Required to scan folders & launch local RPG Maker games", fontSize = 10.5.sp, color = M3Tertiary)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = M3Tertiary, modifier = Modifier.size(18.dp))
                }
            }

            statusBanner?.let { banner ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(M3PrimaryContainer)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(banner, fontSize = 11.5.sp, color = M3OnPrimaryContainer)
                }
            }

            // Library Content (ALL 3 views support Tap to Play + Long-Press Action Sheet)
            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = M3OnSurfaceVariant, modifier = Modifier.size(36.dp))
                        Text("No games in library", style = MaterialTheme.typography.titleMedium, color = M3OnSurface)
                        Text(
                            "Tap + above to scan a folder, pick a game directly, or import a .ZIP. Hold any game for options.",
                            style = MaterialTheme.typography.bodySmall,
                            color = M3OnSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                when (viewMode) {
                    LibraryViewMode.LIST -> {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filtered, key = { it.id }) { game ->
                                SlimListGameRow(
                                    game = game,
                                    onPlay = { onLaunchGame(game) },
                                    onLongPress = { actionMenuGame = game }
                                )
                            }
                        }
                    }
                    LibraryViewMode.GRID_2 -> {
                        // Clean 3-Column Medium Icon Grid (Cardless, Uncluttered)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            items(filtered, key = { it.id }) { game ->
                                MinimalGridGameItem(
                                    game = game,
                                    cornerRadiusDp = 15,
                                    titleFontSp = 11.5f,
                                    onPlay = { onLaunchGame(game) },
                                    onLongPress = { actionMenuGame = game }
                                )
                            }
                        }
                    }
                    LibraryViewMode.GRID_COMPACT_3 -> {
                        // Clean 4-Column Compact JoiPlay-Style Icon Grid (Cardless, Calm, Spacious)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(filtered, key = { it.id }) { game ->
                                MinimalGridGameItem(
                                    game = game,
                                    cornerRadiusDp = 13,
                                    titleFontSp = 10.5f,
                                    onPlay = { onLaunchGame(game) },
                                    onLongPress = { actionMenuGame = game }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 1. Add Game Choice Dialog
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = SurfaceContainerLow,
            title = { Text("Add RPG Maker Games", color = M3OnSurface, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!hasStoragePermission) {
                        AddOptionRow(
                            icon = Icons.Rounded.LockOpen,
                            title = "Grant All-Files Access First",
                            subtitle = "Needed before picking local folders on Android 11+",
                            accent = M3Tertiary
                        ) {
                            showAddDialog = false
                            onRequestStoragePermission()
                        }
                    }
                    AddOptionRow(
                        icon = Icons.Rounded.FolderOpen,
                        title = "Choose Folder & Scan All",
                        subtitle = "Browse storage & find every game in all subfolders",
                        accent = M3Primary
                    ) {
                        showAddDialog = false
                        onPickFolderScanAll()
                    }
                    AddOptionRow(
                        icon = Icons.AutoMirrored.Rounded.InsertDriveFile,
                        title = "Select Game File Directly",
                        subtitle = "Pick index.html, Game.exe, Game.ini, or RPG_RT.ldb",
                        accent = M3Tertiary
                    ) {
                        showAddDialog = false
                        onPickFileDirect()
                    }
                    AddOptionRow(
                        icon = Icons.Rounded.CreateNewFolder,
                        title = "Select Game Folder Directly",
                        subtitle = "Pick one folder manually & set name/icon/engine",
                        accent = M3Primary
                    ) {
                        showAddDialog = false
                        onPickFolderDirectManual()
                    }
                    AddOptionRow(
                        icon = Icons.Rounded.FolderZip,
                        title = "Import .ZIP Archive",
                        subtitle = "Extract archive & auto-add all games inside",
                        accent = M3OnSurfaceVariant
                    ) {
                        showAddDialog = false
                        onPickZip()
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                OutlinedButton(onClick = { showAddDialog = false }) { Text("Close") }
            }
        )
    }

    // 2. Multi-Select Scan Results Dialog
    if (pendingScanResults != null) {
        val checkedMap = remember(pendingScanResults) {
            mutableStateMapOf<String, Boolean>().apply {
                pendingScanResults.forEach { put(it.rootDir.absolutePath, true) }
            }
        }
        val selectedList = pendingScanResults.filter { checkedMap[it.rootDir.absolutePath] == true }

        AlertDialog(
            onDismissRequest = onDismissScanSelection,
            containerColor = SurfaceContainerLow,
            title = {
                Column {
                    Text("Found ${pendingScanResults.size} Game${if (pendingScanResults.size == 1) "" else "s"}", color = M3OnSurface, style = MaterialTheme.typography.titleMedium)
                    Text("Select which games to add to your library", style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    pendingScanResults.forEach { g ->
                        val key = g.rootDir.absolutePath
                        val isChecked = checkedMap[key] == true
                        val (bg, fg) = g.engineType.badgeColors()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceContainer)
                                .border(1.dp, if (isChecked) M3Primary.copy(alpha = 0.35f) else M3OutlineVariant, RoundedCornerShape(12.dp))
                                .clickable { checkedMap[key] = !isChecked }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checkedMap[key] = it },
                                colors = CheckboxDefaults.colors(checkedColor = M3Primary, checkmarkColor = M3OnPrimary)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(g.title, style = MaterialTheme.typography.titleSmall, color = M3OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    Box(modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(bg).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                        Text(g.engineType.shortLabel, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = fg)
                                    }
                                }
                                Text(g.rootDir.name, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedList.isNotEmpty(),
                    onClick = { onConfirmScanSelection(selectedList) },
                    colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary)
                ) {
                    Text("Add (${selectedList.size})")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismissScanSelection) { Text("Cancel") }
            }
        )
    }

    // 3. Direct Add Game Dialog — Icon ABOVE Name, auto-detected or user-defined (or left blank/no icon)
    if (pendingManualPick != null) {
        var titleInput by remember(pendingManualPick) { mutableStateOf(pendingManualPick.suggestedTitle) }
        var chosenEngine by remember(pendingManualPick) { mutableStateOf(pendingManualPick.suggestedEngine) }
        var chosenIconPath by remember(pendingManualPick) { mutableStateOf(pendingManualPick.detectedIconPath) }

        AlertDialog(
            onDismissRequest = onDismissManualPick,
            containerColor = SurfaceContainerLow,
            title = { Text("Add Game", color = M3OnSurface, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Icon Slot ABOVE the Game Name (auto-detected if present, or optional user picker)
                    IconPickerHeader(
                        iconPath = chosenIconPath,
                        onPickIcon = { onPickCustomIcon { newPath -> chosenIconPath = newPath } },
                        onClearIcon = { chosenIconPath = null }
                    )

                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = {
                            Text(
                                if (pendingManualPick.titleAutoDetected) "Game Name (auto-detected)"
                                else "Game Name (not found — enter name)"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        pendingManualPick.rootPath,
                        style = MaterialTheme.typography.bodySmall,
                        color = M3OnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        "Select RPG Maker Engine",
                        style = MaterialTheme.typography.labelMedium,
                        color = M3OnSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EngineType.entries.forEach { eng ->
                            EngineFilterChip(eng.shortLabel, chosenEngine == eng) { chosenEngine = eng }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = titleInput.trim().isNotEmpty(),
                    onClick = {
                        onConfirmManualPick(
                            titleInput.trim(),
                            pendingManualPick.rootPath,
                            pendingManualPick.entryFile,
                            chosenEngine,
                            chosenIconPath
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary)
                ) { Text("Add Game") }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismissManualPick) { Text("Cancel") }
            }
        )
    }

    // 4. JoiPlay-Style Long-Press Game Action Sheet
    actionMenuGame?.let { target ->
        AlertDialog(
            onDismissRequest = { actionMenuGame = null },
            containerColor = Color(0xFF0A0A0F),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GameCoverThumb(game = target, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
                    Column(Modifier.weight(1f)) {
                        Text(target.title, style = MaterialTheme.typography.titleMedium, color = M3OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${target.engineType.displayName} · ${File(target.rootPath).name}", style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LongPressMenuItem(Icons.Rounded.PlayArrow, "Play", "Launch game now", M3Primary) {
                        actionMenuGame = null
                        onLaunchGame(target)
                    }
                    LongPressMenuItem(Icons.Rounded.Edit, "Edit", "Change game name, icon, or engine") {
                        actionMenuGame = null
                        editGameTarget = target
                    }
                    if (target.engineType.isWebEngine) {
                        LongPressMenuItem(Icons.Rounded.Extension, "Edit Plugins", "Enable or disable js/plugins.js plugins", M3Tertiary) {
                            actionMenuGame = null
                            pluginsGameTarget = target
                        }
                    }
                    LongPressMenuItem(Icons.Rounded.AddToHomeScreen, "Create Shortcut", "Add game with its icon to your Home Screen", M3Primary) {
                        actionMenuGame = null
                        onCreateShortcut(target)
                    }
                    LongPressMenuItem(Icons.Rounded.FolderOpen, "Open Folder", "Open game directory in file manager") {
                        actionMenuGame = null
                        onOpenGameFolder(target)
                    }
                    LongPressMenuItem(Icons.Rounded.Info, "About", "Show game path, size, and runtime details") {
                        actionMenuGame = null
                        aboutGameTarget = target
                    }
                    HorizontalDivider(color = M3OutlineVariant, modifier = Modifier.padding(vertical = 4.dp))
                    LongPressMenuItem(Icons.Rounded.DeleteOutline, "Delete", "Remove from library & optionally delete folder", M3Error) {
                        actionMenuGame = null
                        deleteCandidate = target
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { actionMenuGame = null }) {
                    Text("Cancel", color = M3OnSurfaceVariant)
                }
            }
        )
    }

    // 5. Edit Game Dialog (Icon ABOVE Name + Title + Engine)
    editGameTarget?.let { target ->
        var editTitle by remember(target) { mutableStateOf(target.title) }
        var editEngine by remember(target) { mutableStateOf(target.engineType) }
        var editIconPath by remember(target) { mutableStateOf(target.coverImagePath) }

        AlertDialog(
            onDismissRequest = { editGameTarget = null },
            containerColor = SurfaceContainerLow,
            title = { Text("Edit Game", color = M3OnSurface, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    IconPickerHeader(
                        iconPath = editIconPath,
                        onPickIcon = { onPickCustomIcon { newPath -> editIconPath = newPath } },
                        onClearIcon = { editIconPath = null }
                    )
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Game Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Engine", style = MaterialTheme.typography.labelMedium, color = M3OnSurfaceVariant, modifier = Modifier.fillMaxWidth())
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EngineType.entries.forEach { eng ->
                            EngineFilterChip(eng.shortLabel, editEngine == eng) { editEngine = eng }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = editTitle.trim().isNotEmpty(),
                    onClick = {
                        onUpdateGame(
                            target.copy(
                                title = editTitle.trim(),
                                engineType = editEngine,
                                coverImagePath = editIconPath
                            )
                        )
                        editGameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary)
                ) { Text("Save") }
            },
            dismissButton = {
                OutlinedButton(onClick = { editGameTarget = null }) { Text("Cancel") }
            }
        )
    }

    // 6. Edit Plugins Dialog (for MV & MZ `js/plugins.js`)
    pluginsGameTarget?.let { target ->
        val pluginsList = remember(target) { mutableStateListOf<RpgPluginItem>() }
        var loadError by remember(target) { mutableStateOf<String?>(null) }

        LaunchedEffect(target) {
            val res = withContext(Dispatchers.IO) { PluginManager.loadPlugins(target.rootPath) }
            res.fold(
                onSuccess = {
                    pluginsList.clear()
                    pluginsList.addAll(it)
                },
                onFailure = { loadError = it.message }
            )
        }

        AlertDialog(
            onDismissRequest = { pluginsGameTarget = null },
            containerColor = SurfaceContainerLow,
            title = {
                Column {
                    Text("Edit Plugins", color = M3OnSurface, style = MaterialTheme.typography.titleMedium)
                    Text("${target.title} (${pluginsList.size} plugins)", style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
                }
            },
            text = {
                if (loadError != null) {
                    Text(loadError ?: "", style = MaterialTheme.typography.bodySmall, color = M3Error)
                } else if (pluginsList.isEmpty()) {
                    Text("No plugins configured in js/plugins.js", style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pluginsList.forEachIndexed { idx, plugin ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SurfaceContainer)
                                    .border(1.dp, M3OutlineVariant, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(plugin.name, style = MaterialTheme.typography.titleSmall, color = M3OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (plugin.description.isNotBlank()) {
                                        Text(plugin.description, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Switch(
                                    checked = plugin.status,
                                    onCheckedChange = { checked ->
                                        pluginsList[idx] = plugin.copy(status = checked)
                                    },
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
                        colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary)
                    ) { Text("Save") }
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pluginsGameTarget = null }) { Text("Close") }
            }
        )
    }

    // 7. About Game Dialog
    aboutGameTarget?.let { target ->
        var diskSizeText by remember(target) { mutableStateOf("Calculating...") }
        LaunchedEffect(target) {
            diskSizeText = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(resolveDeletableFolderPath(target))
                    var bytes = 0L
                    var files = 0
                    dir.walkTopDown().forEach { f ->
                        if (f.isFile) {
                            bytes += f.length()
                            files++
                        }
                    }
                    val mb = bytes / (1024.0 * 1024.0)
                    "${"%.1f".format(mb)} MB ($files files)"
                }.getOrDefault("Unavailable")
            }
        }

        AlertDialog(
            onDismissRequest = { aboutGameTarget = null },
            containerColor = SurfaceContainerLow,
            title = { Text(target.title, color = M3OnSurface, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AboutRow("Engine", "${target.engineType.displayName} (${target.engineType.coreName})")
                    AboutRow("Playtime", formatPlaytime(target.playtimeSeconds))
                    AboutRow("Disk Size", diskSizeText)
                    AboutRow("Icon", target.coverImagePath?.let { File(it).name } ?: "None (no icon)")
                    AboutRow("Folder", resolveDeletableFolderPath(target))
                }
            },
            confirmButton = {
                TextButton(onClick = { aboutGameTarget = null }) { Text("Done", color = M3Primary) }
            }
        )
    }

    // 8. Delete Confirmation Dialog WITH Optional "Delete Folder & Files from Storage" Checkbox!
    deleteCandidate?.let { victim ->
        var deleteFolderToo by remember(victim) { mutableStateOf(false) }
        val targetFolderPath = remember(victim) { resolveDeletableFolderPath(victim) }

        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = SurfaceContainerLow,
            title = { Text("Delete \"${victim.title}\"?", color = M3OnSurface, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Remove this game from RPGForge library.",
                        color = M3OnSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (deleteFolderToo) M3ErrorContainer.copy(alpha = 0.55f) else SurfaceContainer)
                            .border(
                                1.dp,
                                if (deleteFolderToo) M3Error.copy(alpha = 0.6f) else M3OutlineVariant,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { deleteFolderToo = !deleteFolderToo }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = deleteFolderToo,
                            onCheckedChange = { deleteFolderToo = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = M3Error,
                                checkmarkColor = Color(0xFF280A0A)
                            )
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Also delete game folder & all files",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (deleteFolderToo) M3Error else M3OnSurface
                            )
                            Text(
                                targetFolderPath,
                                style = MaterialTheme.typography.bodySmall,
                                color = M3OnSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteGame(victim, deleteFolderToo)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (deleteFolderToo) M3ErrorContainer else M3Primary,
                        contentColor = if (deleteFolderToo) M3Error else M3OnPrimary
                    )
                ) {
                    Text(if (deleteFolderToo) "Delete Folder & Game" else "Remove")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun IconPickerHeader(
    iconPath: String?,
    onPickIcon: () -> Unit,
    onClearIcon: () -> Unit
) {
    val iconFile = iconPath?.let { File(it) }?.takeIf { it.exists() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceContainer)
                .border(1.2.dp, if (iconFile != null) M3Primary.copy(alpha = 0.45f) else M3OutlineVariant, RoundedCornerShape(18.dp))
                .clickable(onClick = onPickIcon),
            contentAlignment = Alignment.Center
        ) {
            if (iconFile != null) {
                AsyncImage(
                    model = iconFile,
                    contentDescription = "Game Icon",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, tint = M3OnSurfaceVariant, modifier = Modifier.size(24.dp))
                    Text("No Icon", fontSize = 9.5.sp, color = M3OnSurfaceVariant)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (iconFile != null) "Change Icon" else "+ Pick Icon (Optional)",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = M3Primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onPickIcon)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
            if (iconFile != null) {
                Text(
                    text = "Remove Icon",
                    fontSize = 11.5.sp,
                    color = M3Error,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClearIcon)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun LongPressMenuItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color = M3OnSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = tint)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
        }
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Column {
        Text(label, fontSize = 10.5.sp, color = M3Primary, fontWeight = FontWeight.Medium)
        Text(value, style = MaterialTheme.typography.bodySmall, color = M3OnSurface)
    }
}

@Composable
private fun AddOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .border(1.dp, M3OutlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = M3OnSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun TopActionIconBtn(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = M3OnSurfaceVariant,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active) M3PrimaryContainer else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) M3OnPrimaryContainer else tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun EngineFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) M3PrimaryContainer else Color.Transparent)
            .border(1.dp, if (selected) M3Primary.copy(alpha = 0.35f) else M3OutlineVariant, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = M3OnPrimaryContainer, modifier = Modifier.size(12.dp))
        }
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = if (selected) M3OnPrimaryContainer else M3OnSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SlimListGameRow(game: GameEntry, onPlay: () -> Unit, onLongPress: () -> Unit) {
    val (badgeBg, badgeFg) = game.engineType.badgeColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceContainerLow)
            .combinedClickable(onClick = onPlay, onLongClick = onLongPress)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        GameCoverThumb(game = game, cornerRadiusDp = 10, modifier = Modifier.size(44.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(game.title, style = MaterialTheme.typography.titleMedium, color = M3OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(badgeBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(game.engineType.shortLabel, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = badgeFg)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text("${formatPlaytime(game.playtimeSeconds)} · ${game.engineType.coreName}", style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(M3PrimaryContainer)
                .clickable(onClick = onPlay),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = M3Primary, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * Minimal, compact, cardless JoiPlay-style M3 Grid item directly on pure AMOLED #000000:
 * Crisp rounded-square icon + clean centered 2-line title underneath, ZERO cluttered badges or boxes.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MinimalGridGameItem(
    game: GameEntry,
    cornerRadiusDp: Int,
    titleFontSp: Float,
    onPlay: () -> Unit,
    onLongPress: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadiusDp.dp))
            .combinedClickable(onClick = onPlay, onLongClick = onLongPress)
            .padding(bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GameCoverThumb(
            game = game,
            cornerRadiusDp = cornerRadiusDp,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = game.title,
            fontSize = titleFontSp.sp,
            lineHeight = (titleFontSp + 3f).sp,
            fontWeight = FontWeight.Normal,
            color = M3OnSurface.copy(alpha = 0.92f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 1.dp)
        )
    }
}

/**
 * Renders the game's real icon when available; otherwise renders a clean quiet
 * pure-AMOLED empty tile with NO artificial icon.
 */
@Composable
private fun GameCoverThumb(game: GameEntry, cornerRadiusDp: Int = 12, modifier: Modifier) {
    val shape = RoundedCornerShape(cornerRadiusDp.dp)
    val coverFile = game.coverImagePath?.let { File(it) }?.takeIf { it.exists() }
    if (coverFile != null) {
        AsyncImage(
            model = coverFile,
            contentDescription = game.title,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape)
        )
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(Color(0xFF0D0D13))
                .border(0.75.dp, Color(0xFF1D1D27), shape)
        )
    }
}

private fun formatPlaytime(seconds: Long): String {
    if (seconds < 60) return "New"
    val hours = seconds / 3600f
    return if (hours >= 1f) "${"%.1f".format(hours)}h" else "${seconds / 60}m"
}
