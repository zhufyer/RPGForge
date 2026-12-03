package com.rpgforge.app.engine.shared

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.rpgforge.app.ui.ingame.GamepadLayoutConfig
import com.rpgforge.app.ui.ingame.VirtualButtonShape
import com.rpgforge.app.ui.ingame.VirtualKeyButton
import java.util.UUID
import kotlin.math.abs

/**
 * Universal Native Android View Custom Per-Game Keymap Overlay & Visual Grid Designer.
 * Works identically on Ren'Py 8/7 (SDL2) and any native View-based engine without engine restrictions:
 * - Persists independently per-game using GamepadLayoutConfig (shared JSON format across all engines!)
 * - Drag any key or D-Pad anywhere on screen
 * - Add unlimited PC keys (A-Z, 0-9, F1-F12, Arrows, Space, Enter, Esc, Shift, Ctrl, Alt, Tab, PageUp/Dn, etc.)
 * - Resize, change shape, rename label, toggle D-Pad, adjust opacity, or reset!
 */
class NativeCustomKeymapOverlay(
    private val activity: Activity,
    private val hostContainer: FrameLayout,
    private val gameKey: String,
    private val onKeyEvent: (androidKeyCode: Int, pressed: Boolean) -> Unit
) {
    private var rootView: FrameLayout? = null
    private var config: GamepadLayoutConfig = GamepadLayoutConfig.load(activity, gameKey)
    private var savedSnapshot: GamepadLayoutConfig = config
    private var editMode: Boolean = false
    private var visible: Boolean = false
    private var hudSuppressed: Boolean = false
    private var selectedButtonId: String? = null

    fun isVisible(): Boolean = visible
    fun isEditMode(): Boolean = editMode

    fun setHudSuppressed(suppressed: Boolean) {
        hudSuppressed = suppressed
        if (editMode) return
        rootView?.visibility = if (suppressed) View.GONE else View.VISIBLE
    }

    fun setVisible(show: Boolean) {
        visible = show
        if (!show && !editMode) {
            removeView()
        } else {
            rebuild()
        }
    }

    fun enterEditMode() {
        savedSnapshot = config
        editMode = true
        visible = true
        rebuild()
    }

    fun exitEditMode(save: Boolean) {
        if (save) {
            GamepadLayoutConfig.save(activity, gameKey, config)
            savedSnapshot = config
        } else {
            config = savedSnapshot
        }
        editMode = false
        selectedButtonId = null
        if (visible) rebuild() else removeView()
    }

    fun destroy() {
        removeView()
    }

    private fun removeView() {
        rootView?.let { hostContainer.removeView(it) }
        rootView = null
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), activity.resources.displayMetrics).toInt()

    private fun dpF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, activity.resources.displayMetrics)

    private fun rebuild() {
        removeView()
        if (!visible && !editMode) return

        val container = FrameLayout(activity).apply {
            isClickable = editMode
            isFocusable = editMode
            if (editMode) {
                setBackgroundColor(Color.parseColor("#88050508"))
            }
        }

        if (editMode) {
            container.addView(
                AlignmentGridView(activity),
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
        }

        // Wait until laid out so fractional coordinates map cleanly to exact screen dimensions
        val dm = activity.resources.displayMetrics
        val screenW = (hostContainer.width.takeIf { it > 0 } ?: dm.widthPixels).toFloat()
        val screenH = (hostContainer.height.takeIf { it > 0 } ?: dm.heightPixels).toFloat()

        // 1. Optional 4-Way D-Pad
        if (config.dpadVisible) {
            val dpadView = buildDpadView(screenW, screenH)
            container.addView(dpadView)
        }

        // 2. All Custom Buttons (unlimited!)
        config.buttons.forEach { btn ->
            val btnView = buildCustomKeyView(btn, screenW, screenH)
            container.addView(btnView)
        }

        // 3. Visual Editor Toolbar & Selected Button Inspector
        if (editMode) {
            container.addView(
                buildEditToolbar(),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL
                ).apply { topMargin = dp(10) }
            )

            selectedButtonId?.let { selId ->
                config.buttons.firstOrNull { it.id == selId }?.let { selBtn ->
                    container.addView(
                        buildButtonInspectorBar(selBtn),
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                        ).apply { bottomMargin = dp(12) }
                    )
                }
            }
        }

        // Insert behind floating FABs when playing, or on top when editing
        if (editMode) {
            hostContainer.addView(
                container,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
        } else {
            val insertIdx = (hostContainer.childCount - 2).coerceAtLeast(1).coerceAtMost(hostContainer.childCount)
            hostContainer.addView(
                container,
                insertIdx,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
        }
        rootView = container
    }

    private fun buildDpadView(screenW: Float, screenH: Float): View {
        val totalSize = (dp(126) * config.dpadScale).toInt()
        val dpad = FrameLayout(activity).apply {
            alpha = if (editMode) 0.95f else config.opacity
            x = (config.dpadX * screenW - totalSize * 0.5f).coerceIn(0f, (screenW - totalSize).coerceAtLeast(0f))
            y = (config.dpadY * screenH - totalSize * 0.5f).coerceIn(0f, (screenH - totalSize).coerceAtLeast(0f))
            layoutParams = FrameLayout.LayoutParams(totalSize, totalSize)
        }

        val btnSz = (totalSize * 0.34f).toInt()
        fun addArrow(label: String, keyCode: Int, layoutGravity: Int) {
            val tv = TextView(activity).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 13f
                setTextColor(Color.WHITE)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                background = makeKeyDrawable(pressed = false, selected = false, pill = false)
                if (!editMode) {
                    setOnTouchListener { v, ev ->
                        when (ev.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                v.background = makeKeyDrawable(pressed = true, selected = false, pill = false)
                                onKeyEvent(keyCode, true)
                                true
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                v.background = makeKeyDrawable(pressed = false, selected = false, pill = false)
                                onKeyEvent(keyCode, false)
                                true
                            }
                            else -> true
                        }
                    }
                }
            }
            dpad.addView(tv, FrameLayout.LayoutParams(btnSz, btnSz, layoutGravity))
        }

        addArrow("▲", KeyEvent.KEYCODE_DPAD_UP, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        addArrow("▼", KeyEvent.KEYCODE_DPAD_DOWN, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        addArrow("◀", KeyEvent.KEYCODE_DPAD_LEFT, Gravity.START or Gravity.CENTER_VERTICAL)
        addArrow("▶", KeyEvent.KEYCODE_DPAD_RIGHT, Gravity.END or Gravity.CENTER_VERTICAL)

        if (editMode) {
            var dX = 0f
            var dY = 0f
            dpad.setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        dX = v.x - ev.rawX
                        dY = v.y - ev.rawY
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val nx = (ev.rawX + dX).coerceIn(0f, (screenW - totalSize).coerceAtLeast(0f))
                        val ny = (ev.rawY + dY).coerceIn(0f, (screenH - totalSize).coerceAtLeast(0f))
                        v.x = nx
                        v.y = ny
                        config = config.copy(
                            dpadX = ((nx + totalSize * 0.5f) / screenW).coerceIn(0.06f, 0.92f),
                            dpadY = ((ny + totalSize * 0.5f) / screenH).coerceIn(0.10f, 0.90f)
                        )
                        true
                    }
                    else -> true
                }
            }
        }
        return dpad
    }

    private fun buildCustomKeyView(btn: VirtualKeyButton, screenW: Float, screenH: Float): View {
        val isPill = btn.shape == VirtualButtonShape.PILL
        val wPx = if (isPill) dp((btn.sizeDp * 1.45f).toInt()) else dp(btn.sizeDp)
        val hPx = if (isPill) dp((btn.sizeDp * 0.72f).toInt()) else dp(btn.sizeDp)
        val isSel = editMode && selectedButtonId == btn.id
        val androidKey = jsKeyCodeToAndroid(btn.keyCode)

        val tv = TextView(activity).apply {
            text = btn.label
            gravity = Gravity.CENTER
            textSize = if (btn.label.length > 4) 9.5f else 11.5f
            maxLines = 1
            setTextColor(if (isSel) Color.parseColor("#060609") else Color.WHITE)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            alpha = if (editMode) 0.95f else config.opacity
            background = makeKeyDrawable(pressed = false, selected = isSel, pill = isPill)
            x = (btn.xFraction * screenW - wPx * 0.5f).coerceIn(0f, (screenW - wPx).coerceAtLeast(0f))
            y = (btn.yFraction * screenH - hPx * 0.5f).coerceIn(0f, (screenH - hPx).coerceAtLeast(0f))
            layoutParams = FrameLayout.LayoutParams(wPx, hPx)
        }

        if (editMode) {
            var downX = 0f
            var downY = 0f
            var dX = 0f
            var dY = 0f
            var dragged = false
            tv.setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX
                        downY = ev.rawY
                        dX = v.x - ev.rawX
                        dY = v.y - ev.rawY
                        dragged = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (abs(ev.rawX - downX) > dp(4) || abs(ev.rawY - downY) > dp(4)) dragged = true
                        if (dragged) {
                            val nx = (ev.rawX + dX).coerceIn(0f, (screenW - wPx).coerceAtLeast(0f))
                            val ny = (ev.rawY + dY).coerceIn(0f, (screenH - hPx).coerceAtLeast(0f))
                            v.x = nx
                            v.y = ny
                            val xf = ((nx + wPx * 0.5f) / screenW).coerceIn(0.04f, 0.96f)
                            val yf = ((ny + hPx * 0.5f) / screenH).coerceIn(0.06f, 0.94f)
                            config = config.copy(
                                buttons = config.buttons.map { if (it.id == btn.id) it.copy(xFraction = xf, yFraction = yf) else it }
                            )
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!dragged) {
                            selectedButtonId = if (selectedButtonId == btn.id) null else btn.id
                            rebuild()
                        }
                        true
                    }
                    else -> true
                }
            }
        } else {
            tv.setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.background = makeKeyDrawable(pressed = true, selected = false, pill = isPill)
                        onKeyEvent(androidKey, true)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.background = makeKeyDrawable(pressed = false, selected = false, pill = isPill)
                        onKeyEvent(androidKey, false)
                        true
                    }
                    else -> true
                }
            }
        }
        return tv
    }

    private fun buildEditToolbar(): View {
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(2f)
                setColor(Color.parseColor("#F00A0A0F"))
                setStroke(dp(1), Color.parseColor("#4A4A56"))
            }
        }

        fun addToolBtn(label: String, primary: Boolean = false, onClick: () -> Unit) {
            val tv = TextView(activity).apply {
                text = label
                textSize = 10.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(if (primary) Color.parseColor("#060609") else Color.WHITE)
                setPadding(dp(9), dp(6), dp(9), dp(6))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(2f)
                    setColor(Color.parseColor(if (primary) "#FFFFFF" else "#161620"))
                    setStroke(dp(1), Color.parseColor(if (primary) "#FFFFFF" else "#3A3A48"))
                }
                setOnClickListener { onClick() }
            }
            bar.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(5)
            })
        }

        addToolBtn("+ KEY") { showAddOrRebindKeyDialog(targetButton = null) }
        addToolBtn(if (config.dpadVisible) "D-PAD:ON" else "D-PAD:OFF") {
            config = config.copy(dpadVisible = !config.dpadVisible)
            rebuild()
        }
        addToolBtn("ALPHA ${(config.opacity * 100).toInt()}%") {
            val next = when {
                config.opacity < 0.45f -> 0.60f
                config.opacity < 0.70f -> 0.80f
                config.opacity < 0.90f -> 1.0f
                else -> 0.35f
            }
            config = config.copy(opacity = next)
            rebuild()
        }
        addToolBtn("RESET") {
            config = GamepadLayoutConfig.defaultConfig()
            selectedButtonId = null
            rebuild()
        }
        addToolBtn("CANCEL") { exitEditMode(save = false) }
        addToolBtn("SAVE", primary = true) { exitEditMode(save = true) }

        return bar
    }

    private fun buildButtonInspectorBar(btn: VirtualKeyButton): View {
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(2f)
                setColor(Color.parseColor("#F50A0A0F"))
                setStroke(dp(1), Color.WHITE)
            }
        }

        fun addChip(label: String, danger: Boolean = false, onClick: () -> Unit) {
            val tv = TextView(activity).apply {
                text = label
                textSize = 10.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(Color.parseColor(if (danger) "#FF8888" else "#F6F6FA"))
                setPadding(dp(8), dp(5), dp(8), dp(5))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(2f)
                    setColor(Color.parseColor("#181822"))
                    setStroke(dp(1), Color.parseColor(if (danger) "#884444" else "#3A3A48"))
                }
                setOnClickListener { onClick() }
            }
            bar.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(5)
            })
        }

        addChip("KEY: ${btn.label}") { showAddOrRebindKeyDialog(targetButton = btn) }
        addChip("SIZE −") {
            config = config.copy(buttons = config.buttons.map {
                if (it.id == btn.id) it.copy(sizeDp = (it.sizeDp - 6).coerceAtLeast(34)) else it
            })
            rebuild()
        }
        addChip("SIZE +") {
            config = config.copy(buttons = config.buttons.map {
                if (it.id == btn.id) it.copy(sizeDp = (it.sizeDp + 6).coerceAtMost(88)) else it
            })
            rebuild()
        }
        addChip(if (btn.shape == VirtualButtonShape.PILL) "PILL→SQ" else "SQ→PILL") {
            val ns = if (btn.shape == VirtualButtonShape.PILL) VirtualButtonShape.CIRCLE else VirtualButtonShape.PILL
            config = config.copy(buttons = config.buttons.map { if (it.id == btn.id) it.copy(shape = ns) else it })
            rebuild()
        }
        addChip("DEL", danger = true) {
            config = config.copy(buttons = config.buttons.filterNot { it.id == btn.id })
            selectedButtonId = null
            rebuild()
        }
        return bar
    }

    private fun showAddOrRebindKeyDialog(targetButton: VirtualKeyButton?) {
        val scroll = ScrollView(activity)
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setBackgroundColor(Color.parseColor("#0C0C12"))
        }

        val labelInput = EditText(activity).apply {
            hint = "Optional custom button label (e.g. SKIP, SAVE, JUMP)"
            setText(targetButton?.label ?: "")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7A7A8A"))
            textSize = 13f
        }
        body.addView(labelInput)

        val dialogRef = arrayOfNulls<AlertDialog>(1)

        KEY_CATEGORIES.forEach { (catName, keys) ->
            body.addView(TextView(activity).apply {
                text = catName
                setTextColor(Color.parseColor("#A6A6B4"))
                textSize = 11f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setPadding(0, dp(10), 0, dp(5))
            })

            val hScroll = HorizontalScrollView(activity)
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            keys.forEach { (kLabel, jsCode) ->
                val chip = TextView(activity).apply {
                    text = kLabel
                    textSize = 11f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    setPadding(dp(10), dp(7), dp(10), dp(7))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dpF(2f)
                        setColor(Color.parseColor("#181822"))
                        setStroke(dp(1), Color.parseColor("#3E3E4C"))
                    }
                    setOnClickListener {
                        val finalLabel = labelInput.text.toString().trim().ifEmpty { kLabel }
                        if (targetButton != null) {
                            config = config.copy(buttons = config.buttons.map {
                                if (it.id == targetButton.id) it.copy(label = finalLabel, keyCode = jsCode) else it
                            })
                        } else {
                            val newBtn = VirtualKeyButton(
                                id = UUID.randomUUID().toString(),
                                label = finalLabel,
                                keyCode = jsCode,
                                xFraction = 0.50f,
                                yFraction = 0.50f,
                                sizeDp = 52,
                                shape = if (finalLabel.length > 3) VirtualButtonShape.PILL else VirtualButtonShape.CIRCLE
                            )
                            config = config.copy(buttons = config.buttons + newBtn)
                            selectedButtonId = newBtn.id
                        }
                        dialogRef[0]?.dismiss()
                        rebuild()
                    }
                }
                row.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(6)
                })
            }
            hScroll.addView(row)
            body.addView(hScroll)
        }

        scroll.addView(body)
        dialogRef[0] = AlertDialog.Builder(activity)
            .setTitle(if (targetButton == null) "Add Custom Key" else "Rebind Key (${targetButton.label})")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .show()
    }

    private fun makeKeyDrawable(pressed: Boolean, selected: Boolean, pill: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(if (pill) 3f else 2f)
            setColor(
                when {
                    selected -> Color.WHITE
                    pressed -> Color.parseColor("#66FFFFFF")
                    else -> Color.parseColor("#C80A0A10")
                }
            )
            setStroke(
                dp(1),
                Color.parseColor(if (selected || pressed) "#FFFFFF" else "#88A6A6B4")
            )
        }

    private class AlignmentGridView(activity: Activity) : View(activity) {
        private val paint = Paint().apply {
            color = Color.parseColor("#24FFFFFF")
            strokeWidth = 1f
        }
        override fun onDraw(canvas: Canvas) {
            val step = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 28f, resources.displayMetrics)
            var x = step
            while (x < width) { canvas.drawLine(x, 0f, x, height.toFloat(), paint); x += step }
            var y = step
            while (y < height) { canvas.drawLine(0f, y, width.toFloat(), y, paint); y += step }
        }
    }

    companion object {
        val KEY_CATEGORIES: List<Pair<String, List<Pair<String, Int>>>> = listOf(
            "ACTIONS & MODIFIERS" to listOf(
                "ENTER" to 13, "SPACE" to 32, "ESC" to 27, "SHIFT" to 16,
                "CTRL" to 17, "ALT" to 18, "TAB" to 9, "BKSP" to 8,
                "PGUP" to 33, "PGDN" to 34, "HOME" to 36, "END" to 35, "DEL" to 46
            ),
            "ARROWS" to listOf(
                "UP" to 38, "DOWN" to 40, "LEFT" to 37, "RIGHT" to 39
            ),
            "LETTERS A–M" to ('A'..'M').map { it.toString() to it.code },
            "LETTERS N–Z" to ('N'..'Z').map { it.toString() to it.code },
            "NUMBERS 0–9" to ('0'..'9').map { it.toString() to it.code },
            "FUNCTION F1–F12" to (1..12).map { "F$it" to (111 + it) }
        )

        fun jsKeyCodeToAndroid(jsCode: Int): Int = when (jsCode) {
            13 -> KeyEvent.KEYCODE_ENTER
            32 -> KeyEvent.KEYCODE_SPACE
            27 -> KeyEvent.KEYCODE_ESCAPE
            16 -> KeyEvent.KEYCODE_SHIFT_LEFT
            17 -> KeyEvent.KEYCODE_CTRL_LEFT
            18 -> KeyEvent.KEYCODE_ALT_LEFT
            9 -> KeyEvent.KEYCODE_TAB
            8 -> KeyEvent.KEYCODE_DEL
            33 -> KeyEvent.KEYCODE_PAGE_UP
            34 -> KeyEvent.KEYCODE_PAGE_DOWN
            35 -> KeyEvent.KEYCODE_MOVE_END
            36 -> KeyEvent.KEYCODE_MOVE_HOME
            46 -> KeyEvent.KEYCODE_FORWARD_DEL
            37 -> KeyEvent.KEYCODE_DPAD_LEFT
            38 -> KeyEvent.KEYCODE_DPAD_UP
            39 -> KeyEvent.KEYCODE_DPAD_RIGHT
            40 -> KeyEvent.KEYCODE_DPAD_DOWN
            in 65..90 -> KeyEvent.KEYCODE_A + (jsCode - 65)
            in 48..57 -> KeyEvent.KEYCODE_0 + (jsCode - 48)
            in 112..123 -> KeyEvent.KEYCODE_F1 + (jsCode - 112)
            else -> KeyEvent.KEYCODE_SPACE
        }
    }
}
