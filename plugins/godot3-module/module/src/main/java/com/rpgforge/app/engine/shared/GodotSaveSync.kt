package com.rpgforge.app.engine.shared

import android.content.Context
import android.util.Log
import com.rpgforge.app.core.storage.RpgForgeStorage
import java.io.File

/**
 * Keeps a Godot game's `user://` data inside `RPGForge/Saves/<Game Name>/`.
 *
 * Godot derives `user://` from the *hosting package* (this module APK), so every Godot
 * game would otherwise write into the same engine-private folder and overwrite each
 * other's saves. Godot has no CLI switch for the user directory, so we move the data:
 *
 *  - [seed]  : before launch, copy RPGForge/Saves/<Game> → the engine's user dir
 *  - [collect]: on pause/exit, copy the engine's user dir → RPGForge/Saves/<Game>
 *
 * The RPGForge folder is the canonical store the user sees in Saves/.
 */
object GodotSaveSync {
    private const val TAG = "RPGForgeGodotSaves"

    /** Candidate roots Godot may use for `user://` on Android. */
    private fun engineUserDirs(context: Context, gameTitle: String): List<File> {
        val bases = listOfNotNull(
            context.filesDir,
            context.getExternalFilesDir(null),
            context.noBackupFilesDir
        )
        val out = mutableListOf<File>()
        bases.forEach { base ->
            out += File(base, ".local/share/godot/app_userdata/$gameTitle")
            out += File(base, "godot/app_userdata/$gameTitle")
            out += File(base, "app_userdata/$gameTitle")
            out += File(base, gameTitle)
        }
        return out.distinct()
    }

    fun seed(context: Context, gameTitle: String, gameDir: String) {
        val target = RpgForgeStorage.gameSavesDir(context, gameTitle, gameDir)
        if (!target.isDirectory) return
        engineUserDirs(context, gameTitle).forEach { engineDir ->
            if (engineDir.isDirectory || engineDir.parentFile?.isDirectory == true) {
                copyTree(target, engineDir, onlyIfTargetMissing = false)
                Log.i(TAG, "seeded ${engineDir.absolutePath} from ${target.absolutePath}")
            }
        }
    }

    fun collect(context: Context, gameTitle: String, gameDir: String) {
        val target = RpgForgeStorage.gameSavesDir(context, gameTitle, gameDir)
        engineUserDirs(context, gameTitle)
            .filter { it.isDirectory && it.listFiles()?.isNotEmpty() == true }
            .forEach { engineDir ->
                val copied = copyTree(engineDir, target, onlyIfTargetMissing = false)
                Log.i(TAG, "collected $copied file(s) from ${engineDir.absolutePath} -> ${target.absolutePath}")
            }
    }

    private fun copyTree(from: File, to: File, onlyIfTargetMissing: Boolean): Int {
        if (!from.isDirectory) return 0
        var copied = 0
        runCatching {
            from.walkTopDown().filter { it.isFile }.forEach { src ->
                val rel = runCatching { src.relativeTo(from).path }.getOrNull() ?: return@forEach
                val dst = File(to, rel)
                val shouldCopy = when {
                    onlyIfTargetMissing -> !dst.exists()
                    else -> !dst.exists() || dst.length() != src.length() || src.lastModified() > dst.lastModified()
                }
                if (shouldCopy) {
                    dst.parentFile?.mkdirs()
                    src.copyTo(dst, overwrite = true)
                    copied++
                }
            }
        }.onFailure { Log.w(TAG, "copy failed ${from.absolutePath}: ${it.message}") }
        return copied
    }
}
