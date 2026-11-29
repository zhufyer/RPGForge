package com.rpgforge.app.engine.renpy

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.rpgforge.app.R
import com.rpgforge.app.core.detector.GameDetector
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.ModuleManager
import com.rpgforge.app.core.storage.SafPathResolver
import com.rpgforge.app.engine.shared.NativeDrawerAction
import com.rpgforge.app.engine.shared.NativeDrawerCallbacks
import com.rpgforge.app.engine.shared.NativeGameOverlayHelper
import org.libsdl.app.SDLActivity
import org.renpy.android.PythonSDLActivity
import java.io.File
import kotlin.math.abs

abstract class BaseRenpyEngineActivity : PythonSDLActivity() {

    private var gameDir: String = ""
    private var gameTitle: String = "Ren'Py Game"
    private var coverPath: String = ""
    private var rendererPref: String = "auto"
    private var hwVideo: Boolean = true
    private var devConsole: Boolean = true
    private var autoSavePause: Boolean = true
    private var isolatedSaves: Boolean = true
    private var forceEngineVersion: Boolean = false

    private var loadingOverlay: FrameLayout? = null
    private var quickBarView: View? = null
    private var menuFabView: View? = null
    private var activeDrawerView: View? = null
    private val uiHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var presplashHidden = false
    @Volatile
    private var showingErrorDialog = false
    private var skipProcessKillOnDestroy = false

    abstract val moduleVersionLabel: String
    abstract val engineShortBadge: String
    abstract val engineAccentHex: String

    private fun resolveGameRootDir(raw: String): File? {
        if (raw.isBlank()) return null
        var f = File(raw)
        if (f.isFile) f = f.parentFile ?: return null
        if (!f.isDirectory) return null
        if (f.name.equals("game", ignoreCase = true) && !File(f, "game").isDirectory) {
            val parent = f.parentFile
            if (parent != null && parent.isDirectory) return parent
        }
        return f
    }

