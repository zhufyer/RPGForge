package com.rpgforge.app.core.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * Canonical on-disk layout used by every engine, every module and the launcher UI.
 *
 * ```
 * /storage/emulated/0/RPGForge/
 *   Saves/<Game Name>/     ← every engine writes its save files here
 *   Patches/<Game Name>/   ← extracted, translatable RPG Maker data + the finished patch
 *   Games/<Game Name>/     ← games imported/extracted from a ZIP, one folder per game
 * ```
 *
 * The public root is preferred because it is visible in any file manager and survives
 * an uninstall. If MANAGE_EXTERNAL_STORAGE has not been granted (or the volume is not
 * mounted) we transparently fall back to the app-specific external dir, which always
 * works — no engine ever crashes because of a missing folder.
 *
 * This object is mirrored verbatim into the Godot 3 / Godot 4 companion modules
 * (they are separate APKs and cannot depend on the launcher's classes), so keep the
 * three copies identical.
 */
object RpgForgeStorage {
    private const val TAG = "RPGForgeStorage"

    const val ROOT_NAME = "RPGForge"
    const val SAVES_DIR = "Saves"
    const val PATCHES_DIR = "Patches"
    const val GAMES_DIR = "Games"

    /** Public, user-visible root: /storage/emulated/0/RPGForge */
    val publicRoot: File
        get() = File(Environment.getExternalStorageDirectory(), ROOT_NAME)

    /** Always-writable fallback: /storage/emulated/0/Android/data/<pkg>/files/RPGForge */
    fun appDataRoot(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, ROOT_NAME)

    fun hasPublicAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager() && Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED
        } else {
            Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED
        }

    /**
     * Returns the writable RPGForge root, creating it if needed.
     * Public path wins when it is actually writable, otherwise the app-data path.
     */
    fun root(context: Context, forceAppData: Boolean = false): File {
        if (!forceAppData) {
            val pub = publicRoot
            if (canWrite(pub)) return pub.also { ensureLayout(it) }
        }
        return appDataRoot(context).also {
            it.mkdirs()
            ensureLayout(it)
        }
    }

    fun savesRoot(context: Context): File = File(root(context), SAVES_DIR).apply { mkdirs() }
    fun patchesRoot(context: Context): File = File(root(context), PATCHES_DIR).apply { mkdirs() }
    fun gamesRoot(context: Context): File = File(root(context), GAMES_DIR).apply { mkdirs() }

    /** Filesystem-safe folder name for a game title / root path. */
    fun sanitize(name: String): String {
        val cleaned = name.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim('.', ' ')
        val safe = if (cleaned.isEmpty()) "Game" else cleaned
        return if (safe.length > 96) safe.substring(0, 96) else safe
    }

    /**
     * Per-game save folder: RPGForge/Saves/<Game Name>.
     * `stableKey` is only used to disambiguate two games that share a title, so the
     * folder name stays human readable (that is what the user asked for).
     */
    fun gameSavesDir(context: Context, gameTitle: String, stableKey: String = ""): File {
        val base = savesRoot(context)
        val desired = sanitize(gameTitle.ifBlank { "Game" })
        var candidate = File(base, desired)
        if (candidate.exists()) return candidate.also { it.mkdirs() }

        // Not created yet: reuse an existing folder that was keyed by the full path,
        // so a game registered with a different display name keeps one save folder.
        val hinted = stableKey.trim()
        if (hinted.isNotEmpty()) {
            val fromPath = File(base, sanitize(File(hinted).name))
            if (fromPath.exists()) return fromPath
        }
        createWithMarker(base, desired, stableKey)
        candidate = File(base, desired)
        return candidate.also { it.mkdirs() }
    }

    fun gamePatchesDir(context: Context, gameTitle: String, stableKey: String = ""): File =
        File(patchesRoot(context), sanitize(gameTitle.ifBlank { File(stableKey).name.ifBlank { "Game" } }))
            .apply { mkdirs() }

    fun gameGamesDir(context: Context, gameTitle: String): File =
        File(gamesRoot(context), sanitize(gameTitle.ifBlank { "Game" })).apply { mkdirs() }

    private fun createWithMarker(base: File, desired: String, stableKey: String) {
        val dir = File(base, desired)
        dir.mkdirs()
        if (stableKey.isNotBlank()) {
            runCatching { File(dir, ".rpgforge_game_key").writeText(stableKey) }
        }
    }

    private fun ensureLayout(root: File) {
        listOf(SAVES_DIR, PATCHES_DIR, GAMES_DIR).forEach {
            runCatching { File(root, it).mkdirs() }
        }
    }

    private fun canWrite(dir: File): Boolean {
        return try {
            if (!dir.exists() && !dir.mkdirs()) return false
            val probe = File(dir, ".rpgforge_probe")
            probe.createNewFile()
            probe.delete()
            true
        } catch (e: IOException) {
            Log.w(TAG, "cannot write ${dir.absolutePath}: ${e.message}")
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "no permission for ${dir.absolutePath}: ${e.message}")
            false
        }
    }
}
