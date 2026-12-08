package com.rpgforge.app.engine.shared

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Callbacks allowing NativeGameGuardianOverlay to bridge into any native engine
 * (Ren'Py 8/7 via HTTP bridge, Godot 4/3, etc.) alongside raw C++17 /proc/self/mem RAM scanning!
 */
interface NativeGgEngineBridge {
    val gameTitle: String
    val engineLabel: String
    fun setSpeed(multiplier: Float)
    fun timeJump(seconds: Double)
    fun openConsole()
    fun evalScript(code: String, onResult: (String) -> Unit)
    fun quickActions(): List<Pair<String, () -> Unit>> = emptyList()
}

/**
 * Separate Draggable Floating Monochrome Hex GameGuardian Button + Complete 4-Tab GameGuardian Window
 * for Native View engines (Ren'Py 8 & 7, Godot 4 & 3):
 * - Tap floating GG hex icon -> opens full 4-tab GameGuardian Overlay (SEARCH · SAVED · MEMORY · SPEED)
 * - Long-press floating GG hex icon -> toggles compact Floating Speedhack Bar (« 1× »)
 * - Runs full C++17 /proc/self/mem scanner (Auto/Dword/Float/Qword/Double/Word/Byte/XOR,
 *   Group Search v1;v2::size, Range min~max, Fuzzy Unknown/Changed/Inc/Dec/+Δ/-Δ,
 *   All 4 Freeze Modes =/↑/↓/↔, Batch Edit-All + Step, Real Hex Memory Editor!)
 */
class NativeGameGuardianOverlay(
    private val activity: Activity,
    private val hostContainer: FrameLayout,
    private val bridge: NativeGgEngineBridge
) {
    private val uiHandler = Handler(Looper.getMainLooper())
    private val ioExec = Executors.newSingleThreadExecutor()

    private var fabContainer: LinearLayout? = null
    private var speedBarView: LinearLayout? = null
    private var speedValueTv: TextView? = null
    private var dialogOverlay: FrameLayout? = null

    private var currentSpeed = 1.0f
    private var regionMask = NativeMemoryScanner.REG_DEFAULT
    private var selectedType = "DWORD"
    private var selectedCond = NativeMemoryScanner.COND_EXACT
    private var lastQuery = ""
    private var lastResponse = ScannerResponse()
    private var activeTab = "SEARCH" // SEARCH | SAVED | MEMORY | SPEED
    private var memBaseAddr = 0L
    private var memCells: List<MemoryCellRow> = emptyList()
    private var ggOpacity = 0.90f

    private val speedSteps = listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f, 3.0f, 5.0f, 10.0f)

    fun attachFloatingButton() {
        detachFloatingButton()

        val wrapper = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = ggOpacity
        }

        // Compact GameGuardian Floating Speedhack Bar (hidden until long-press on GG button!)
        val speedBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = box("#EE08080D", "#5A5A68")
        }
        val slowBtn = TextView(activity).apply {
            text = " « "
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setOnClickListener {
                val idx = speedSteps.indexOfLast { it < currentSpeed - 0.01f }.coerceAtLeast(0)
                applySpeed(speedSteps[idx])
            }
        }
        val spdTv = TextView(activity).apply {
            text = "1×"
            setTextColor(Color.WHITE)
            textSize = 11.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(4), 0, dp(4), 0)
            setOnLongClickListener { applySpeed(1.0f); true }
        }
        val fastBtn = TextView(activity).apply {
            text = " » "
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setOnClickListener {
                val idx = speedSteps.indexOfFirst { it > currentSpeed + 0.01f }.let { if (it == -1) speedSteps.lastIndex else it }
                applySpeed(speedSteps[idx])
            }
        }
        speedBar.addView(slowBtn)
        speedBar.addView(spdTv)
        speedBar.addView(fastBtn)
        speedBarView = speedBar
        speedValueTv = spdTv

        val ggBtn = NativeGameOverlayHelper.createGgFloatingButtonView(activity)

        wrapper.addView(speedBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(6)
        })
        wrapper.addView(ggBtn, LinearLayout.LayoutParams(dp(38), dp(38)))

        // Draggable touch + Tap (open GG) + Long-press (toggle Speedhack bar)
        var downRawX = 0f
        var downRawY = 0f
        var dX = 0f
        var dY = 0f
        var moved = false
        var longPressed = false
        val longPressRunnable = Runnable {
            if (!moved) {
                longPressed = true
                speedBar.visibility = if (speedBar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }

        ggBtn.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dX = wrapper.x - event.rawX
                    dY = wrapper.y - event.rawY
                    moved = false
                    longPressed = false
                    uiHandler.postDelayed(longPressRunnable, 480L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.rawX - downRawX) > dp(6) || abs(event.rawY - downRawY) > dp(6)) {
                        moved = true
                        uiHandler.removeCallbacks(longPressRunnable)
                    }
                    if (moved) {
                        val maxX = (hostContainer.width - wrapper.width).coerceAtLeast(0).toFloat()
                        val maxY = (hostContainer.height - wrapper.height).coerceAtLeast(0).toFloat()
                        wrapper.x = (event.rawX + dX).coerceIn(0f, maxX)
                        wrapper.y = (event.rawY + dY).coerceIn(0f, maxY)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    uiHandler.removeCallbacks(longPressRunnable)
                    if (!moved && !longPressed && event.actionMasked == MotionEvent.ACTION_UP) {
                        openWindow()
                    }
                    true
                }
                else -> false
            }
        }

        hostContainer.addView(
            wrapper,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                topMargin = dp(56)
                marginStart = dp(8)
            }
        )
        wrapper.visibility =
            if (isFloatingButtonEnabled()) View.VISIBLE else View.GONE
        fabContainer = wrapper
    }

    fun detachFloatingButton() {
        fabContainer?.let { hostContainer.removeView(it) }
        fabContainer = null
    }

    /** Persisted per-app preference: hide the floating cheat button entirely. */
    fun isFloatingButtonEnabled(): Boolean =
        activity.getSharedPreferences("rpgforge_gg_prefs", android.content.Context.MODE_PRIVATE)
            .getBoolean("floating_button", true)

    fun setFloatingButtonEnabled(enabled: Boolean) {
        activity.getSharedPreferences("rpgforge_gg_prefs", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("floating_button", enabled).apply()
        setFloatingVisible(enabled)
    }

    fun setFloatingVisible(visible: Boolean) {
        fabContainer?.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun destroy() {
        closeWindow()
        detachFloatingButton()
        runCatching { ioExec.shutdownNow() }
    }

    private fun applySpeed(spd: Float) {
        currentSpeed = spd
        val lbl = "${if (spd == spd.toInt().toFloat()) spd.toInt() else spd}×"
        speedValueTv?.text = lbl
        bridge.setSpeed(spd)
    }

    fun openWindow() {
        if (dialogOverlay != null) {
            closeWindow()
            return
        }
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#7A000000"))
            isClickable = true
            isFocusable = true
            setOnClickListener { closeWindow() }
        }

        val dm = activity.resources.displayMetrics
        val winW = (dm.widthPixels * 0.92f).toInt().coerceIn(dp(320), dp(620))
        val winH = (dm.heightPixels * 0.92f).toInt()

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = box("#F208080D", "#4A4A56")
        }

        // Top Header
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#FF101018"))
            setPadding(dp(12), dp(8), dp(10), dp(8))
        }
        val titleCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val titleTv = TextView(activity).apply {
            text = "GG // ${bridge.gameTitle}"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
        }
        val statusTv = TextView(activity).apply {
            text = "${bridge.engineLabel} · PID ${android.os.Process.myPid()} · ${lastResponse.totalMatches} matches"
            setTextColor(Color.parseColor("#8E8E9E"))
            textSize = 10f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        titleCol.addView(titleTv)
        titleCol.addView(statusTv)
        header.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val closeTv = TextView(activity).apply {
            text = " ✕ "
            setTextColor(Color.WHITE)
            textSize = 14f
            background = box("#181824", "#323242")
            setPadding(dp(6), dp(3), dp(6), dp(3))
            setOnClickListener { closeWindow() }
        }
        header.addView(closeTv)
        card.addView(header)

        // 4-Tab Bar
        val tabBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#FF0C0C12"))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val scroll = ScrollView(activity).apply { isVerticalScrollBarEnabled = false }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        scroll.addView(body)

        val tabButtons = mutableListOf<Pair<String, TextView>>()

        fun renderTab() {
            statusTv.text = "${bridge.engineLabel} · PID ${android.os.Process.myPid()} · ${lastResponse.totalMatches} matches"
            tabButtons.forEach { (id, tv) ->
                val sel = id == activeTab
                tv.setTextColor(if (sel) Color.parseColor("#060609") else Color.WHITE)
                tv.background = box(if (sel) "#FFFFFF" else "#161621", if (sel) "#FFFFFF" else "#323242")
            }
            body.removeAllViews()
            when (activeTab) {
                "SEARCH" -> buildSearchTab(body, statusTv) { renderTab() }
                "SAVED" -> buildSavedTab(body, statusTv) { renderTab() }
                "MEMORY" -> buildMemoryTab(body, statusTv) { renderTab() }
                "SPEED" -> buildSpeedTab(body, statusTv) { renderTab() }
            }
        }

        listOf("SEARCH", "SAVED", "MEMORY", "SPEED").forEachIndexed { idx, tabId ->
            val tv = TextView(activity).apply {
                text = tabId
                gravity = Gravity.CENTER
                textSize = 10.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setPadding(dp(6), dp(7), dp(6), dp(7))
                setOnClickListener { activeTab = tabId; renderTab() }
            }
            tabButtons.add(tabId to tv)
            tabBar.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx > 0) marginStart = dp(5)
            })
        }
        card.addView(tabBar)
        card.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Cheat window is docked to the top-left corner (the same anchor as the
        // in-app menu) so it never covers the middle of the game screen.
        backdrop.setPadding(dp(8), dp(8), 0, dp(8))
        backdrop.addView(card, FrameLayout.LayoutParams(winW, winH, Gravity.TOP or Gravity.START))
        hostContainer.addView(backdrop, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        dialogOverlay = backdrop
        renderTab()
    }

    fun closeWindow() {
        dialogOverlay?.let { hostContainer.removeView(it) }
        dialogOverlay = null
    }

    private fun buildSearchTab(body: LinearLayout, statusTv: TextView, refresh: () -> Unit) {
        // Region chips
        body.addView(makeChipRow(listOf(
            "A:Anon" to ((regionMask and NativeMemoryScanner.REG_ANON) != 0) to {
                regionMask = regionMask xor NativeMemoryScanner.REG_ANON; NativeMemoryScanner.setRegionMask(regionMask); refresh()
            },
            "Ca:Alloc" to ((regionMask and NativeMemoryScanner.REG_C_ALLOC) != 0) to {
                regionMask = regionMask xor NativeMemoryScanner.REG_C_ALLOC; NativeMemoryScanner.setRegionMask(regionMask); refresh()
            },
            "Ch:Heap" to ((regionMask and NativeMemoryScanner.REG_C_HEAP) != 0) to {
                regionMask = regionMask xor NativeMemoryScanner.REG_C_HEAP; NativeMemoryScanner.setRegionMask(regionMask); refresh()
            },
            "Jh:Java" to ((regionMask and NativeMemoryScanner.REG_JAVA_HEAP) != 0) to {
                regionMask = regionMask xor NativeMemoryScanner.REG_JAVA_HEAP; NativeMemoryScanner.setRegionMask(regionMask); refresh()
            },
            "O:Other" to ((regionMask and NativeMemoryScanner.REG_OTHER) != 0) to {
                regionMask = regionMask xor NativeMemoryScanner.REG_OTHER; NativeMemoryScanner.setRegionMask(regionMask); refresh()
            }
        )))

        // Query input
        val input = EditText(activity).apply {
            setText(lastQuery)
            hint = "Value (500) · Range (100~200) · Group (100;50::64)"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7A7A8C"))
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setSingleLine(true)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = box("#0A0A10", "#323242")
        }
        body.addView(input, lpMatch(bottom = 7))

        // Data Type selector
        body.addView(makeChipRow(
            listOf("AUTO", "DWORD", "FLOAT", "QWORD", "DOUBLE", "WORD", "BYTE", "XOR").map { t ->
                (t to (selectedType == t)) to { selectedType = t; lastQuery = input.text.toString(); refresh() }
            }
        ))

        // Condition selector
        body.addView(makeChipRow(listOf(
            "=" to NativeMemoryScanner.COND_EXACT,
            "≠" to NativeMemoryScanner.COND_NOT_EQUAL,
            ">" to NativeMemoryScanner.COND_GREATER,
            "<" to NativeMemoryScanner.COND_LESS,
            "▲ INC" to NativeMemoryScanner.COND_INCREASED,
            "▼ DEC" to NativeMemoryScanner.COND_DECREASED,
            "≠ CHG" to NativeMemoryScanner.COND_CHANGED,
            "≡ SAME" to NativeMemoryScanner.COND_UNCHANGED,
            "+Δ" to NativeMemoryScanner.COND_INC_BY,
            "-Δ" to NativeMemoryScanner.COND_DEC_BY
        ).map { (lbl, code) ->
            (lbl to (selectedCond == code)) to { selectedCond = code; lastQuery = input.text.toString(); refresh() }
        }))

        // Primary actions: NEW SEARCH · REFINE · FUZZY · CLEAR
        val actRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        fun addAct(lbl: String, primary: Boolean, weight: Float, onClick: () -> Unit) {
            val tv = TextView(activity).apply {
                text = lbl
                gravity = Gravity.CENTER
                textSize = 10.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(if (primary) Color.parseColor("#060609") else Color.WHITE)
                background = box(if (primary) "#FFFFFF" else "#181824", if (primary) "#FFFFFF" else "#323242")
                setPadding(dp(6), dp(8), dp(6), dp(8))
                setOnClickListener { onClick() }
            }
            actRow.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply { marginEnd = dp(5) })
        }

        addAct("NEW SEARCH", true, 1.3f) {
            lastQuery = input.text.toString().trim()
            statusTv.text = "Scanning /proc/self/mem…"
            ioExec.execute {
                NativeMemoryScanner.setRegionMask(regionMask)
                val res = NativeMemoryScanner.smartNewScan(lastQuery, NativeMemoryScanner.parseTypeCode(selectedType), selectedCond)
                uiHandler.post { lastResponse = res; refresh() }
            }
        }
        addAct("REFINE", false, 1f) {
            lastQuery = input.text.toString().trim()
            statusTv.text = "Refining…"
            ioExec.execute {
                val res = NativeMemoryScanner.smartRefine(lastQuery, selectedCond)
                uiHandler.post { lastResponse = res; refresh() }
            }
        }
        addAct("FUZZY", false, 0.9f) {
            statusTv.text = "Fuzzy snapshot…"
            ioExec.execute {
                NativeMemoryScanner.setRegionMask(regionMask)
                val res = NativeMemoryScanner.newScan(NativeMemoryScanner.parseTypeCode(selectedType), NativeMemoryScanner.COND_FUZZY, 0.0)
                uiHandler.post { lastResponse = res; refresh() }
            }
        }
        addAct("CLR", false, 0.6f) {
            NativeMemoryScanner.reset()
            lastResponse = ScannerResponse()
            lastQuery = ""
            refresh()
        }
        body.addView(actRow, lpMatch(bottom = 8))

        // Batch Edit-All Row if matches exist
        if (lastResponse.items.isNotEmpty()) {
            val batchRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(6), dp(8), dp(6))
                background = box("#161621", "#4A4A56")
            }
            val valEt = EditText(activity).apply {
                hint = "Edit All Value"
                setTextColor(Color.WHITE)
                setHintTextColor(Color.parseColor("#7A7A8C"))
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                setSingleLine(true)
            }
            val stepEt = EditText(activity).apply {
                hint = "+Step"
                setText("0")
                setTextColor(Color.WHITE)
                setHintTextColor(Color.parseColor("#7A7A8C"))
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                setSingleLine(true)
            }
            val applyBtn = TextView(activity).apply {
                text = "EDIT ALL"
                setTextColor(Color.parseColor("#060609"))
                textSize = 10f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                background = box("#FFFFFF", "#FFFFFF")
                setPadding(dp(8), dp(6), dp(8), dp(6))
                setOnClickListener {
                    val v = valEt.text.toString().trim().toDoubleOrNull() ?: return@setOnClickListener
                    val s = stepEt.text.toString().trim().toDoubleOrNull() ?: 0.0
                    ioExec.execute {
                        val n = NativeMemoryScanner.writeAll(v, s)
                        uiHandler.post { statusTv.text = "Edited $n addresses"; refresh() }
                    }
                }
            }
            batchRow.addView(valEt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f))
            batchRow.addView(stepEt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.6f))
            batchRow.addView(applyBtn)
            body.addView(batchRow, lpMatch(bottom = 8))
        }

        // Results
        if (lastResponse.items.isEmpty()) {
            body.addView(makeHint("Enter a value (or Range 100~200, or Group 100;50::64) and tap NEW SEARCH.\nTap any match to Write, Freeze (= / ↑ / ↓ / ↔), or inspect in MEMORY Editor."))
        } else {
            lastResponse.items.take(50).forEach { entry ->
                body.addView(buildEntryRow(entry, isFrozen = false, statusTv = statusTv, refresh = refresh), lpMatch(bottom = 6))
            }
        }
    }

    private fun buildSavedTab(body: LinearLayout, statusTv: TextView, refresh: () -> Unit) {
        val frozen = NativeMemoryScanner.getFrozenList()
        if (frozen.isEmpty()) {
            body.addView(makeHint("No frozen/saved addresses yet.\nTap FREEZE on any Search or Memory Editor address to lock it continuously."))
            return
        }
        val unfreezeAll = TextView(activity).apply {
            text = "UNFREEZE ALL (${frozen.size})"
            gravity = Gravity.CENTER
            textSize = 10.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = box("#1A1A26", "#4A4A56")
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setOnClickListener {
                frozen.forEach { NativeMemoryScanner.setFreeze(it.rawAddr, it.nativeType, 0.0, it.label, false) }
                refresh()
            }
        }
        body.addView(unfreezeAll, lpMatch(bottom = 8))
        frozen.forEach { entry ->
            body.addView(buildEntryRow(entry, isFrozen = true, statusTv = statusTv, refresh = refresh), lpMatch(bottom = 6))
        }
    }

    private fun buildMemoryTab(body: LinearLayout, statusTv: TextView, refresh: () -> Unit) {
        val navRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val addrEt = EditText(activity).apply {
            setText(if (memBaseAddr != 0L) "0x${memBaseAddr.toULong().toString(16).uppercase()}" else "")
            hint = "Hex Addr (e.g. 0x7A4B1000)"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7A7A8C"))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setSingleLine(true)
            setPadding(dp(8), dp(7), dp(8), dp(7))
            background = box("#0A0A10", "#323242")
        }
        val goBtn = TextView(activity).apply {
            text = "GOTO"
            setTextColor(Color.parseColor("#060609"))
            textSize = 10.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            background = box("#FFFFFF", "#FFFFFF")
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener {
                val parsed = addrEt.text.toString().trim().removePrefix("0x").removePrefix("0X").toLongOrNull(16)
                if (parsed != null) {
                    memBaseAddr = parsed
                    ioExec.execute {
                        memCells = NativeMemoryScanner.readMemoryBlock(parsed, 24)
                        uiHandler.post { refresh() }
                    }
                }
            }
        }
        navRow.addView(addrEt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        navRow.addView(goBtn)
        body.addView(navRow, lpMatch(bottom = 7))

        if (memBaseAddr != 0L) {
            body.addView(makeChipRow(listOf(
                ("−0x40" to false) to { loadMem((memBaseAddr - 0x40).coerceAtLeast(0x1000L), refresh) },
                ("−0x10" to false) to { loadMem((memBaseAddr - 0x10).coerceAtLeast(0x1000L), refresh) },
                ("+0x10" to false) to { loadMem(memBaseAddr + 0x10, refresh) },
                ("+0x40" to false) to { loadMem(memBaseAddr + 0x40, refresh) }
            )))
        }

        if (memCells.isEmpty()) {
            body.addView(makeHint("Tap [MEM] on any Search result or enter a hex address above to inspect & edit raw DWORD/FLOAT/HEX memory."))
        } else {
            memCells.forEach { c ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                    background = box("#161621", "#2E2E3C")
                    setOnClickListener {
                        showQuickEditDialog(c.addrHex, c.rawAddr, NativeMemoryScanner.TYPE_DWORD, c.dword.toString(), statusTv) {
                            loadMem(memBaseAddr, refresh)
                        }
                    }
                }
                row.addView(TextView(activity).apply {
                    text = "${c.addrHex}  ${c.hex}  D:${c.dword}  F:${c.floatStr}"
                    setTextColor(Color.WHITE)
                    textSize = 10.5f
                    typeface = Typeface.MONOSPACE
                })
                body.addView(row, lpMatch(bottom = 4))
            }
        }
    }

    private fun buildSpeedTab(body: LinearLayout, statusTv: TextView, refresh: () -> Unit) {
        body.addView(makeLabel("SPEEDHACK (LONG-PRESS GG ICON FOR QUICK BAR)"))
        body.addView(makeChipRow(speedSteps.map { spd ->
            val lbl = "${if (spd == spd.toInt().toFloat()) spd.toInt() else spd}×"
            (lbl to (abs(currentSpeed - spd) < 0.03f)) to {
                applySpeed(spd)
                statusTv.text = "Speedhack → $lbl"
                refresh()
            }
        }))

        body.addView(makeLabel("TIME JUMP (CLOCK OFFSET)"))
        body.addView(makeChipRow(listOf(
            ("+10s" to false) to { bridge.timeJump(10.0); statusTv.text = "Time jumped +10s" },
            ("+60s" to false) to { bridge.timeJump(60.0); statusTv.text = "Time jumped +60s" },
            ("+5m" to false) to { bridge.timeJump(300.0); statusTv.text = "Time jumped +5m" },
            ("+1h" to false) to { bridge.timeJump(3600.0); statusTv.text = "Time jumped +1h" }
        )))

        body.addView(makeLabel("FREEZE INTERVAL & GG ICON OPACITY"))
        val curInt = NativeMemoryScanner.getFreezeIntervalMs()
        body.addView(makeChipRow(listOf(
            ("50ms" to (curInt == 50L)) to { NativeMemoryScanner.setFreezeIntervalMs(50L); refresh() },
            ("120ms" to (curInt == 120L)) to { NativeMemoryScanner.setFreezeIntervalMs(120L); refresh() },
            ("250ms" to (curInt == 250L)) to { NativeMemoryScanner.setFreezeIntervalMs(250L); refresh() },
            ("Alpha 45%" to (ggOpacity < 0.55f)) to { ggOpacity = 0.45f; fabContainer?.alpha = ggOpacity; refresh() },
            ("Alpha 90%" to (ggOpacity >= 0.55f)) to { ggOpacity = 0.90f; fabContainer?.alpha = ggOpacity; refresh() }
        )))

        val quick = bridge.quickActions()
        if (quick.isNotEmpty()) {
            body.addView(makeLabel("ENGINE QUICK CHEATS & CONSOLE"))
            body.addView(makeChipRow(quick.map { (name, act) -> (name to false) to { act(); statusTv.text = name } }))
        }

        // Direct Console Execution Box
        body.addView(makeLabel("DIRECT SCRIPT / PYTHON EVAL"))
        val cmdRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val cmdEt = EditText(activity).apply {
            hint = "Command (e.g. money = 9999)"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7A7A8C"))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setSingleLine(true)
            setPadding(dp(8), dp(7), dp(8), dp(7))
            background = box("#0A0A10", "#323242")
        }
        val outTv = TextView(activity).apply {
            setTextColor(Color.parseColor("#A6A6B4"))
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(5), 0, 0)
        }
        val runBtn = TextView(activity).apply {
            text = "RUN"
            setTextColor(Color.parseColor("#060609"))
            textSize = 10.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            background = box("#FFFFFF", "#FFFFFF")
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener {
                val c = cmdEt.text.toString().trim()
                if (c.isNotEmpty()) bridge.evalScript(c) { res -> uiHandler.post { outTv.text = res } }
            }
        }
        cmdRow.addView(cmdEt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        cmdRow.addView(runBtn)
        body.addView(cmdRow, lpMatch(bottom = 4))
        body.addView(outTv)
    }

    private fun buildEntryRow(entry: ScannerEntry, isFrozen: Boolean, statusTv: TextView, refresh: () -> Unit): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(7), dp(9), dp(7))
            background = box(if (isFrozen) "#1C1C28" else "#161621", if (isFrozen) "#FFFFFF" else "#2E2E3C")
            setOnClickListener {
                showQuickEditDialog(entry.label, entry.rawAddr, entry.nativeType, entry.value, statusTv, refresh)
            }
        }
        val tag = TextView(activity).apply {
            text = NativeMemoryScanner.typeShortTag(entry.type)
            setTextColor(Color.WHITE)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            background = box("#0A0A10", "#323242")
            setPadding(dp(5), dp(2), dp(5), dp(2))
        }
        val info = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, dp(8), 0) }
        info.addView(TextView(activity).apply {
            text = entry.label
            setTextColor(Color.WHITE)
            textSize = 11.5f
            maxLines = 1
        })
        info.addView(TextView(activity).apply {
            text = if (isFrozen) "${entry.id} · ${NativeMemoryScanner.freezeModeLabel(entry.freezeMode)}" else entry.id
            setTextColor(Color.parseColor("#8E8E9E"))
            textSize = 9.5f
            typeface = Typeface.MONOSPACE
            maxLines = 1
        })
        val valTv = TextView(activity).apply {
            text = entry.value
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, 0, dp(6), 0)
        }
        val memBtn = TextView(activity).apply {
            text = "MEM"
            setTextColor(Color.parseColor("#A6A6B4"))
            textSize = 9f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            background = box("#0A0A10", "#323242")
            setPadding(dp(5), dp(4), dp(5), dp(4))
            setOnClickListener {
                activeTab = "MEMORY"
                loadMem(entry.rawAddr, refresh)
            }
        }
        val fzBtn = TextView(activity).apply {
            text = if (isFrozen) "UNFZ" else "LOCK"
            setTextColor(if (isFrozen) Color.parseColor("#060609") else Color.WHITE)
            textSize = 9f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            background = box(if (isFrozen) "#FFFFFF" else "#0A0A10", if (isFrozen) "#FFFFFF" else "#4A4A56")
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setOnClickListener {
                val v = entry.value.toDoubleOrNull() ?: 0.0
                NativeMemoryScanner.setFreeze(entry.rawAddr, entry.nativeType, v, entry.label, !isFrozen, entry.freezeMode)
                refresh()
            }
        }

        row.addView(tag)
        row.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(valTv)
        row.addView(memBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(4) })
        row.addView(fzBtn)
        return row
    }

    private fun showQuickEditDialog(label: String, addr: Long, type: Int, curVal: String, statusTv: TextView, onDone: () -> Unit) {
        val boxCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(8))
        }
        val et = EditText(activity).apply {
            setText(curVal)
            hint = "New numeric value"
            typeface = Typeface.MONOSPACE
        }
        boxCol.addView(et)

        var chosenFreezeMode = NativeMemoryScanner.FREEZE_NORMAL
        val modes = arrayOf("= Lock Exact", "↑ May Increase (God Mode)", "↓ May Decrease", "↔ Clamp 0..999999")
        val modeBtn = TextView(activity).apply {
            text = "Freeze Mode: ${modes[0]} (tap to cycle)"
            textSize = 12f
            setPadding(0, dp(10), 0, dp(6))
            setOnClickListener {
                chosenFreezeMode = (chosenFreezeMode + 1) % modes.size
                text = "Freeze Mode: ${modes[chosenFreezeMode]} (tap to cycle)"
            }
        }
        boxCol.addView(modeBtn)

        android.app.AlertDialog.Builder(activity)
            .setTitle("Edit $label")
            .setView(boxCol)
            .setPositiveButton("Write") { _, _ ->
                val v = et.text.toString().trim().toDoubleOrNull() ?: return@setPositiveButton
                NativeMemoryScanner.writeValue(addr, type, v)
                statusTv.text = "Wrote $label = $v"
                onDone()
            }
            .setNeutralButton("Write & Freeze") { _, _ ->
                val v = et.text.toString().trim().toDoubleOrNull() ?: return@setNeutralButton
                NativeMemoryScanner.writeValue(addr, type, v)
                NativeMemoryScanner.setFreeze(addr, type, v, label, true, chosenFreezeMode, 0.0, 999999.0)
                statusTv.text = "Frozen $label (${modes[chosenFreezeMode]})"
                onDone()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun loadMem(addr: Long, refresh: () -> Unit) {
        memBaseAddr = addr
        ioExec.execute {
            memCells = NativeMemoryScanner.readMemoryBlock(addr, 24)
            uiHandler.post { refresh() }
        }
    }

    private fun makeChipRow(items: List<Pair<Pair<String, Boolean>, () -> Unit>>): View {
        val hScroll = HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEach { (pair, onClick) ->
            val (lbl, sel) = pair
            val tv = TextView(activity).apply {
                text = lbl
                textSize = 10f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(if (sel) Color.parseColor("#060609") else Color.WHITE)
                background = box(if (sel) "#FFFFFF" else "#14141E", if (sel) "#FFFFFF" else "#323242")
                setPadding(dp(8), dp(5), dp(8), dp(5))
                setOnClickListener { onClick() }
            }
            row.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(5)
            })
        }
        hScroll.addView(row)
        return hScroll.apply { layoutParams = lpMatch(bottom = 7) }
    }

    private fun makeLabel(text: String): TextView = TextView(activity).apply {
        this.text = text
        setTextColor(Color.parseColor("#8E8E9E"))
        textSize = 10f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setPadding(0, dp(4), 0, dp(5))
    }

    private fun makeHint(text: String): TextView = TextView(activity).apply {
        this.text = text
        setTextColor(Color.parseColor("#8E8E9E"))
        textSize = 11f
        background = box("#14141E", "#2E2E3C")
        setPadding(dp(11), dp(10), dp(11), dp(10))
    }

    private fun box(fillHex: String, strokeHex: String): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dpF(2f)
        setColor(Color.parseColor(fillHex))
        setStroke(dp(1), Color.parseColor(strokeHex))
    }

    private fun lpMatch(bottom: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(bottom) }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), activity.resources.displayMetrics).toInt()

    private fun dpF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, activity.resources.displayMetrics)
}
