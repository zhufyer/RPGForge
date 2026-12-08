package com.rpgforge.module.godot4

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import org.godotengine.godot.GodotActivity

/**
 * Lightweight preflight gate for Godot 4 games:
 * 1. Verifies All Files Access permission BEFORE ever touching `GodotActivity` / `libgodot_android.so`
 *    (and automatically continues booting in `onResume()` once the user grants it!).
 * 2. Validates the `.pck` / `.exe` / `project.godot` target and binary GDPC header.
 * 3. Launches [Godot4RuntimeActivity] in an isolated `:godot_runtime` process with
 *    `--use_apk_expansion` so Godot's Android `ACCESS_RESOURCES` uses `FileAccessUnix`!
 */
class Godot4EngineActivity : Activity() {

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

        // Say out loud which runtime this APK really embeds, once per launch, in the log and
        // (when the pack is newer than the gate) in the refusal dialog. Two builds with the
        // same versionName can carry 4.5.2 or a custom 4.7 template; without this line a
        // "wrong engine version" report is impossible to diagnose from a screenshot.
        android.util.Log.i(
            "RPGForgeGodot4",
            "module v" + com.rpgforge.module.godot4.BuildConfig.VERSION_NAME +
                " · engine " + BundleCompat.ENGINE_LABEL +
                " · max pack 4." + BundleCompat.MAX_MINOR +
                " · unrestricted=" + BundleCompat.UNRESTRICTED
        )

        val gameTitle = intent.getStringExtra("rf_game_title")?.takeIf { it.isNotBlank() } ?: "Godot 4 Game"
        val gameDir = intent.getStringExtra("rf_game_dir").orEmpty()
        val entryFile = intent.getStringExtra("rf_entry_file").orEmpty()
        val coverPath = intent.getStringExtra("rf_cover_path").orEmpty()
        val moduleVersion = intent.getStringExtra("rf_module_version") ?: "v1.0.0"
        val preferredRenderer = intent.getStringExtra("rf_godot_renderer") ?: "opengl3"

        // user:// (saves, settings) -> RPGForge/Saves/<Game Name>
        val savesRoot = com.rpgforge.app.core.storage.RpgForgeStorage
            .gameSavesDir(this, gameTitle, gameDir)
        runCatching { savesRoot.mkdirs() }


        val cheatArgs = com.rpgforge.app.engine.shared.GodotCheatEngine.buildCheatCliArgs(
            com.rpgforge.app.engine.shared.GodotCheatEngine.loadRuntimeConfig(this, gameDir)
        )

        when (val target = GodotPackExtractor.resolveTarget(gameDir, entryFile)) {
            is GodotPackExtractor.LaunchTarget.MainPack -> {
                val cmdArgs = (listOf(
                    "--use_apk_expansion",
                    "--main-pack",
                    target.pckPath,
                    "--rendering-driver",
                    preferredRenderer,
                    "--fullscreen"
                ) + cheatArgs).toTypedArray()
                startRuntime(cmdArgs, gameTitle, gameDir, entryFile, coverPath, moduleVersion, preferredRenderer)
            }
            is GodotPackExtractor.LaunchTarget.ProjectDir -> {
                val cmdArgs = (listOf(
                    "--use_apk_expansion",
                    "--path",
                    target.dirPath,
                    "--rendering-driver",
                    preferredRenderer,
                    "--fullscreen"
                ) + cheatArgs).toTypedArray()
                startRuntime(cmdArgs, gameTitle, gameDir, entryFile, coverPath, moduleVersion, preferredRenderer)
            }
            is GodotPackExtractor.LaunchTarget.Error -> {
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
        preferredRenderer: String
    ) {
        launchedRuntime = true
        val runIntent = Intent(this, Godot4RuntimeActivity::class.java).apply {
            putExtra(GodotActivity.EXTRA_COMMAND_LINE_PARAMS, cmdArgs)
            putExtra("rf_game_title", gameTitle)
            putExtra("rf_game_dir", gameDir)
            putExtra("rf_entry_file", entryFile)
            putExtra("rf_cover_path", coverPath)
            putExtra("rf_module_version", moduleVersion)
            putExtra("rf_godot_renderer", preferredRenderer)
        }
        startActivity(runIntent)
        finish()
    }

    private fun showStoragePermissionDialog() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Storage Access Required")
            .setMessage("Grant 'All Files Access' to RPGForge Godot 4 Module once so it can load PC .pck and .exe game files directly from storage.")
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
