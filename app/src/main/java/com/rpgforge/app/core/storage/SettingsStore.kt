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
    val viewMode: LibraryViewMode = LibraryViewMode.GRID_COMPACT_3,
    val caseInsensitiveVfs: Boolean = true,
    val nwjsShimEnabled: Boolean = true,
    val errorGuardEnabled: Boolean = true,
    val missingAssetGuardEnabled: Boolean = true,
    val forceCanvasDefault: Boolean = false,
    val win32ApiShimEnabled: Boolean = true,
    val showVirtualGamepadByDefault: Boolean = true,
    val isolatedProcessCleanup: Boolean = true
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
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        val mode = prefs[Keys.VIEW_MODE]?.let {
            runCatching { LibraryViewMode.valueOf(it) }.getOrNull()
        } ?: LibraryViewMode.GRID_COMPACT_3

        AppPreferences(
            viewMode = mode,
            caseInsensitiveVfs = prefs[Keys.CASE_INSENSITIVE_VFS] ?: true,
            nwjsShimEnabled = prefs[Keys.NWJS_SHIM] ?: true,
            errorGuardEnabled = prefs[Keys.ERROR_GUARD] ?: true,
            missingAssetGuardEnabled = prefs[Keys.MISSING_ASSET_GUARD] ?: true,
            forceCanvasDefault = prefs[Keys.FORCE_CANVAS] ?: false,
            win32ApiShimEnabled = prefs[Keys.WIN32_SHIM] ?: true,
            showVirtualGamepadByDefault = prefs[Keys.VIRTUAL_GAMEPAD] ?: true,
            isolatedProcessCleanup = prefs[Keys.ISOLATED_PROCESS] ?: true
        )
    }

    suspend fun setViewMode(mode: LibraryViewMode) {
        context.dataStore.edit { it[Keys.VIEW_MODE] = mode.name }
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
            }
        }
    }
}
