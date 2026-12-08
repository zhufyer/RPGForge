package com.rpgforge.app.engine.rgss

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.rememberCoroutineScope
import com.rpgforge.app.core.model.ScreenRotationMode
import com.rpgforge.app.ui.ingame.CustomizableGamepadOverlay
import com.rpgforge.app.ui.ingame.ExitGameConfirmDialog
import com.rpgforge.app.ui.ingame.FloatingGamepadButton
import com.rpgforge.app.ui.ingame.FloatingGgButton
import com.rpgforge.app.ui.ingame.FloatingHideHudButton
import com.rpgforge.app.ui.ingame.GameGuardianOverlayDialog
import com.rpgforge.app.ui.ingame.GamepadLayoutConfig
import com.rpgforge.app.ui.ingame.HiddenHudRestoreEdge
import com.rpgforge.app.ui.ingame.InGameMenuPopup
import com.rpgforge.app.ui.ingame.VisualKeyboardOverlay
import com.rpgforge.app.ui.theme.RpgForgeTheme
import kotlinx.coroutines.launch
import java.io.File
import kotlin.concurrent.thread

/**
 * Isolated `:engine_rgss` process Activity for RPG Maker XP / VX / VX Ace via mkxp-z.
 */
class RgssPlayerActivity : ComponentActivity() {

    private var menuOpen by mutableStateOf(false)
    private var ggOpen by mutableStateOf(false)
    private var hudHidden by mutableStateOf(false)
    private var ggSpeed by mutableStateOf(1.0f)
    private var ggOpacity by mutableStateOf(0.88f)
    private var showTouchControls by mutableStateOf(true)
    private var showVisualKeyboard by mutableStateOf(false)
    private var editGamepadMode by mutableStateOf(false)
    private var showExitConfirm by mutableStateOf(false)
    private var rotationMode by mutableStateOf(ScreenRotationMode.LANDSCAPE)
    private var statusMessage by mutableStateOf("Initializing mkxp-z Ruby 3.1 runtime...")
    private val runtimeLogs = mutableStateListOf<String>()

    private var savedGamepadConfig by mutableStateOf(GamepadLayoutConfig.defaultConfig())
    private var activeGamepadConfig by mutableStateOf(GamepadLayoutConfig.defaultConfig())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        enableImmersiveMode()

        val gameTitle = intent.getStringExtra(EXTRA_TITLE) ?: "RGSS Game"
        val rootPath = intent.getStringExtra(EXTRA_ROOT_PATH) ?: run { finish(); return }
        val engineLabel = intent.getStringExtra(EXTRA_ENGINE_LABEL) ?: "VX Ace"
        showTouchControls = intent.getBooleanExtra(EXTRA_SHOW_GAMEPAD, true)

        val loaded = GamepadLayoutConfig.load(this, rootPath)
        savedGamepadConfig = loaded
        activeGamepadConfig = loaded

        val ipcPort = 19485
        // RPGForge/Saves/<Game Name> — shared layout for every engine.
        val saveDir = com.rpgforge.app.core.storage.RpgForgeStorage
            .gameSavesDir(this, gameTitle, rootPath).apply { mkdirs() }
        val preloadFile = extractPreloadScript()

        val controller = RgssLiveController(
            context = this,
            ipcPort = ipcPort,
            onRestart = { recreate() },
            onExit = { exitCleanly() }
        )

        if (RgssNativeBridge.isCoreAvailable()) {
            statusMessage = "Running $gameTitle on mkxp-z..."
            thread(name = "mkxpz-runner", isDaemon = true) {
                val rc = RgssNativeBridge.launchGame(
                    gameDir = rootPath,
                    saveDir = saveDir.absolutePath,
                    preloadScriptPath = preloadFile.absolutePath,
                    ipcPort = ipcPort
                )
                runOnUiThread {
                    runtimeLogs.add("[RGSS] mkxp-z exited with code $rc")
                    statusMessage = "mkxp-z exited (code $rc)"
                }
            }
        } else {
            val msg = "Native core libmkxpz.so is not yet bundled in jniLibs/arm64-v8a/. " +
                "Preload script (Win32API Shim + Live Cheat IPC) is staged at ${preloadFile.name}. " +
                "Place compiled libmkxpz.so in app/src/main/jniLibs/arm64-v8a/ to boot $engineLabel titles."
            statusMessage = msg
            runtimeLogs.add("[RGSS] $msg")
        }