    /**
     * Syncs our latest bundled renpy_main.py bootloader and patches bootstrap.py / loader.py
     * inside the already-extracted module dir so existing installs get the fix immediately.
     */
    private fun syncRenpyBootloader(privateDir: File) {
        runCatching {
            val bundledMain = assets.open("renpy_main.py").bufferedReader().use { it.readText() }
            val targetMain = File(privateDir, "main.py")
            if (!targetMain.isFile || runCatching { targetMain.readText() }.getOrNull() != bundledMain) {
                targetMain.writeText(bundledMain)
            }
            File(privateDir, "main.pyo").delete()
            File(privateDir, "main.pyc").delete()
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to sync renpy_main.py: ${it.message}")
        }

        // Patch renpy/bootstrap.py idempotently (and self-heal any double-patched block from earlier builds)
        runCatching {
            val bs = File(privateDir, "renpy/bootstrap.py")
            if (bs.isFile) {
                val orig = bs.readText()
                val patched = patchBootstrapPySource(orig)
                if (patched != orig) {
                    bs.writeText(patched)
                    File(privateDir, "renpy/bootstrap.pyc").delete()
                    File(privateDir, "renpy/bootstrap.pyo").delete()
                    File(privateDir, "renpy/__pycache__").deleteRecursively()
                }
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to patch bootstrap.py: ${it.message}")
        }

        // Patch renpy/__init__.py so built-in _renpy.__file__ == None never crashes os.path.dirname()
        runCatching {
            val initPy = File(privateDir, "renpy/__init__.py")
            if (initPy.isFile) {
                var src = initPy.readText()
                var changed = false
                val old8 = "if getattr(_renpy, \"__file__\", \"built-in\") != \"built-in\":"
                val new8 = "if getattr(_renpy, \"__file__\", None) not in (None, \"\", \"built-in\"):"
                if (src.contains(old8)) {
                    src = src.replace(old8, new8)
                    changed = true
                }
                val old7 = "if hasattr(_renpy, '__file__') and _renpy.__file__ != \"built-in\":"
                val new7 = "if getattr(_renpy, '__file__', None) not in (None, '', 'built-in'):"
                if (src.contains(old7)) {
                    src = src.replace(old7, new7)
                    changed = true
                }
                if (changed) {
                    initPy.writeText(src)
                    File(privateDir, "renpy/__init__.pyc").delete()
                    File(privateDir, "renpy/__init__.pyo").delete()
                    File(privateDir, "renpy/__pycache__").deleteRecursively()
                }
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to patch renpy/__init__.py: ${it.message}")
        }

        // Guard android.apk.APK calls in renpy/loader.py
        runCatching {
            val ld = File(privateDir, "renpy/loader.py")
            if (ld.isFile) {
                var src = ld.readText()
                var changed = false
                val target8 = "    apks.append(android.apk.APK(prefix=\"assets/x-renpy/x-common/\"))\n"
                if (src.contains(target8) && !src.contains("    try:\n        apks.append(android.apk.APK(prefix=\"assets/x-renpy/x-common/\"))")) {
                    src = src.replace(
                        target8,
                        "    try:\n        apks.append(android.apk.APK(prefix=\"assets/x-renpy/x-common/\"))\n    except Exception:\n        pass\n"
                    )
                    changed = true
                }
                val target7 =
                    "    if renpy.config.renpy_base == renpy.config.basedir:\n" +
                    "        # Read the game data from the APK.\n\n" +
                    "        apks.append(android.apk.APK(prefix='assets/x-game/'))\n" +
                    "        game_apks.append(apks[0])\n\n" +
                    "    apks.append(android.apk.APK(prefix='assets/x-renpy/x-common/'))"
                if (src.contains(target7)) {
                    src = src.replace(
                        target7,
                        "    try:\n" +
                        "        if renpy.config.renpy_base == renpy.config.basedir and not os.environ.get('RPGFORGE_GAME_DIR'):\n" +
                        "            apks.append(android.apk.APK(prefix='assets/x-game/'))\n" +
                        "            game_apks.append(apks[0])\n" +
                        "        apks.append(android.apk.APK(prefix='assets/x-renpy/x-common/'))\n" +
                        "    except Exception:\n" +
                        "        pass"
                    )
                    changed = true
                }
                if (changed) {
                    ld.writeText(src)
                    File(privateDir, "renpy/loader.pyc").delete()
                    File(privateDir, "renpy/loader.pyo").delete()
                    File(privateDir, "renpy/__pycache__").deleteRecursively()
                }
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to patch loader.py: ${it.message}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val rawGameDir = intent.getStringExtra(EXTRA_GAME_DIR).orEmpty()
        gameTitle = intent.getStringExtra(EXTRA_GAME_TITLE)?.takeIf { it.isNotBlank() } ?: "Ren'Py Game"
        coverPath = intent.getStringExtra(EXTRA_COVER_PATH).orEmpty()
        rendererPref = intent.getStringExtra(EXTRA_RENDERER) ?: "auto"
        hwVideo = intent.getBooleanExtra(EXTRA_HW_VIDEO, true)
        devConsole = intent.getBooleanExtra(EXTRA_DEV_CONSOLE, true)
        autoSavePause = intent.getBooleanExtra(EXTRA_AUTOSAVE_PAUSE, true)
        isolatedSaves = intent.getBooleanExtra(EXTRA_ISOLATED_SAVES, true)
        forceEngineVersion = intent.getBooleanExtra(EXTRA_FORCE_ENGINE_VERSION, false)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        // 1. Storage permission preflight (Android 11+ external game directories)
        val isExternalPath = rawGameDir.startsWith("/storage/") || rawGameDir.startsWith("/sdcard/")
        if (isExternalPath && !SafPathResolver.hasFullStorageAccess(this)) {
            super.onCreate(savedInstanceState)
            showStoragePermissionDialog()
            return
        }

        val resolvedRoot = resolveGameRootDir(rawGameDir)
        gameDir = resolvedRoot?.absolutePath ?: rawGameDir

        val privateDir = File(filesDir, "rf_modules/${getModuleSubdir()}")
        if (!File(privateDir, "main.py").isFile || resolvedRoot == null || !resolvedRoot.isDirectory) {
            super.onCreate(savedInstanceState)
            Toast.makeText(
                this,
                if (resolvedRoot == null) "Game folder missing: $rawGameDir" else "Module $moduleVersionLabel is not installed.",
                Toast.LENGTH_LONG
            ).show()
            finish()
            return
        }

        // 2. Verify actual read access on game directory (catches scoped-storage blocks cleanly)
        val probeDir = File(resolvedRoot, "game").takeIf { it.isDirectory } ?: resolvedRoot
        if (probeDir.listFiles() == null) {
            super.onCreate(savedInstanceState)
            showStoragePermissionDialog()
            return
        }

        // 3. Auto-recheck Ren'Py 7 vs 8 mismatch for games imported under older detection logic
        if (!forceEngineVersion) {
            val detected = GameDetector.detectRenpyVersionForRoot(resolvedRoot)
            val thisIsRenpy7 = getModuleSubdir() == EngineModuleId.RENPY_7.dirName
            if (detected == EngineType.RENPY_7 && !thisIsRenpy7 && ModuleManager.isInstalled(this, EngineModuleId.RENPY_7)) {
                Log.i("RPGForgeRenPy", "Auto-routing Ren'Py 7 game to Renpy7EngineActivity: $gameDir")
                skipProcessKillOnDestroy = true
                super.onCreate(savedInstanceState)
                launchAlternateRenpyEngine(targetRenpy7 = true)
                return
            } else if (detected == EngineType.RENPY_8 && thisIsRenpy7 && ModuleManager.isInstalled(this, EngineModuleId.RENPY_8)) {
                Log.i("RPGForgeRenPy", "Auto-routing Ren'Py 8 game to Renpy8EngineActivity: $gameDir")
                skipProcessKillOnDestroy = true
                super.onCreate(savedInstanceState)
                launchAlternateRenpyEngine(targetRenpy7 = false)
                return
            }
        }

        // 4. Keep on-device bootloader & bootstrap.py/loader.py up to date
        syncRenpyBootloader(privateDir)

        val currentEngine = if (getModuleSubdir() == EngineModuleId.RENPY_7.dirName) EngineType.RENPY_7 else EngineType.RENPY_8
        RenpySessionTracker.updateActiveSession(
            context = this,
            moduleLabel = moduleVersionLabel,
            engineType = currentEngine,
            gameTitle = gameTitle,
            gameDir = gameDir
        )

        super.onCreate(savedInstanceState)
        applyImmersiveFullscreen()
        installRpgForgeOverlays()

        uiHandler.postDelayed({
            if (!presplashHidden && !isFinishing && !showingErrorDialog) {
                hideLoadingOverlay()
                checkAndReportStartupError()
            }
        }, 12_000L)
    }

    private fun showStoragePermissionDialog() {
        showingErrorDialog = true
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Storage Access Required")
            .setMessage("RPGForge needs All Files Access to read external Ren'Py game files at:\n$gameDir")
            .setCancelable(false)
            .setPositiveButton("Open Settings") { _, _ ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    } else {
                        startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                        )
                    }
                }
                finish()
            }
            .setNegativeButton("Close") { _, _ -> finish() }
            .show()
    }

    private fun launchAlternateRenpyEngine(targetRenpy7: Boolean) {
        val opts = RenpyLaunchOptions(
            renderer = rendererPref,
            hardwareVideo = hwVideo,
            devConsoleCheats = devConsole,
            autoSaveOnPause = autoSavePause,
            isolatedSaves = isolatedSaves
        )
        val targetIntent = if (targetRenpy7) {
            Renpy7EngineActivity.createIntent(this, gameTitle, gameDir, opts, coverPath.ifBlank { null })
        } else {
            Renpy8EngineActivity.createIntent(this, gameTitle, gameDir, opts, coverPath.ifBlank { null })
        }.apply {
            putExtra(EXTRA_FORCE_ENGINE_VERSION, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(targetIntent)
        finish()
    }

    override fun onPreparePythonExtra(privateDir: File, publicDir: File) {
        Log.i("RPGForgeRenPy", "Injecting env for $gameTitle ($moduleVersionLabel) -> $gameDir")
        nativeSetEnv("RPGFORGE_GAME_DIR", gameDir)
        nativeSetEnv("RPGFORGE_GAME_TITLE", gameTitle)
        nativeSetEnv("RPGFORGE_ISOLATED_SAVES", if (isolatedSaves) "1" else "0")
        nativeSetEnv("RPGFORGE_DEV_CONSOLE", if (devConsole) "1" else "0")
        nativeSetEnv("RPGFORGE_AUTOSAVE_PAUSE", if (autoSavePause) "1" else "0")
        nativeSetEnv("RENPY_PERFORMANCE_TEST", "0")
        nativeSetEnv("RENPY_GL_VSYNC", "1")
        nativeSetEnv("SDL_ANDROID_BLOCK_ON_PAUSE", "0")

        // Android Ren'Py only supports gles2; never pass desktop angle2/gl2/sw!
        nativeSetEnv("RENPY_RENDERER", "gles2")

        if (!hwVideo) {
            nativeSetEnv("RENPY_DISABLE_HW_VIDEO", "1")
        }

        runCatching { File(gameDir, "rpgforge_renpy_error.txt").delete() }
        runCatching { File(publicDir, "rpgforge_renpy_error.txt").delete() }
        runCatching { File(publicDir, "rpgforge_renpy_session.log").delete() }
    }

    override fun reportStartupError(summary: String?, detail: String?) {
        super.reportStartupError(summary, detail)
        RenpySessionTracker.updateActiveSession(
            context = this,
            errorSummary = summary,
            errorDetail = detail
        )
    }

    override fun onNativeMainFinished(exitCode: Int) {
        RenpySessionTracker.updateActiveSession(context = this, exitCode = exitCode)
        val pubErr = File(getExternalFilesDir(null), "rpgforge_renpy_error.txt")
        val gameErr = File(gameDir, "rpgforge_renpy_error.txt")
        val hadStartupError = exitCode != 0 ||
            !presplashHidden ||
            !mLastStartupErrorSummary.isNullOrBlank() ||
            (pubErr.isFile && pubErr.length() > 0L) ||
            (gameErr.isFile && gameErr.length() > 0L)

        if (hadStartupError && !isFinishing) {
            Log.e("RPGForgeRenPy", "Ren'Py exited abnormally (rc=$exitCode, presplashHidden=$presplashHidden)")
            runOnUiThread {
                hideLoadingOverlay()
                showRenpyLogViewer(exitCode = exitCode, isFatalExit = true)
            }
        } else {
            runOnUiThread { finish() }
        }
    }

    override fun onRenpyPresplashHidden() {
        presplashHidden = true
        RenpySessionTracker.markFirstFrameShown(this)
        hideLoadingOverlay()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullscreen()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            val root = mFrameLayout
            if (root != null) {
                if (activeDrawerView != null) {
                    root.removeView(activeDrawerView)
                    activeDrawerView = null
                } else {
                    NativeGameOverlayHelper.showExitConfirmModal(
                        activity = this,
                        hostContainer = root,
                        onConfirm = {
                            RenpySessionTracker.markUserExit(this)
                            finish()
                        },
                        onCancel = { applyImmersiveFullscreen() }
                    )
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
        if (!skipProcessKillOnDestroy) {
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    private fun applyImmersiveFullscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun installRpgForgeOverlays() {
        val root = mFrameLayout ?: return

        // 1. GameFusion-style Blurred Cover Launch Screen
        val overlay = NativeGameOverlayHelper.createLaunchOverlay(
            activity = this,
            gameTitle = gameTitle,
            engineShortTag = engineShortBadge,
            accentHex = engineAccentHex,
            coverPath = coverPath.ifBlank { null },
            fallbackEmblemResId = R.drawable.rpgforge_emblem
        )
        root.addView(overlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        loadingOverlay = overlay

        // 2. Quick Controls Bar (toggled from Glassmorphic Drawer)
        val qBar = buildQuickControlsBar()
        qBar.visibility = View.GONE
        root.addView(
            qBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = dp(12) }
        )
        quickBarView = qBar

        // 3. Draggable Floating Menu Handle
        val fab = buildDraggableMenuPill()
        root.addView(
            fab,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(14)
                marginEnd = dp(14)
            }
        )
        menuFabView = fab
    }

    private fun hideLoadingOverlay() {
        runOnUiThread {
            val ov = loadingOverlay ?: return@runOnUiThread
            ov.animate()
                .alpha(0f)
                .setDuration(280L)
                .withEndAction {
                    mFrameLayout?.removeView(ov)
                    loadingOverlay = null
                }
                .start()
        }
    }

    private fun buildDraggableMenuPill(): View {
        val pill = TextView(this).apply {
            text = "☰  RF"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            alpha = 0.84f
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#CC10161E"))
                setStroke(dp(1), Color.parseColor("#5522D3EE"))
            }
            elevation = dp(8).toFloat()
        }

        var downRawX = 0f
        var downRawY = 0f
        var dX = 0f
        var dY = 0f
        var moved = false

        pill.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dX = v.x - event.rawX
                    dY = v.y - event.rawY
                    moved = false
                    v.alpha = 1f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.rawX - downRawX) > dp(6) || abs(event.rawY - downRawY) > dp(6)) moved = true
                    if (moved) {
                        val parent = v.parent as? View
                        val maxX = (parent?.width ?: 1000) - v.width
                        val maxY = (parent?.height ?: 600) - v.height
                        v.x = (event.rawX + dX).coerceIn(0f, maxX.coerceAtLeast(0).toFloat())
                        v.y = (event.rawY + dY).coerceIn(0f, maxY.coerceAtLeast(0).toFloat())
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.alpha = 0.84f
                    if (!moved) openInGameMenu()
                    true
                }
                else -> false
            }
        }
        return pill
    }

    private fun buildQuickControlsBar(): View {
        val container = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#DF10161E"))
                setStroke(dp(1), Color.parseColor("#33445566"))
            }
        }

