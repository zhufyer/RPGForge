package com.rpgforge.app.core.storage

import android.content.Context
import android.net.Uri
import com.rpgforge.app.core.detector.DetectedGame
import com.rpgforge.app.core.detector.GameDetector
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.model.GameEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

data class RtpPackageStatus(
    val id: String,
    val label: String,
    val engines: List<EngineType>,
    val installed: Boolean,
    val directory: File,
    val sizeBytes: Long
)

class GameRepository(private val context: Context) {
    private val dao = AppDatabase.getInstance(context).gameDao()

    init {
        GameDetector.iconCacheDir = File(context.filesDir, "extracted_icons").apply { mkdirs() }
    }

    suspend fun backfillMissingIconsOnce(games: List<GameEntry>) = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("rpgforge_migrations", Context.MODE_PRIVATE)
        if (prefs.getBoolean("pe_ico_backfill_v2", false)) return@withContext
        var updated = 0
        for (g in games) {
            val currentOk = g.coverImagePath?.let { File(it).exists() } == true
            if (!currentOk) {
                val found = GameDetector.detectIconForExistingGame(File(g.rootPath), g.engineType)
                if (found != null) {
                    dao.update(g.copy(coverImagePath = found))
                    updated++
                }
            }
        }
        if (games.isNotEmpty()) {
            prefs.edit().putBoolean("pe_ico_backfill_v2", true).apply()
        }
    }

    val gamesRootDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "games").apply { mkdirs() }

    val rtpRootDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "rtp").apply { mkdirs() }

    val iconsDir: File
        get() = File(context.filesDir, "game_icons").apply { mkdirs() }

    fun observeGamesByRecent(): Flow<List<GameEntry>> = dao.observeAllByRecent()
    fun observeGamesByName(): Flow<List<GameEntry>> = dao.observeAllByName()

    suspend fun getGame(id: Long): GameEntry? = dao.getById(id)

    suspend fun updateGame(game: GameEntry) = withContext(Dispatchers.IO) {
        dao.update(game)
    }

    /**
     * Resolves the real folder to delete when the user checks "Delete game folder & files".
     * For MV projects whose rootPath points to `.../MyGame/www`, targets `.../MyGame` safely.
     */
    fun resolveDeletableFolder(game: GameEntry): File {
        val root = File(game.rootPath)
        val parent = root.parentFile
        if (root.name.equals("www", ignoreCase = true) && parent != null && parent.exists()) {
            val looksLikeMvParent = File(parent, "package.json").exists() ||
                File(parent, "Game.exe").exists() ||
                File(parent, "nw.exe").exists()
            if (looksLikeMvParent) return parent
        }
        return root
    }

    suspend fun deleteGame(game: GameEntry, deleteFilesFromDisk: Boolean = false): Result<Boolean> = withContext(Dispatchers.IO) {
        dao.delete(game)
        if (!deleteFilesFromDisk) return@withContext Result.success(false)
        runCatching {
            val target = resolveDeletableFolder(game)
            if (target.exists() && target.absolutePath.length > 10) {
                target.deleteRecursively()
            } else {
                false
            }
        }
    }

    suspend fun copyCustomIconFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val outFile = File(iconsDir, "icon_${System.currentTimeMillis()}.png")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            } ?: return@withContext null
            outFile.absolutePath
        }.getOrNull()
    }

    suspend fun recordSession(id: Long, durationSeconds: Long) = withContext(Dispatchers.IO) {
        dao.recordSession(id, System.currentTimeMillis(), durationSeconds)
    }

    /**
     * Scans a folder recursively and returns ALL detected RPG Maker games without
     * stopping at the first match.
     */
    suspend fun scanAllInFolder(folderPath: String): Result<List<DetectedGame>> = withContext(Dispatchers.IO) {
        val dir = File(folderPath)
        if (!dir.exists() || !dir.isDirectory) {
            return@withContext Result.failure(IllegalArgumentException("Folder does not exist or cannot be accessed: $folderPath"))
        }
        val detected = GameDetector.detectAllInDirectory(dir, maxDepth = 5)
        Result.success(detected)
    }

    /**
     * Registers a batch of detected games (skips duplicates already in library).
     */
    suspend fun registerDetectedGames(games: List<DetectedGame>): Int = withContext(Dispatchers.IO) {
        var added = 0
        for (detected in games) {
            val existing = dao.findByPath(detected.rootDir.absolutePath)
            if (existing == null) {
                dao.insert(
                    GameEntry(
                        title = detected.title,
                        rootPath = detected.rootDir.absolutePath,
                        entryFile = detected.entryFile.absolutePath,
                        engineType = detected.engineType,
                        coverImagePath = detected.coverImagePath
                    )
                )
                added++
            }
        }
        added
    }

    /**
     * Directly imports a single game from a user-selected file (index.html, Game.exe,
     * Game.ini, RPG_RT.ldb) or returns null if manual engine selection is needed.
     */
    suspend fun detectDirectFile(filePath: String): DetectedGame? = withContext(Dispatchers.IO) {
        val f = File(filePath)
        if (!f.exists()) return@withContext null
        GameDetector.detectFromEntryFile(f)
    }

    /**
     * Manually registers any folder/file with the exact title & engine chosen by the user.
     */
    suspend fun registerManualGame(
        title: String,
        rootPath: String,
        entryFile: String,
        engineType: EngineType,
        coverImagePath: String? = null
    ): Result<GameEntry> = withContext(Dispatchers.IO) {
        val dir = File(rootPath)
        if (!dir.exists()) {
            return@withContext Result.failure(IllegalArgumentException("Selected path does not exist."))
        }
        val existing = dao.findByPath(dir.absolutePath)
        if (existing != null) return@withContext Result.success(existing)

        val entry = GameEntry(
            title = title.ifBlank { dir.name },
            rootPath = dir.absolutePath,
            entryFile = entryFile.ifBlank { dir.absolutePath },
            engineType = engineType,
            coverImagePath = coverImagePath
        )
        val id = dao.insert(entry)
        Result.success(entry.copy(id = id))
    }

    /**
     * Extracts a user-selected .zip archive safely and registers ALL detected RPG Maker games inside it.
     */
    suspend fun importFromZipUri(zipUri: Uri, suggestedName: String): Result<List<DetectedGame>> = withContext(Dispatchers.IO) {
        val safeFolderName = suggestedName.substringBeforeLast(".")
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank { "game_${System.currentTimeMillis()}" }
        val targetDir = File(gamesRootDir, safeFolderName).apply { mkdirs() }
        val canonicalTarget = targetDir.canonicalPath

        runCatching {
            context.contentResolver.openInputStream(zipUri)?.use { rawIn ->
                ZipInputStream(BufferedInputStream(rawIn)).use { zis ->
                    val buffer = ByteArray(16 * 1024)
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(targetDir, entry.name)
                        if (!outFile.canonicalPath.startsWith(canonicalTarget)) {
                            throw SecurityException("Blocked unsafe ZIP path: ${entry.name}")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                var read: Int
                                while (zis.read(buffer).also { read = it } != -1) {
                                    fos.write(buffer, 0, read)
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: error("Cannot open selected archive.")
        }.onFailure {
            return@withContext Result.failure(it)
        }

        val all = GameDetector.detectAllInDirectory(targetDir, maxDepth = 5)
        if (all.isEmpty()) {
            Result.failure(IllegalArgumentException("No supported RPG Maker project found inside ZIP."))
        } else {
            registerDetectedGames(all)
            Result.success(all)
        }
    }

    suspend fun getRtpStatuses(): List<RtpPackageStatus> = withContext(Dispatchers.IO) {
        val specs = listOf(
            Triple("vxa", "RPG Maker VX Ace RTP", listOf(EngineType.RMVXA)),
            Triple("vx", "RPG Maker VX RTP", listOf(EngineType.RMVX)),
            Triple("xp", "RPG Maker XP RTP", listOf(EngineType.RMXP)),
            Triple("2003", "RPG Maker 2003 RTP", listOf(EngineType.RM2003)),
            Triple("2000", "RPG Maker 2000 RTP", listOf(EngineType.RM2000))
        )
        specs.map { (id, label, engines) ->
            val dir = File(rtpRootDir, id)
            val bytes = if (dir.exists()) dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
            RtpPackageStatus(
                id = id,
                label = label,
                engines = engines,
                installed = bytes > 1024L,
                directory = dir,
                sizeBytes = bytes
            )
        }
    }

    suspend fun importRtpZip(rtpId: String, zipUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        val targetDir = File(rtpRootDir, rtpId).apply { mkdirs() }
        val canonicalTarget = targetDir.canonicalPath
        runCatching {
            context.contentResolver.openInputStream(zipUri)?.use { rawIn ->
                ZipInputStream(BufferedInputStream(rawIn)).use { zis ->
                    val buffer = ByteArray(16 * 1024)
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(targetDir, entry.name)
                        if (!outFile.canonicalPath.startsWith(canonicalTarget)) {
                            throw SecurityException("Blocked unsafe RTP path")
                        }
                        if (entry.isDirectory) outFile.mkdirs() else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                var read: Int
                                while (zis.read(buffer).also { read = it } != -1) fos.write(buffer, 0, read)
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: error("Unable to read RTP ZIP")
        }
    }
}
