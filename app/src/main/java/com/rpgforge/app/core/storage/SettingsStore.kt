package com.rpgforge.app.core.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rpgforge.app.core.model.LibraryViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "rpgforge_prefs")

data class AppPreferences(
    val viewMode: LibraryViewMode = LibraryViewMode.GRID_5,
    val caseInsensitiveVfs: Boolean = true,
    val nwjsShimEnabled: Boolean = true,
    val errorGuardEnabled: Boolean = true,
    val missingAssetGuardEnabled: Boolean = true,
    val forceCanvasDefault: Boolean = false,
    val win32ApiShimEnabled: Boolean = true,
    val showVirtualGamepadByDefault: Boolean = true,
    val isolatedProcessCleanup: Boolean = true,
    // Ren'Py 7 & 8 Engine Preferences
    val renpyRenderer: String = "auto",
    val renpyHardwareVideo: Boolean = true,
    val renpyDevConsole: Boolean = true,
    val renpyAutoSaveOnPause: Boolean = true,
    val renpyIsolatedSaves: Boolean = true
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val CASE_INSENSITIVE_VFS = booleanPreferencesKey("case_insensitive_vfs")
        val NWJS_SHIM = booleanPreferencesKey("nwjs_shim")
        val ERROR_GUARD = booleanPreferencesKey("error_guard")
        val MISSING_ASSET_GUARD = booleanPreferencesKey("missing_asset_guard")
        val FORCE_CANVAS = booleanPreferencesKey("force_canvas")
        val WIN32_SHIM = booleanPreferencesKey("win32_shim")
        val VIRTUAL_GAMEPAD = booleanPreferencesKey("virtual_gamepad")
        val ISOLATED_PROCESS = booleanPreferencesKey("isolated_process")
        val RENPY_RENDERER = stringPreferencesKey("renpy_renderer")
        val RENPY_HW_VIDEO = booleanPreferencesKey("renpy_hw_video")
        val RENPY_DEV_CONSOLE = booleanPreferencesKey("renpy_dev_console")
        val RENPY_AUTOSAVE_PAUSE = booleanPreferencesKey("renpy_autosave_pause")
        val RENPY_ISOLATED_SAVES = booleanPreferencesKey("renpy_isolated_saves")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        val rawMode = prefs[Keys.VIEW_MODE]?.let {
            runCatching { LibraryViewMode.valueOf(it) }.getOrNull()
        }
        val mode = when (rawMode) {
            LibraryViewMode.LIST -> LibraryViewMode.LIST
            else -> LibraryViewMode.GRID_5
        }

        AppPreferences(
            viewMode = mode,
            caseInsensitiveVfs = prefs[Keys.CASE_INSENSITIVE_VFS] ?: true,
            nwjsShimEnabled = prefs[Keys.NWJS_SHIM] ?: true,
            errorGuardEnabled = prefs[Keys.ERROR_GUARD] ?: true,
            missingAssetGuardEnabled = prefs[Keys.MISSING_ASSET_GUARD] ?: true,
            forceCanvasDefault = prefs[Keys.FORCE_CANVAS] ?: false,
            win32ApiShimEnabled = prefs[Keys.WIN32_SHIM] ?: true,
            showVirtualGamepadByDefault = prefs[Keys.VIRTUAL_GAMEPAD] ?: true,
            isolatedProcessCleanup = prefs[Keys.ISOLATED_PROCESS] ?: true,
            renpyRenderer = prefs[Keys.RENPY_RENDERER] ?: "auto",
            renpyHardwareVideo = prefs[Keys.RENPY_HW_VIDEO] ?: true,
            renpyDevConsole = prefs[Keys.RENPY_DEV_CONSOLE] ?: true,
            renpyAutoSaveOnPause = prefs[Keys.RENPY_AUTOSAVE_PAUSE] ?: true,
            renpyIsolatedSaves = prefs[Keys.RENPY_ISOLATED_SAVES] ?: true
        )
    }

    suspend fun setViewMode(mode: LibraryViewMode) {
        context.dataStore.edit { it[Keys.VIEW_MODE] = mode.name }
    }

    suspend fun setRenpyRenderer(renderer: String) {
        context.dataStore.edit { it[Keys.RENPY_RENDERER] = renderer }
    }

    suspend fun updateBoolean(key: String, value: Boolean) {
        context.dataStore.edit { prefs ->
            when (key) {
                "case_insensitive_vfs" -> prefs[Keys.CASE_INSENSITIVE_VFS] = value
                "nwjs_shim" -> prefs[Keys.NWJS_SHIM] = value
                "error_guard" -> prefs[Keys.ERROR_GUARD] = value
                "missing_asset_guard" -> prefs[Keys.MISSING_ASSET_GUARD] = value
                "force_canvas" -> prefs[Keys.FORCE_CANVAS] = value
                "win32_shim" -> prefs[Keys.WIN32_SHIM] = value
                "virtual_gamepad" -> prefs[Keys.VIRTUAL_GAMEPAD] = value
                "isolated_process" -> prefs[Keys.ISOLATED_PROCESS] = value
                "renpy_hw_video" -> prefs[Keys.RENPY_HW_VIDEO] = value
                "renpy_dev_console" -> prefs[Keys.RENPY_DEV_CONSOLE] = value
                "renpy_autosave_pause" -> prefs[Keys.RENPY_AUTOSAVE_PAUSE] = value
                "renpy_isolated_saves" -> prefs[Keys.RENPY_ISOLATED_SAVES] = value
            }
        }
    }
}
