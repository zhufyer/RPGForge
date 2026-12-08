package com.rpgforge.module.godot4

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
import com.rpgforge.app.engine.shared.NativeCustomKeymapOverlay
import com.rpgforge.app.engine.shared.NativeDrawerAction
import com.rpgforge.app.engine.shared.NativeDrawerCallbacks
import com.rpgforge.app.engine.shared.NativeGameGuardianOverlay
import com.rpgforge.app.engine.shared.GodotSaveSync
import com.rpgforge.app.engine.shared.NativeGameOverlayHelper
import com.rpgforge.app.engine.shared.NativeGgEngineBridge
import org.godotengine.godot.GodotActivity
import kotlin.math.abs

/**
 * Isolated `:godot_runtime` Activity running Godot 4 (4.5.2 by default, or a custom
 * 4.6+/4.7 template compiled with disable_path_overrides=no) with `--use_apk_expansion`,
 * RPGForge's blurred-cover launch overlay, and glassmorphic floating right-side in-game panel.
 */
class Godot4RuntimeActivity : GodotActivity() {

    private var gameTitle: String = "Godot 4 Game"
    private var gameDir: String = ""
    private var entryFile: String = ""
    private var coverPath: String = ""
    private var moduleVersion: String = "v1.0.0"
    private var preferredRenderer: String = "opengl3"

    private var passedArgs: List<String> = emptyList()
    private var loadingOverlay: FrameLayout? = null
    private var quickBarView: View? = null
    private var menuFabView: View? = null
    private var hideHudFabView: View? = null
    private var hudRestoreEdgeView: View? = null
    private var hudHidden: Boolean = false
    private var quickBarWasVisibleBeforeHide: Boolean = false
    private var customKeymapOverlay: NativeCustomKeymapOverlay? = null
    private var ggOverlay: NativeGameGuardianOverlay? = null
    private var activeDrawerView: View? = null
    private var mainLoopStarted = false
    private val uiHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        gameTitle = intent.getStringExtra("rf_game_title")?.takeIf { it.isNotBlank() } ?: "Godot 4 Game"
        gameDir = intent.getStringExtra("rf_game_dir").orEmpty()
        entryFile = intent.getStringExtra("rf_entry_file").orEmpty()
        coverPath = intent.getStringExtra("rf_cover_path").orEmpty()
        moduleVersion = intent.getStringExtra("rf_module_version") ?: "v1.0.0"
        preferredRenderer = intent.getStringExtra("rf_godot_renderer") ?: "opengl3"
        passedArgs = intent.getStringArrayExtra(EXTRA_COMMAND_LINE_PARAMS)?.toList().orEmpty()

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        // GodotActivity.onCreate() automatically reads EXTRA_COMMAND_LINE_PARAMS into commandLineParams
        super.onCreate(savedInstanceState)
        // RPGForge/Saves/<Game> -> the engine's user:// folder, so the game boots with
        // the player's saves already in place.
        runCatching { GodotSaveSync.seed(this, gameTitle, gameDir) }
        applyImmersiveFullscreen()
        installOverlays()