        val actions = listOf(
            "Back" to KeyEvent.KEYCODE_PAGE_UP,
            "Menu" to KeyEvent.KEYCODE_ESCAPE,
            "Next" to KeyEvent.KEYCODE_ENTER,
            "Skip" to KeyEvent.KEYCODE_TAB,
            "Auto" to KeyEvent.KEYCODE_A,
            "Hide" to KeyEvent.KEYCODE_H,
            "Q.Save" to KeyEvent.KEYCODE_F5,
            "Q.Load" to KeyEvent.KEYCODE_F9
        )

        actions.forEach { (label, keyCode) ->
            val btn = TextView(this).apply {
                text = label
                setTextColor(Color.parseColor("#E6EAF2"))
                textSize = 11.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setPadding(dp(11), dp(7), dp(11), dp(7))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.parseColor("#1D2632"))
                }
                setOnClickListener { sendSdlKeyTap(keyCode) }
            }
            row.addView(btn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) })
        }
        container.addView(row)
        return container
    }

    private fun sendSdlKeyTap(androidKeyCode: Int) {
        runCatching {
            SDLActivity.onNativeKeyDown(androidKeyCode)
            uiHandler.postDelayed({
                runCatching { SDLActivity.onNativeKeyUp(androidKeyCode) }
            }, 65L)
        }
    }

    private fun openInGameMenu() {
        val root = mFrameLayout ?: return
        activeDrawerView?.let {
            root.removeView(it)
            activeDrawerView = null
            return
        }

        activeDrawerView = NativeGameOverlayHelper.showGlassmorphicDrawer(
            activity = this,
            hostContainer = root,
            callbacks = NativeDrawerCallbacks(
                gameTitle = gameTitle,
                engineLabel = "Ren'Py ($engineShortBadge)",
                moduleVersion = moduleVersionLabel,
                gameDir = gameDir,
                quickBarVisible = { quickBarView?.visibility == View.VISIBLE },
                onToggleQuickBar = { show -> quickBarView?.visibility = if (show) View.VISIBLE else View.GONE },
                onToggleKeyboard = { toggleSoftKeyboard() },
                onShowLogs = { showRenpyLogViewer() },
                onExitConfirmed = {
                    RenpySessionTracker.markUserExit(this)
                    finish()
                },
                onDismissDrawer = {
                    activeDrawerView = null
                    applyImmersiveFullscreen()
                },
                controlActions = listOf(
                    NativeDrawerAction("Game Menu", "Open in-game pause / save menu", "ESC") { sendSdlKeyTap(KeyEvent.KEYCODE_ESCAPE) },
                    NativeDrawerAction("Advance / Confirm", "Next dialogue line or select", "ENTER") { sendSdlKeyTap(KeyEvent.KEYCODE_ENTER) },
                    NativeDrawerAction("Rollback Dialogue", "Step back one scene/line", "PgUp") { sendSdlKeyTap(KeyEvent.KEYCODE_PAGE_UP) },
                    NativeDrawerAction("Toggle Skip", "Fast-forward read text", "TAB") { sendSdlKeyTap(KeyEvent.KEYCODE_TAB) },
                    NativeDrawerAction("Toggle Auto-Read", "Hands-free dialogue advance", "A") { sendSdlKeyTap(KeyEvent.KEYCODE_A) },
                    NativeDrawerAction("Hide / Show UI", "Clean screenshot / CG view", "H") { sendSdlKeyTap(KeyEvent.KEYCODE_H) }
                ),
                settingActions = listOf(
                    NativeDrawerAction("Quick Save", "Save immediately to quick slot", "F5") { sendSdlKeyTap(KeyEvent.KEYCODE_F5) },
                    NativeDrawerAction("Quick Load", "Reload latest quick save", "F9") { sendSdlKeyTap(KeyEvent.KEYCODE_F9) },
                    NativeDrawerAction("Developer Console", "Open live Ren'Py script console", "Shift+O") {
                        SDLActivity.onNativeKeyDown(KeyEvent.KEYCODE_SHIFT_LEFT)
                        SDLActivity.onNativeKeyDown(KeyEvent.KEYCODE_O)
                        uiHandler.postDelayed({
                            SDLActivity.onNativeKeyUp(KeyEvent.KEYCODE_O)
                            SDLActivity.onNativeKeyUp(KeyEvent.KEYCODE_SHIFT_LEFT)
                        }, 80L)
                    }
                )
            )
        )
    }

    private fun toggleSoftKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        val target = mFrameLayout ?: window.decorView
        target.isFocusableInTouchMode = true
        target.requestFocus()
        @Suppress("DEPRECATION")
        imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0)
    }

    private fun checkAndReportStartupError() {
        val errFile = File(gameDir, "rpgforge_renpy_error.txt")
        val pubErr = File(getExternalFilesDir(null), "rpgforge_renpy_error.txt")
        if ((errFile.isFile && errFile.length() > 0L) ||
            (pubErr.isFile && pubErr.length() > 0L) ||
            !mLastStartupErrorSummary.isNullOrBlank()
        ) {
            showRenpyLogViewer(exitCode = -1, isFatalExit = false)
        }
    }

    private fun showRenpyLogViewer(exitCode: Int = 0, isFatalExit: Boolean = false) {
        if (showingErrorDialog && isFatalExit) return
        if (isFatalExit) {
            showingErrorDialog = true
            RenpySessionTracker.markDiagShownInEngine(this)
        }

        val pubDir = getExternalFilesDir(null)
        val candidates = listOf(
            File(pubDir, "rpgforge_renpy_error.txt"),
            File(gameDir, "rpgforge_renpy_error.txt"),
            File(pubDir, "rpgforge_renpy_boot.log"),
            File(pubDir, "rpgforge_renpy_session.log"),
            File(gameDir, "traceback.txt"),
            File(gameDir, "log.txt"),
            File(pubDir, "log.txt")
        )
        val sb = StringBuilder()
        sb.append("Module: $moduleVersionLabel (exitCode=$exitCode)\n")
        sb.append("Game Dir: $gameDir\n")
        sb.append("Module Dir: ${File(filesDir, "rf_modules/${getModuleSubdir()}").absolutePath}\n\n")

        if (!mLastStartupErrorSummary.isNullOrBlank()) {
            sb.append("=== Startup Error ===\n")
            sb.append(mLastStartupErrorSummary).append("\n")
            if (!mLastStartupErrorDetail.isNullOrBlank()) {
                sb.append(mLastStartupErrorDetail).append("\n")
            }
            sb.append("\n")
        }

        var foundAny = !mLastStartupErrorSummary.isNullOrBlank()
        val seenPaths = HashSet<String>()
        for (f in candidates) {
            if (!seenPaths.add(f.absolutePath)) continue
            if (f.isFile && f.length() > 0L) {
                foundAny = true
                sb.append("=== ${f.name} ===\n")
                val text = runCatching { f.readText() }.getOrDefault("(unreadable)")
                sb.append(if (text.length > 4000) text.takeLast(4000) else text)
                sb.append("\n\n")
            }
        }
        if (!foundAny) sb.append("No Ren'Py error or log files written yet.")

        val logReportText = sb.toString()
        val scroll = ScrollView(this)
        val tv = TextView(this).apply {
            text = logReportText
            setTextColor(Color.parseColor("#E0E4EC"))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextIsSelectable(true)
        }
        scroll.addView(tv)

        val thisIsRenpy7 = getModuleSubdir() == EngineModuleId.RENPY_7.dirName
        val altModule = if (thisIsRenpy7) EngineModuleId.RENPY_8 else EngineModuleId.RENPY_7
        val altInstalled = ModuleManager.isInstalled(this, altModule)
        val altLabel = if (thisIsRenpy7) "Try Ren'Py 8" else "Try Ren'Py 7"

        val builder = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (isFatalExit) "Ren'Py Launch Error" else "Ren'Py Runtime Diagnostics")
            .setView(scroll)
            .setCancelable(!isFatalExit)
            .setPositiveButton(if (isFatalExit) "Exit" else "Close") { _, _ ->
                if (isFatalExit) finish()
            }
            .setNegativeButton("Copy Log") { _, _ ->
                runCatching {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("RPGForge Ren'Py Log", logReportText))
                    Toast.makeText(this, "Log copied to clipboard", Toast.LENGTH_SHORT).show()
                }
                if (isFatalExit) finish()
            }

        if (altInstalled) {
            builder.setNeutralButton(altLabel) { _, _ ->
                skipProcessKillOnDestroy = true
                launchAlternateRenpyEngine(targetRenpy7 = !thisIsRenpy7)
            }
        } else if (!isFatalExit) {
            builder.setNeutralButton("Exit Game") { _, _ ->
                RenpySessionTracker.markUserExit(this)
                finish()
            }
        }

        builder.setOnDismissListener {
            if (isFatalExit && !isFinishing) finish() else applyImmersiveFullscreen()
        }
        builder.show()
    }

    companion object {
        const val EXTRA_GAME_DIR = "rpgforge_game_dir"
        const val EXTRA_GAME_TITLE = "rpgforge_game_title"
        const val EXTRA_COVER_PATH = "rpgforge_cover_path"
        const val EXTRA_RENDERER = "rpgforge_renderer"
        const val EXTRA_HW_VIDEO = "rpgforge_hw_video"
        const val EXTRA_DEV_CONSOLE = "rpgforge_dev_console"
        const val EXTRA_AUTOSAVE_PAUSE = "rpgforge_autosave_pause"
        const val EXTRA_ISOLATED_SAVES = "rpgforge_isolated_saves"
        const val EXTRA_FORCE_ENGINE_VERSION = "rpgforge_force_engine_version"

        internal fun patchBootstrapPySource(input: String): String {
            var src = input

            // 1. Self-heal any 2x..Nx double/triple-patched blocks caused by earlier non-idempotent string replace
            val brokenInsert =
                "    if os.path.abspath(basedir) == os.path.abspath(renpy_base):\n" +
                "        sys.path.insert(0, basedir)\n" +
                "    elif basedir not in sys.path:\n" +
                "        sys.path.append(basedir)\n"

            // Unwind arbitrary N-fold nesting inside 8-space indented `sys.path.insert(0, basedir)`
            val corrupt1 = "\n    " + brokenInsert
            while (src.contains(corrupt1)) {
                src = src.replace(corrupt1, "\n        sys.path.insert(0, basedir)\n")
            }
            // Unwind arbitrary N-fold nesting inside 24-space indented `sys.path.insert(0, basedir)`
            val corrupt2 = "\n                    " + brokenInsert
            while (src.contains(corrupt2)) {
                src = src.replace(corrupt2, "\n                        sys.path.insert(0, basedir)\n")
            }

            // 2. Guard os.mkdir(basedir + "/game") on Android
            val oldMkdir =
                "    # Make game/ on Android.\n" +
                "    if renpy.android:\n" +
                "        if not os.path.exists(basedir + \"/game\"):\n" +
                "            os.mkdir(basedir + \"/game\", 0o777)\n"
            val newMkdir =
                "    # Make game/ on Android.\n" +
                "    if renpy.android:\n" +
                "        if not os.path.exists(basedir + \"/game\"):\n" +
                "            try:\n" +
                "                os.mkdir(basedir + \"/game\", 0o777)\n" +
                "            except OSError:\n" +
                "                pass\n"
            if (src.contains(oldMkdir)) {
                src = src.replace(oldMkdir, newMkdir)
            }

            // 3. Idempotent line-anchored patch for first sys.path.insert(0, basedir)
            val oldIns1 = "\n    sys.path.insert(0, basedir)\n"
            val newIns1 = "\n" + brokenInsert
            if (src.contains(oldIns1)) {
                src = src.replace(oldIns1, newIns1)
            }

            // 4. Idempotent patch for reload loop sys.path.insert(0, basedir)
            val oldIns2 =
                "                sys.path = list(original_sys_path)\n" +
                "                if basedir not in sys.path:\n" +
                "                    sys.path.insert(0, basedir)\n"
            val newIns2 =
                "                sys.path = list(original_sys_path)\n" +
                "                if os.path.abspath(basedir) == os.path.abspath(renpy_base):\n" +
                "                    if basedir not in sys.path:\n" +
                "                        sys.path.insert(0, basedir)\n" +
                "                else:\n" +
                "                    if renpy_base not in sys.path:\n" +
                "                        sys.path.insert(0, renpy_base)\n" +
                "                    if basedir not in sys.path:\n" +
                "                        sys.path.append(basedir)\n"
            if (src.contains(oldIns2)) {
                src = src.replace(oldIns2, newIns2)
            }

            return src
        }

        fun populateIntent(
            intent: Intent,
            title: String,
            rootPath: String,
            options: RenpyLaunchOptions,
            coverPath: String? = null
        ): Intent = intent.apply {
            putExtra(EXTRA_GAME_TITLE, title)
            putExtra(EXTRA_GAME_DIR, rootPath)
            if (!coverPath.isNullOrBlank()) putExtra(EXTRA_COVER_PATH, coverPath)
            putExtra(EXTRA_RENDERER, options.renderer)
            putExtra(EXTRA_HW_VIDEO, options.hardwareVideo)
            putExtra(EXTRA_DEV_CONSOLE, options.devConsoleCheats)
            putExtra(EXTRA_AUTOSAVE_PAUSE, options.autoSaveOnPause)
            putExtra(EXTRA_ISOLATED_SAVES, options.isolatedSaves)
        }
    }
}
