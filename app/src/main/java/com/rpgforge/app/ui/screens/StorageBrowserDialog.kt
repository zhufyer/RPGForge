package com.rpgforge.app.ui.screens

import android.content.Context
import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeButtonShape
import com.rpgforge.app.ui.theme.ForgeCardSmallShape
import com.rpgforge.app.ui.theme.ForgeChipShape
import com.rpgforge.app.ui.theme.ForgeDialogShape
import com.rpgforge.app.ui.theme.ForgeMicroCutShape
import com.rpgforge.app.ui.theme.ForgeSubtleBevelBrush
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rpgforge.app.core.detector.DetectedGame
import com.rpgforge.app.core.detector.FastGameHint
import com.rpgforge.app.core.detector.GameDetector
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class StorageBrowseMode {
    SCAN_FOLDER,
    PICK_SINGLE_FOLDER,
    PICK_GAME_FILE
}

private data class BrowserRowItem(
    val file: File,
    val isDirectory: Boolean,
    val isGameEntryFile: Boolean = false
)

private data class FolderBadgeState(
    val directHint: FastGameHint? = null,
    val hasNestedGames: Boolean = false
)

/**
 * Ultra-Fast 2-Phase Material 3 Pure-AMOLED Storage Browser.
 * - Phase 1 (< 15ms): Lists the directory ONCE and displays every folder immediately (ZERO freeze!).
 * - Phase 2 (Background, cancellable): Streams Gamepad-Folder badges (RPG Maker & Ren'Py 7/8) onto
 *   visible rows using zero-I/O `fastFingerprint()` + cached `hasNestedGameFast()`.
 * - Remembers the last opened folder & provides an instant search filter bar.
 */
