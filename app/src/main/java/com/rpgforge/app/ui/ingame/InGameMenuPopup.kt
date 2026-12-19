package com.rpgforge.app.ui.ingame

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeButtonShape
import com.rpgforge.app.ui.theme.ForgeCardShape
import com.rpgforge.app.ui.theme.ForgeCardSmallShape
import com.rpgforge.app.ui.theme.ForgeChipShape
import com.rpgforge.app.ui.theme.ForgeDialogShape
import com.rpgforge.app.ui.theme.ForgeMicroCutShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rpgforge.app.core.bridge.LiveEngineController
import com.rpgforge.app.core.model.AudioControlState
import com.rpgforge.app.core.model.LiveCheatFlags
import com.rpgforge.app.core.model.LiveGameSnapshot
import com.rpgforge.app.core.model.ScreenRotationMode
import com.rpgforge.app.engine.shared.FrameGenMode
import com.rpgforge.app.engine.shared.FrameGenStats
import com.rpgforge.app.engine.shared.ScannerEntry
import com.rpgforge.app.engine.shared.ScannerResponse
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class DrawerTab(val label: String, val icon: ImageVector) {
    CONTROLS("Controls", Icons.Rounded.SportsEsports),
    PERFORMANCE("Frame Gen", Icons.Rounded.MonitorHeart),
    CHEATS("Cheat Engine", Icons.Rounded.Bolt),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

private enum class CheatSubTab(val label: String) {
    SCANNER("Search"),
    FROZEN("Frozen"),
    QUICK("Quick"),
    PARTY("Party"),
    ITEMS("Items"),
    VARS("Vars"),
    MAP("Map"),
    CONSOLE("Console")
}

private val GlassSurface = Color(0xF50A0A0F)
private val GlassRail = Color(0xFF0E0E15)

// Game-Turbo palette (Xiaomi): near-black glass, one orange accent, colour-coded telemetry.
private val TurboSurface = Color(0xF7141419)
private val TurboAccent = Color(0xFFFF7A18)
private val TurboGreen = Color(0xFF34D399)
private val TurboAmber = Color(0xFFFFB000)
private val TurboRed = Color(0xFFFF6A5A)
private val TurboBlue = Color(0xFF60A5FA)
private val GlassCard = Color(0xFF14141C)
private val GlassActivePill = Color(0xFF22222E)
private val GlassBorder = Color(0xFF2C2C3A)
private val GlassCyan = Color(0xFFFFFFFF)
private val GlassTextPrimary = Color(0xFFF6F6FA)
private val GlassTextMuted = Color(0xFF8E8E9C)

/**
 * GameHub-style sleek floating right-side glassmorphic control panel for all Compose engine activities
 * (RPG Maker MV/MZ WebView, RGSS XP/VX/VXA, EasyRPG 2000/2003).
 */
@Composable
fun InGameMenuPopup(
    gameTitle: String,
    engineLabel: String,
    controller: LiveEngineController,
    rotationMode: ScreenRotationMode,
    touchControlsVisible: Boolean,
    visualKeyboardVisible: Boolean = false,
    runtimeLogs: List<String>,
    frameGenMode: FrameGenMode = FrameGenMode.OFF,
    showFpsHud: Boolean = false,
    onFrameGenModeChange: (FrameGenMode) -> Unit = {},
    onToggleFpsHud: (Boolean) -> Unit = {},
    onRotationChange: (ScreenRotationMode) -> Unit,
    onToggleTouchControls: (Boolean) -> Unit,
    onToggleVisualKeyboard: (Boolean) -> Unit = {},
    compatOptions: com.rpgforge.app.engine.web.WebCompatOptions? = null,
    /** Live device telemetry for the Game-Turbo header; null hides the strip. */
    telemetry: com.rpgforge.app.engine.shared.PerformanceMonitor.Snapshot? = null,
    /** Called by the Boost tile; returns the sentence shown in the feedback strip. */
    onBoost: () -> String = { "Boost is not available in this engine" },
    onUpdateCompatOptions: ((com.rpgforge.app.engine.web.WebCompatOptions) -> Unit)? = null,
    onOpenRemapEditor: () -> Unit = {},
    onHideHud: (() -> Unit)? = null,
    startOnCheats: Boolean = false,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(if (startOnCheats) DrawerTab.CHEATS else DrawerTab.CONTROLS) }
    var cheatSubTab by remember { mutableStateOf(CheatSubTab.SCANNER) }
    var showExitModal by remember { mutableStateOf(false) }

    var audioState by remember { mutableStateOf(AudioControlState()) }
    var cheatFlags by remember { mutableStateOf(LiveCheatFlags()) }
    var snapshot by remember { mutableStateOf(LiveGameSnapshot()) }
    var feedbackToast by remember { mutableStateOf<String?>(null) }
    var consoleInput by remember { mutableStateOf("\$gameParty.gainGold(50000)") }
    var consoleOutput by remember { mutableStateOf("Ready for live evaluation.") }

    // Frame Generation telemetry state
    var fgStats by remember { mutableStateOf(FrameGenStats(mode = frameGenMode)) }

    // GameGuardian-style Scanner & Freeze Watchlist state
    var ggQuery by remember { mutableStateOf("") }
    var ggType by remember { mutableStateOf("AUTO") }
    var ggResponse by remember { mutableStateOf(ScannerResponse()) }
    var ggFrozenList by remember { mutableStateOf<List<ScannerEntry>>(emptyList()) }
    var ggBatchEditVal by remember { mutableStateOf("") }
    var ggShowBatchEdit by remember { mutableStateOf(false) }
    var ggEditingId by remember { mutableStateOf<String?>(null) }
    var ggEditingVal by remember { mutableStateOf("") }
    var ggBusy by remember { mutableStateOf(false) }

    fun refreshSnapshot(note: String? = null) {
        scope.launch {
            snapshot = controller.fetchSnapshot()
            ggFrozenList = controller.ggGetFrozen()
            if (note != null) feedbackToast = note
        }
    }

    LaunchedEffect(activeTab, cheatSubTab) {
        if (activeTab == DrawerTab.CHEATS) {
            snapshot = controller.fetchSnapshot()
            ggFrozenList = controller.ggGetFrozen()
        }
    }

    LaunchedEffect(activeTab, frameGenMode) {
        if (activeTab == DrawerTab.PERFORMANCE) {
            while (true) {
                fgStats = controller.getFrameGenStats()
                delay(700)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.TopStart
        ) {
            // ---- Game Turbo shell ----
            // The panel is flush with the LEFT screen edge and slides in like Game Turbo's
            // overlay: no navigation rail at all (that was the "nothing changed" complaint),
            // rounded only on the right, and the tabs live in the header as segmented chips.
            val slide = remember { Animatable(1f) }
            LaunchedEffect(Unit) { slide.animateTo(0f, tween(190, easing = FastOutSlowInEasing)) }

            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.46f)
                    .widthIn(min = 320.dp, max = 460.dp)
                    .offset { IntOffset((slide.value * 420).toInt(), 0) }
                    .clip(RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp))
                    .background(TurboSurface)
                    .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {} // consume taps inside the panel so only the outside scrim dismisses it
                    )
            ) {
                // ---- panel body (fills the whole panel: the rail is gone) ----
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    // ---- Game Turbo header: identity left, close right ----
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(androidx.compose.ui.graphics.Brush.linearGradient(
                                    listOf(TurboAccent, Color(0xFFFF4D00))
                                )),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("RF", color = Color(0xFF160A02), fontSize = 12.sp, fontWeight = FontWeight.Black)
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = gameTitle,
                                color = GlassTextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontFamily = com.rpgforge.app.ui.theme.UiTextFamily
                            )
                            Text(
                                text = engineLabel.uppercase(),
                                color = GlassTextMuted,
                                fontSize = 9.sp,
                                letterSpacing = 0.7.sp,
                                maxLines = 1,
                                fontFamily = com.rpgforge.app.ui.theme.UiTextFamily
                            )
                        }
                        if (activeTab == DrawerTab.CHEATS) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .clickable { refreshSnapshot("Live data refreshed") },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Refresh, "Refresh", tint = GlassCyan, modifier = Modifier.size(14.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.06f))
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Close, "Close", tint = GlassTextMuted, modifier = Modifier.size(15.dp))
                        }
                    }

                    Spacer(Modifier.height(9.dp))

                    // ---- tab chips (the rail became a horizontal segmented row) ----
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        DrawerTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (selected) Color.White else Color.White.copy(alpha = 0.07f))
                                    .clickable {
                                        feedbackToast = null
                                        activeTab = tab
                                    }
                                    .padding(horizontal = 9.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    tab.label,
                                    color = if (selected) Color(0xFF0A0A10) else GlassTextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        // action chips that used to be rail rows
                        TurboActionChip(
                            label = "Keyboard",
                            active = visualKeyboardVisible,
                            onClick = { onToggleVisualKeyboard(!visualKeyboardVisible) }
                        )
                        if (onHideHud != null) {
                            TurboActionChip(label = "Hide HUD", active = false) {
                                onHideHud()
                                onDismiss()
                            }
                        }
                        TurboActionChip(
                            label = "Exit",
                            active = false,
                            danger = true,
                            onClick = { showExitModal = true }
                        )
                    }

                    feedbackToast?.let { msg ->
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ForgeChipShape)
                                .background(GlassCyan.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(msg, color = GlassCyan, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // ---- live telemetry strip (Game Turbo header): FPS / CPU / MEM / TEMP ----
                    if (telemetry != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            TurboStat("FPS", telemetry.fps.takeIf { it > 0 }?.toString() ?: "—",
                                Modifier.weight(1f), (telemetry.fps / 60f).coerceIn(0f, 1f), TurboGreen)
                            TurboStat("CPU",
                                if (telemetry.cpuPercent < 0) "—" else "${telemetry.cpuPercent}%",
                                Modifier.weight(1f), telemetry.cpuFraction.coerceAtLeast(0f), TurboAmber)
                            TurboStat("MEM", if (telemetry.memUsedMb > 0) "${telemetry.memUsedMb}" else "—",
                                Modifier.weight(1f),
                                if (telemetry.memTotalMb > 0) telemetry.memUsedMb.toFloat() / telemetry.memTotalMb else 0f,
                                TurboBlue)
                            TurboStat("TEMP",
                                if (telemetry.tempAvailable) "${telemetry.batteryTempC.toInt()}°" else "—",
                                Modifier.weight(1f),
                                if (telemetry.tempAvailable) ((telemetry.batteryTempC - 25f) / 35f).coerceIn(0f, 1f) else 0f,
                                if (telemetry.tempAvailable && telemetry.batteryTempC >= 45f) TurboRed else TurboAmber)
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    // ---- Boost row: the one Game-Turbo element users recognise ----
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(TurboAccent, Color(0xFFFF4D00))))
                            .clickable {
                                feedbackToast = onBoost()
                            }
                            .padding(horizontal = 11.dp, vertical = 9.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("▲", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black)
                            }
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Boost", color = Color(0xFF160A02), fontSize = 12.5.sp, fontWeight = FontWeight.Black)
                                Text(
                                    telemetry?.let { "Free memory · ${it.memUsedMb} MB in use" }
                                        ?: "Trim caches and free memory",
                                    color = Color(0xFF160A02).copy(alpha = 0.72f),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text("›", color = Color(0xFF160A02), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Scrollable Tab Body
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (activeTab) {
                            DrawerTab.CONTROLS -> {
                                GlassCardGroup {
                                    GlassSwitchRow(
                                        title = "Virtual controller mapping",
                                        subtitle = "On-screen touch gamepad overlay",
                                        checked = touchControlsVisible,
                                        onCheckedChange = onToggleTouchControls
                                    )
                                    HorizontalDivider(color = GlassBorder, thickness = 1.dp)
                                    GlassActionRow(
                                        title = "Mapping scheme",
                                        value = "Customize layout",
                                        onClick = {
                                            onDismiss()
                                            onOpenRemapEditor()
                                        }
                                    )
                                }

                                // Strict mode: honest failure instead of a substituted
                                // transparent PNG / silent WAV / shielded plugin exception.
                                compatOptions?.let { compat ->
                                    GlassCardGroup {
                                        GlassSwitchRow(
                                            title = "Strict mode",
                                            subtitle = if (compat.strict) {
                                                "On — missing assets fail loudly, errors are shown"
                                            } else {
                                                "Off — transparent/silent substitutes hide real errors"
                                            },
                                            checked = compat.strict,
                                            onCheckedChange = { on ->
                                                onUpdateCompatOptions?.invoke(compat.copy(strict = on))
                                            }
                                        )
                                    }
                                }

                                GlassCardGroup {
                                    GlassSwitchRow(
                                        title = "Visual Keyboard",
                                        subtitle = "On-screen QWERTY + F1–F12 keys",
                                        checked = visualKeyboardVisible,
                                        onCheckedChange = {
                                            onToggleVisualKeyboard(it)
                                            if (it) onDismiss()
                                        }
                                    )
                                }

                                GlassCardGroup {
                                    Column(Modifier.padding(12.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Master Audio", color = GlassTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                            Text(
                                                if (audioState.muted) "Muted" else "${(audioState.masterVolume * 100).toInt()}%",
                                                color = GlassCyan,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Slider(
                                            value = audioState.masterVolume,
                                            onValueChange = { vol ->
                                                audioState = audioState.copy(masterVolume = vol, muted = vol == 0f)
                                                scope.launch { controller.applyAudio(audioState) }
                                            },
                                            colors = SliderDefaults.colors(
                                                thumbColor = Color.White,
                                                activeTrackColor = GlassCyan,
                                                inactiveTrackColor = Color(0xFF242430)
                                            )
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            GlassChip("Mute All", selected = audioState.muted) {
                                                audioState = audioState.copy(muted = !audioState.muted)
                                                scope.launch { controller.applyAudio(audioState) }
                                            }
                                            GlassChip("Mute BGM", selected = audioState.bgmMuted) {
                                                audioState = audioState.copy(bgmMuted = !audioState.bgmMuted)
                                                scope.launch { controller.applyAudio(audioState) }
                                            }
                                            GlassChip("Mute SE", selected = audioState.seMuted) {
                                                audioState = audioState.copy(seMuted = !audioState.seMuted)
                                                scope.launch { controller.applyAudio(audioState) }
                                            }
                                        }
                                    }
                                }
                            }

                            DrawerTab.PERFORMANCE -> {
                                val rt = Runtime.getRuntime()
                                val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
                                val maxMb = rt.maxMemory() / (1024 * 1024)

                                // 1. Real Optical-Flow Frame Generation Engine
                                GlassCardGroup {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    "OPTICAL-FLOW FRAME GEN",
                                                    color = GlassTextPrimary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = 0.8.sp
                                                )
                                                Text(
                                                    "Synthesizes motion-compensated intermediate frames",
                                                    color = GlassTextMuted,
                                                    fontSize = 10.5.sp
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(ForgeMicroCutShape)
                                                    .background(if (frameGenMode != FrameGenMode.OFF) GlassCyan else Color(0xFF1F1F2B))
                                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                                            ) {
                                                Text(
                                                    frameGenMode.shortLabel,
                                                    color = if (frameGenMode != FrameGenMode.OFF) Color(0xFF060609) else GlassTextMuted,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = FontFamily.Monospace
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            FrameGenMode.entries.forEach { mode ->
                                                val selected = frameGenMode == mode
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(ForgeChipShape)
                                                        .background(if (selected) GlassCyan else Color(0xFF0B0B11))
                                                        .border(1.dp, if (selected) GlassCyan else GlassBorder, ForgeChipShape)
                                                        .clickable {
                                                            onFrameGenModeChange(mode)
                                                            scope.launch {
                                                                fgStats = controller.setFrameGenMode(mode)
                                                                feedbackToast = "Frame Gen: ${mode.title}"
                                                            }
                                                        }
                                                        .padding(vertical = 8.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        mode.shortLabel,
                                                        color = if (selected) Color(0xFF060609) else GlassTextPrimary,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }

                                        // Live Real-Time Telemetry Strip
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(ForgeButtonShape)
                                                .background(Color(0xFF0A0A10))
                                                .border(1.dp, GlassBorder, ForgeButtonShape)
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            TelemetryMetric("BASE", "${fgStats.baseFps} fps")
                                            TelemetryMetric("OUTPUT", "${fgStats.outputFps} fps", highlight = frameGenMode != FrameGenMode.OFF)
                                            TelemetryMetric("+GEN", "+${fgStats.generatedFps}", highlight = fgStats.generatedFps > 0)
                                            TelemetryMetric("FLOW", "${fgStats.motionPx}px")
                                        }
                                    }
                                    HorizontalDivider(color = GlassBorder)
                                    GlassSwitchRow(
                                        title = "Show Live FPS / Frame-Gen HUD",
                                        subtitle = "Pin monochrome BASE → OUTPUT counter on screen",
                                        checked = showFpsHud,
                                        onCheckedChange = onToggleFpsHud
                                    )
                                }

                                // 2. Speedhack (GameGuardian-style presets + slider)
                                GlassCardGroup {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Speedhack", color = GlassTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            Text("${"%.1f".format(cheatFlags.gameSpeed)}×", color = GlassCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf(0.5f, 1.0f, 1.5f, 2.0f, 3.0f, 4.0f).forEach { spd ->
                                                GlassChip(
                                                    label = "${if (spd == spd.toInt().toFloat()) spd.toInt().toString() else spd.toString()}×",
                                                    selected = kotlin.math.abs(cheatFlags.gameSpeed - spd) < 0.05f
                                                ) {
                                                    cheatFlags = cheatFlags.copy(gameSpeed = spd)
                                                    scope.launch { controller.setGameSpeed(spd) }
                                                }
                                            }
                                        }
                                        Slider(
                                            value = cheatFlags.gameSpeed,
                                            valueRange = 0.5f..4.0f,
                                            steps = 6,
                                            onValueChange = { spd ->
                                                cheatFlags = cheatFlags.copy(gameSpeed = spd)
                                                scope.launch { controller.setGameSpeed(spd) }
                                            },
                                            colors = SliderDefaults.colors(
                                                thumbColor = Color.White,
                                                activeTrackColor = GlassCyan,
                                                inactiveTrackColor = Color(0xFF242430)
                                            )
                                        )
                                    }
                                }

                                // 3. Runtime Diagnostics
                                GlassCardGroup {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Runtime", color = GlassTextMuted, fontSize = 11.5.sp)
                                            Text(engineLabel, color = GlassTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Heap Memory", color = GlassTextMuted, fontSize = 11.5.sp)
                                            Text("$usedMb MB / $maxMb MB", color = GlassCyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                        }
                                    }
                                }

                                if (compatOptions != null && onUpdateCompatOptions != null) {
                                    GlassCardGroup {
                                        GlassSwitchRow(
                                            title = "Force Canvas 2D Mode",
                                            subtitle = "Enable if WebGL flickers or shows black screen",
                                            checked = compatOptions.forceCanvas,
                                            onCheckedChange = {
                                                onUpdateCompatOptions(compatOptions.copy(forceCanvas = it))
                                                onDismiss()
                                            }
                                        )
                                    }
                                }
                            }

                            DrawerTab.CHEATS -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CheatSubTab.entries.forEach { st ->
                                        val label = if (st == CheatSubTab.FROZEN && ggFrozenList.isNotEmpty()) {
                                            "${st.label} (${ggFrozenList.size})"
                                        } else {
                                            st.label
                                        }
                                        GlassChip(label, selected = cheatSubTab == st) { cheatSubTab = st }
                                    }
                                }

                                when (cheatSubTab) {
                                    CheatSubTab.SCANNER -> {
                                        // GameGuardian-Style Search / Refine / Batch-Edit / Freeze Console
                                        GlassCardGroup {
                                            Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                GlassSearchField(
                                                    value = ggQuery,
                                                    onChange = { ggQuery = it },
                                                    placeholder = "Enter value (e.g. gold, HP, item count)…"
                                                )

                                                // Data Type Selector Row
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    listOf("AUTO", "DWORD", "FLOAT", "VAR", "ITEM").forEach { tf ->
                                                        GlassChip(tf, selected = ggType == tf) { ggType = tf }
                                                    }
                                                }

                                                // Primary GG Actions: NEW SCAN · REFINE · FUZZY · RESET
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    GgPrimaryButton(
                                                        label = if (ggBusy) "…" else "NEW SCAN",
                                                        accent = true,
                                                        modifier = Modifier.weight(1.2f)
                                                    ) {
                                                        if (ggBusy) return@GgPrimaryButton
                                                        ggBusy = true
                                                        scope.launch {
                                                            ggResponse = controller.ggNewScan(ggQuery, ggType, "EXACT")
                                                            ggBusy = false
                                                            feedbackToast = "Found ${ggResponse.totalMatches} matches"
                                                        }
                                                    }
                                                    GgPrimaryButton(
                                                        label = "REFINE",
                                                        accent = false,
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        if (ggBusy) return@GgPrimaryButton
                                                        ggBusy = true
                                                        scope.launch {
                                                            ggResponse = controller.ggRefineScan(ggQuery, "EXACT")
                                                            ggBusy = false
                                                            feedbackToast = "Refined → ${ggResponse.totalMatches}"
                                                        }
                                                    }
                                                    GgPrimaryButton(
                                                        label = "FUZZY",
                                                        accent = false,
                                                        modifier = Modifier.weight(0.9f)
                                                    ) {
                                                        if (ggBusy) return@GgPrimaryButton
                                                        ggBusy = true
                                                        scope.launch {
                                                            ggResponse = controller.ggNewScan("", ggType, "FUZZY")
                                                            ggBusy = false
                                                            feedbackToast = "Fuzzy snapshot: ${ggResponse.totalMatches}"
                                                        }
                                                    }
                                                    GgPrimaryButton(
                                                        label = "CLR",
                                                        accent = false,
                                                        modifier = Modifier.weight(0.65f)
                                                    ) {
                                                        scope.launch {
                                                            ggResponse = controller.ggResetScan()
                                                            ggQuery = ""
                                                            ggEditingId = null
                                                            ggShowBatchEdit = false
                                                        }
                                                    }
                                                }

                                                // Fuzzy / Differential Refine Bar (appears when matches exist)
                                                if (ggResponse.totalMatches > 0) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                    ) {
                                                        listOf(
                                                            "≠ CHG" to "CHANGED",
                                                            "▲ INC" to "INCREASED",
                                                            "▼ DEC" to "DECREASED",
                                                            "≡ SAME" to "UNCHANGED"
                                                        ).forEach { (lbl, cond) ->
                                                            GlassChip(lbl) {
                                                                if (ggBusy) return@GlassChip
                                                                ggBusy = true
                                                                scope.launch {
                                                                    ggResponse = controller.ggRefineScan(ggQuery, cond)
                                                                    ggBusy = false
                                                                    feedbackToast = "$lbl → ${ggResponse.totalMatches}"
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        // Results Header + Edit-All Toggle
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (ggResponse.totalMatches == 0) "RESULTS · READY" else "RESULTS · ${ggResponse.totalMatches} FOUND",
                                                color = GlassTextMuted,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.8.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                            if (ggResponse.items.isNotEmpty()) {
                                                GlassChip(if (ggShowBatchEdit) "Hide Edit All" else "Edit All", selected = ggShowBatchEdit) {
                                                    ggShowBatchEdit = !ggShowBatchEdit
                                                }
                                            }
                                        }

                                        // Batch Edit-All Row
                                        if (ggShowBatchEdit && ggResponse.items.isNotEmpty()) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(ForgeButtonShape)
                                                    .background(GlassCard)
                                                    .border(1.dp, GlassCyan.copy(alpha = 0.45f), ForgeButtonShape)
                                                    .padding(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                GlassInlineInput(ggBatchEditVal, { ggBatchEditVal = it }, "New value for all…", Modifier.weight(1f))
                                                Box(
                                                    modifier = Modifier
                                                        .clip(ForgeMicroCutShape)
                                                        .background(GlassCyan)
                                                        .clickable {
                                                            if (ggBatchEditVal.isNotBlank()) {
                                                                scope.launch {
                                                                    val n = controller.ggEditAll(ggBatchEditVal.trim())
                                                                    ggResponse = controller.ggRefineScan("", "FUZZY")
                                                                    ggShowBatchEdit = false
                                                                    feedbackToast = "Edited $n values → ${ggBatchEditVal.trim()}"
                                                                }
                                                            }
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Text("APPLY ALL", color = Color(0xFF060609), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }

                                        // Results List
                                        if (ggResponse.items.isEmpty()) {
                                            GlassHint("1. Enter a live number (e.g. Gold or HP) and tap NEW SCAN.\n2. Change it in-game, enter the new value (or tap ▲ INC / ▼ DEC), and tap REFINE.\n3. Tap any result to Edit or Lock (Freeze).")
                                        } else {
                                            ggResponse.items.take(40).forEach { entry ->
                                                val isEditing = ggEditingId == entry.id
                                                val isFrozen = entry.frozen || ggFrozenList.any { it.id == entry.id }
                                                GgResultRow(
                                                    entry = entry,
                                                    isFrozen = isFrozen,
                                                    isEditing = isEditing,
                                                    editValue = ggEditingVal,
                                                    onEditValueChange = { ggEditingVal = it },
                                                    onStartEdit = {
                                                        ggEditingId = if (isEditing) null else entry.id
                                                        ggEditingVal = entry.value
                                                    },
                                                    onApplyEdit = {
                                                        val nv = ggEditingVal.trim()
                                                        if (nv.isNotEmpty()) {
                                                            scope.launch {
                                                                controller.ggEditValue(entry.id, nv)
                                                                ggEditingId = null
                                                                ggResponse = ggResponse.copy(
                                                                    items = ggResponse.items.map {
                                                                        if (it.id == entry.id) it.copy(value = nv) else it
                                                                    }
                                                                )
                                                                feedbackToast = "${entry.label} = $nv"
                                                            }
                                                        }
                                                    },
                                                    onToggleFreeze = {
                                                        val nextFreeze = !isFrozen
                                                        val targetVal = if (isEditing && ggEditingVal.isNotBlank()) ggEditingVal.trim() else entry.value
                                                        scope.launch {
                                                            ggFrozenList = controller.ggSetFreeze(entry.copy(value = targetVal), nextFreeze)
                                                            ggResponse = ggResponse.copy(
                                                                items = ggResponse.items.map {
                                                                    if (it.id == entry.id) it.copy(frozen = nextFreeze, value = targetVal) else it
                                                                }
                                                            )
                                                            feedbackToast = if (nextFreeze) "Frozen ${entry.label} @ $targetVal" else "Unfroze ${entry.label}"
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    CheatSubTab.FROZEN -> {
                                        if (ggFrozenList.isEmpty()) {
                                            GlassHint("No frozen values yet.\nTap the lock icon on any Search result to pin its value continuously (120ms GameGuardian freeze loop).")
                                        } else {
                                            ggFrozenList.forEach { entry ->
                                                val isEditing = ggEditingId == entry.id
                                                GgResultRow(
                                                    entry = entry,
                                                    isFrozen = true,
                                                    isEditing = isEditing,
                                                    editValue = ggEditingVal,
                                                    onEditValueChange = { ggEditingVal = it },
                                                    onStartEdit = {
                                                        ggEditingId = if (isEditing) null else entry.id
                                                        ggEditingVal = entry.value
                                                    },
                                                    onApplyEdit = {
                                                        val nv = ggEditingVal.trim()
                                                        if (nv.isNotEmpty()) {
                                                            scope.launch {
                                                                ggFrozenList = controller.ggSetFreeze(entry.copy(value = nv), true)
                                                                ggEditingId = null
                                                                feedbackToast = "Updated freeze: ${entry.label} = $nv"
                                                            }
                                                        }
                                                    },
                                                    onToggleFreeze = {
                                                        scope.launch {
                                                            ggFrozenList = controller.ggSetFreeze(entry, false)
                                                            feedbackToast = "Unfroze ${entry.label}"
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    CheatSubTab.QUICK -> {
                                        GlassCardGroup {
                                            GlassHint("Quick toggles act on the game's own Ruby/JS state and need the engine bridge. Use Search for raw RAM edits on any engine.")
                                            GlassSwitchRow("God Mode (Lock HP)", "Keep party HP at 100%", cheatFlags.godMode) {
                                                cheatFlags = cheatFlags.copy(godMode = it)
                                                scope.launch { controller.setCheatFlag("godMode", it) }
                                            }
                                            HorizontalDivider(color = GlassBorder)
                                            GlassSwitchRow("Infinite MP & TP", "Zero skill cost", cheatFlags.infiniteMpTp) {
                                                cheatFlags = cheatFlags.copy(infiniteMpTp = it)
                                                scope.launch { controller.setCheatFlag("infiniteMpTp", it) }
                                            }
                                            HorizontalDivider(color = GlassBorder)
                                            GlassSwitchRow("One-Hit Kill", "Drop enemy HP to 1", cheatFlags.oneHitKill) {
                                                cheatFlags = cheatFlags.copy(oneHitKill = it)
                                                scope.launch { controller.setCheatFlag("oneHitKill", it) }
                                            }
                                            HorizontalDivider(color = GlassBorder)
                                            GlassSwitchRow("Walk Through Walls", "No-Clip passability", cheatFlags.noClip) {
                                                cheatFlags = cheatFlags.copy(noClip = it)
                                                scope.launch { controller.setCheatFlag("noClip", it) }
                                            }
                                            HorizontalDivider(color = GlassBorder)
                                            GlassSwitchRow("No Random Encounters", "Freeze step counter", cheatFlags.noEncounters) {
                                                cheatFlags = cheatFlags.copy(noEncounters = it)
                                                scope.launch { controller.setCheatFlag("noEncounters", it) }
                                            }
                                            HorizontalDivider(color = GlassBorder)
                                            GlassSwitchRow("Force Save & Menu", "Unlock restricted maps", cheatFlags.forceSaveMenu) {
                                                cheatFlags = cheatFlags.copy(forceSaveMenu = it)
                                                scope.launch { controller.setCheatFlag("forceSaveMenu", it) }
                                            }
                                        }
                                    }

                                    CheatSubTab.PARTY -> {
                                        var goldText by remember(snapshot.gold) { mutableStateOf(snapshot.gold.toString()) }
                                        LiveValueRow("GOLD", "Party Gold", goldText, { goldText = it }) {
                                            goldText.trim().toIntOrNull()?.let { amt ->
                                                scope.launch { controller.setGold(amt); refreshSnapshot("Gold = $amt") }
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            GlassChip("+10k") { scope.launch { controller.setGold(snapshot.gold + 10000); refreshSnapshot("+10,000 Gold") } }
                                            GlassChip("+100k") { scope.launch { controller.setGold(snapshot.gold + 100000); refreshSnapshot("+100,000 Gold") } }
                                            GlassChip("999k") { scope.launch { controller.setGold(999999); refreshSnapshot("Gold = 999,999") } }
                                        }
                                        if (snapshot.actors.isEmpty()) {
                                            GlassHint("Enter gameplay and tap Refresh (↻) above to inspect party actors.")
                                        } else {
                                            snapshot.actors.forEach { actor ->
                                                var lvl by remember(actor.id, actor.level) { mutableStateOf(actor.level.toString()) }
                                                var hp by remember(actor.id, actor.hp) { mutableStateOf(actor.hp.toString()) }
                                                var atk by remember(actor.id, actor.atk) { mutableStateOf(actor.atk.toString()) }
                                                GlassCardGroup {
                                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                            Text("${actor.name} · HP ${actor.hp}/${actor.maxHp}", color = GlassCyan, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                                            GlassChip("Max") {
                                                                scope.launch {
                                                                    controller.editActorStat(actor.id, "level", 99)
                                                                    controller.editActorStat(actor.id, "maxHp", 9999)
                                                                    controller.editActorStat(actor.id, "hp", 9999)
                                                                    controller.editActorStat(actor.id, "atk", 999)
                                                                    controller.editActorStat(actor.id, "def", 999)
                                                                    refreshSnapshot("${actor.name} maxed!")
                                                                }
                                                            }
                                                        }
                                                        LiveValueRow("LVL", "Level", lvl, { lvl = it }) {
                                                            lvl.trim().toIntOrNull()?.let { v -> scope.launch { controller.editActorStat(actor.id, "level", v); refreshSnapshot("LVL = $v") } }
                                                        }
                                                        LiveValueRow("HP", "Current HP", hp, { hp = it }) {
                                                            hp.trim().toIntOrNull()?.let { v -> scope.launch { controller.editActorStat(actor.id, "hp", v); refreshSnapshot("HP = $v") } }
                                                        }
                                                        LiveValueRow("ATK", "Attack", atk, { atk = it }) {
                                                            atk.trim().toIntOrNull()?.let { v -> scope.launch { controller.editActorStat(actor.id, "atk", v); refreshSnapshot("ATK = $v") } }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    CheatSubTab.ITEMS -> {
                                        var q by remember { mutableStateOf("") }
                                        var ownedOnly by remember { mutableStateOf(false) }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            GlassChip("All (${snapshot.items.size})", !ownedOnly) { ownedOnly = false }
                                            GlassChip("Owned (${snapshot.items.count { it.count > 0 }})", ownedOnly) { ownedOnly = true }
                                        }
                                        GlassSearchField(q, { q = it }, "Search ${snapshot.items.size} items/weapons/armors...")
                                        val filtered = snapshot.items.filter {
                                            (!ownedOnly || it.count > 0) &&
                                                (q.isBlank() || it.name.contains(q, true) || it.id.toString() == q.trim())
                                        }.take(150)
                                        if (filtered.isEmpty()) {
                                            GlassHint("No items loaded yet. Enter gameplay and tap Refresh (↻).")
                                        } else {
                                            filtered.forEach { item ->
                                                var qty by remember(item.kind, item.id, item.count) { mutableStateOf(item.count.toString()) }
                                                LiveValueRow(
                                                    tag = "${item.kind.first().uppercase()}#${item.id}",
                                                    label = item.name,
                                                    value = qty,
                                                    onValueChange = { qty = it }
                                                ) {
                                                    qty.trim().toIntOrNull()?.let { c ->
                                                        scope.launch {
                                                            controller.setItemCountWithKind(item.id, c, item.kind)
                                                            refreshSnapshot("${item.name} = $c")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    CheatSubTab.VARS -> {
                                        var showSwitches by remember { mutableStateOf(false) }
                                        var activeOnly by remember { mutableStateOf(false) }
                                        var q by remember { mutableStateOf("") }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            GlassChip("Variables (${snapshot.variables.size})", !showSwitches) { showSwitches = false }
                                            GlassChip("Switches (${snapshot.switches.size})", showSwitches) { showSwitches = true }
                                            GlassChip(if (showSwitches) "ON Only" else "Non-Zero", activeOnly) { activeOnly = !activeOnly }
                                        }
                                        GlassSearchField(q, { q = it }, "Filter by name, value, or ID...")
                                        if (!showSwitches) {
                                            val filteredVars = snapshot.variables.filter { v ->
                                                val matchesActive = !activeOnly || (v.value != "0" && v.value.isNotBlank()) || v.locked
                                                val matchesQ = q.isBlank() || v.name.contains(q, true) || v.value.contains(q, true) || v.id.toString().contains(q.trim())
                                                matchesActive && matchesQ
                                            }.take(200)
                                            if (filteredVars.isEmpty()) {
                                                GlassHint("No matching variables. Enter gameplay and tap Refresh (↻) above.")
                                            }
                                            filteredVars.forEach { v ->
                                                    var valText by remember(v.id, v.value) { mutableStateOf(v.value) }
                                                    LiveValueRow(
                                                        tag = "V#${v.id}",
                                                        label = v.name,
                                                        value = valText,
                                                        onValueChange = { valText = it },
                                                        locked = v.locked,
                                                        onToggleLock = {
                                                            scope.launch {
                                                                controller.setVariable(v.id, valText, !v.locked)
                                                                refreshSnapshot("V#${v.id} lock=${!v.locked}")
                                                            }
                                                        }
                                                    ) {
                                                        scope.launch { controller.setVariable(v.id, valText, v.locked); refreshSnapshot("V#${v.id} = $valText") }
                                                    }
                                                }
                                        } else {
                                            val filteredSw = snapshot.switches.filter { sw ->
                                                val matchesActive = !activeOnly || sw.value
                                                val matchesQ = q.isBlank() || sw.name.contains(q, true) || sw.id.toString().contains(q.trim())
                                                matchesActive && matchesQ
                                            }.take(200)
                                            if (filteredSw.isEmpty()) {
                                                GlassHint("No matching switches. Enter gameplay and tap Refresh (↻) above.")
                                            } else {
                                                GlassCardGroup {
                                                    filteredSw.forEachIndexed { i, sw ->
                                                        if (i > 0) HorizontalDivider(color = GlassBorder)
                                                        GlassSwitchRow("S#${sw.id} · ${sw.name}", if (sw.value) "ON" else "OFF", sw.value) { next ->
                                                            scope.launch { controller.setSwitch(sw.id, next); refreshSnapshot("S#${sw.id} = $next") }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    CheatSubTab.MAP -> {
                                        var mapId by remember(snapshot.mapId) { mutableStateOf(snapshot.mapId.toString()) }
                                        var tx by remember(snapshot.playerX) { mutableStateOf(snapshot.playerX.toString()) }
                                        var ty by remember(snapshot.playerY) { mutableStateOf(snapshot.playerY.toString()) }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            GlassInlineInput(mapId, { mapId = it }, "Map", Modifier.weight(1f))
                                            GlassInlineInput(tx, { tx = it }, "X", Modifier.weight(1f))
                                            GlassInlineInput(ty, { ty = it }, "Y", Modifier.weight(1f))
                                        }
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    controller.teleport(mapId.toIntOrNull() ?: 1, tx.toIntOrNull() ?: 1, ty.toIntOrNull() ?: 1)
                                                    onDismiss()
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = ForgeButtonShape,
                                            colors = ButtonDefaults.buttonColors(containerColor = GlassCyan, contentColor = Color(0xFF060609))
                                        ) { Text("Teleport Now", fontWeight = FontWeight.Bold) }
                                    }

                                    CheatSubTab.CONSOLE -> {
                                        OutlinedTextField(
                                            value = consoleInput,
                                            onValueChange = { consoleInput = it },
                                            label = { Text("Live Script") },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    val res = controller.evalScript(consoleInput)
                                                    consoleOutput = if (res.ok) "> ${res.output}" else "ERR: ${res.output}"
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = ForgeButtonShape,
                                            colors = ButtonDefaults.buttonColors(containerColor = GlassCyan, contentColor = Color(0xFF060609))
                                        ) { Text("Execute", fontWeight = FontWeight.Bold) }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(ForgeButtonShape)
                                                .background(Color(0xFF08080D))
                                                .border(1.dp, GlassBorder, ForgeButtonShape)
                                                .padding(10.dp)
                                        ) {
                                            Text(
                                                text = (listOf(consoleOutput) + runtimeLogs.takeLast(8)).joinToString("\n"),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.5.sp,
                                                color = Color(0xFFE4E4EE)
                                            )
                                        }
                                    }
                                }
                            }

                            DrawerTab.SETTINGS -> {
                                GlassCardGroup {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Screen Rotation", color = GlassTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            ScreenRotationMode.entries.forEach { mode ->
                                                GlassChip(mode.label, selected = mode == rotationMode) { onRotationChange(mode) }
                                            }
                                        }
                                    }
                                }

                                if (compatOptions != null && onUpdateCompatOptions != null) {
                                    GlassCardGroup {
                                        GlassSwitchRow(
                                            title = "NW.js Desktop Shim",
                                            subtitle = "PC fs / Buffer / nw.gui emulation",
                                            checked = compatOptions.nwjsShim,
                                            onCheckedChange = {
                                                onUpdateCompatOptions(compatOptions.copy(nwjsShim = it))
                                                onDismiss()
                                            }
                                        )
                                        HorizontalDivider(color = GlassBorder)
                                        GlassSwitchRow(
                                            title = "Plugin Error Guard",
                                            subtitle = "Shield non-fatal plugin TypeErrors",
                                            checked = compatOptions.errorGuard,
                                            onCheckedChange = {
                                                onUpdateCompatOptions(compatOptions.copy(errorGuard = it))
                                                onDismiss()
                                            }
                                        )
                                        HorizontalDivider(color = GlassBorder)
                                        GlassSwitchRow(
                                            title = "Missing Asset Guard",
                                            subtitle = "Fallback transparent image / silent audio",
                                            checked = compatOptions.missingAssetGuard,
                                            onCheckedChange = {
                                                onUpdateCompatOptions(compatOptions.copy(missingAssetGuard = it))
                                                onDismiss()
                                            }
                                        )
                                    }
                                }

                                GlassCardGroup {
                                    GlassActionRow(
                                        title = "Restart Game",
                                        value = "Reload from title",
                                        onClick = {
                                            onDismiss()
                                            controller.restartGame()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExitModal) {
        ExitGameConfirmDialog(
            gameTitle = gameTitle,
            onConfirmExit = {
                showExitModal = false
                controller.exitGame()
            },
            onDismiss = { showExitModal = false }
        )
    }
}

/**
 * One telemetry cell of the Game-Turbo header: label, big value, thin load bar.
 * Values are always measured (PerformanceMonitor); "—" is used when the platform
 * does not expose a number, never a plausible-looking fake.
 */
/** Small pill used for the action chips in the Game-Turbo tab row. */
@Composable
private fun TurboActionChip(
    label: String,
    active: Boolean,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        danger -> TurboRed.copy(alpha = 0.14f)
        active -> TurboAccent
        else -> Color.White.copy(alpha = 0.07f)
    }
    val fg = when {
        danger -> TurboRed
        active -> Color(0xFF160A02)
        else -> GlassTextMuted
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp)
    ) {
        Text(label, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TurboStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    fraction: Float,
    barColor: Color
) {
    Column(
        modifier = modifier
            .clip(ForgeChipShape)
            .background(Color.White.copy(alpha = 0.055f))
            .border(1.dp, Color.White.copy(alpha = 0.06f), ForgeChipShape)
            .padding(horizontal = 7.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            color = GlassTextMuted,
            fontSize = 7.5.sp,
            letterSpacing = 0.7.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            value,
            color = GlassTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 3.dp)
                .height(2.5.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.1f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun RailItemRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    tintOverride: Color? = null,
    onClick: () -> Unit
) {
    val contentColor = tintOverride ?: if (selected) GlassTextPrimary else GlassTextMuted
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeCardSmallShape)
            .background(if (selected) GlassActivePill else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun GlassCardGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeCardShape)
            .background(GlassCard)
            .border(1.dp, GlassBorder, ForgeCardShape)
    ) {
        content()
    }
}

@Composable
private fun GlassSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = GlassTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = GlassTextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = GlassCyan,
                uncheckedThumbColor = Color(0xFFA6A6B4),
                uncheckedTrackColor = Color(0xFF242430),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
private fun GlassActionRow(
    title: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = GlassTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text(value, color = GlassTextMuted, fontSize = 12.sp)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = GlassTextMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun GlassChip(label: String, selected: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(ForgeChipShape)
            .background(if (selected) GlassCyan.copy(alpha = 0.20f) else GlassCard)
            .border(1.dp, if (selected) GlassCyan else GlassBorder, ForgeChipShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, color = if (selected) GlassCyan else GlassTextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun GlassSearchField(value: String, onChange: (String) -> Unit, placeholder: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(ForgeButtonShape)
            .background(Color(0xFF0A0A10))
            .border(1.dp, GlassBorder, ForgeButtonShape)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) Text(placeholder, color = GlassTextMuted, fontSize = 12.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = GlassTextPrimary, fontSize = 12.5.sp),
            cursorBrush = SolidColor(GlassCyan),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun GlassInlineInput(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier) {
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(ForgeChipShape)
            .background(Color(0xFF0A0A10))
            .border(1.dp, GlassBorder, ForgeChipShape)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) Text(placeholder, color = GlassTextMuted, fontSize = 11.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = GlassTextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(GlassCyan),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LiveValueRow(
    tag: String,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    locked: Boolean = false,
    onToggleLock: (() -> Unit)? = null,
    onApply: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeButtonShape)
            .background(GlassCard)
            .border(1.dp, GlassBorder, ForgeButtonShape)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(tag, color = GlassCyan, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        Text(label, color = GlassTextPrimary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (onToggleLock != null) {
            Icon(
                if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                null,
                tint = if (locked) GlassCyan else GlassTextMuted,
                modifier = Modifier.size(16.dp).clickable(onClick = onToggleLock)
            )
        }
        GlassInlineInput(value, onValueChange, "0", Modifier.width(66.dp))
        Box(
            modifier = Modifier
                .clip(ForgeMicroCutShape)
                .background(GlassCyan)
                .clickable(onClick = onApply)
                .padding(horizontal = 9.dp, vertical = 6.dp)
        ) {
            Text("Set", color = Color(0xFF060609), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun GlassHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeCardSmallShape)
            .background(GlassCard)
            .border(1.dp, GlassBorder, ForgeCardSmallShape)
            .padding(12.dp)
    ) {
        Text(text, color = GlassTextMuted, fontSize = 11.5.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun TelemetryMetric(label: String, value: String, highlight: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = GlassTextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Text(
            value,
            color = if (highlight) GlassCyan else GlassTextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun GgPrimaryButton(
    label: String,
    accent: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(ForgeChipShape)
            .background(if (accent) GlassCyan else Color(0xFF1A1A24))
            .border(1.dp, if (accent) GlassCyan else GlassBorder, ForgeChipShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (accent) Color(0xFF060609) else GlassTextPrimary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun GgResultRow(
    entry: ScannerEntry,
    isFrozen: Boolean,
    isEditing: Boolean,
    editValue: String,
    onEditValueChange: (String) -> Unit,
    onStartEdit: () -> Unit,
    onApplyEdit: () -> Unit,
    onToggleFreeze: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeButtonShape)
            .background(if (isFrozen) Color(0xFF191923) else GlassCard)
            .border(1.dp, if (isFrozen) GlassCyan.copy(alpha = 0.55f) else GlassBorder, ForgeButtonShape)
            .clickable(onClick = onStartEdit)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(ForgeMicroCutShape)
                    .background(Color(0xFF0A0A10))
                    .border(1.dp, GlassBorder, ForgeMicroCutShape)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(entry.type.take(5), color = GlassTextMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    entry.label,
                    color = GlassTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    entry.id,
                    color = GlassTextMuted,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                entry.value,
                color = GlassCyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(ForgeMicroCutShape)
                    .background(if (isFrozen) GlassCyan else Color(0xFF0A0A10))
                    .border(1.dp, if (isFrozen) GlassCyan else GlassBorder, ForgeMicroCutShape)
                    .clickable(onClick = onToggleFreeze),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFrozen) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = "Freeze",
                    tint = if (isFrozen) Color(0xFF060609) else GlassTextMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        if (isEditing) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GlassInlineInput(editValue, onEditValueChange, "New value", Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(ForgeMicroCutShape)
                        .background(GlassCyan)
                        .clickable(onClick = onApplyEdit)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("WRITE", color = Color(0xFF060609), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Monochrome chamfered live FPS / Frame-Gen HUD pill shown in-game when enabled.
 */
@Composable
fun LiveFrameGenHud(
    stats: FrameGenStats,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(ForgeMicroCutShape)
            .background(Color(0xD6060609))
            .border(1.dp, Color(0x884A4A56), ForgeMicroCutShape)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val text = if (stats.mode != FrameGenMode.OFF && stats.generatedFps > 0) {
            "${stats.baseFps}→${stats.outputFps} FPS  ·  FG ${stats.mode.shortLabel} (+${stats.generatedFps})"
        } else if (stats.mode != FrameGenMode.OFF) {
            "${stats.outputFps} FPS  ·  FG ${stats.mode.shortLabel}"
        } else {
            "${stats.outputFps.takeIf { it > 0 } ?: stats.baseFps} FPS"
        }
        Text(
            text = text,
            color = Color(0xFFF6F6FA),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
