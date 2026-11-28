package com.rpgforge.app.engine.renpy

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.rpgforge.app.core.model.EngineType

data class RenpyPluginInfo(
    val packageName: String,
    val activityName: String,
    val label: String,
    val versionName: String,
    val isOfficialRpgForge: Boolean
)

data class RenpyLaunchOptions(
    val renderer: String = "auto", // "auto", "gles2", "angle"
    val hardwareVideo: Boolean = true,
    val devConsoleCheats: Boolean = true,
    val autoSaveOnPause: Boolean = true,
    val isolatedSaves: Boolean = true
)

/**
 * Discovers installed Ren'Py 7 (Python 2.7) and Ren'Py 8 (Python 3.9+) native RAPT plugin APKs
 * and dispatches clean launch Intents with full RPGForge configuration extras.
 */
object RenpyRuntimeBridge {
    const val PKG_RPGFORGE_RENPY8 = "com.rpgforge.plugin.renpy8"
    const val PKG_RPGFORGE_RENPY7 = "com.rpgforge.plugin.renpy7"
    const val ACTIVITY_RPGFORGE = "com.rpgforge.plugin.renpy.RpgForgeRenpyActivity"

    const val EXTRA_GAME_DIR = "rpgforge_game_dir"
    const val EXTRA_GAME_TITLE = "rpgforge_game_title"
    const val EXTRA_RENDERER = "rpgforge_renderer"
    const val EXTRA_HW_VIDEO = "rpgforge_hw_video"
    const val EXTRA_DEV_CONSOLE = "rpgforge_dev_console"
    const val EXTRA_AUTOSAVE_PAUSE = "rpgforge_autosave_pause"
    const val EXTRA_ISOLATED_SAVES = "rpgforge_isolated_saves"

    private val JOIPLAY_RENPY8_CANDIDATES = listOf(
        "cyou.joiplay.runtime.renpy.v8d3d4",
        "cyou.joiplay.runtime.renpy.v8d2d3",
        "cyou.joiplay.runtime.renpy.v8d2d1",
        "cyou.joiplay.runtime.renpy.v8d1d3",
        "cyou.joiplay.renpy"
    )

    private val JOIPLAY_RENPY7_CANDIDATES = listOf(
        "cyou.joiplay.runtime.renpy.v7d7d1",
        "cyou.joiplay.runtime.renpy.v7d6d3",
        "cyou.joiplay.runtime.renpy.v7d5d3",
        "cyou.joiplay.renpy"
    )

    fun findPluginFor(context: Context, engineType: EngineType): RenpyPluginInfo? {
        val pm = context.packageManager
        val primaryPkg = if (engineType == EngineType.RENPY_7) PKG_RPGFORGE_RENPY7 else PKG_RPGFORGE_RENPY8
        val primaryLabel = if (engineType == EngineType.RENPY_7) "RPGForge Ren'Py 7 Plugin" else "RPGForge Ren'Py 8 Plugin"

        getInstalledVersion(pm, primaryPkg)?.let { ver ->
            return RenpyPluginInfo(
                packageName = primaryPkg,
                activityName = ACTIVITY_RPGFORGE,
                label = primaryLabel,
                versionName = ver,
                isOfficialRpgForge = true
            )
        }

        // Optional compatibility fallback: if user already installed a JoiPlay Ren'Py plugin
        val fallbacks = if (engineType == EngineType.RENPY_7) JOIPLAY_RENPY7_CANDIDATES else JOIPLAY_RENPY8_CANDIDATES
        for (pkg in fallbacks) {
            val ver = getInstalledVersion(pm, pkg) ?: continue
            return RenpyPluginInfo(
                packageName = pkg,
                activityName = "org.renpy.android.PythonSDLActivity",
                label = "External Ren'Py Plugin ($pkg)",
                versionName = ver,
                isOfficialRpgForge = false
            )
        }
        return null
    }

    fun isRenpy8Installed(context: Context): Boolean = findPluginFor(context, EngineType.RENPY_8) != null
    fun isRenpy7Installed(context: Context): Boolean = findPluginFor(context, EngineType.RENPY_7) != null

    fun launchWithPlugin(
        context: Context,
        plugin: RenpyPluginInfo,
        gameTitle: String,
        gameRootPath: String,
        options: RenpyLaunchOptions
    ): Result<Unit> = runCatching {
        val intent = if (plugin.isOfficialRpgForge) {
            Intent().apply {
                component = ComponentName(plugin.packageName, plugin.activityName)
                putExtra(EXTRA_GAME_DIR, gameRootPath)
                putExtra(EXTRA_GAME_TITLE, gameTitle)
                putExtra(EXTRA_RENDERER, options.renderer)
                putExtra(EXTRA_HW_VIDEO, options.hardwareVideo)
                putExtra(EXTRA_DEV_CONSOLE, options.devConsoleCheats)
                putExtra(EXTRA_AUTOSAVE_PAUSE, options.autoSaveOnPause)
                putExtra(EXTRA_ISOLATED_SAVES, options.isolatedSaves)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            // Standard JoiPlay-compatible Ren'Py launch Intent fallback
            Intent().apply {
                component = ComponentName(plugin.packageName, plugin.activityName)
                putExtra("game", gameRootPath)
                putExtra("path", gameRootPath)
                putExtra("title", gameTitle)
                putExtra("hw_video", options.hardwareVideo)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    }

    private fun getInstalledVersion(pm: PackageManager, packageName: String): String? = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        info.versionName ?: "1.0"
    }.getOrNull()
}