@Composable
fun StorageBrowserDialog(
    mode: StorageBrowseMode,
    onSelectFolder: (File) -> Unit,
    onSelectDirectGame: (DetectedGame) -> Unit,
    onSelectFile: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("rpgforge_browser", Context.MODE_PRIVATE) }

    val rootStorage = remember {
        Environment.getExternalStorageDirectory()?.takeIf { it.exists() } ?: File("/storage/emulated/0")
    }
    val initialDir = remember(rootStorage) {
        val saved = prefs.getString("last_dir", null)?.let { File(it) }
        if (saved != null && saved.exists() && saved.isDirectory) saved else rootStorage
    }

    var currentDir by remember { mutableStateOf(initialDir) }
    var rawEntries by remember { mutableStateOf<List<BrowserRowItem>>(emptyList()) }
    var filterQuery by remember { mutableStateOf("") }
    var listingLoaded by remember { mutableStateOf(false) }
    var scanningBadges by remember { mutableStateOf(false) }
    var currentHint by remember { mutableStateOf<FastGameHint?>(null) }

    // Progressive per-folder badge map updated asynchronously without blocking navigation
    val badges = remember { mutableStateMapOf<String, FolderBadgeState>() }

    // Remember last opened directory for instant future access
    LaunchedEffect(currentDir) {
        prefs.edit().putString("last_dir", currentDir.absolutePath).apply()
        filterQuery = ""
    }

    // 2-Phase Ultra-Fast Loader
    LaunchedEffect(currentDir, mode) {
        listingLoaded = false
        scanningBadges = false
        currentHint = null
        badges.clear()

        // PHASE 1 (< 15ms): Single listFiles() call — render list IMMEDIATELY!
        val phase1 = withContext(Dispatchers.IO) {
            val rawChildren = currentDir.listFiles().orEmpty()
                .filter { !it.name.startsWith(".") }
            val dirs = rawChildren.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
            val files = if (mode == StorageBrowseMode.PICK_GAME_FILE) {
                rawChildren.filter { it.isFile }.sortedBy { it.name.lowercase() }
            } else emptyList()

            val exactEntryNames = setOf(
                "index.html", "index.htm", "game.html", "main.html", "package.nw",
                "game.exe", "game.ini",
                "rpg_rt.ldb", "rpg_rt.lmt", "rpg_rt.exe",
                "game.rgss3a", "game.rgss2a", "game.rgssad", "options.rpy",
                "project.godot"
            )

            val mappedDirs = dirs.map { BrowserRowItem(file = it, isDirectory = true) }
            val mappedFiles = files.map { f ->
                val lower = f.name.lowercase()
                val isEntry = lower in exactEntryNames ||
                    lower.endsWith(".pck") ||
                    lower.endsWith(".exe") ||
                    lower.endsWith(".rgss3a") ||
                    lower.endsWith(".rgss2a") ||
                    lower.endsWith(".rgssad") ||
                    lower.endsWith(".rpa") ||
                    lower.endsWith(".py") ||
                    lower.endsWith(".rpyc")
                BrowserRowItem(file = f, isDirectory = false, isGameEntryFile = isEntry)
            }
            mappedDirs + mappedFiles
        }

        rawEntries = phase1
        listingLoaded = true

        // PHASE 2 (Non-blocking background): Fast fingerprint current dir + stream child folder badges!
        scanningBadges = true
        withContext(Dispatchers.IO) {
            val hereHint = GameDetector.fastFingerprint(currentDir)
            if (isActive) {
                withContext(Dispatchers.Main) { currentHint = hereHint }
            }

            val dirItems = phase1.filter { it.isDirectory }
            val batch = ArrayList<Pair<String, FolderBadgeState>>(8)

            // Pass 2a: Direct game check first (1 listFiles per child -> super fast!)
            for (item in dirItems) {
                if (!isActive) return@withContext
                val direct = GameDetector.fastFingerprint(item.file)
                if (direct != null) {
                    batch.add(item.file.absolutePath to FolderBadgeState(directHint = direct))
                    if (batch.size >= 6) {
                        val snapshot = batch.toList()
                        batch.clear()
                        withContext(Dispatchers.Main) {
                            snapshot.forEach { (k, v) -> badges[k] = v }
                        }
                    }
                }
            }
            if (batch.isNotEmpty() && isActive) {
                val snapshot = batch.toList()
                batch.clear()
                withContext(Dispatchers.Main) {
                    snapshot.forEach { (k, v) -> badges[k] = v }
                }
            }

            // Pass 2b: Fast early-exit nested check for parent folders (Download, Games, etc.)
            for (item in dirItems) {
                if (!isActive) return@withContext
                val path = item.file.absolutePath
                if (badges.containsKey(path)) continue
                val hasNested = GameDetector.hasNestedGameFast(item.file, maxDepth = 2)
                if (hasNested && isActive) {
                    withContext(Dispatchers.Main) {
                        badges[path] = FolderBadgeState(hasNestedGames = true)
                    }
                }
            }
        }
        scanningBadges = false
    }

    val visibleEntries = remember(rawEntries, filterQuery) {
        if (filterQuery.isBlank()) rawEntries
        else rawEntries.filter { it.file.name.contains(filterQuery.trim(), ignoreCase = true) }
    }

    val titleText = if (currentDir.absolutePath == rootStorage.absolutePath) "Internal Storage" else currentDir.name

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .fillMaxHeight(0.86f)
                .clip(ForgeDialogShape)
                .background(Color(0xFF0A0A0F))
                .border(1.dp, ForgeBevelBorderBrush, ForgeDialogShape)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF060609))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val canGoUp = currentDir.absolutePath != rootStorage.absolutePath && currentDir.parentFile != null
                if (canGoUp) {
                    IconButton(
                        onClick = { currentDir.parentFile?.let { currentDir = it } },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up", tint = M3OnSurface)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(titleText, style = MaterialTheme.typography.titleLarge, color = M3OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        currentDir.absolutePath.removePrefix(rootStorage.absolutePath).ifBlank { "/Internal Storage" },
                        fontSize = 11.sp,
                        color = M3OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Instant Filter Input + Quick Jump Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .height(36.dp)
                    .clip(ForgeChipShape)
                    .background(SurfaceContainerLow)
                    .border(1.dp, M3OutlineVariant, ForgeChipShape)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = M3OnSurfaceVariant, modifier = Modifier.size(16.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (filterQuery.isEmpty()) {
                        Text("Quick filter folders...", fontSize = 12.5.sp, color = Color(0xFF6B6A76))
                    }
                    BasicTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = M3OnSurface, fontSize = 12.5.sp),
                        cursorBrush = SolidColor(M3Primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (filterQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear",
                        tint = M3OnSurfaceVariant,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { filterQuery = "" }
                    )
                }
            }

            val quickDirs = remember(rootStorage) {
                listOf(
                    "Internal" to rootStorage,
                    "Download" to File(rootStorage, "Download"),
                    "Games" to File(rootStorage, "Games"),
                    "Documents" to File(rootStorage, "Documents")
                ).filter { it.second.exists() && it.second.isDirectory }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickDirs.forEach { (label, dir) ->
                    val active = currentDir.absolutePath == dir.absolutePath
                    Box(
                        modifier = Modifier
                            .clip(ForgeChipShape)
                            .background(if (active) M3PrimaryContainer else SurfaceContainer)
                            .border(1.dp, if (active) M3Primary.copy(alpha = 0.45f) else M3OutlineVariant, ForgeChipShape)
                            .clickable { currentDir = dir }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = if (active) M3OnPrimaryContainer else M3OnSurfaceVariant)
                    }
                }
            }

            // Subtle non-blocking 2dp progress hairline while badges stream in background
            if (scanningBadges) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = M3Primary,
                    trackColor = Color.Transparent
                )
            } else {
                HorizontalDivider(color = M3OutlineVariant, thickness = 1.dp)
            }

            // Highlight banner if current folder IS itself an RPG Maker or Ren'Py game!
            currentHint?.let { hint ->
                val (bg, fg) = hint.engineType.badgeColors()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(ForgeCardSmallShape)
                        .background(M3PrimaryContainer.copy(alpha = 0.65f))
                        .border(1.dp, M3Primary.copy(alpha = 0.5f), ForgeCardSmallShape)
                        .clickable {
                            scope.launch {
                                val hydrated = withContext(Dispatchers.IO) {
                                    GameDetector.hydrateDetectedGame(currentDir)
                                }
                                if (hydrated != null) onSelectDirectGame(hydrated)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = M3Primary, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${hint.engineType.displayName} Detected Here!", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = M3OnSurface)
                        Text("Tap to add ${currentDir.name}", fontSize = 11.sp, color = M3Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(modifier = Modifier.clip(ForgeMicroCutShape).background(bg).padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(hint.engineType.shortLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = fg)
                    }
                }
            }

            // Instant Directory / File List (ZERO blocking spinner!)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (listingLoaded && visibleEntries.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (filterQuery.isNotBlank()) "No matching folders for \"$filterQuery\"" else "Empty folder",
                            style = MaterialTheme.typography.bodySmall,
                            color = M3OnSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(visibleEntries, key = { it.file.absolutePath }) { item ->
                            val badge = badges[item.file.absolutePath]
                            StorageBrowserRow(
                                item = item,
                                badge = badge,
                                onRowClick = {
                                    if (item.isDirectory) {
                                        currentDir = item.file
                                    } else {
                                        onSelectFile(item.file)
                                    }
                                },
                                onQuickAddGame = { dir ->
                                    scope.launch {
                                        val hydrated = withContext(Dispatchers.IO) {
                                            GameDetector.hydrateDetectedGame(dir)
                                        }
                                        if (hydrated != null) onSelectDirectGame(hydrated)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = M3OutlineVariant, thickness = 1.dp)

            // Bottom Action Bar (CANCEL / CHOOSE)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF060609))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text("CANCEL", color = M3OnSurfaceVariant, fontWeight = FontWeight.Medium)
                }
                if (mode != StorageBrowseMode.PICK_GAME_FILE) {
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onSelectFolder(currentDir) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = M3Primary,
                            contentColor = M3OnPrimary
                        )
                    ) {
                        Text(
                            if (mode == StorageBrowseMode.SCAN_FOLDER) "CHOOSE & SCAN" else "CHOOSE",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageBrowserRow(
    item: BrowserRowItem,
    badge: FolderBadgeState?,
    onRowClick: () -> Unit,
    onQuickAddGame: (File) -> Unit
) {
    val directHint = badge?.directHint
    val isDirectGame = directHint != null
    val hasNestedGames = badge?.hasNestedGames == true

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .clip(ForgeCardSmallShape)
            .background(
                when {
                    isDirectGame -> M3PrimaryContainer.copy(alpha = 0.28f)
                    hasNestedGames -> M3TertiaryContainer.copy(alpha = 0.28f)
                    item.isGameEntryFile -> M3PrimaryContainer.copy(alpha = 0.25f)
                    else -> Color.Transparent
                }
            )
            .border(
                width = if (isDirectGame || hasNestedGames || item.isGameEntryFile) 1.dp else 0.dp,
                color = when {
                    isDirectGame -> M3Primary.copy(alpha = 0.45f)
                    hasNestedGames -> M3Tertiary.copy(alpha = 0.35f)
                    item.isGameEntryFile -> M3Primary.copy(alpha = 0.4f)
                    else -> Color.Transparent
                },
                shape = ForgeCardSmallShape
            )
            .clickable(onClick = onRowClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(ForgeButtonShape)
                .background(
                    when {
                        isDirectGame -> M3PrimaryContainer
                        hasNestedGames -> M3TertiaryContainer
                        item.isGameEntryFile -> M3PrimaryContainer
                        else -> SurfaceContainerHigh
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                isDirectGame -> {
                    Icon(Icons.Rounded.SportsEsports, contentDescription = "Game Folder", tint = M3Primary, modifier = Modifier.size(20.dp))
                }
                hasNestedGames -> {
                    Icon(Icons.Rounded.SportsEsports, contentDescription = "Contains Games", tint = M3Tertiary, modifier = Modifier.size(20.dp))
                }
                item.isDirectory -> {
                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color(0xFFB5B4C2), modifier = Modifier.size(20.dp))
                }
                else -> {
                    Icon(
                        Icons.AutoMirrored.Rounded.InsertDriveFile,
                        contentDescription = null,
                        tint = if (item.isGameEntryFile) M3Primary else M3OnSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = item.file.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = when {
                        isDirectGame -> M3OnPrimaryContainer
                        item.isGameEntryFile -> M3Primary
                        else -> M3OnSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (directHint != null) {
                    val (bg, fg) = directHint.engineType.badgeColors()
                    Box(
                        modifier = Modifier
                            .clip(ForgeMicroCutShape)
                            .background(bg)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(directHint.engineType.shortLabel, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = fg)
                    }
                } else if (hasNestedGames) {
                    Box(
                        modifier = Modifier
                            .clip(ForgeMicroCutShape)
                            .background(M3TertiaryContainer)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text("GAMES", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = M3Tertiary)
                    }
                }
            }
            if (directHint != null) {
                Text(
                    text = directHint.engineType.displayName,
                    fontSize = 11.sp,
                    color = M3Primary.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (hasNestedGames) {
                Text(
                    text = "Contains RPG Maker / Ren'Py / Godot games",
                    fontSize = 11.sp,
                    color = M3Tertiary.copy(alpha = 0.85f)
                )
            } else if (item.isGameEntryFile) {
                Text("Game Entry File · Tap to select", fontSize = 11.sp, color = M3Primary)
            }
        }

        if (isDirectGame) {
            Box(
                modifier = Modifier
                    .clip(ForgeChipShape)
                    .background(M3Primary)
                    .clickable { onQuickAddGame(item.file) }
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text("Add", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = M3OnPrimary)
            }
        }
    }
}