        uiHandler.postDelayed({
            if (!mainLoopStarted && !isFinishing) hideLoadingOverlay()
        }, 12_000L)
    }

    override fun getCommandLine(): MutableList<String> {
        val base = super.getCommandLine()
        return if (base.isNotEmpty()) base else passedArgs.toMutableList()
    }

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

    override fun onPause() {
        // Flush saves to RPGForge/Saves/<Game> as soon as the game is backgrounded.
        runCatching { GodotSaveSync.collect(this, gameTitle, gameDir) }
        super.onPause()
    }

    override fun onDestroy() {
        runCatching { GodotSaveSync.collect(this, gameTitle, gameDir) }
        runCatching { customKeymapOverlay?.destroy() }
        customKeymapOverlay = null
        runCatching { ggOverlay?.destroy() }
        ggOverlay = null
        uiHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun finishAndKill() {
        finish()
        uiHandler.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 120L)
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
        menuFabView = pill

        // Universal Per-Game Custom Keymap Overlay & Visual Designer
        customKeymapOverlay = NativeCustomKeymapOverlay(
            activity = this,
            hostContainer = root,
            gameKey = gameDir.ifBlank { gameTitle },
            onKeyEvent = { androidKeyCode, pressed ->
                val action = if (pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
                runCatching { dispatchKeyEvent(KeyEvent(action, androidKeyCode)) }
            }
        )

        // Separate Draggable Hexagonal GameGuardian Button + Full 4-Tab Overlay
        ggOverlay = NativeGameGuardianOverlay(
            activity = this,
            hostContainer = root,
            bridge = object : NativeGgEngineBridge {
                override val gameTitle: String get() = this@Godot4RuntimeActivity.gameTitle
                override val engineLabel: String get() = "Godot ${BundleCompat.ENGINE_LABEL} ($preferredRenderer)"
                override fun setSpeed(multiplier: Float) {
                    Toast.makeText(this@Godot4RuntimeActivity, "Speedhack: ${multiplier}× (apply via Cheat Config if engine locks delta)", Toast.LENGTH_SHORT).show()
                }
                override fun timeJump(seconds: Double) {
                    Toast.makeText(this@Godot4RuntimeActivity, "Time jump +${seconds.toInt()}s", Toast.LENGTH_SHORT).show()
                }
                override fun openConsole() { toggleKeyboard() }
                override fun evalScript(code: String, onResult: (String) -> Unit) {
                    onResult("Use SEARCH / MEMORY tabs for live Godot 4 RAM editing, or Data tab for Cheat Engine.")
                }
                override fun quickActions(): List<Pair<String, () -> Unit>> = listOf(
                    "Open Keymap Editor" to { customKeymapOverlay?.enterEditMode() },
                    "Toggle Keyboard" to { toggleKeyboard() }
                )
            }
        ).also { it.attachFloatingButton() }

        // Compact Draggable Hexagonal Hide-HUD Button + Minimal Right-Edge Restore Tab
        val hideFab = buildDraggableHideHudFab()
        root.addView(
            hideFab,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(122)
                marginEnd = dp(18)
            }
        )
        hideHudFabView = hideFab

        val restoreEdge = NativeGameOverlayHelper.createHiddenHudRestoreEdge(this) {
            setHudHidden(false)
        }.apply { visibility = View.GONE }
        root.addView(restoreEdge)
        hudRestoreEdgeView = restoreEdge
    }

    private fun buildDraggableHideHudFab(): View {
        val btn = NativeGameOverlayHelper.createHideHudButtonView(this)
        var downX = 0f; var downY = 0f; var dX = 0f; var dY = 0f; var moved = false
        btn.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY; dX = v.x - ev.rawX; dY = v.y - ev.rawY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(ev.rawX - downX) > dp(6) || abs(ev.rawY - downY) > dp(6)) moved = true
                    if (moved) {
                        val p = v.parent as? View
                        v.x = (ev.rawX + dX).coerceIn(0f, ((p?.width ?: 1000) - v.width).coerceAtLeast(0).toFloat())
                        v.y = (ev.rawY + dY).coerceIn(0f, ((p?.height ?: 600) - v.height).coerceAtLeast(0).toFloat())
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) setHudHidden(true); true }
                else -> false
            }
        }
        return btn
    }

    private fun setHudHidden(hidden: Boolean) {
        hudHidden = hidden
        if (hidden) {
            quickBarWasVisibleBeforeHide = quickBarView?.visibility == View.VISIBLE
            menuFabView?.visibility = View.GONE
            hideHudFabView?.visibility = View.GONE
            quickBarView?.visibility = View.GONE
            ggOverlay?.setFloatingVisible(false)
            customKeymapOverlay?.setHudSuppressed(true)
            hudRestoreEdgeView?.visibility = View.VISIBLE
            Toast.makeText(this, "HUD hidden — tap right edge to restore", Toast.LENGTH_SHORT).show()
        } else {
            menuFabView?.visibility = View.VISIBLE
            hideHudFabView?.visibility = View.VISIBLE
            if (quickBarWasVisibleBeforeHide) quickBarView?.visibility = View.VISIBLE
            ggOverlay?.setFloatingVisible(true)
            customKeymapOverlay?.setHudSuppressed(false)
            hudRestoreEdgeView?.visibility = View.GONE
        }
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
        val pill = NativeGameOverlayHelper.createMenuPillView(this, "#5538BDF8")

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

    private fun openGlassDrawer(openCheatTab: Boolean = false) {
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
                engineLabel = "Godot ${BundleCompat.ENGINE_LABEL} ($preferredRenderer)",
                moduleVersion = moduleVersion,
                gameDir = gameDir,
                quickBarVisible = { quickBarView?.visibility == View.VISIBLE },
                onToggleQuickBar = { show -> quickBarView?.visibility = if (show) View.VISIBLE else View.GONE },
                onToggleKeyboard = { toggleKeyboard() },
                onShowLogs = {
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Godot 4 Launch Args")
                        .setMessage("Module: $moduleVersion\nRenderer: $preferredRenderer\nArgs: ${passedArgs.joinToString(" ")}")
                        .setPositiveButton("OK", null)
                        .show()
                },
                onExitConfirmed = { finishAndKill() },
                onDismissDrawer = {
                    activeDrawerView = null
                    applyImmersiveFullscreen()
                },
                onHideHud = { setHudHidden(true) },
                controlActions = listOf(
                    NativeDrawerAction(
                        title = "Design Custom Keymap",
                        subtitle = "Add, drag, resize & bind any PC key for this game",
                        badge = "EDIT"
                    ) { customKeymapOverlay?.enterEditMode() },
                    NativeDrawerAction(
                        title = if (customKeymapOverlay?.isVisible() == true) "Hide Custom Keymap" else "Show Custom Keymap",
                        subtitle = "Toggle your per-game custom touch keys overlay",
                        badge = if (customKeymapOverlay?.isVisible() == true) "ON" else "OFF"
                    ) {
                        val next = !(customKeymapOverlay?.isVisible() ?: false)
                        customKeymapOverlay?.setVisible(next)
                    },
                    NativeDrawerAction("Pause / Game Menu", "Send Escape key to Godot 4", "ESC") { sendKey(KeyEvent.KEYCODE_ESCAPE) },
                    NativeDrawerAction("Confirm / Interact", "Send Enter key", "ENTER") { sendKey(KeyEvent.KEYCODE_ENTER) },
                    NativeDrawerAction("Jump / Action", "Send Spacebar key", "SPACE") { sendKey(KeyEvent.KEYCODE_SPACE) }
                ),
                settingActions = listOf(
                    NativeDrawerAction("Switch Renderer: OpenGL ES 3", "Best compatibility for PC exports", "GL3") { relaunchWithRenderer("opengl3") },
                    NativeDrawerAction("Switch Renderer: Vulkan Mobile", "High performance on modern GPUs", "VK") { relaunchWithRenderer("vulkan") }
                ),
                onBuildDataTab = { container, closeDrawer ->
                    com.rpgforge.app.engine.shared.GodotCheatEngine.buildGodotCheatsTab(
                        activity = this,
                        container = container,
                        gameDir = gameDir,
                        onRelaunchWithCheats = { relaunchWithRenderer(preferredRenderer) },
                        closeDrawer = closeDrawer
                    )
                }
            ),
            initialTab = if (openCheatTab) "Data" else "Controls"
        )
    }

    private fun relaunchWithRenderer(nextRenderer: String) {
        val i = Intent(this, Godot4EngineActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("rf_game_title", gameTitle)
            putExtra("rf_game_dir", gameDir)
            putExtra("rf_entry_file", entryFile)
            putExtra("rf_cover_path", coverPath)
            putExtra("rf_module_version", moduleVersion)
            putExtra("rf_godot_renderer", nextRenderer)
        }
        startActivity(i)
        finishAndKill()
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
