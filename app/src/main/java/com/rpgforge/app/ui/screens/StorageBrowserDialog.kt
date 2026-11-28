package com.rpgforge.app.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rpgforge.app.core.detector.DetectedGame
import com.rpgforge.app.core.detector.GameDetector
import com.rpgforge.app.core.model.EngineType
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

enum class StorageBrowseMode {
    SCAN_FOLDER,
    PICK_SINGLE_FOLDER,
    PICK_GAME_FILE
}

private data class BrowserRowItem(
    val file: File,
    val isDirectory: Boolean,
    val directGame: DetectedGame? = null,
    val nestedGameCount: Int = 0,
    val isRpgEntryFile: Boolean = false
)

/**
 * Smart Material 3 Pure AMOLED In-App Storage Browser.
 * Automatically inspects directories and renders a special Gamepad-Folder design
 * on any folder that IS an RPG Maker game OR CONTAINS RPG Maker games (just like JoiPlay).
 */
@Composable
fun StorageBrowserDialog(
    mode: StorageBrowseMode,
    onSelectFolder: (File) -> Unit,
    onSelectDirectGame: (DetectedGame) -> Unit,
    onSelectFile: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val rootStorage = remember {
        Environment.getExternalStorageDirectory()?.takeIf { it.exists() } ?: File("/storage/emulated/0")
    }
    var currentDir by remember { mutableStateOf(rootStorage) }
    var entries by remember { mutableStateOf<List<BrowserRowItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var currentIsGame by remember { mutableStateOf<DetectedGame?>(null) }

    LaunchedEffect(currentDir, mode) {
        loading = true
        val (dirGame, list) = withContext(Dispatchers.IO) {
            val hereGame = GameDetector.detectInDirectory(currentDir, maxDepth = 0)
            val rawChildren = currentDir.listFiles().orEmpty()
                .filter { !it.name.startsWith(".") }
            val dirs = rawChildren.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
            val files = if (mode == StorageBrowseMode.PICK_GAME_FILE) {
                rawChildren.filter { it.isFile }.sortedBy { it.name.lowercase() }
            } else emptyList()

            val rpgEntryNames = setOf(
                "index.html", "index.htm", "game.exe", "game.ini",
                "rpg_rt.ldb", "rpg_rt.lmt", "rpg_rt.exe",
                "game.rgss3a", "game.rgss2a", "game.rgssad"
            )

            val mappedDirs = dirs.map { sub ->
                val direct = GameDetector.detectInDirectory(sub, maxDepth = 0)
                val nested = if (direct == null) {
                    // Fast shallow check (depth 2) so parent folders like Download / Games get the Gamepad-Folder icon!
                    GameDetector.detectAllInDirectory(sub, maxDepth = 2).size
                } else 0
                BrowserRowItem(
                    file = sub,
                    isDirectory = true,
                    directGame = direct,
                    nestedGameCount = nested
                )
            }

            val mappedFiles = files.map { f ->
                BrowserRowItem(
                    file = f,
                    isDirectory = false,
                    isRpgEntryFile = f.name.lowercase() in rpgEntryNames
                )
            }

            // Show detected RPG folders first or keep clean alphabetical with highlighted icons
            hereGame to (mappedDirs + mappedFiles)
        }
        currentIsGame = dirGame
        entries = list
        loading = false
    }

    val titleText = when {
        currentDir.absolutePath == rootStorage.absolutePath -> "Internal Storage"
        else -> currentDir.name
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.84f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF0A0A0F))
                .border(1.dp, M3OutlineVariant, RoundedCornerShape(22.dp))
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF060609))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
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

            // Quick Jump Chips (Internal, Download, Games, Documents)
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
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickDirs.forEach { (label, dir) ->
                    val active = currentDir.absolutePath == dir.absolutePath
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) M3PrimaryContainer else SurfaceContainer)
                            .border(1.dp, if (active) M3Primary.copy(alpha = 0.45f) else M3OutlineVariant, CircleShape)
                            .clickable { currentDir = dir }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = if (active) M3OnPrimaryContainer else M3OnSurfaceVariant)
                    }
                }
            }

            // Highlight banner if the currently opened folder IS itself an RPG Maker game!
            currentIsGame?.let { detected ->
                val (bg, fg) = detected.engineType.badgeColors()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(M3PrimaryContainer.copy(alpha = 0.65f))
                        .border(1.dp, M3Primary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .clickable { onSelectDirectGame(detected) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = M3Primary, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text("RPG Maker Game Detected Here!", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = M3OnSurface)
                        Text(detected.title, fontSize = 11.sp, color = M3Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(detected.engineType.shortLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = fg)
                    }
                }
            }

            HorizontalDivider(color = M3OutlineVariant, thickness = 1.dp)

            // Directory / File List
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (loading) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = M3Primary, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Detecting RPG Maker folders...", fontSize = 12.sp, color = M3OnSurfaceVariant)
                    }
                } else if (entries.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Empty folder", style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(entries, key = { it.file.absolutePath }) { item ->
                            StorageBrowserRow(
                                item = item,
                                onRowClick = {
                                    if (item.isDirectory) {
                                        currentDir = item.file
                                    } else {
                                        onSelectFile(item.file)
                                    }
                                },
                                onQuickAddGame = { detected -> onSelectDirectGame(detected) }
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
    onRowClick: () -> Unit,
    onQuickAddGame: (DetectedGame) -> Unit
) {
    val isDirectRpg = item.directGame != null
    val hasNestedRpg = item.nestedGameCount > 0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    isDirectRpg -> M3PrimaryContainer.copy(alpha = 0.28f)
                    hasNestedRpg -> M3TertiaryContainer.copy(alpha = 0.28f)
                    item.isRpgEntryFile -> M3PrimaryContainer.copy(alpha = 0.25f)
                    else -> Color.Transparent
                }
            )
            .border(
                width = if (isDirectRpg || hasNestedRpg || item.isRpgEntryFile) 1.dp else 0.dp,
                color = when {
                    isDirectRpg -> M3Primary.copy(alpha = 0.45f)
                    hasNestedRpg -> M3Tertiary.copy(alpha = 0.35f)
                    item.isRpgEntryFile -> M3Primary.copy(alpha = 0.4f)
                    else -> Color.Transparent
                },
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onRowClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Special Gamepad-Folder Design when folder IS or CONTAINS RPG Maker games!
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    when {
                        isDirectRpg -> M3PrimaryContainer
                        hasNestedRpg -> M3TertiaryContainer
                        item.isRpgEntryFile -> M3PrimaryContainer
                        else -> SurfaceContainerHigh
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                isDirectRpg -> {
                    // Folder with glowing Gamepad emblem (direct RPG Maker game)
                    Icon(Icons.Rounded.SportsEsports, contentDescription = "RPG Game Folder", tint = M3Primary, modifier = Modifier.size(20.dp))
                }
                hasNestedRpg -> {
                    // Folder containing RPG Maker games (Gamepad-Folder icon like JoiPlay!)
                    Icon(Icons.Rounded.SportsEsports, contentDescription = "Contains RPG Games", tint = M3Tertiary, modifier = Modifier.size(20.dp))
                }
                item.isDirectory -> {
                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color(0xFFB5B4C2), modifier = Modifier.size(20.dp))
                }
                else -> {
                    Icon(
                        Icons.AutoMirrored.Rounded.InsertDriveFile,
                        contentDescription = null,
                        tint = if (item.isRpgEntryFile) M3Primary else M3OnSurfaceVariant,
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
                        isDirectRpg -> M3OnPrimaryContainer
                        hasNestedRpg -> M3OnSurface
                        item.isRpgEntryFile -> M3Primary
                        else -> M3OnSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.directGame != null) {
                    val (bg, fg) = item.directGame.engineType.badgeColors()
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(bg)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(item.directGame.engineType.shortLabel, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = fg)
                    }
                } else if (hasNestedRpg) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(M3TertiaryContainer)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text("${item.nestedGameCount} RPG", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = M3Tertiary)
                    }
                }
            }
            if (item.directGame != null) {
                Text(
                    text = item.directGame.title.ifBlank { "RPG Maker Project" },
                    fontSize = 11.sp,
                    color = M3Primary.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (hasNestedRpg) {
                Text(
                    text = "Contains ${item.nestedGameCount} RPG Maker game${if (item.nestedGameCount == 1) "" else "s"}",
                    fontSize = 11.sp,
                    color = M3Tertiary.copy(alpha = 0.85f)
                )
            } else if (item.isRpgEntryFile) {
                Text("RPG Maker Entry File · Tap to select", fontSize = 11.sp, color = M3Primary)
            }
        }

        if (item.directGame != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(M3Primary)
                    .clickable { onQuickAddGame(item.directGame) }
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text("Add", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = M3OnPrimary)
            }
        }
    }
}
