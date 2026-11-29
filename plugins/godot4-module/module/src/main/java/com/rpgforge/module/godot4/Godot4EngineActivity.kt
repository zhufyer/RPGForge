package com.rpgforge.module.godot4

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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
import android.widget.TextView
import android.widget.Toast
import com.rpgforge.app.engine.shared.NativeDrawerAction
import com.rpgforge.app.engine.shared.NativeDrawerCallbacks
import com.rpgforge.app.engine.shared.NativeGameOverlayHelper
import org.godotengine.godot.GodotActivity
import kotlin.math.abs

class Godot4EngineActivity : GodotActivity() {

    private var gameTitle: String = "Godot 4 Game"
    private var gameDir: String = ""
    private var entryFile: String = ""
    private var coverPath: String = ""
    private var moduleVersion: String = "godot4-rf01.0"
    private var preferredRenderer: String = "opengl3"

    private var resolvedCmdArgs: MutableList<String> = mutableListOf()
    private var loadingOverlay: FrameLayout? = null
    private var quickBarView: View? = null
    private var activeDrawerView: View? = null
    private var mainLoopStarted = false
    private val uiHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        gameTitle = intent.getStringExtra("rf_game_title")?.takeIf { it.isNotBlank() } ?: "Godot 4 Game"
        gameDir = intent.getStringExtra("rf_game_dir").orEmpty()
        entryFile = intent.getStringExtra("rf_entry_file").orEmpty()
        coverPath = intent.getStringExtra("rf_cover_path").orEmpty()
        moduleVersion = intent.getStringExtra("rf_module_version") ?: "godot4-rf01.0"
        preferredRenderer = intent.getStringExtra("rf_godot_renderer") ?: "opengl3"

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            super.onCreate(savedInstanceState)
            promptStoragePermission()
            return
        }

        when (val target = GodotPackExtractor.resolveTarget(this, gameDir, entryFile)) {
            is GodotPackExtractor.LaunchTarget.MainPack -> {
                resolvedCmdArgs = mutableListOf("--main-pack", target.pckPath, "--rendering-driver", preferredRenderer)
            }
            is GodotPackExtractor.LaunchTarget.ProjectDir -> {
                resolvedCmdArgs = mutableListOf("--path", target.dirPath, "--rendering-driver", preferredRenderer)
            }
            is GodotPackExtractor.LaunchTarget.Error -> {
                super.onCreate(savedInstanceState)
                Toast.makeText(this, target.reason, Toast.LENGTH_LONG).show()
                finish()
                return
            }
        }

        super.onCreate(savedInstanceState)
        applyImmersiveFullscreen()
        installOverlays()

        uiHandler.postDelayed({
            if (!mainLoopStarted && !isFinishing) hideLoadingOverlay()
        }, 12_000L)
    }

    override fun getCommandLine(): MutableList<String> = ArrayList(resolvedCmdArgs)

    override fun onGodotMainLoopStarted() {
        super.onGodotMainLoopStarted()
        mainLoopStarted = true
        uiHandler.postDelayed({ hideLoadingOverlay() }, 350L)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullscreen()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val root = findContentFrame() ?: return
        if (activeDrawerView != null) {
            root.removeView(activeDrawerView)
            activeDrawerView = null
            applyImmersiveFullscreen()
            return
        }
        NativeGameOverlayHelper.showExitConfirmModal(
            activity = this,
            hostContainer = root,
            onConfirm = { finishAndKill() },
            onCancel = { applyImmersiveFullscreen() }
        )
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun finishAndKill() {
        finish()
        uiHandler.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 120L)
    }

    private fun promptStoragePermission() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Storage Access Required")
            .setMessage("Grant All Files Access to RPGForge Godot 4 Module once so it can load PC .pck game files.")
            .setPositiveButton("Open Settings") { _, _ ->
                runCatching {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                }
                finish()
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    private fun findContentFrame(): FrameLayout? = findViewById(android.R.id.content)

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun installOverlays() {
        val root = findContentFrame() ?: return

        val overlay = NativeGameOverlayHelper.createLaunchOverlay(
            activity = this,
            gameTitle = gameTitle,
            engineShortTag = "GD4",
            accentHex = "#38BDF8",
            coverPath = coverPath.ifBlank { null },
            fallbackEmblemResId = R.drawable.ic_module_godot4
        )
        root.addView(overlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        loadingOverlay = overlay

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

        val pill = buildDraggableMenuPill()
        root.addView(
            pill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(14)
                marginEnd = dp(14)
            }
        )
    }

    private fun hideLoadingOverlay() {
        runOnUiThread {
            val ov = loadingOverlay ?: return@runOnUiThread
            ov.animate()
                .alpha(0f)
                .setDuration(280L)
                .withEndAction {
                    findContentFrame()?.removeView(ov)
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
                setStroke(dp(1), Color.parseColor("#5538BDF8"))
            }
            elevation = dp(8).toFloat()
        }

        var downX = 0f
        var downY = 0f
        var dX = 0f
        var dY = 0f
        var moved = false

        pill.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    dX = v.x - event.rawX; dY = v.y - event.rawY
                    moved = false; v.alpha = 1f; true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.rawX - downX) > dp(6) || abs(event.rawY - downY) > dp(6)) moved = true
                    if (moved) {
                        val p = v.parent as? View
                        v.x = (event.rawX + dX).coerceIn(0f, ((p?.width ?: 1000) - v.width).coerceAtLeast(0).toFloat())
                        v.y = (event.rawY + dY).coerceIn(0f, ((p?.height ?: 600) - v.height).coerceAtLeast(0).toFloat())
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.alpha = 0.84f
                    if (!moved) openGlassDrawer()
                    true
                }
                else -> false
            }
        }
        return pill
    }

    private fun buildQuickControlsBar(): View {
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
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
        val keys = listOf(
            "Esc" to KeyEvent.KEYCODE_ESCAPE,
            "Enter" to KeyEvent.KEYCODE_ENTER,
            "Space" to KeyEvent.KEYCODE_SPACE,
            "Up" to KeyEvent.KEYCODE_DPAD_UP,
            "Down" to KeyEvent.KEYCODE_DPAD_DOWN,
            "Left" to KeyEvent.KEYCODE_DPAD_LEFT,
            "Right" to KeyEvent.KEYCODE_DPAD_RIGHT
        )
        keys.forEach { (label, code) ->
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
                setOnClickListener { sendKey(code) }
            }
            row.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
        }
        hs.addView(row)
        return hs
    }

    private fun sendKey(code: Int) {
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        uiHandler.postDelayed({ dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }, 60L)
    }

    private fun openGlassDrawer() {
        val root = findContentFrame() ?: return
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
                engineLabel = "Godot 4.5.2 ($preferredRenderer)",
                moduleVersion = moduleVersion,
                gameDir = gameDir,
                quickBarVisible = { quickBarView?.visibility == View.VISIBLE },
                onToggleQuickBar = { show -> quickBarView?.visibility = if (show) View.VISIBLE else View.GONE },
                onToggleKeyboard = { toggleKeyboard() },
                onShowLogs = {
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Godot 4 Launch Args")
                        .setMessage("Module: $moduleVersion\nRenderer: $preferredRenderer\nArgs: ${resolvedCmdArgs.joinToString(" ")}")
                        .setPositiveButton("OK", null)
                        .show()
                },
                onExitConfirmed = { finishAndKill() },
                onDismissDrawer = {
                    activeDrawerView = null
                    applyImmersiveFullscreen()
                },
                controlActions = listOf(
                    NativeDrawerAction("Pause / Game Menu", "Send Escape key to Godot", "ESC") { sendKey(KeyEvent.KEYCODE_ESCAPE) },
                    NativeDrawerAction("Confirm / Interact", "Send Enter key", "ENTER") { sendKey(KeyEvent.KEYCODE_ENTER) },
                    NativeDrawerAction("Jump / Action", "Send Spacebar key", "SPACE") { sendKey(KeyEvent.KEYCODE_SPACE) }
                ),
                settingActions = listOf(
                    NativeDrawerAction("Switch Renderer: OpenGL ES 3", "Best compatibility for 2D & mobile GPUs", "GL3") {
                        relaunchWithRenderer("opengl3")
                    },
                    NativeDrawerAction("Switch Renderer: Vulkan", "High performance for Forward+ / Mobile 3D", "VK") {
                        relaunchWithRenderer("vulkan")
                    }
                )
            )
        )
    }

    private fun relaunchWithRenderer(nextRenderer: String) {
        val i = Intent(intent).apply { putExtra("rf_godot_renderer", nextRenderer) }
        finish()
        startActivity(i)
    }

    private fun toggleKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        @Suppress("DEPRECATION")
        imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0)
    }

    private fun applyImmersiveFullscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { c ->
                c.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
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
}