        setContent {
            RpgForgeTheme {
                BackHandler(enabled = true) {
                    when {
                        editGamepadMode -> {
                            activeGamepadConfig = savedGamepadConfig
                            editGamepadMode = false
                        }
                        showVisualKeyboard -> showVisualKeyboard = false
                        menuOpen -> menuOpen = false
                        else -> showExitConfirm = true
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                var twoFingerFired = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val downCount = event.changes.count { it.pressed }
                                    if (downCount >= 2 && !twoFingerFired) {
                                        twoFingerFired = true
                                        controller.sendVirtualKey(27, true)
                                        controller.sendVirtualKey(27, false)
                                    } else if (downCount == 0) {
                                        twoFingerFired = false
                                    }
                                }
                            }
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = gameTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "$engineLabel · mkxp-z Native Runtime",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    if ((showTouchControls || editGamepadMode) && !menuOpen && (!hudHidden || editGamepadMode)) {
                        CustomizableGamepadOverlay(
                            config = activeGamepadConfig,
                            editMode = editGamepadMode,
                            onConfigChange = { activeGamepadConfig = it },
                            onSaveEdit = { updated ->
                                savedGamepadConfig = updated
                                activeGamepadConfig = updated
                                GamepadLayoutConfig.save(this@RgssPlayerActivity, rootPath, updated)
                                editGamepadMode = false
                                enableImmersiveMode()
                            },
                            onCancelEdit = {
                                activeGamepadConfig = savedGamepadConfig
                                editGamepadMode = false
                                enableImmersiveMode()
                            },
                            onKeyAction = { code, pressed -> controller.sendVirtualKey(code, pressed) }
                        )
                    }

                    if (showVisualKeyboard && !editGamepadMode && !menuOpen) {
                        VisualKeyboardOverlay(
                            onKeyAction = { code, pressed -> controller.sendVirtualKey(code, pressed) },
                            onClose = { showVisualKeyboard = false }
                        )
                    }

                    val ggScope = rememberCoroutineScope()
                    if (!menuOpen && !ggOpen && !editGamepadMode) {
                        if (hudHidden) {
                            HiddenHudRestoreEdge(onRestoreHud = { hudHidden = false })
                        } else {
                            FloatingGamepadButton(onClick = { menuOpen = true })
                            FloatingGgButton(
                                currentSpeed = ggSpeed,
                                opacity = ggOpacity,
                                onOpenGgWindow = { ggOpen = true },
                                onSpeedChange = { spd ->
                                    ggSpeed = spd
                                    ggScope.launch { controller.setGameSpeed(spd) }
                                }
                            )
                            FloatingHideHudButton(onHideHud = {
                                hudHidden = true
                                android.widget.Toast.makeText(
                                    this@RgssPlayerActivity,
                                    "HUD hidden — tap right edge to restore",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            })
                        }
                    }

                    if (ggOpen) {
                        GameGuardianOverlayDialog(
                            gameTitle = gameTitle,
                            engineLabel = "$engineLabel · mkxp-z",
                            controller = controller,
                            currentSpeed = ggSpeed,
                            ggOpacity = ggOpacity,
                            onSpeedChange = { spd ->
                                ggSpeed = spd
                                ggScope.launch { controller.setGameSpeed(spd) }
                            },
                            onOpacityChange = { ggOpacity = it },
                            onDismiss = {
                                ggOpen = false
                                enableImmersiveMode()
                            }
                        )
                    }

                    if (menuOpen) {
                        InGameMenuPopup(
                            gameTitle = gameTitle,
                            engineLabel = "$engineLabel · mkxp-z",
                            controller = controller,
                            rotationMode = rotationMode,
                            touchControlsVisible = showTouchControls,
                            visualKeyboardVisible = showVisualKeyboard,
                            runtimeLogs = runtimeLogs,
                            onRotationChange = { mode ->
                                rotationMode = mode
                                requestedOrientation = when (mode) {
                                    ScreenRotationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                                    ScreenRotationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    ScreenRotationMode.REVERSE_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                                    ScreenRotationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                }
                            },
                            onToggleTouchControls = { showTouchControls = it },
                            onToggleVisualKeyboard = { showVisualKeyboard = it },
                            onOpenRemapEditor = {
                                showTouchControls = true
                                showVisualKeyboard = false
                                hudHidden = false
                                editGamepadMode = true
                            },
                            onHideHud = {
                                hudHidden = true
                                android.widget.Toast.makeText(
                                    this@RgssPlayerActivity,
                                    "HUD hidden — tap right edge to restore",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            },
                            onDismiss = {
                                menuOpen = false
                                enableImmersiveMode()
                            }
                        )
                    }

                    if (showExitConfirm) {
                        ExitGameConfirmDialog(
                            gameTitle = gameTitle,
                            onConfirmExit = {
                                showExitConfirm = false
                                exitCleanly()
                            },
                            onDismiss = {
                                showExitConfirm = false
                                enableImmersiveMode()
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveMode()
    }

    private fun extractPreloadScript(): File {
        val out = File(cacheDir, "rgss_preload.rb")
        runCatching {
            assets.open("runtime/rgss_preload.rb").use { input ->
                out.outputStream().use { input.copyTo(it) }
            }
        }
        return out
    }

    private fun enableImmersiveMode() {
        runCatching {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun exitCleanly() {
        finishAndRemoveTask()
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    companion object {
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_ROOT_PATH = "extra_root_path"
        private const val EXTRA_ENGINE_LABEL = "extra_engine_label"
        private const val EXTRA_SHOW_GAMEPAD = "extra_show_gamepad"

        fun createIntent(
            context: Context,
            title: String,
            rootPath: String,
            engineLabel: String,
            showGamepad: Boolean
        ): Intent = Intent(context, RgssPlayerActivity::class.java).apply {
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_ROOT_PATH, rootPath)
            putExtra(EXTRA_ENGINE_LABEL, engineLabel)
            putExtra(EXTRA_SHOW_GAMEPAD, showGamepad)
        }
    }
}
