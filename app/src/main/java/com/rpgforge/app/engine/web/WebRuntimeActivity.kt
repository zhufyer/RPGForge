package com.rpgforge.app.engine.web

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.rpgforge.app.core.model.ScreenRotationMode
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.RpgForgeStorage
import com.rpgforge.app.core.storage.SettingsStore
import com.rpgforge.app.engine.shared.FrameGenEngine
import com.rpgforge.app.engine.shared.FrameGenMode
import com.rpgforge.app.engine.shared.FrameGenStats
import com.rpgforge.app.engine.shared.PerformanceMonitor
import com.rpgforge.app.ui.ingame.CustomizableGamepadOverlay
import com.rpgforge.app.ui.ingame.ExitGameConfirmDialog
import com.rpgforge.app.ui.ingame.FloatingGamepadButton
import com.rpgforge.app.ui.ingame.FloatingGgButton
import com.rpgforge.app.ui.ingame.FloatingHideHudButton
import com.rpgforge.app.ui.ingame.GameGuardianOverlayDialog
import com.rpgforge.app.ui.ingame.GameStartingOverlay
import com.rpgforge.app.ui.ingame.GamepadLayoutConfig
import com.rpgforge.app.ui.ingame.HiddenHudRestoreEdge
import com.rpgforge.app.ui.ingame.InGameMenuPopup
import com.rpgforge.app.ui.ingame.LiveFrameGenHud
import com.rpgforge.app.ui.ingame.VisualKeyboardOverlay
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.RpgForgeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import java.io.File

/**
 * Isolated `:engine_web` process Activity for RPG Maker MV & MZ.
 * - True immersive fullscreen (notification bar & system bars completely hidden).
 * - Back button & edge swipe-back always ask confirmation before exiting.
 * - JoiPlay-style customizable virtual gamepad (drag/resize/add any PC key on alignment grid)
 *   + toggleable on-screen Visual Keyboard (QWERTY + F1-F12).
 */
class WebRuntimeActivity : ComponentActivity() {

    private var webView: WebView? = null
    private var requestHandler: VirtualWebRequestHandler? = null
    private var nwjsBridge: NwjsNodeBridge? = null
    private val runtimeLogs = mutableStateListOf<String>()

    private var readyToLoad by mutableStateOf(false)
    private var bootError by mutableStateOf<String?>(null)
    private var bootStatus by mutableStateOf("Preparing game runtime...")
    private var menuOpen by mutableStateOf(false)
    private var ggOpen by mutableStateOf(false)
    private var hudHidden by mutableStateOf(false)
    private var ggSpeed by mutableStateOf(1.0f)
    private var ggIconOpacity by mutableStateOf(0.88f)
    private var showTouchControls by mutableStateOf(true)
    private var showVisualKeyboard by mutableStateOf(false)
    private var editGamepadMode by mutableStateOf(false)
    private var showExitConfirm by mutableStateOf(false)
    private var compatOptions by mutableStateOf(WebCompatOptions())
    private var rotationMode by mutableStateOf(ScreenRotationMode.LANDSCAPE)
    private var frameGenMode by mutableStateOf(FrameGenMode.OFF)
    private var showFpsHud by mutableStateOf(false)
    private var liveFgStats by mutableStateOf(FrameGenStats())

    // Live device telemetry for the Game-Turbo panel header. Sampled once a second by
    // PerformanceMonitor; FPS comes from the engine itself, never from a guess.
    private var telemetry by mutableStateOf(PerformanceMonitor.Snapshot())
    private var perfMonitor: PerformanceMonitor? = null
    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private var savedGamepadConfig by mutableStateOf(GamepadLayoutConfig.defaultConfig())
    private var compatSaveDir: File? = null
    private var activeGamepadConfig by mutableStateOf(GamepadLayoutConfig.defaultConfig())

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        enableImmersiveMode()

