package com.rpgforge.app.engine.renpy

import android.content.Context
import android.content.Intent
import com.rpgforge.app.core.storage.EngineModuleId

class Renpy7EngineActivity : BaseRenpyEngineActivity() {
    override fun getNativeLibraryName(): String = "renpython7"
    override fun getModuleSubdir(): String = EngineModuleId.RENPY_7.dirName
    override val moduleVersionLabel: String = EngineModuleId.RENPY_7.targetVersion

    companion object {
        fun createIntent(
            context: Context,
            title: String,
            rootPath: String,
            options: RenpyLaunchOptions
        ): Intent = populateIntent(Intent(context, Renpy7EngineActivity::class.java), title, rootPath, options)
    }
}
