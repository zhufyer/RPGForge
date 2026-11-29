package com.rpgforge.app.engine.godot

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.model.GameEntry
import com.rpgforge.app.core.storage.EngineModuleId

/**
 * Launches RPGForge's dedicated native Godot 4 (`4.5.2`) and Godot 3 (`3.6.3`) engine module APKs
 * with full game metadata (PCK/EXE path, cover art path for the blurred loading screen, renderer).
 */
object GodotRuntimeBridge {
    const val GODOT4_PACKAGE = "com.rpgforge.module.godot4"
    const val GODOT4_ACTIVITY = "com.rpgforge.module.godot4.Godot4EngineActivity"

    const val GODOT3_PACKAGE = "com.rpgforge.module.godot3"
    const val GODOT3_ACTIVITY = "com.rpgforge.module.godot3.Godot3EngineActivity"

    const val EXTRA_GAME_TITLE = "rf_game_title"
    const val EXTRA_GAME_DIR = "rf_game_dir"
    const val EXTRA_ENTRY_FILE = "rf_entry_file"
    const val EXTRA_COVER_PATH = "rf_cover_path"
    const val EXTRA_ENGINE_LABEL = "rf_engine_label"
    const val EXTRA_MODULE_VERSION = "rf_module_version"
    const val EXTRA_RENDERER = "rf_godot_renderer"

    fun createLaunchIntent(
        context: Context,
        game: GameEntry,
        preferredRenderer: String = "opengl3"
    ): Intent {
        val isGd4 = game.engineType == EngineType.GODOT_4
        val pkg = if (isGd4) GODOT4_PACKAGE else GODOT3_PACKAGE
        val cls = if (isGd4) GODOT4_ACTIVITY else GODOT3_ACTIVITY
        val mod = if (isGd4) EngineModuleId.GODOT_4 else EngineModuleId.GODOT_3

        return Intent(Intent.ACTION_VIEW).apply {
            component = ComponentName(pkg, cls)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(EXTRA_GAME_TITLE, game.title)
            putExtra(EXTRA_GAME_DIR, game.rootPath)
            putExtra(EXTRA_ENTRY_FILE, game.entryFile)
            putExtra(EXTRA_COVER_PATH, game.coverImagePath.orEmpty())
            putExtra(EXTRA_ENGINE_LABEL, game.engineType.shortLabel)
            putExtra(EXTRA_MODULE_VERSION, mod.targetVersion)
            putExtra(EXTRA_RENDERER, preferredRenderer)
        }
    }
}