        val settingsStore = SettingsStore(this)
        frameGenMode = FrameGenMode.fromCode(settingsStore.frameGenMode)
        showFpsHud = settingsStore.showFpsHud
        FrameGenEngine.applyHighRefreshRate(this, frameGenMode)

        val gameTitle = intent.getStringExtra(EXTRA_TITLE) ?: "RPG Maker Game"
        val rawRootPath = intent.getStringExtra(EXTRA_ROOT_PATH) ?: run { finish(); return }
        val engineLabel = intent.getStringExtra(EXTRA_ENGINE_LABEL) ?: "MZ"
        val coverImagePath = intent.getStringExtra(EXTRA_COVER_PATH)
        // RPG Maker MV/MZ store saves in window.localStorage. Point the engine at the
        // shared RPGForge/Saves/<Game> folder and mirror the WebView localStorage there.
        var savesDir = intent.getStringExtra(EXTRA_SAVE_DIR)
            ?.takeIf { it.isNotBlank() }?.let { File(it) }
            ?: RpgForgeStorage.gameSavesDir(this, gameTitle, rawRootPath)
        savesDir.mkdirs()
        compatSaveDir = savesDir
        val defaultNwjsShim = intent.getBooleanExtra(EXTRA_NWJS_SHIM, true)
        val defaultErrorGuard = intent.getBooleanExtra(EXTRA_ERROR_GUARD, true)
        val defaultAssetGuard = intent.getBooleanExtra(EXTRA_ASSET_GUARD, true)
        val defaultForceCanvas = intent.getBooleanExtra(EXTRA_FORCE_CANVAS, false)
        showTouchControls = intent.getBooleanExtra(EXTRA_SHOW_GAMEPAD, true)

        val compatPrefs = getSharedPreferences("rpgforge_compat_prefs", Context.MODE_PRIVATE)
        val compatPrefix = "g_${rawRootPath.lowercase().hashCode().toUInt().toString(16)}_"
        val strict = compatPrefs.getBoolean(compatPrefix + "strict", false)
        compatOptions = WebCompatOptions(
            nwjsShim = compatPrefs.getBoolean(compatPrefix + "nwjs", defaultNwjsShim),
            // Strict mode overrides the guards: no transparent PNG / silent WAV substitution
            // and no exception shielding, so a broken game shows its real error.
            errorGuard = if (strict) false else compatPrefs.getBoolean(compatPrefix + "err_guard", defaultErrorGuard),
            missingAssetGuard = if (strict) false else compatPrefs.getBoolean(compatPrefix + "asset_guard", defaultAssetGuard),
            forceCanvas = compatPrefs.getBoolean(compatPrefix + "force_canvas", defaultForceCanvas),
            strict = strict
        )

        // Load THIS game's own independent saved keymap!
        val loadedLayout = GamepadLayoutConfig.load(this, rawRootPath)
        savedGamepadConfig = loadedLayout
        activeGamepadConfig = loadedLayout

        val controller = WebLiveController(
            webViewProvider = { webView },
            onRestart = { webView?.loadUrl(requestHandler?.entryUrl ?: "https://${VirtualWebRequestHandler.BASE_DOMAIN}/index.html") },
            onExit = { exitCleanly() },
            onFrameGenModeChanged = { mode ->
                frameGenMode = mode
                settingsStore.frameGenMode = mode.code
                FrameGenEngine.applyHighRefreshRate(this, mode)
            }
        )

