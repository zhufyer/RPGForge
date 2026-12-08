package com.rpgforge.module.godot3

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings

class Godot3EngineActivity : Activity() {

    private var waitingForStorageGrant = false
    private var launchedRuntime = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        proceedLaunch()
    }

    override fun onResume() {
        super.onResume()
        if (waitingForStorageGrant && !launchedRuntime) {
            waitingForStorageGrant = false
            proceedLaunch()
        }
    }

    private fun proceedLaunch() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            showStoragePermissionDialog()
            return
        }

        val gameTitle = intent.getStringExtra("rf_game_title")?.takeIf { it.isNotBlank() } ?: "Godot 3 Game"
        val gameDir = intent.getStringExtra("rf_game_dir").orEmpty()
        val entryFile = intent.getStringExtra("rf_entry_file").orEmpty()
        val coverPath = intent.getStringExtra("rf_cover_path").orEmpty()
        val moduleVersion = intent.getStringExtra("rf_module_version") ?: "v1.0.0"
        val rawRenderer = intent.getStringExtra("rf_godot_renderer") ?: "GLES3"
        val driver = if (rawRenderer.equals("GLES2", ignoreCase = true)) "GLES2" else "GLES3"

        // user:// (saves, settings) -> RPGForge/Saves/<Game Name>
        val savesRoot = com.rpgforge.app.core.storage.RpgForgeStorage
            .gameSavesDir(this, gameTitle, gameDir)
        runCatching { savesRoot.mkdirs() }

        val cheatArgs = com.rpgforge.app.engine.shared.GodotCheatEngine.buildCheatCliArgs(
            com.rpgforge.app.engine.shared.GodotCheatEngine.loadRuntimeConfig(this, gameDir)
        )

        when (val target = Godot3PackExtractor.resolveTarget(gameDir, entryFile)) {
            is Godot3PackExtractor.LaunchTarget.MainPack -> {
                val cmdArgs = (listOf(
                    "--use_apk_expansion",
                    "--main-pack",
                    target.pckPath,
                    "--video-driver",
                    driver,
                    "--use_immersive"
                ) + cheatArgs).toTypedArray()
                startRuntime(cmdArgs, gameTitle, gameDir, entryFile, coverPath, moduleVersion, driver)
            }
            is Godot3PackExtractor.LaunchTarget.ProjectDir -> {
                val cmdArgs = (listOf(
                    "--use_apk_expansion",
                    "--path",
                    target.dirPath,
                    "--video-driver",
                    driver,
                    "--use_immersive"
                ) + cheatArgs).toTypedArray()
                startRuntime(cmdArgs, gameTitle, gameDir, entryFile, coverPath, moduleVersion, driver)
            }
            is Godot3PackExtractor.LaunchTarget.Error -> {
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(target.title)
                    .setMessage(target.reason)
                    .setPositiveButton("OK") { _, _ -> finish() }
                    .setOnCancelListener { finish() }
                    .show()
            }
        }
    }

    private fun startRuntime(
        cmdArgs: Array<String>,
        gameTitle: String,
        gameDir: String,
        entryFile: String,
        coverPath: String,
        moduleVersion: String,
        driver: String
    ) {
        launchedRuntime = true
        val runIntent = Intent(this, Godot3RuntimeActivity::class.java).apply {
            putExtra("rf_cmd_args", cmdArgs)
            putExtra("rf_game_title", gameTitle)
            putExtra("rf_game_dir", gameDir)
            putExtra("rf_entry_file", entryFile)
            putExtra("rf_cover_path", coverPath)
            putExtra("rf_module_version", moduleVersion)
            putExtra("rf_godot_renderer", driver)
        }
        startActivity(runIntent)
        finish()
    }

    private fun showStoragePermissionDialog() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Storage Access Required")
            .setMessage("Grant 'All Files Access' to RPGForge Godot 3 Module once so it can load PC .pck and .exe game files directly from storage.")
            .setPositiveButton("Grant Access") { _, _ ->
                waitingForStorageGrant = true
                val ok = runCatching {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                    true
                }.getOrDefault(false)
                if (!ok) {
                    runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                }
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }
}
