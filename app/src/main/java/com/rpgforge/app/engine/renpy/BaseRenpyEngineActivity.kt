package com.rpgforge.app.engine.renpy

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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

    private var loadingOverlay: FrameLayout? = null
    private var quickBarView: View? = null
    private var menuFabView: View? = null
    private var activeDrawerView: View? = null
    private val uiHandler = Handler(Looper.getMainLooper())
    private var presplashHidden = false

    abstract val moduleVersionLabel: String
    abstract val engineShortBadge: String
    abstract val engineAccentHex: String

    override fun onCreate(savedInstanceState: Bundle?) {
        gameDir = intent.getStringExtra(EXTRA_GAME_DIR).orEmpty()
        gameTitle = intent.getStringExtra(EXTRA_GAME_TITLE)?.takeIf { it.isNotBlank() } ?: "Ren'Py Game"
        coverPath = intent.getStringExtra(EXTRA_COVER_PATH).orEmpty()
        rendererPref = intent.getStringExtra(EXTRA_RENDERER) ?: "auto"
        hwVideo = intent.getBooleanExtra(EXTRA_HW_VIDEO, true)
        devConsole = intent.getBooleanExtra(EXTRA_DEV_CONSOLE, true)
        autoSavePause = intent.getBooleanExtra(EXTRA_AUTOSAVE_PAUSE, true)
        isolatedSaves = intent.getBooleanExtra(EXTRA_ISOLATED_SAVES, true)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val privateDir = File(filesDir, "rf_modules/${getModuleSubdir()}")
        if (!File(privateDir, "main.py").isFile || gameDir.isBlank() || !File(gameDir).isDirectory) {
            super.onCreate(savedInstanceState)
            Toast.makeText(
                this,
                if (gameDir.isBlank()) "Game folder missing." else "Module $moduleVersionLabel is not installed.",
                Toast.LENGTH_LONG
            ).show()
            finish()
            return
        }

        super.onCreate(savedInstanceState)
        applyImmersiveFullscreen()
        installRpgForgeOverlays()

        uiHandler.postDelayed({
            if (!presplashHidden && !isFinishing) {
                hideLoadingOverlay()
                checkAndReportStartupError()
            }
        }, 12_000L)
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

        when (rendererPref.lowercase()) {
            "gles2", "gl2" -> nativeSetEnv("RENPY_RENDERER", "gles2")
            "angle" -> nativeSetEnv("RENPY_RENDERER", "angle2")
            "sw" -> nativeSetEnv("RENPY_RENDERER", "sw")
        }
        if (!hwVideo) {
            nativeSetEnv("RENPY_DISABLE_HW_VIDEO", "1")
        }

        runCatching { File(gameDir, "rpgforge_renpy_error.txt").delete() }
    }

    override fun onRenpyPresplashHidden() {
        presplashHidden = true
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
                        onConfirm = { finish() },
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
        android.os.Process.killProcess(android.os.Process.myPid())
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
                onExitConfirmed = { finish() },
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
        if (errFile.isFile && errFile.length() > 0L) showRenpyLogViewer()
    }

    private fun showRenpyLogViewer() {
        val candidates = listOf(
            File(gameDir, "rpgforge_renpy_error.txt"),
            File(gameDir, "traceback.txt"),
            File(gameDir, "log.txt"),
            File(getExternalFilesDir(null), "rpgforge_renpy_error.txt"),
            File(getExternalFilesDir(null), "log.txt")
        )
        val sb = StringBuilder()
        sb.append("Module: $moduleVersionLabel\n")
        sb.append("Game Dir: $gameDir\n")
        sb.append("Module Dir: ${File(filesDir, "rf_modules/${getModuleSubdir()}").absolutePath}\n\n")

        var foundAny = false
        for (f in candidates) {
            if (f.isFile && f.length() > 0L) {
                foundAny = true
                sb.append("=== ${f.name} ===\n")
                val text = runCatching { f.readText() }.getOrDefault("(unreadable)")
                sb.append(if (text.length > 4000) text.takeLast(4000) else text)
                sb.append("\n\n")
            }
        }
        if (!foundAny) sb.append("No Ren'Py error or log files written yet.")

        val scroll = ScrollView(this)
        val tv = TextView(this).apply {
            text = sb.toString()
            setTextColor(Color.parseColor("#E0E4EC"))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextIsSelectable(true)
        }
        scroll.addView(tv)

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Ren'Py Runtime Diagnostics")
            .setView(scroll)
            .setPositiveButton("Close", null)
            .setNeutralButton("Exit Game") { _, _ -> finish() }
            .setOnDismissListener { applyImmersiveFullscreen() }
            .show()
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