        setContent {
            RpgForgeTheme {
                // Intercept system Back button & edge swipe-back gesture
                BackHandler(enabled = true) {
                    when {
                        editGamepadMode -> {
                            activeGamepadConfig = savedGamepadConfig
                            editGamepadMode = false
                        }
                        showVisualKeyboard -> showVisualKeyboard = false
                        ggOpen -> ggOpen = false
                        menuOpen -> menuOpen = false
                        else -> showExitConfirm = true
                    }
                }

                LaunchedEffect(rawRootPath) {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val targetDir = File(rawRootPath)
                            val resolvedRoot = resolveWebRoot(targetDir, maxDepth = 2)
                                ?: run {
                                    val foundList = targetDir.listFiles()
                                        ?.sortedBy { it.name.lowercase() }
                                        ?.take(12)
                                        ?.joinToString(", ") { if (it.isDirectory) "${it.name}/" else it.name }
                                        .orEmpty()
                                    val extraHint = if (foundList.isNotBlank()) "\n\nFiles seen: $foundList" else ""
                                    error(
                                        "No runnable HTML, js/data folder, or packed NW.js/EVB archive found inside:\n$rawRootPath$extraHint\n\n" +
                                            "If this is an RPG Maker VX Ace / XP / Ren'Py / Godot game, remove & re-import it so the updated detector picks its native engine."
                                    )
                                }

                            bootStatus = "Starting runtime (${resolvedRoot.name})..."
                            // If a Persian translation patch is applied, serve the patched
                            // data files from RPGForge/Patches/<Game>/patch.
                            val patchOverride = runCatching {
                                com.rpgforge.app.core.patch.GamePatchEngine
                                    .activeDataDir(this@WebRuntimeActivity, gameTitle, rawRootPath)
                            }.getOrNull()
                            if (patchOverride != null) {
                                runOnUiThread {
                                    runtimeLogs.add("[PATCH] serving patched data from ${patchOverride.absolutePath}")
                                }
                            }
                            val vfs = CaseInsensitiveVfs(resolvedRoot, overrideDir = patchOverride)
                            vfs.warmCriticalDirs()

                            requestHandler = VirtualWebRequestHandler(
                                context = applicationContext,
                                vfs = vfs,
                                compat = compatOptions,
                                onMissingAsset = { line ->
                                    runOnUiThread {
                                        if (runtimeLogs.size > 150) runtimeLogs.removeAt(0)
                                        runtimeLogs.add(line)
                                    }
                                }
                            )

                            nwjsBridge = NwjsNodeBridge(
                                gameRoot = resolvedRoot,
                                vfs = vfs,
                                onRuntimeLog = { line ->
                                    runOnUiThread {
                                        if (runtimeLogs.size > 120) runtimeLogs.removeAt(0)
                                        runtimeLogs.add(line)
                                    }
                                },
                                onExitRequested = { runOnUiThread { showExitConfirm = true } }
                            )
                            true
                        }
                    }

                    result.fold(
                        onSuccess = { readyToLoad = true },
                        onFailure = { err ->
                            bootError = "${err.javaClass.simpleName}: ${err.message ?: "Unknown error"}"
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ComposeColor.Black)
                ) {
                    val errorMsg = bootError

                    when {
                        errorMsg != null -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "Unable to Launch Game",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(18.dp))
                                Button(
                                    onClick = { exitCleanly() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = M3Primary,
                                        contentColor = M3OnPrimary
                                    )
                                ) {
                                    Text("Back to Library")
                                }
                            }
                        }

                        !readyToLoad -> {
                            GameStartingOverlay(
                                gameTitle = gameTitle,
                                statusText = bootStatus,
                                moduleId = EngineModuleId.RPGMAKER,
                                coverImagePath = coverImagePath
                            )
                        }

