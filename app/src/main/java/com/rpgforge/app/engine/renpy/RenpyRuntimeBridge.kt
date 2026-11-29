package com.rpgforge.app.engine.renpy

import android.content.Context
import android.content.Intent
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.ModuleManager

data class RenpyLaunchOptions(
    val renderer: String = "auto",
    val hardwareVideo: Boolean = true,
    val devConsoleCheats: Boolean = true,
    val autoSaveOnPause: Boolean = true,
    val isolatedSaves: Boolean = true
)

object RenpyRuntimeBridge {
    fun isModuleReady(context: Context, engineType: EngineType): Boolean {
        val mod = if (engineType == EngineType.RENPY_7) EngineModuleId.RENPY_7 else EngineModuleId.RENPY_8
        return ModuleManager.isInstalled(context, mod)
    }

    fun isRenpy8Installed(context: Context): Boolean = ModuleManager.isInstalled(context, EngineModuleId.RENPY_8)
    fun isRenpy7Installed(context: Context): Boolean = ModuleManager.isInstalled(context, EngineModuleId.RENPY_7)

    fun createEmbeddedLaunchIntent(
        context: Context,
        engineType: EngineType,
        gameTitle: String,
        gameRootPath: String,
        options: RenpyLaunchOptions,
        coverPath: String? = null
    ): Intent {
        return if (engineType == EngineType.RENPY_7) {
            Renpy7EngineActivity.createIntent(context, gameTitle, gameRootPath, options, coverPath)
        } else {
            Renpy8EngineActivity.createIntent(context, gameTitle, gameRootPath, options, coverPath)
        }
    }
}
