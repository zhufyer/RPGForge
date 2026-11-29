package com.rpgforge.app.engine.renpy

import android.content.Context
import android.content.Intent
import com.rpgforge.app.core.storage.EngineModuleId

class Renpy8EngineActivity : BaseRenpyEngineActivity() {
    override fun getNativeLibraryName(): String = "renpython8"
    override fun getModuleSubdir(): String = EngineModuleId.RENPY_8.dirName
    override val moduleVersionLabel: String = EngineModuleId.RENPY_8.targetVersion
    override val engineShortBadge: String = "RP8"
    override val engineAccentHex: String = "#F472B6"

    companion object {
        fun createIntent(
            context: Context,
            title: String,
            rootPath: String,
            options: RenpyLaunchOptions,
            coverPath: String? = null
        ): Intent = populateIntent(Intent(context, Renpy8EngineActivity::class.java), title, rootPath, options, coverPath)
    }
}
