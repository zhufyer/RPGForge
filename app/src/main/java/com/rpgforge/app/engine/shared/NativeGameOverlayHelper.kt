package com.rpgforge.app.engine.shared

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.io.File

data class NativeDrawerAction(
    val title: String,
    val subtitle: String = "",
    val badge: String = "",
    val onClick: () -> Unit
)

data class NativeDrawerCallbacks(
    val gameTitle: String,
    val engineLabel: String,
    val moduleVersion: String,
    val gameDir: String,
    val quickBarVisible: () -> Boolean,
    val onToggleQuickBar: (Boolean) -> Unit,
    val onToggleKeyboard: () -> Unit,
    val onShowLogs: () -> Unit,
    val onExitConfirmed: () -> Unit,
    val onDismissDrawer: () -> Unit,
    val controlActions: List<NativeDrawerAction>,
    val settingActions: List<NativeDrawerAction>,
    val onBuildDataTab: ((LinearLayout, () -> Unit) -> Unit)? = null,
    val frameGenMode: () -> FrameGenMode = { FrameGenMode.OFF },
    val frameGenStats: () -> FrameGenStats = { FrameGenStats() },
    val onSelectFrameGenMode: ((FrameGenMode) -> Unit)? = null,
    val onHideHud: (() -> Unit)? = null
)

/**
 * Pure Android View implementation of RPGForge v4.0's GameFusion-style Blurred Launch Screen,
 * Glassmorphic Floating Right-Side In-Game Drawer, and "Exit game?" Confirmation Modal.
 * Shared across native SDL2 (Ren'Py 8 & 7) and native Godot (4 & 3) engine processes!
 */
object NativeGameOverlayHelper {

