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

    /**
     * ZIP imports are extracted into `RPGForge/Games/<Game Name>` (public, user-visible)
     * with a per-game folder, so one game never overwrites another.
     */
    val gamesRootDir: File
        get() = RpgForgeStorage.gamesRoot(context)

    /** `RPGForge/Saves` — every engine keeps the per-game save folder here. */
    val savesRootDir: File
        get() = RpgForgeStorage.savesRoot(context)

    fun savesDirFor(game: GameEntry): File =
        RpgForgeStorage.gameSavesDir(context, game.title, game.rootPath)

    fun savesDirFor(title: String, rootPath: String): File =
        RpgForgeStorage.gameSavesDir(context, title, rootPath)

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

    /** Safety net: never delete a whole volume or another app's data directory. */
    private fun isSafeDeletionTarget(target: File): Boolean {
        val path = target.absolutePath
        if (path.length <= 12) return false
        val protected = listOf(
            "/storage/emulated/0",
            "/storage/emulated",
            "/storage",
            "/sdcard",
            "/data",
            "/data/data",
            "/data/user/0",
            context.getExternalFilesDir(null)?.absolutePath ?: "\u0000",
            RpgForgeStorage.root(context).absolutePath
        )
        if (protected.any { it.isNotBlank() && path == it }) return false
        if (path.count { it == '/' } < 3) return false
        return true
    }

    /**
     * Removes a game. `deleteFilesFromDisk` deletes the game folder recursively and the
     * per-game `RPGForge/Saves/<Name>` folder when [deleteSaves] is true.
     * Returns the folder that was really removed (null when nothing could be deleted) so
     * the UI reports the true outcome instead of pretending the delete worked.
     */
    suspend fun deleteGame(
        game: GameEntry,
        deleteFilesFromDisk: Boolean = false,
        deleteSaves: Boolean = true
    ): Result<File?> = withContext(Dispatchers.IO) {
        runCatching {
            var removed: File? = null
            if (deleteFilesFromDisk) {
                val target = resolveDeletableFolder(game)
                if (target.exists() && isSafeDeletionTarget(target)) {
                    target.deleteRecursively()
                    if (!target.exists()) removed = target
                }
                if (deleteSaves) {
                    val saves = RpgForgeStorage.gameSavesDir(context, game.title, game.rootPath)
                    if (saves.exists() && isSafeDeletionTarget(saves)) saves.deleteRecursively()
                }
            }
            // Only drop the library row once the files are really gone, otherwise the
            // entry disappears and the folder stays on disk forever.
            if (!deleteFilesFromDisk || removed != null) dao.delete(game)
            removed
        }
    }

    /** Copies an engine's own save folder into RPGForge/Saves/<Game> (backup after exit). */
    suspend fun mirrorSavesIntoLibrary(gameTitle: String, rootPath: String, sourceDirs: List<File>) =
        withContext(Dispatchers.IO) {
            val dest = RpgForgeStorage.gameSavesDir(context, gameTitle, rootPath)
            var copied = 0
            sourceDirs.filter { it.exists() && it.isDirectory }.forEach { src ->
                src.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = runCatching { f.relativeTo(src).path }.getOrNull() ?: return@forEach
                    val out = File(dest, rel)
                    runCatching {
                        if (!out.exists() || out.length() != f.length() || out.lastModified() < f.lastModified()) {
                            out.parentFile?.mkdirs()
                            f.copyTo(out, overwrite = true)
                            copied++
                        }
                    }
                }
            }
            copied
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
        val safeFolderName = RpgForgeStorage.sanitize(suggestedName.substringBeforeLast("."))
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
        // Zips exported by itch.io / RPG Maker usually wrap the project in one extra
        // folder. Flatten it so the game lands directly in RPGForge/Games/<Game Name>.
        val flattened = flattenSingleWrapper(targetDir)
        val detectedIn = if (flattened != null) {
            GameDetector.detectAllInDirectory(flattened, maxDepth = 5)
        } else emptyList()
        val result = if (detectedIn.isNotEmpty()) detectedIn else all
        if (result.isEmpty()) {
            Result.failure(IllegalArgumentException("No supported RPG Maker project found inside ZIP."))
        } else {
            registerDetectedGames(result)
            Result.success(result)
        }
    }

    /**
     * If `<targetDir>` contains exactly one directory and no game-defining file at its
     * own top level, moves the inner directory's contents up one level.
     */
    private fun flattenSingleWrapper(targetDir: File): File? {
        val children = targetDir.listFiles()?.filterNot { it.name.startsWith(".") } ?: return null
        val dirs = children.filter { it.isDirectory }
        val files = children.filter { it.isFile }
        if (dirs.size != 1 || files.isNotEmpty()) return null
        val inner = dirs.first()
        val innerChildren = inner.listFiles() ?: return null
        // Only flatten when the inner folder actually holds the game tree.
        val looksLikeGame = innerChildren.any {
            it.isFile && it.name.lowercase() in setOf(
                "game.exe", "game.ini", "package.json", "project.godot", "data.wolf",
                "game.rgss3a", "game.rgssad", "index.html"
            )
        } || innerChildren.any { it.isDirectory && it.name.lowercase() in setOf("www", "game", "data", "js") }
        if (!looksLikeGame) return null
        innerChildren.forEach { child ->
            runCatching { child.renameTo(File(targetDir, child.name)) }
        }
        runCatching { inner.delete() }
        return targetDir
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