                        else -> {
                            // Fullscreen Edge-to-Edge WebView with explicit MATCH_PARENT
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        setBackgroundColor(Color.BLACK)
                                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                                        settings.apply {
                                            javaScriptEnabled = true
                                            domStorageEnabled = true
                                            mediaPlaybackRequiresUserGesture = false
                                            allowFileAccess = true
                                            allowContentAccess = true
                                            cacheMode = WebSettings.LOAD_NO_CACHE
                                            useWideViewPort = true
                                            loadWithOverviewMode = false
                                            setSupportZoom(false)
                                            builtInZoomControls = false
                                            displayZoomControls = false
                                            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                        }
                                        nwjsBridge?.let { addJavascriptInterface(it, "RPGForgeFS") }
                                        compatSaveDir?.let { dir ->
                                            addJavascriptInterface(WebSaveBridge(dir), "RPGForgeSave")
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldInterceptRequest(
                                                view: WebView?,
                                                request: WebResourceRequest?
                                            ): WebResourceResponse? {
                                                val req = request ?: return null
                                                return requestHandler?.intercept(req)
                                            }

                                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                                super.onPageStarted(view, url, favicon)
                                                if (compatSaveDir != null) {
                                                    view?.evaluateJavascript(WebSaveBridge.mirrorScript(), null)
                                                }
                                            }

                                            override fun onReceivedError(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                                error: WebResourceError?
                                            ) {
                                                if (request?.isForMainFrame == true) {
                                                    bootError = "WebView failed (${error?.errorCode}): ${error?.description}"
                                                }
                                            }
                                        }
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                                                if (runtimeLogs.size > 120) runtimeLogs.removeAt(0)
                                                runtimeLogs.add("[${msg.messageLevel()}] ${msg.message()}")
                                                return true
                                            }
                                        }
                                        loadUrl(requestHandler?.entryUrl ?: "https://${VirtualWebRequestHandler.BASE_DOMAIN}/index.html")
                                        webView = this
                                    }
                                }
                            )

                            // Customizable JoiPlay-style Touch Gamepad + Visual Grid Remap Editor (per-game!)
                            if ((showTouchControls || editGamepadMode) && !menuOpen && (!hudHidden || editGamepadMode)) {
                                CustomizableGamepadOverlay(
                                    config = activeGamepadConfig,
                                    editMode = editGamepadMode,
                                    onConfigChange = { activeGamepadConfig = it },
                                    onSaveEdit = { updated ->
                                        savedGamepadConfig = updated
                                        activeGamepadConfig = updated
                                        GamepadLayoutConfig.save(this@WebRuntimeActivity, rawRootPath, updated)
                                        editGamepadMode = false
                                        enableImmersiveMode()
                                    },
                                    onCancelEdit = {
                                        activeGamepadConfig = savedGamepadConfig
                                        editGamepadMode = false
                                        enableImmersiveMode()
                                    },
                                    onKeyAction = { keyCode, pressed ->
                                        controller.sendVirtualKey(keyCode, pressed)
                                    }
                                )
                            }

                            // On-screen Visual Keyboard (QWERTY / Numbers / F1-F12)
                            if (showVisualKeyboard && !editGamepadMode && !menuOpen) {
                                VisualKeyboardOverlay(
                                    onKeyAction = { keyCode, pressed ->
                                        controller.sendVirtualKey(keyCode, pressed)
                                    },
                                    onClose = { showVisualKeyboard = false }
                                )
                            }

                            // Live FPS & Frame-Gen HUD + automatic Frame-Gen activation once game boots
                            LaunchedEffect(readyToLoad, frameGenMode, showFpsHud) {
                                if (!readyToLoad) return@LaunchedEffect
                                delay(900)
                                controller.setFrameGenMode(frameGenMode)
                                while (showFpsHud || frameGenMode != FrameGenMode.OFF) {
                                    liveFgStats = controller.getFrameGenStats()
                                    delay(800)
                                }
                            }

                            if (showFpsHud && !menuOpen && !editGamepadMode && !hudHidden) {
                                LiveFrameGenHud(
                                    stats = liveFgStats,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(start = 12.dp, top = 10.dp)
                                )
                            }

                            // Pure Hexagonal 3-Line Menu Button + Separate GG Button + Hide-HUD Button
                            val ggScope = rememberCoroutineScope()
                            if (!menuOpen && !ggOpen && !editGamepadMode) {
                                if (hudHidden) {
                                    HiddenHudRestoreEdge(onRestoreHud = { hudHidden = false })
                                } else {
                                    FloatingGamepadButton(onClick = {
                                        webView?.clearFocus()
                                        menuOpen = true
                                    })
                                    FloatingGgButton(
                                        currentSpeed = ggSpeed,
                                        opacity = ggIconOpacity,
                                        onOpenGgWindow = {
                                            webView?.clearFocus()
                                            ggOpen = true
                                        },
                                        onSpeedChange = { spd ->
                                            ggSpeed = spd
                                            ggScope.launch { controller.setGameSpeed(spd) }
                                        }
                                    )
                                    FloatingHideHudButton(onHideHud = {
                                        hudHidden = true
                                        android.widget.Toast.makeText(
                                            this@WebRuntimeActivity,
                                            "HUD hidden — tap right edge to restore",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    })
                                }
                            }

                            // Dedicated GameGuardian 4-Tab Floating Window
                            if (ggOpen) {
                                GameGuardianOverlayDialog(
                                    gameTitle = gameTitle,
                                    engineLabel = "$engineLabel · WebRuntime",
                                    controller = controller,
                                    currentSpeed = ggSpeed,
                                    ggOpacity = ggIconOpacity,
                                    onSpeedChange = { spd ->
                                        ggSpeed = spd
                                        ggScope.launch { controller.setGameSpeed(spd) }
                                    },
                                    onOpacityChange = { ggIconOpacity = it },
                                    onDismiss = {
                                        ggOpen = false
                                        enableImmersiveMode()
                                    }
                                )
                            }

                            // Menu-to-Menu Material 3 Pure AMOLED Popup
                            if (menuOpen) {
                                InGameMenuPopup(
                                    gameTitle = gameTitle,
                                    telemetry = telemetry,
                                    onBoost = {
                                        val msg = perfMonitor?.trimOwnMemory()
                                            ?: "Boost unavailable"
                                        telemetry = perfMonitor?.last ?: telemetry
                                        msg
                                    },
                                    engineLabel = "$engineLabel · WebRuntime",
                                    controller = controller,
                                    rotationMode = rotationMode,
                                    touchControlsVisible = showTouchControls,
                                    visualKeyboardVisible = showVisualKeyboard,
                                    runtimeLogs = runtimeLogs,
                                    frameGenMode = frameGenMode,
                                    showFpsHud = showFpsHud,
                                    onFrameGenModeChange = { mode ->
                                        frameGenMode = mode
                                        settingsStore.frameGenMode = mode.code
                                        FrameGenEngine.applyHighRefreshRate(this@WebRuntimeActivity, mode)
                                    },
                                    onToggleFpsHud = { enabled ->
                                        showFpsHud = enabled
                                        settingsStore.showFpsHud = enabled
                                    },
                                    onRotationChange = { mode ->
                                        rotationMode = mode
                                        applyRotation(mode)
                                    },
                                    onToggleTouchControls = { showTouchControls = it },
                                    onToggleVisualKeyboard = { showVisualKeyboard = it },
                                    compatOptions = compatOptions,
                                    onUpdateCompatOptions = { updated ->
                                        compatOptions = updated
                                        compatPrefs.edit()
                                            .putBoolean(compatPrefix + "nwjs", updated.nwjsShim)
                                            .putBoolean(compatPrefix + "err_guard", updated.errorGuard)
                                            .putBoolean(compatPrefix + "asset_guard", updated.missingAssetGuard)
                                            .putBoolean(compatPrefix + "force_canvas", updated.forceCanvas)
                                            .putBoolean(compatPrefix + "strict", updated.strict)
                                            .apply()
                                        recreate()
                                    },
                                    onOpenRemapEditor = {
                                        showTouchControls = true
                                        showVisualKeyboard = false
                                        hudHidden = false
                                        editGamepadMode = true
                                    },
                                    onHideHud = {
                                        hudHidden = true
                                        android.widget.Toast.makeText(
                                            this@WebRuntimeActivity,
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

                            // Confirmation dialog on Back button / Swipe-Back gesture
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
        }
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveMode()
        if (perfMonitor == null) {
            perfMonitor = PerformanceMonitor(this).also { m ->
                // FPS from the frame-gen telemetry the runtime already publishes
                m.fpsProvider = { liveFgStats.outputFps.takeIf { it > 0 } ?: liveFgStats.baseFps }
                m.start()
            }
            uiHandler.removeCallbacks(telemetryTicker)
            uiHandler.postDelayed(telemetryTicker, 900L)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveMode()
    }

    private fun resolveWebRoot(dir: File, maxDepth: Int = 2): File? {
        if (!dir.exists() || !dir.isDirectory) return null
        val children = dir.listFiles() ?: return null

        // 1. Check package.json "main" HTML (e.g. "www/index.html", "app/game.html")
        children.firstOrNull { it.isFile && it.name.equals("package.json", ignoreCase = true) }?.let { pkg ->
            runCatching {
                val mainRel = org.json.JSONObject(pkg.readText(Charsets.UTF_8)).optString("main").trim()
                if (mainRel.endsWith(".html", ignoreCase = true) || mainRel.endsWith(".htm", ignoreCase = true)) {
                    val mainFile = File(dir, mainRel)
                    if (mainFile.isFile) return mainFile.parentFile ?: dir
                }
            }
        }

        // 2. Direct HTML entry (index.html, index.htm, game.html, main.html, or any *.html)
        val directHtml = children.firstOrNull {
            it.isFile && (
                it.name.equals("index.html", ignoreCase = true) ||
                    it.name.equals("index.htm", ignoreCase = true) ||
                    it.name.equals("game.html", ignoreCase = true) ||
                    it.name.equals("main.html", ignoreCase = true)
                )
        } ?: children.firstOrNull {
            it.isFile && (it.name.endsWith(".html", ignoreCase = true) || it.name.endsWith(".htm", ignoreCase = true))
        }
        if (directHtml != null) return dir

        // 3. HTML-less RPG Maker MV/MZ folder directly containing js/rmmz_core.js, js/rpg_core.js, or data/System.json
        if (hasWebRpgMarkers(dir)) return dir

        // 4. Standard www/ subfolder (HTML or HTML-less MV/MZ markers)
        val wwwDir = children.firstOrNull { it.isDirectory && it.name.equals("www", ignoreCase = true) }
        if (wwwDir != null) {
            resolveWebRoot(wwwDir, maxDepth = 0)?.let { return it }
        }

        // 5. Auto-extract package.nw, *.evb, or packed Windows .exe (NW.js offset-aware ZIP or Enigma Virtual Box EVB\0)
        val cacheRoot = File(filesDir, "rf_nw_cache")
        val packedCandidates = children.filter { f ->
            f.isFile && (
                f.name.equals("package.nw", ignoreCase = true) ||
                    f.name.endsWith(".evb", ignoreCase = true) ||
                    (f.name.endsWith(".exe", ignoreCase = true) && !f.name.contains("unins", ignoreCase = true) && f.length() >= 128_000L)
                )
        }.sortedByDescending {
            when {
                it.name.equals("package.nw", ignoreCase = true) -> 4
                it.name.equals("game.exe", ignoreCase = true) -> 3
                it.name.endsWith(".evb", ignoreCase = true) -> 2
                else -> 1
            }
        }

        for (pkgArchive in packedCandidates) {
            if (PackedExeExtractor.isPackedWebArchive(pkgArchive)) {
                val extracted = PackedExeExtractor.extractToCache(pkgArchive, cacheRoot) { status ->
                    runOnUiThread { bootStatus = status }
                }
                if (extracted != null) {
                    return resolveWebRoot(extracted, maxDepth = 1) ?: extracted
                }
            }
        }

        // 6. Recurse into nested subdirectories (handles double-wrapped ZIP/RAR extractions)
        if (maxDepth > 0) {
            val subDirs = children.filter {
                it.isDirectory && !it.name.startsWith(".") &&
                    it.name.lowercase() !in setOf("locales", "swiftshader", "save", "saves", "audio", "img", "movies", "fonts", "icon")
            }.sortedBy { it.name.lowercase() }
            for (sub in subDirs) {
                resolveWebRoot(sub, maxDepth = maxDepth - 1)?.let { return it }
            }
        }
        return null
    }

    private fun hasWebRpgMarkers(dir: File): Boolean {
        val jsDir = dir.listFiles()?.firstOrNull { it.isDirectory && it.name.equals("js", ignoreCase = true) }
        if (jsDir != null) {
            val jsNames = jsDir.listFiles()?.map { it.name.lowercase() }.orEmpty()
            if ("rmmz_core.js" in jsNames || "rpg_core.js" in jsNames || "main.js" in jsNames) return true
        }
        val dataDir = dir.listFiles()?.firstOrNull { it.isDirectory && it.name.equals("data", ignoreCase = true) }
        if (dataDir != null && dataDir.listFiles()?.any { it.name.equals("System.json", ignoreCase = true) } == true) {
            return true
        }
        return false
    }

    private fun applyRotation(mode: ScreenRotationMode) {
        requestedOrientation = when (mode) {
            ScreenRotationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            ScreenRotationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ScreenRotationMode.REVERSE_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            ScreenRotationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        webView?.postDelayed({
            webView?.evaluateJavascript("window.dispatchEvent(new Event('resize'));", null)
        }, 220)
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
        webView?.destroy()
        finishAndRemoveTask()
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    private val telemetryTicker = object : Runnable {
        override fun run() {
            perfMonitor?.let { telemetry = it.last }
            uiHandler.postDelayed(this, 900L)
        }
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(telemetryTicker)
        perfMonitor?.stop()
        perfMonitor = null
        webView?.destroy()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_ROOT_PATH = "extra_root_path"
        private const val EXTRA_ENGINE_LABEL = "extra_engine_label"
        private const val EXTRA_NWJS_SHIM = "extra_nwjs_shim"
        private const val EXTRA_ERROR_GUARD = "extra_error_guard"
        private const val EXTRA_ASSET_GUARD = "extra_asset_guard"
        private const val EXTRA_FORCE_CANVAS = "extra_force_canvas"
        private const val EXTRA_SHOW_GAMEPAD = "extra_show_gamepad"
        private const val EXTRA_COVER_PATH = "extra_cover_path"
        private const val EXTRA_SAVE_DIR = "extra_save_dir"

        fun createIntent(
            context: Context,
            title: String,
            rootPath: String,
            engineLabel: String,
            nwjsShim: Boolean,
            showGamepad: Boolean,
            errorGuard: Boolean = true,
            missingAssetGuard: Boolean = true,
            forceCanvas: Boolean = false,
            coverPath: String? = null,
            saveDir: String? = null
        ): Intent = Intent(context, WebRuntimeActivity::class.java).apply {
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_ROOT_PATH, rootPath)
            putExtra(EXTRA_ENGINE_LABEL, engineLabel)
            putExtra(EXTRA_NWJS_SHIM, nwjsShim)
            putExtra(EXTRA_ERROR_GUARD, errorGuard)
            putExtra(EXTRA_ASSET_GUARD, missingAssetGuard)
            putExtra(EXTRA_FORCE_CANVAS, forceCanvas)
            putExtra(EXTRA_SHOW_GAMEPAD, showGamepad)
            if (!coverPath.isNullOrBlank()) putExtra(EXTRA_COVER_PATH, coverPath)
            if (!saveDir.isNullOrBlank()) putExtra(EXTRA_SAVE_DIR, saveDir)
        }
    }
}