    private fun dp(activity: Activity, value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), activity.resources.displayMetrics).toInt()

    private fun dpF(activity: Activity, value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, activity.resources.displayMetrics)

    fun createLaunchOverlay(
        activity: Activity,
        gameTitle: String,
        engineShortTag: String,
        accentHex: String,
        coverPath: String?,
        fallbackEmblemResId: Int? = null
    ): FrameLayout {
        val root = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#060609"))
            isClickable = true
            isFocusable = true
        }

        val coverBitmap = decodeCoverBitmap(coverPath)

        // 1. Blurred Cover Backdrop
        val bgImage = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.36f
            if (coverBitmap != null) {
                setImageBitmap(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) coverBitmap else downscaleSoft(coverBitmap))
            } else if (fallbackEmblemResId != null) {
                setImageResource(fallbackEmblemResId)
                alpha = 0.20f
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRenderEffect(RenderEffect.createBlurEffect(48f, 48f, Shader.TileMode.CLAMP))
            }
        }
        root.addView(bgImage, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // 2. Dark Vignette Scrim
        val vignette = View(activity).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#C2060609"), Color.parseColor("#D408080D"), Color.parseColor("#EB050508"))
            )
        }
        root.addView(vignette, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // 3. Center Hero: [Engine Hex Emblem]  ⇄  [Game Cover Icon] + "Game starting..." + Cyan Progress Bar
        val centerCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val iconsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val engineBadge = HybridHexBadgeView(activity, engineShortTag, Color.parseColor(accentHex))
        iconsRow.addView(engineBadge, LinearLayout.LayoutParams(dp(activity, 56), dp(activity, 56)))

        val swapIv = createVectorIcon(activity, "ic_rf_swap", "#FFFFFF", 22)
        iconsRow.addView(swapIv, LinearLayout.LayoutParams(dp(activity, 22), dp(activity, 22)).apply {
            marginStart = dp(activity, 16)
            marginEnd = dp(activity, 16)
        })

        val coverFrame = FrameLayout(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(activity, 2f)
                setColor(Color.parseColor("#111118"))
                setStroke(dp(activity, 1), Color.parseColor("#33FFFFFF"))
            }
            clipToOutline = true
        }
        val coverIv = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            if (coverBitmap != null) setImageBitmap(coverBitmap)
            else if (fallbackEmblemResId != null) setImageResource(fallbackEmblemResId)
        }
        coverFrame.addView(coverIv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        iconsRow.addView(coverFrame, LinearLayout.LayoutParams(dp(activity, 56), dp(activity, 56)))

        centerCol.addView(iconsRow)

        val startingTv = TextView(activity).apply {
            text = "Game starting..."
            setTextColor(Color.parseColor("#F2F2F8"))
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            setPadding(0, dp(activity, 26), 0, dp(activity, 14))
        }
        centerCol.addView(startingTv)

        val progressBar = AnimatedCyanBarView(activity)
        centerCol.addView(progressBar, LinearLayout.LayoutParams(dp(activity, 230), dp(activity, 6)))

        root.addView(
            centerCol,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )

        // 4. Bottom-right "Powered by RPGFORGE"
        val brandCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
        }
        val poweredTv = TextView(activity).apply {
            text = "Powered by"
            setTextColor(Color.parseColor("#8E8E9C"))
            textSize = 9.5f
        }
        val rfTv = TextView(activity).apply {
            text = "RPGFORGE"
            setTextColor(Color.parseColor("#FFFFFF"))
            textSize = 13.5f
            letterSpacing = 0.14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        brandCol.addView(poweredTv)
        brandCol.addView(rfTv)
        root.addView(
            brandCol,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply {
                marginEnd = dp(activity, 22)
                bottomMargin = dp(activity, 16)
            }
        )

        return root
    }

    /**
     * Attaches the sleek GameHub-style floating right-side glassmorphic drawer onto [hostContainer].
     * Returns the overlay view so callers can dismiss or check visibility.
     */
    fun showGlassmorphicDrawer(
        activity: Activity,
        hostContainer: FrameLayout,
        callbacks: NativeDrawerCallbacks,
        initialTab: String = "Controls"
    ): View {
        val backdrop = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#73000000"))
            isClickable = true
            isFocusable = true
        }

        fun closeDrawer() {
            hostContainer.removeView(backdrop)
            callbacks.onDismissDrawer()
        }

        backdrop.setOnClickListener { closeDrawer() }

        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            isClickable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(activity, 2f)
                setColor(Color.parseColor("#F50A0A0F"))
                setStroke(dp(activity, 1), Color.parseColor("#2E2E3C"))
            }
            clipToOutline = true
        }

        val rail = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#FF0E0E15"))
            setPadding(dp(activity, 10), dp(activity, 14), dp(activity, 10), dp(activity, 14))
        }

        val detailPane = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 16), dp(activity, 14), dp(activity, 16), dp(activity, 14))
        }

        val detailTitle = TextView(activity).apply {
            setTextColor(Color.parseColor("#F6F6FA"))
            textSize = 18f
            typeface = loadGoogleFont(activity, bold = true)
        }
        val detailSub = TextView(activity).apply {
            text = "${callbacks.gameTitle}  ·  ${callbacks.moduleVersion}"
            setTextColor(Color.parseColor("#8E8E9C"))
            textSize = 11f
            typeface = loadGoogleFont(activity, bold = false)
        }
        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val headerTitles = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        headerTitles.addView(detailTitle)
        headerTitles.addView(detailSub)
        headerRow.addView(headerTitles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        callbacks.onHideHud?.let { hideCb ->
            val hideBtn = TextView(activity).apply {
                text = "HIDE HUD"
                setTextColor(Color.WHITE)
                textSize = 10f
                typeface = loadGoogleFont(activity, bold = true, mono = true)
                gravity = Gravity.CENTER
                setPadding(dp(activity, 9), dp(activity, 6), dp(activity, 9), dp(activity, 6))
                background = roundedBox(activity, "#14141C", "#4A4A56", 2f)
                setOnClickListener {
                    closeDrawer()
                    hideCb()
                }
            }
            headerRow.addView(hideBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 32)).apply {
                marginEnd = dp(activity, 6)
            })
        }

        val closeBtn = FrameLayout(activity).apply {
            background = roundedBox(activity, "#14141C", "#2E2E3C", 8f)
            setOnClickListener { closeDrawer() }
            addView(
                createVectorIcon(activity, "ic_rf_close", "#9BA7B6", 16),
                FrameLayout.LayoutParams(dp(activity, 16), dp(activity, 16), Gravity.CENTER)
            )
        }
        headerRow.addView(closeBtn, LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 32)))
        detailPane.addView(headerRow)

        val scroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            setPadding(0, dp(activity, 12), 0, 0)
        }
        val detailBody = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(detailBody)
        detailPane.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val railViews = mutableListOf<Triple<String, LinearLayout, Pair<ImageView, TextView>>>()
        var activeTab = initialTab

        fun renderTab(tab: String) {
            activeTab = tab
            detailTitle.text = tab
            detailBody.removeAllViews()

            railViews.forEach { (name, row, parts) ->
                val active = name == tab
                val (iv, tv) = parts
                val tint = Color.parseColor(if (active) "#FFFFFF" else "#8E8E9C")
                iv.setColorFilter(tint)
                tv.setTextColor(Color.parseColor(if (active) "#F6F6FA" else "#8E8E9C"))
                tv.typeface = loadGoogleFont(activity, bold = active)
                row.background = if (active) roundedBox(activity, "#22222E", "#4A4A56", 2f) else null
            }

            when (tab) {
                "Controls" -> {
                    detailBody.addView(buildSwitchCard(
                        activity,
                        title = "Quick Controls Bar",
                        subtitle = "Show floating quick keys at bottom",
                        checked = callbacks.quickBarVisible()
                    ) { checked -> callbacks.onToggleQuickBar(checked) })

                    callbacks.controlActions.forEach { act ->
                        detailBody.addView(buildActionCard(activity, act.title, act.subtitle, act.badge) {
                            closeDrawer()
                            act.onClick()
                        })
                    }
                }
                "Data" -> {
                    detailTitle.text = "Cheat Engine"
                    callbacks.onBuildDataTab?.invoke(detailBody, ::closeDrawer)
                }
                "Performance" -> {
                    detailTitle.text = "Frame Gen & Stats"
                    val onFg = callbacks.onSelectFrameGenMode
                    if (onFg != null) {
                        val fgCard = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            background = roundedBox(activity, "#14141C", "#2E2E3C", 2f)
                            setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12))
                        }
                        val fgHead = TextView(activity).apply {
                            text = "OPTICAL-FLOW FRAME GENERATION"
                            setTextColor(Color.parseColor("#F6F6FA"))
                            textSize = 11.5f
                            typeface = loadGoogleFont(activity, bold = true)
                        }
                        val fgSub = TextView(activity).apply {
                            text = "Synthesizes C++ motion-compensated intermediate frames + 120Hz display unlock"
                            setTextColor(Color.parseColor("#8E8E9C"))
                            textSize = 10.5f
                            setPadding(0, dp(activity, 2), 0, dp(activity, 8))
                        }
                        fgCard.addView(fgHead)
                        fgCard.addView(fgSub)

                        val btnRow = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                        }
                        val curMode = callbacks.frameGenMode()
                        FrameGenMode.entries.forEachIndexed { idx, m ->
                            val selected = curMode == m
                            val btn = TextView(activity).apply {
                                text = m.shortLabel
                                gravity = Gravity.CENTER
                                textSize = 11f
                                typeface = loadGoogleFont(activity, bold = true)
                                setTextColor(Color.parseColor(if (selected) "#060609" else "#F6F6FA"))
                                background = roundedBox(
                                    activity,
                                    if (selected) "#FFFFFF" else "#0A0A10",
                                    if (selected) "#FFFFFF" else "#2E2E3C",
                                    2f
                                )
                                setPadding(dp(activity, 8), dp(activity, 8), dp(activity, 8), dp(activity, 8))
                                setOnClickListener {
                                    onFg(m)
                                    renderTab("Performance")
                                }
                            }
                            btnRow.addView(btn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                if (idx > 0) marginStart = dp(activity, 6)
                            })
                        }
                        fgCard.addView(btnRow)
                        detailBody.addView(fgCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = dp(activity, 10)
                        })
                    }

                    val st = callbacks.frameGenStats()
                    val rt = Runtime.getRuntime()
                    val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
                    val maxMb = rt.maxMemory() / (1024 * 1024)
                    detailBody.addView(buildTelemetryCard(activity, listOf(
                        "Engine" to callbacks.engineLabel,
                        "Frame Gen Mode" to callbacks.frameGenMode().title,
                        "Live FPS" to if (st.generatedFps > 0) "${st.baseFps} → ${st.outputFps} FPS (+${st.generatedFps} gen)" else "${st.outputFps} FPS",
                        "Module" to callbacks.moduleVersion,
                        "Heap Memory" to "$usedMb MB / $maxMb MB",
                        "Storage Path" to File(callbacks.gameDir).name
                    )))
                    detailBody.addView(buildActionCard(activity, "View Engine Diagnostics & Logs", "Inspect runtime tracebacks and errors", "Logs") {
                        closeDrawer()
                        callbacks.onShowLogs()
                    })
                }
                "Settings" -> {
                    callbacks.settingActions.forEach { act ->
                        detailBody.addView(buildActionCard(activity, act.title, act.subtitle, act.badge) {
                            closeDrawer()
                            act.onClick()
                        })
                    }
                    detailBody.addView(buildActionCard(activity, "View Engine Logs", "Inspect runtime output & errors", "Logs") {
                        closeDrawer()
                        callbacks.onShowLogs()
                    })
                }
            }
        }

        fun addRailTab(iconResName: String, label: String, onClick: () -> Unit): Pair<LinearLayout, Pair<ImageView, TextView>> {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(activity, 10), dp(activity, 10), dp(activity, 10), dp(activity, 10))
                setOnClickListener { onClick() }
            }
            val iv = createVectorIcon(activity, iconResName, "#8E8E9C", 18)
            row.addView(iv, LinearLayout.LayoutParams(dp(activity, 18), dp(activity, 18)).apply {
                marginEnd = dp(activity, 9)
            })
            val tv = TextView(activity).apply {
                text = label
                setTextColor(Color.parseColor("#8E8E9C"))
                textSize = 13f
                typeface = loadGoogleFont(activity, bold = false)
            }
            row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            rail.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(activity, 4)
            })
            return row to (iv to tv)
        }

        addRailTab("ic_rf_gamepad", "Controls") { renderTab("Controls") }.let { (r, p) -> railViews.add(Triple("Controls", r, p)) }
        if (callbacks.onBuildDataTab != null) {
            addRailTab("ic_rf_bolt", "Cheats") { renderTab("Data") }.let { (r, p) -> railViews.add(Triple("Data", r, p)) }
        }
        addRailTab("ic_rf_analytics", "Stats") { renderTab("Performance") }.let { (r, p) -> railViews.add(Triple("Performance", r, p)) }
        addRailTab("ic_rf_settings", "Settings") { renderTab("Settings") }.let { (r, p) -> railViews.add(Triple("Settings", r, p)) }
        addRailTab("ic_rf_keyboard", "Keyboard") {
            closeDrawer()
            callbacks.onToggleKeyboard()
        }

        // Spacer + Divider + Exit
        rail.addView(View(activity), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val divider = View(activity).apply { setBackgroundColor(Color.parseColor("#2E2E3C")) }
        rail.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 1)).apply {
            setMargins(dp(activity, 8), dp(activity, 6), dp(activity, 8), dp(activity, 8))
        })
        addRailTab("ic_rf_exit", "Exit") {
            showExitConfirmModal(activity, hostContainer, onConfirm = {
                closeDrawer()
                callbacks.onExitConfirmed()
            })
        }

        panel.addView(rail, LinearLayout.LayoutParams(dp(activity, 134), ViewGroup.LayoutParams.MATCH_PARENT))
        panel.addView(detailPane, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))

        val dm = activity.resources.displayMetrics
        val panelW = (dm.widthPixels * 0.80f).toInt().coerceIn(dp(activity, 360), dp(activity, 620))
        val panelH = (dm.heightPixels * 0.92f).toInt()

        // Docked to the TOP-LEFT corner (moved off the right edge on purpose).
        backdrop.addView(
            panel,
            FrameLayout.LayoutParams(panelW, panelH, Gravity.TOP or Gravity.START).apply {
                marginStart = dp(activity, 10)
                topMargin = dp(activity, 10)
            }
        )

        renderTab(initialTab)
        hostContainer.addView(backdrop, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return backdrop
    }

    /**
     * Exact Screenshot #3 "Exit game?" centered sleek dark glass modal.
     */
    fun showExitConfirmModal(
        activity: Activity,
        hostContainer: FrameLayout,
        onConfirm: () -> Unit,
        onCancel: () -> Unit = {}
    ): View {
        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#8C000000"))
            isClickable = true
            isFocusable = true
        }
        fun dismiss() {
            hostContainer.removeView(overlay)
            onCancel()
        }
        overlay.setOnClickListener { dismiss() }

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            background = roundedBox(activity, "#F5111720", "#283442", 22f)
            setPadding(dp(activity, 22), dp(activity, 20), dp(activity, 22), dp(activity, 20))
        }

        val topBar = FrameLayout(activity)
        val titleTv = TextView(activity).apply {
            text = "Exit game?"
            setTextColor(Color.parseColor("#F3F6FA"))
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        topBar.addView(titleTv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        val xBtn = FrameLayout(activity).apply {
            setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 4), dp(activity, 4))
            setOnClickListener { dismiss() }
            addView(
                createVectorIcon(activity, "ic_rf_close", "#8E9AA8", 16),
                FrameLayout.LayoutParams(dp(activity, 16), dp(activity, 16), Gravity.CENTER)
            )
        }
        topBar.addView(xBtn, FrameLayout.LayoutParams(dp(activity, 28), dp(activity, 28), Gravity.END or Gravity.CENTER_VERTICAL))
        card.addView(topBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val bodyTv = TextView(activity).apply {
            text = "Unsaved game data may be lost"
            setTextColor(Color.parseColor("#D5DCE6"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, dp(activity, 24), 0, dp(activity, 28))
        }
        card.addView(bodyTv)

        val btnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val cancelBtn = TextView(activity).apply {
            text = "Cancel"
            setTextColor(Color.parseColor("#E6ECF4"))
            textSize = 14f
            gravity = Gravity.CENTER
            background = roundedBox(activity, "#1D242E", "#333F4E", 12f)
            setOnClickListener { dismiss() }
        }
        btnRow.addView(cancelBtn, LinearLayout.LayoutParams(0, dp(activity, 44), 1f).apply { marginEnd = dp(activity, 12) })

        val confirmBtn = TextView(activity).apply {
            text = "Confirm"
            setTextColor(Color.parseColor("#060609"))
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#FFFFFF"), Color.parseColor("#CFCFDA"))
            ).apply {
                cornerRadius = dpF(activity, 2f)
                setStroke(dp(activity, 1), Color.parseColor("#CCFFFFFF"))
            }
            setOnClickListener {
                hostContainer.removeView(overlay)
                onConfirm()
            }
        }
        btnRow.addView(confirmBtn, LinearLayout.LayoutParams(0, dp(activity, 44), 1f))

        card.addView(btnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        overlay.addView(card, FrameLayout.LayoutParams(dp(activity, 340), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        hostContainer.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return overlay
    }

    private fun buildSwitchCard(
        activity: Activity,
        title: String,
        subtitle: String,
        checked: Boolean,
        onToggle: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox(activity, "#14141C", "#2E2E3C", 14f)
            setPadding(dp(activity, 13), dp(activity, 11), dp(activity, 13), dp(activity, 11))
        }
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.parseColor("#F6F6FA"))
            textSize = 13.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        })
        col.addView(TextView(activity).apply {
            text = subtitle
            setTextColor(Color.parseColor("#8E8E9C"))
            textSize = 11f
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(activity).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked -> onToggle(isChecked) }
        }
        row.addView(sw)
        row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(activity, 8)
        }
        return row
    }

    private fun buildActionCard(
        activity: Activity,
        title: String,
        subtitle: String,
        badge: String,
        onClick: () -> Unit
    ): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox(activity, "#14141C", "#2E2E3C", 14f)
            setPadding(dp(activity, 13), dp(activity, 11), dp(activity, 13), dp(activity, 11))
            setOnClickListener { onClick() }
        }
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.parseColor("#F6F6FA"))
            textSize = 13.5f
        })
        if (subtitle.isNotBlank()) {
            col.addView(TextView(activity).apply {
                text = subtitle
                setTextColor(Color.parseColor("#8E8E9C"))
                textSize = 11f
            })
        }
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (badge.isNotBlank()) {
            row.addView(TextView(activity).apply {
                text = badge
                setTextColor(Color.parseColor("#FFFFFF"))
                textSize = 11f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 8), dp(activity, 4))
                background = roundedBox(activity, "#152D3D", null, 8f)
            })
        }
        row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(activity, 8)
        }
        return row
    }

    private fun buildTelemetryCard(activity: Activity, rows: List<Pair<String, String>>): View {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox(activity, "#14141C", "#2E2E3C", 14f)
            setPadding(dp(activity, 13), dp(activity, 11), dp(activity, 13), dp(activity, 11))
        }
        rows.forEachIndexed { idx, (k, v) ->
            val r = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                if (idx > 0) setPadding(0, dp(activity, 6), 0, 0)
            }
            r.addView(TextView(activity).apply {
                text = k
                setTextColor(Color.parseColor("#8E8E9C"))
                textSize = 12f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(TextView(activity).apply {
                text = v
                setTextColor(Color.parseColor("#F6F6FA"))
                textSize = 12.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            })
            box.addView(r)
        }
        box.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(activity, 8)
        }
        return box
    }

    private fun roundedBox(activity: Activity, fillHex: String, strokeHex: String?, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(activity, minOf(radiusDp, 2f))
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) setStroke(dp(activity, 1), Color.parseColor(strokeHex))
        }

    private fun decodeCoverBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val f = File(path)
        if (!f.isFile) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
            BitmapFactory.decodeFile(f.absolutePath, opts)
        }.getOrNull()
    }

    private fun downscaleSoft(src: Bitmap): Bitmap =
        runCatching { Bitmap.createScaledBitmap(src, 48, 48, true) }.getOrDefault(src)

    /**
     * Forged titanium hexagonal emblem badge drawn natively on Canvas for Launch Screen.
     */
    private class HybridHexBadgeView(
        activity: Activity,
        private val tag: String,
        private val accent: Int
    ) : View(activity) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w * 0.5f
            val cy = h * 0.5f
            val r = minOf(w, h) * 0.46f

            val hex = Path()
            for (i in 0..5) {
                val a = Math.toRadians((60 * i - 90).toDouble())
                val x = cx + r * kotlin.math.cos(a).toFloat()
                val y = cy + r * kotlin.math.sin(a).toFloat()
                if (i == 0) hex.moveTo(x, y) else hex.lineTo(x, y)
            }
            hex.close()

            fillPaint.shader = LinearGradient(0f, 0f, w, h, Color.parseColor("#161620"), Color.parseColor("#08080D"), Shader.TileMode.CLAMP)
            canvas.drawPath(hex, fillPaint)

            strokePaint.strokeWidth = w * 0.065f
            strokePaint.shader = LinearGradient(0f, 0f, w, h, Color.parseColor("#FFFFFF"), accent, Shader.TileMode.CLAMP)
            canvas.drawPath(hex, strokePaint)

            textPaint.textSize = h * 0.28f
            val fm = textPaint.fontMetrics
            canvas.drawText(tag, cx, cy - (fm.ascent + fm.descent) * 0.5f, textPaint)
        }
    }

    /**
     * Smooth 60fps glowing cyan segmented progress pill (exact Screenshot #1 animation).
     */
    fun loadGoogleFont(activity: Activity, bold: Boolean = false, mono: Boolean = false): Typeface {
        val name = when {
            mono -> "jetbrains_mono_regular"
            bold -> "plus_jakarta_sans_bold"
            else -> "plus_jakarta_sans_regular"
        }
        val resId = activity.resources.getIdentifier(name, "font", activity.packageName)
        if (resId != 0) {
            runCatching { return activity.resources.getFont(resId) }
        }
        return when {
            mono -> Typeface.MONOSPACE
            bold -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            else -> Typeface.SANS_SERIF
        }
    }

    fun createVectorIcon(activity: Activity, drawableName: String, tintHex: String, sizeDp: Int): ImageView {
        val iv = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setColorFilter(Color.parseColor(tintHex))
        }
        val resId = activity.resources.getIdentifier(drawableName, "drawable", activity.packageName)
        if (resId != 0) iv.setImageResource(resId)
        return iv
    }

    /**
     * Pure sharp monochrome isometric hexagonal menu button with 3 crisp horizontal bars (≡).
     * Zero "RF"/"RE" text — matches the forged RPGForge monochrome theme across all native engines.
     */
    fun createMenuPillView(activity: Activity, @Suppress("UNUSED_PARAMETER") strokeHex: String): View {
        val sz = dp(activity, 46)
        return HexMenuButtonView(activity).apply {
            alpha = 0.90f
            elevation = dpF(activity, 8f)
            layoutParams = FrameLayout.LayoutParams(sz, sz)
        }
    }

    /**
     * Separate draggable monochrome hexagonal GameGuardian floating trigger button (GG reticle emblem).
     */
    fun createGgFloatingButtonView(activity: Activity): View {
        val sz = dp(activity, 46)
        return HexGgButtonView(activity).apply {
            alpha = 0.90f
            elevation = dpF(activity, 8f)
            layoutParams = FrameLayout.LayoutParams(sz, sz)
        }
    }

    /**
     * Compact monochrome hexagonal Hide-HUD button (geometric eye-off emblem).
     */
    fun createHideHudButtonView(activity: Activity): View {
        val sz = dp(activity, 38)
        return HexHideHudButtonView(activity).apply {
            alpha = 0.86f
            elevation = dpF(activity, 6f)
            layoutParams = FrameLayout.LayoutParams(sz, sz)
        }
    }

    /**
     * Ultra-minimal translucent edge tab shown ONLY while HUD is hidden; one tap restores all HUD controls.
     */
    fun createHiddenHudRestoreEdge(activity: Activity, onRestore: () -> Unit): View {
        val w = dp(activity, 24)
        val h = dp(activity, 56)
        return FrameLayout(activity).apply {
            layoutParams = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.END).apply {
                topMargin = dp(activity, 28)
            }
            addView(
                View(activity).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        setColor(Color.parseColor("#54FFFFFF"))
                    }
                },
                FrameLayout.LayoutParams(dp(activity, 4), dp(activity, 38), Gravity.CENTER_VERTICAL or Gravity.END).apply {
                    marginEnd = dp(activity, 2)
                }
            )
            setOnClickListener { onRestore() }
        }
    }

    private class HexHideHudButtonView(activity: Activity) : View(activity) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#99A6A6B4")
        }
        private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#ECFFFFFF")
            strokeCap = Paint.Cap.BUTT
        }
        private val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#ECFFFFFF")
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val s = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 38f, resources.displayMetrics).toInt()
            setMeasuredDimension(s, s)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w * 0.5f
            val cy = h * 0.5f
            val d = resources.displayMetrics.density
            val r = minOf(w, h) * 0.46f
            val hex = Path().apply {
                for (i in 0..5) {
                    val a = Math.toRadians((60 * i - 90).toDouble())
                    val x = cx + r * kotlin.math.cos(a).toFloat()
                    val y = cy + r * kotlin.math.sin(a).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            fillPaint.shader = LinearGradient(0f, 0f, w, h, Color.parseColor("#DC14141D"), Color.parseColor("#E6060609"), Shader.TileMode.CLAMP)
            canvas.drawPath(hex, fillPaint)
            borderPaint.strokeWidth = 1.2f * d
            canvas.drawPath(hex, borderPaint)

            val ew = w * 0.24f
            val eh = h * 0.14f
            eyePaint.strokeWidth = 1.5f * d
            val eyePath = Path().apply {
                moveTo(cx - ew, cy)
                quadTo(cx, cy - eh * 1.45f, cx + ew, cy)
                quadTo(cx, cy + eh * 1.45f, cx - ew, cy)
            }
            canvas.drawPath(eyePath, eyePaint)
            canvas.drawCircle(cx, cy, w * 0.055f, pupilPaint)
            eyePaint.strokeWidth = 1.8f * d
            canvas.drawLine(cx - ew * 0.85f, cy + eh * 1.15f, cx + ew * 0.85f, cy - eh * 1.15f, eyePaint)
        }
    }

    private class HexMenuButtonView(activity: Activity) : View(activity) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#38FFFFFF")
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.MITER
        }
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val s = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 46f, resources.displayMetrics).toInt()
            setMeasuredDimension(s, s)
        }

        private fun hexPath(cx: Float, cy: Float, r: Float): Path {
            val p = Path()
            for (i in 0..5) {
                val a = Math.toRadians((60 * i - 90).toDouble())
                val x = cx + r * kotlin.math.cos(a).toFloat()
                val y = cy + r * kotlin.math.sin(a).toFloat()
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
            return p
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w * 0.5f
            val cy = h * 0.5f
            val d = resources.displayMetrics.density

            val outer = hexPath(cx, cy, minOf(w, h) * 0.46f)
            val inner = hexPath(cx, cy, minOf(w, h) * 0.38f)

            fillPaint.shader = LinearGradient(0f, 0f, w, h, Color.parseColor("#EC16161F"), Color.parseColor("#F0060609"), Shader.TileMode.CLAMP)
            canvas.drawPath(outer, fillPaint)

            innerPaint.strokeWidth = 1f * d
            canvas.drawPath(inner, innerPaint)

            borderPaint.strokeWidth = 1.6f * d
            borderPaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(Color.WHITE, Color.parseColor("#5A5A68"), Color.parseColor("#C8C8D6")),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(outer, borderPaint)

            // 3 sharp monochrome theme horizontal bars (≡)
            barPaint.strokeWidth = 2.1f * d
            val halfW = w * 0.19f
            val midHalfW = w * 0.22f
            val gap = h * 0.125f
            canvas.drawLine(cx - halfW, cy - gap, cx + halfW, cy - gap, barPaint)
            canvas.drawLine(cx - midHalfW, cy, cx + midHalfW, cy, barPaint)
            canvas.drawLine(cx - halfW, cy + gap, cx + halfW, cy + gap, barPaint)
        }
    }

    private class HexGgButtonView(activity: Activity) : View(activity) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#44FFFFFF")
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.MITER
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CCFFFFFF")
            style = Paint.Style.STROKE
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val s = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 46f, resources.displayMetrics).toInt()
            setMeasuredDimension(s, s)
        }

        private fun hexPath(cx: Float, cy: Float, r: Float): Path {
            val p = Path()
            for (i in 0..5) {
                val a = Math.toRadians((60 * i - 90).toDouble())
                val x = cx + r * kotlin.math.cos(a).toFloat()
                val y = cy + r * kotlin.math.sin(a).toFloat()
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
            return p
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w * 0.5f
            val cy = h * 0.5f
            val d = resources.displayMetrics.density

            val outer = hexPath(cx, cy, minOf(w, h) * 0.46f)
            val inner = hexPath(cx, cy, minOf(w, h) * 0.37f)

            fillPaint.shader = LinearGradient(0f, 0f, w, h, Color.parseColor("#EE1A1A24"), Color.parseColor("#F2050508"), Shader.TileMode.CLAMP)
            canvas.drawPath(outer, fillPaint)

            innerPaint.strokeWidth = 1f * d
            canvas.drawPath(inner, innerPaint)

            borderPaint.strokeWidth = 1.7f * d
            borderPaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(Color.WHITE, Color.parseColor("#6E6E7E"), Color.WHITE),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(outer, borderPaint)

            // Memory-reticle notches at top & bottom vertices
            tickPaint.strokeWidth = 1.4f * d
            canvas.drawLine(cx, h * 0.14f, cx, h * 0.22f, tickPaint)
            canvas.drawLine(cx, h * 0.78f, cx, h * 0.86f, tickPaint)

            // Razor monochrome "GG" monogram
            textPaint.textSize = h * 0.29f
            val fm = textPaint.fontMetrics
            canvas.drawText("GG", cx, cy - (fm.ascent + fm.descent) * 0.5f, textPaint)
        }
    }

    private class AnimatedCyanBarView(activity: Activity) : View(activity) {
        private var phase = 0f
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#23232E") }
        private val segPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1500L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (!animator.isStarted) animator.start()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val r = h * 0.5f
            rect.set(0f, 0f, w, h)
            canvas.drawRoundRect(rect, r, r, trackPaint)

            segPaint.shader = LinearGradient(0f, 0f, w, 0f, Color.parseColor("#8E8E9C"), Color.parseColor("#FFFFFF"), Shader.TileMode.CLAMP)

            val seg1W = w * 0.28f
            val seg2W = w * 0.14f
            drawSeg(canvas, phase * (w + seg1W) - seg1W, seg1W, w, h, r)
            drawSeg(canvas, ((phase + 0.52f) % 1f) * (w + seg2W) - seg2W, seg2W, w, h, r)
        }

        private fun drawSeg(canvas: Canvas, startX: Float, segW: Float, w: Float, h: Float, r: Float) {
            val left = startX.coerceIn(0f, w)
            val right = (startX + segW).coerceIn(0f, w)
            if (right - left > 2f) {
                rect.set(left, 0f, right, h)
                canvas.drawRoundRect(rect, r, r, segPaint)
            }
        }
    }
}
