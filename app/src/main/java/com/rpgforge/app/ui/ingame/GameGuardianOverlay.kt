package com.rpgforge.app.ui.ingame

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rpgforge.app.core.bridge.LiveEngineController
import com.rpgforge.app.engine.shared.MemoryCellRow
import com.rpgforge.app.engine.shared.NativeMemoryScanner
import com.rpgforge.app.engine.shared.ScannerEntry
import com.rpgforge.app.engine.shared.ScannerResponse
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeButtonShape
import com.rpgforge.app.ui.theme.ForgeCardShape
import com.rpgforge.app.ui.theme.ForgeChipShape
import com.rpgforge.app.ui.theme.ForgeDialogShape
import com.rpgforge.app.ui.theme.ForgeHexagonShape
import com.rpgforge.app.ui.theme.ForgeMicroCutShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val GgBg = Color(0xEC08080D)
private val GgPanel = Color(0xFF101018)
private val GgCard = Color(0xFF161621)
private val GgBorder = Color(0xFF323242)
private val GgText = Color(0xFFF6F6FA)
private val GgMuted = Color(0xFF8E8E9E)
private val GgWhite = Color(0xFFFFFFFF)

private enum class GgTab(val label: String, val icon: ImageVector) {
    SEARCH("SEARCH", Icons.Rounded.Search),
    SAVED("SAVED", Icons.Rounded.Star),
    MEMORY("MEMORY", Icons.Rounded.Memory),
    SETTINGS("SPEED", Icons.Rounded.Settings)
}

private val SPEED_STEPS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.5f, 2.0f, 3.0f, 5.0f, 10.0f)

/**
 * Separate draggable monochrome hexagonal GameGuardian floating trigger button.
 * - Tap: opens full authentic 4-tab GameGuardian overlay window.
 * - Long-press: toggles GameGuardian's iconic compact Floating Speedhack Bar (« 1.0× »).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BoxScope.FloatingGgButton(
    currentSpeed: Float,
    opacity: Float = 0.88f,
    onOpenGgWindow: () -> Unit,
    onSpeedChange: (Float) -> Unit
) {
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var showSpeedPill by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 68.dp, end = 12.dp)
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .alpha(opacity.coerceIn(0.25f, 1f)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (showSpeedPill) {
            Row(
                modifier = Modifier
                    .clip(ForgeChipShape)
                    .background(Color(0xEE08080D))
                    .border(1.dp, ForgeBevelBorderBrush, ForgeChipShape)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "«",
                    color = GgWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .clickable {
                            val idx = SPEED_STEPS.indexOfLast { it < currentSpeed - 0.01f }.coerceAtLeast(0)
                            onSpeedChange(SPEED_STEPS[idx])
                        }
                        .padding(horizontal = 4.dp)
                )
                Text(
                    text = "${if (currentSpeed == currentSpeed.toInt().toFloat()) currentSpeed.toInt() else currentSpeed}×",
                    color = GgWhite,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.combinedClickable(
                        onClick = { },
                        onLongClick = { onSpeedChange(1.0f) }
                    )
                )
                Text(
                    "»",
                    color = GgWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .clickable {
                            val idx = SPEED_STEPS.indexOfFirst { it > currentSpeed + 0.01f }.let {
                                if (it == -1) SPEED_STEPS.lastIndex else it
                            }
                            onSpeedChange(SPEED_STEPS[idx])
                        }
                        .padding(horizontal = 4.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(ForgeHexagonShape)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX = (offsetX + dragAmount.x).coerceIn(-1600f, 40f)
                        offsetY = (offsetY + dragAmount.y).coerceIn(-60f, 1200f)
                    }
                }
                .combinedClickable(
                    onClick = onOpenGgWindow,
                    onLongClick = { showSpeedPill = !showSpeedPill }
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f
                val cy = h * 0.5f
                fun hexPath(r: Float): Path {
                    val p = Path()
                    for (i in 0..5) {
                        val a = Math.toRadians((60 * i - 90).toDouble())
                        val x = cx + r * cos(a).toFloat()
                        val y = cy + r * sin(a).toFloat()
                        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                    }
                    p.close()
                    return p
                }
                val outer = hexPath(minOf(w, h) * 0.47f)
                val inner = hexPath(minOf(w, h) * 0.37f)
                drawPath(
                    outer,
                    Brush.linearGradient(listOf(Color(0xEE1A1A24), Color(0xF2050508)), Offset.Zero, Offset(w, h))
                )
                drawPath(inner, Color(0x40FFFFFF), style = Stroke(1.dp.toPx()))
                drawPath(
                    outer,
                    Brush.linearGradient(listOf(Color.White, Color(0xFF666676), Color.White), Offset.Zero, Offset(w, h)),
                    style = Stroke(1.6.dp.toPx())
                )
                // Top & bottom reticle ticks
                drawLine(Color(0xCCFFFFFF), Offset(cx, h * 0.14f), Offset(cx, h * 0.22f), strokeWidth = 1.4.dp.toPx())
                drawLine(Color(0xCCFFFFFF), Offset(cx, h * 0.78f), Offset(cx, h * 0.86f), strokeWidth = 1.4.dp.toPx())
            }
            Text(
                text = "GG",
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.5.sp
            )
        }
    }
}

/**
 * Complete GameGuardian-inspired 4-Tab Floating Cheat Window for Compose engines
 * (RPG Maker MV/MZ, RGSS XP/VX/VXA, EasyRPG 2000/2003).
 */
@Composable
fun GameGuardianOverlayDialog(
    gameTitle: String,
    engineLabel: String,
    controller: LiveEngineController,
    currentSpeed: Float,
    ggOpacity: Float,
    onSpeedChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(GgTab.SEARCH) }
    var isPaused by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    // Search state: ENGINE (live RPG state) or NATIVE RAM (/proc/self/mem)
    var useNativeRam by remember { mutableStateOf(false) }
    var regionMask by remember { mutableIntStateOf(NativeMemoryScanner.REG_DEFAULT) }
    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("AUTO") }
    var selectedCond by remember { mutableStateOf("EXACT") }
    var scanResp by remember { mutableStateOf(ScannerResponse()) }
    var frozenList by remember { mutableStateOf<List<ScannerEntry>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }

    // Inline edit & Batch Edit-All state
    var editingId by remember { mutableStateOf<String?>(null) }
    var editingVal by remember { mutableStateOf("") }
    var editingFreezeMode by remember { mutableIntStateOf(NativeMemoryScanner.FREEZE_NORMAL) }
    var editingRangeMin by remember { mutableStateOf("0") }
    var editingRangeMax by remember { mutableStateOf("999999") }

    var showBatchEdit by remember { mutableStateOf(false) }
    var batchVal by remember { mutableStateOf("") }
    var batchStep by remember { mutableStateOf("0") }

    // Memory Editor state
    var memBaseAddr by remember { mutableLongStateOf(0L) }
    var memAddrInput by remember { mutableStateOf("") }
    var memCells by remember { mutableStateOf<List<MemoryCellRow>>(emptyList()) }
    var memEditAddr by remember { mutableLongStateOf(0L) }
    var memEditVal by remember { mutableStateOf("") }

    // Speed & Time Jump & Console state
    var timeJumpSec by remember { mutableStateOf("60") }
    var freezeInterval by remember { mutableLongStateOf(NativeMemoryScanner.getFreezeIntervalMs()) }
    var scriptInput by remember { mutableStateOf("\$gameParty.gainGold(50000)") }
    var scriptOutput by remember { mutableStateOf("") }

    fun refreshFrozen() {
        scope.launch {
            val eng = controller.ggGetFrozen()
            val ram = withContext(Dispatchers.IO) { NativeMemoryScanner.getFrozenList() }
            frozenList = (eng + ram).distinctBy { it.id }
        }
    }

    fun loadMemAt(addr: Long) {
        if (addr == 0L) return
        memBaseAddr = addr
        memAddrInput = "0x${addr.toULong().toString(16).uppercase()}"
        scope.launch {
            memCells = withContext(Dispatchers.IO) { NativeMemoryScanner.readMemoryBlock(addr, 24) }
        }
    }

    LaunchedEffect(Unit) { refreshFrozen() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = true)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(onClick = onDismiss)
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .fillMaxHeight(0.92f)
                    .widthIn(min = 340.dp, max = 640.dp)
                    .clip(ForgeDialogShape)
                    .background(GgBg)
                    .border(1.2.dp, ForgeBevelBorderBrush, ForgeDialogShape)
                    .clickable(enabled = false) {}
            ) {
                // ── Top GameGuardian Header Bar (Pause · Process · Count · Refresh · Close) ──
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GgPanel)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Pause / Resume Game button
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(ForgeMicroCutShape)
                            .background(if (isPaused) GgWhite else GgCard)
                            .border(1.dp, if (isPaused) GgWhite else GgBorder, ForgeMicroCutShape)
                            .clickable {
                                isPaused = !isPaused
                                scope.launch {
                                    controller.ggSetPaused(isPaused)
                                    statusBanner = if (isPaused) "Game paused" else "Game resumed"
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            "Pause",
                            tint = if (isPaused) Color(0xFF060609) else GgWhite,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Column(Modifier.weight(1f)) {
                        Text(
                            "GG // $gameTitle",
                            color = GgWhite,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "$engineLabel · PID ${android.os.Process.myPid()} · ${scanResp.totalMatches} matches",
                            color = GgMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(ForgeMicroCutShape)
                            .background(GgCard)
                            .border(1.dp, GgBorder, ForgeMicroCutShape)
                            .clickable {
                                refreshFrozen()
                                if (memBaseAddr != 0L) loadMemAt(memBaseAddr)
                                statusBanner = "Refreshed live values"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Refresh, "Refresh", tint = GgWhite, modifier = Modifier.size(15.dp))
                    }

                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(ForgeMicroCutShape)
                            .background(GgCard)
                            .border(1.dp, GgBorder, ForgeMicroCutShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, "Hide", tint = GgMuted, modifier = Modifier.size(15.dp))
                    }
                }

                // ── Iconic GameGuardian 4-Tab Bookmark Bar ──
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0C0C12))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GgTab.entries.forEach { tab ->
                        val active = activeTab == tab
                        val title = if (tab == GgTab.SAVED && frozenList.isNotEmpty()) "${tab.label} (${frozenList.size})" else tab.label
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(ForgeChipShape)
                                .background(if (active) GgWhite else GgCard)
                                .border(1.dp, if (active) GgWhite else GgBorder, ForgeChipShape)
                                .clickable { activeTab = tab }
                                .padding(vertical = 7.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                tab.icon,
                                null,
                                tint = if (active) Color(0xFF060609) else GgMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                title,
                                color = if (active) Color(0xFF060609) else GgText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1
                            )
                        }
                    }
                }

                statusBanner?.let { msg ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF1A1A26))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(msg, color = GgWhite, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                    }
                }

                HorizontalDivider(color = GgBorder)

                // ── Tab Body ──
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (activeTab) {
                        GgTab.SEARCH -> {
                            // 1. Scan Scope: ENGINE Live State vs NATIVE RAM (/proc/self/mem)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GgChipBtn("ENGINE STATE", selected = !useNativeRam, modifier = Modifier.weight(1f)) {
                                    useNativeRam = false
                                }
                                GgChipBtn("NATIVE RAM (/proc)", selected = useNativeRam, modifier = Modifier.weight(1f)) {
                                    useNativeRam = true
                                }
                            }

                            // Memory Region Selector when NATIVE RAM is active
                            if (useNativeRam) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    listOf(
                                        "A:Anon" to NativeMemoryScanner.REG_ANON,
                                        "Ca:Alloc" to NativeMemoryScanner.REG_C_ALLOC,
                                        "Ch:Heap" to NativeMemoryScanner.REG_C_HEAP,
                                        "Jh:Java" to NativeMemoryScanner.REG_JAVA_HEAP,
                                        "O:Other" to NativeMemoryScanner.REG_OTHER
                                    ).forEach { (lbl, bit) ->
                                        val on = (regionMask and bit) != 0
                                        GgMiniChip(lbl, selected = on) {
                                            regionMask = if (on) (regionMask and bit.inv()) else (regionMask or bit)
                                            NativeMemoryScanner.setRegionMask(regionMask)
                                        }
                                    }
                                }
                            }

                            // 2. Search Input (supports Exact, Range 100~200, Group 100;50::64)
                            GgInputBox(
                                value = query,
                                onChange = { query = it },
                                placeholder = "Value (500) · Range (100~200) · Group (100;50::64)"
                            )

                            // 3. Authentic GG Data Type Row
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                val types = if (useNativeRam) {
                                    listOf("AUTO", "DWORD", "FLOAT", "QWORD", "DOUBLE", "WORD", "BYTE", "XOR")
                                } else {
                                    listOf("AUTO", "DWORD", "FLOAT", "VAR", "ITEM")
                                }
                                types.forEach { t ->
                                    GgMiniChip(t, selected = selectedType == t) { selectedType = t }
                                }
                            }

                            // 4. Comparison Sign Row (= ≠ > < +Δ -Δ)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                listOf(
                                    "=" to "EXACT",
                                    "≠" to "NOT_EQUAL",
                                    ">" to "GREATER",
                                    "<" to "LESS",
                                    "▲ INC" to "INCREASED",
                                    "▼ DEC" to "DECREASED",
                                    "≠ CHG" to "CHANGED",
                                    "≡ SAME" to "UNCHANGED",
                                    "+Δ" to "INC_BY",
                                    "-Δ" to "DEC_BY"
                                ).forEach { (lbl, cond) ->
                                    GgMiniChip(lbl, selected = selectedCond == cond) { selectedCond = cond }
                                }
                            }

                            // 5. Primary Action Bar: NEW SEARCH · REFINE · FUZZY · CLEAR
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GgChipBtn(if (busy) "SCANNING…" else "NEW SEARCH", selected = true, modifier = Modifier.weight(1.3f)) {
                                    if (busy) return@GgChipBtn
                                    busy = true
                                    scope.launch {
                                        scanResp = if (useNativeRam) {
                                            withContext(Dispatchers.IO) {
                                                NativeMemoryScanner.setRegionMask(regionMask)
                                                NativeMemoryScanner.smartNewScan(
                                                    query,
                                                    NativeMemoryScanner.parseTypeCode(selectedType),
                                                    condStringToNative(selectedCond)
                                                )
                                            }
                                        } else {
                                            controller.ggNewScan(query, selectedType, selectedCond)
                                        }
                                        busy = false
                                        statusBanner = scanResp.status
                                    }
                                }
                                GgChipBtn("REFINE", selected = false, modifier = Modifier.weight(1f)) {
                                    if (busy) return@GgChipBtn
                                    busy = true
                                    scope.launch {
                                        scanResp = if (useNativeRam) {
                                            withContext(Dispatchers.IO) {
                                                NativeMemoryScanner.smartRefine(query, condStringToNative(selectedCond))
                                            }
                                        } else {
                                            controller.ggRefineScan(query, selectedCond)
                                        }
                                        busy = false
                                        statusBanner = scanResp.status
                                    }
                                }
                                GgChipBtn("FUZZY", selected = false, modifier = Modifier.weight(0.9f)) {
                                    if (busy) return@GgChipBtn
                                    busy = true
                                    scope.launch {
                                        scanResp = if (useNativeRam) {
                                            withContext(Dispatchers.IO) {
                                                NativeMemoryScanner.setRegionMask(regionMask)
                                                NativeMemoryScanner.newScan(
                                                    NativeMemoryScanner.parseTypeCode(selectedType),
                                                    NativeMemoryScanner.COND_FUZZY,
                                                    0.0
                                                )
                                            }
                                        } else {
                                            controller.ggNewScan("", selectedType, "FUZZY")
                                        }
                                        busy = false
                                        statusBanner = "Fuzzy baseline: ${scanResp.totalMatches} values"
                                    }
                                }
                                GgChipBtn("CLR", selected = false, modifier = Modifier.weight(0.6f)) {
                                    scope.launch {
                                        if (useNativeRam) NativeMemoryScanner.reset()
                                        else controller.ggResetScan()
                                        scanResp = ScannerResponse()
                                        query = ""
                                        editingId = null
                                        statusBanner = "Search cleared"
                                    }
                                }
                            }

                            // 6. Results Header + Batch Edit-All Toggle
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "RESULTS (${scanResp.totalMatches})",
                                    color = GgMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (scanResp.items.isNotEmpty()) {
                                    GgMiniChip(if (showBatchEdit) "Hide Edit All" else "EDIT ALL", selected = showBatchEdit) {
                                        showBatchEdit = !showBatchEdit
                                    }
                                }
                            }

                            if (showBatchEdit && scanResp.items.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(ForgeButtonShape)
                                        .background(GgCard)
                                        .border(1.dp, GgWhite.copy(alpha = 0.5f), ForgeButtonShape)
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    GgInputBox(batchVal, { batchVal = it }, "Value", Modifier.weight(1.2f))
                                    GgInputBox(batchStep, { batchStep = it }, "+Step", Modifier.weight(0.7f))
                                    GgChipBtn("APPLY", selected = true) {
                                        val v = batchVal.trim()
                                        val st = batchStep.trim().toDoubleOrNull() ?: 0.0
                                        if (v.isNotEmpty()) {
                                            scope.launch {
                                                val n = if (useNativeRam) {
                                                    withContext(Dispatchers.IO) { NativeMemoryScanner.writeAll(v.toDoubleOrNull() ?: 0.0, st) }
                                                } else {
                                                    controller.ggEditAll(v, st)
                                                }
                                                showBatchEdit = false
                                                statusBanner = "Batch edited $n entries (step=$st)"
                                            }
                                        }
                                    }
                                }
                            }

                            if (scanResp.items.isEmpty()) {
                                GgInfoCard("• Known Search: enter exact value (e.g. 500), range (100~200), or Group (100;50::64) → NEW SEARCH.\n• Fuzzy Search: tap FUZZY, change value in-game, then REFINE with ▲ INC / ▼ DEC / ≠ CHG.\n• Long-press the floating GG button anytime for instant Speedhack (« 1× »).")
                            } else {
                                scanResp.items.take(60).forEach { entry ->
                                    val isEd = editingId == entry.id
                                    val isFz = entry.frozen || frozenList.any { it.id == entry.id }
                                    GgEntryCard(
                                        entry = entry,
                                        isFrozen = isFz,
                                        isEditing = isEd,
                                        editVal = editingVal,
                                        freezeMode = editingFreezeMode,
                                        rangeMin = editingRangeMin,
                                        rangeMax = editingRangeMax,
                                        onEditValChange = { editingVal = it },
                                        onFreezeModeChange = { editingFreezeMode = it },
                                        onRangeMinChange = { editingRangeMin = it },
                                        onRangeMaxChange = { editingRangeMax = it },
                                        onToggleExpand = {
                                            if (isEd) {
                                                editingId = null
                                            } else {
                                                editingId = entry.id
                                                editingVal = entry.value
                                                editingFreezeMode = entry.freezeMode
                                                editingRangeMin = entry.rangeMin.toInt().toString()
                                                editingRangeMax = entry.rangeMax.toInt().toString()
                                            }
                                        },
                                        onWrite = {
                                            val nv = editingVal.trim()
                                            if (nv.isNotEmpty()) {
                                                scope.launch {
                                                    val ok = if (entry.rawAddr != 0L) {
                                                        withContext(Dispatchers.IO) {
                                                            NativeMemoryScanner.writeValue(entry.rawAddr, entry.nativeType, nv.toDoubleOrNull() ?: 0.0)
                                                        }
                                                    } else {
                                                        controller.ggEditValue(entry.id, nv)
                                                    }
                                                    if (ok) {
                                                        scanResp = scanResp.copy(items = scanResp.items.map {
                                                            if (it.id == entry.id) it.copy(value = nv) else it
                                                        })
                                                        editingId = null
                                                        statusBanner = "Wrote ${entry.label} = $nv"
                                                    }
                                                }
                                            }
                                        },
                                        onToggleFreeze = {
                                            val next = !isFz
                                            val tv = if (isEd && editingVal.isNotBlank()) editingVal.trim() else entry.value
                                            val updated = entry.copy(
                                                value = tv,
                                                freezeMode = editingFreezeMode,
                                                rangeMin = editingRangeMin.toDoubleOrNull() ?: 0.0,
                                                rangeMax = editingRangeMax.toDoubleOrNull() ?: 999999.0
                                            )
                                            scope.launch {
                                                if (entry.rawAddr != 0L) {
                                                    withContext(Dispatchers.IO) {
                                                        NativeMemoryScanner.setFreeze(
                                                            addr = entry.rawAddr,
                                                            type = entry.nativeType,
                                                            value = tv.toDoubleOrNull() ?: 0.0,
                                                            label = entry.label,
                                                            enabled = next,
                                                            freezeMode = updated.freezeMode,
                                                            rangeMin = updated.rangeMin,
                                                            rangeMax = updated.rangeMax
                                                        )
                                                    }
                                                } else {
                                                    controller.ggSetFreeze(updated, next)
                                                }
                                                refreshFrozen()
                                                statusBanner = if (next) "Frozen ${entry.label} (${NativeMemoryScanner.freezeModeLabel(updated.freezeMode)})" else "Unfroze ${entry.label}"
                                            }
                                        },
                                        onGotoMemory = if (entry.rawAddr != 0L) {
                                            {
                                                loadMemAt(entry.rawAddr)
                                                activeTab = GgTab.MEMORY
                                            }
                                        } else null
                                    )
                                }
                            }
                        }

                        GgTab.SAVED -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "SAVED / FROZEN LIST (${frozenList.size})",
                                    color = GgMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (frozenList.isNotEmpty()) {
                                    GgMiniChip("UNFREEZE ALL") {
                                        scope.launch {
                                            frozenList.forEach { f ->
                                                if (f.rawAddr != 0L) {
                                                    NativeMemoryScanner.setFreeze(f.rawAddr, f.nativeType, 0.0, f.label, false)
                                                } else {
                                                    controller.ggSetFreeze(f, false)
                                                }
                                            }
                                            refreshFrozen()
                                            statusBanner = "Unfroze all saved items"
                                        }
                                    }
                                }
                            }

                            if (frozenList.isEmpty()) {
                                GgInfoCard("Saved / Frozen list is empty.\nLock any value in SEARCH or MEMORY with one of GameGuardian's 4 freeze modes (= Lock, ↑ May Increase, ↓ May Decrease, ↔ In Range).")
                            } else {
                                frozenList.forEach { entry ->
                                    val isEd = editingId == entry.id
                                    GgEntryCard(
                                        entry = entry,
                                        isFrozen = true,
                                        isEditing = isEd,
                                        editVal = editingVal,
                                        freezeMode = editingFreezeMode,
                                        rangeMin = editingRangeMin,
                                        rangeMax = editingRangeMax,
                                        onEditValChange = { editingVal = it },
                                        onFreezeModeChange = { editingFreezeMode = it },
                                        onRangeMinChange = { editingRangeMin = it },
                                        onRangeMaxChange = { editingRangeMax = it },
                                        onToggleExpand = {
                                            if (isEd) editingId = null
                                            else {
                                                editingId = entry.id
                                                editingVal = entry.value
                                                editingFreezeMode = entry.freezeMode
                                                editingRangeMin = entry.rangeMin.toInt().toString()
                                                editingRangeMax = entry.rangeMax.toInt().toString()
                                            }
                                        },
                                        onWrite = {
                                            val nv = editingVal.trim()
                                            val updated = entry.copy(
                                                value = nv,
                                                freezeMode = editingFreezeMode,
                                                rangeMin = editingRangeMin.toDoubleOrNull() ?: 0.0,
                                                rangeMax = editingRangeMax.toDoubleOrNull() ?: 999999.0
                                            )
                                            scope.launch {
                                                if (entry.rawAddr != 0L) {
                                                    NativeMemoryScanner.setFreeze(
                                                        entry.rawAddr, entry.nativeType, nv.toDoubleOrNull() ?: 0.0,
                                                        entry.label, true, updated.freezeMode, updated.rangeMin, updated.rangeMax
                                                    )
                                                } else {
                                                    controller.ggSetFreeze(updated, true)
                                                }
                                                editingId = null
                                                refreshFrozen()
                                                statusBanner = "Updated freeze: ${entry.label} (${NativeMemoryScanner.freezeModeLabel(updated.freezeMode)})"
                                            }
                                        },
                                        onToggleFreeze = {
                                            scope.launch {
                                                if (entry.rawAddr != 0L) {
                                                    NativeMemoryScanner.setFreeze(entry.rawAddr, entry.nativeType, 0.0, entry.label, false)
                                                } else {
                                                    controller.ggSetFreeze(entry, false)
                                                }
                                                refreshFrozen()
                                            }
                                        },
                                        onGotoMemory = if (entry.rawAddr != 0L) {
                                            { loadMemAt(entry.rawAddr); activeTab = GgTab.MEMORY }
                                        } else null
                                    )
                                }
                            }
                        }

                        GgTab.MEMORY -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                GgInputBox(memAddrInput, { memAddrInput = it }, "Hex Address (e.g. 0x7A4B1000)", Modifier.weight(1f))
                                GgChipBtn("GOTO", selected = true) {
                                    val parsed = memAddrInput.trim().removePrefix("0x").removePrefix("0X").toLongOrNull(16)
                                    if (parsed != null) loadMemAt(parsed)
                                    else statusBanner = "Invalid hex address"
                                }
                            }

                            if (memBaseAddr != 0L) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    GgMiniChip("−0x40") { loadMemAt((memBaseAddr - 0x40).coerceAtLeast(0x1000L)) }
                                    GgMiniChip("−0x10") { loadMemAt((memBaseAddr - 0x10).coerceAtLeast(0x1000L)) }
                                    GgMiniChip("+0x10") { loadMemAt(memBaseAddr + 0x10) }
                                    GgMiniChip("+0x40") { loadMemAt(memBaseAddr + 0x40) }
                                }
                            }

                            if (memCells.isEmpty()) {
                                GgInfoCard("Real Hex / Memory Editor.\nRun a NATIVE RAM search and tap [MEM] on any result — or enter a hex address above — to inspect & edit neighboring DWORD / FLOAT / HEX memory cells.")
                            } else {
                                memCells.forEach { cell ->
                                    val isEd = memEditAddr == cell.rawAddr
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(ForgeButtonShape)
                                            .background(GgCard)
                                            .border(1.dp, if (isEd) GgWhite else GgBorder, ForgeButtonShape)
                                            .clickable {
                                                memEditAddr = if (isEd) 0L else cell.rawAddr
                                                memEditVal = cell.dword.toString()
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(cell.addrHex, color = GgMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                            Text(cell.hex, color = Color(0xFFB4B4C4), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                            Text("D:${cell.dword}", color = GgWhite, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                            Text("F:${cell.floatStr}", color = GgMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                        }
                                        if (isEd) {
                                            Spacer(Modifier.height(6.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                GgInputBox(memEditVal, { memEditVal = it }, "New DWORD", Modifier.weight(1f))
                                                GgChipBtn("WRITE", selected = true) {
                                                    val v = memEditVal.trim().toDoubleOrNull()
                                                    if (v != null) {
                                                        scope.launch {
                                                            withContext(Dispatchers.IO) {
                                                                NativeMemoryScanner.writeValue(cell.rawAddr, NativeMemoryScanner.TYPE_DWORD, v)
                                                            }
                                                            memEditAddr = 0L
                                                            loadMemAt(memBaseAddr)
                                                            statusBanner = "Wrote ${cell.addrHex} = ${v.toInt()}"
                                                        }
                                                    }
                                                }
                                                GgChipBtn("FREEZE", selected = false) {
                                                    val v = memEditVal.trim().toDoubleOrNull() ?: cell.dword.toDouble()
                                                    scope.launch {
                                                        withContext(Dispatchers.IO) {
                                                            NativeMemoryScanner.setFreeze(cell.rawAddr, NativeMemoryScanner.TYPE_DWORD, v, "MEM ${cell.addrHex}", true)
                                                        }
                                                        refreshFrozen()
                                                        statusBanner = "Frozen ${cell.addrHex}"
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        GgTab.SETTINGS -> {
                            // 1. Speedhack
                            GgSectionCard("SPEEDHACK (LONG-PRESS GG ICON FOR QUICK BAR)") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    SPEED_STEPS.forEach { spd ->
                                        val lbl = "${if (spd == spd.toInt().toFloat()) spd.toInt() else spd}×"
                                        GgMiniChip(lbl, selected = kotlin.math.abs(currentSpeed - spd) < 0.03f) {
                                            onSpeedChange(spd)
                                            statusBanner = "Speedhack → $lbl"
                                        }
                                    }
                                }
                            }

                            // 2. Time Jump
                            GgSectionCard("TIME JUMP (ADVANCE IN-GAME CLOCK)") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    listOf("+10s" to 10.0, "+60s" to 60.0, "+5m" to 300.0, "+1h" to 3600.0, "+24h" to 86400.0).forEach { (lbl, sec) ->
                                        GgMiniChip(lbl) {
                                            scope.launch { statusBanner = controller.ggTimeJump(sec) }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    GgInputBox(timeJumpSec, { timeJumpSec = it }, "Custom seconds", Modifier.weight(1f))
                                    GgChipBtn("JUMP", selected = true) {
                                        val s = timeJumpSec.trim().toDoubleOrNull() ?: 60.0
                                        scope.launch { statusBanner = controller.ggTimeJump(s) }
                                    }
                                }
                            }

                            // 3. Freeze Interval & GG Icon Opacity
                            GgSectionCard("FREEZE INTERVAL & FLOATING ICON") {
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    listOf(50L to "50ms (Fast)", 120L to "120ms (Bal)", 250L to "250ms (Eco)").forEach { (ms, lbl) ->
                                        GgMiniChip(lbl, selected = freezeInterval == ms) {
                                            freezeInterval = ms
                                            NativeMemoryScanner.setFreezeIntervalMs(ms)
                                            statusBanner = "Freeze interval = ${ms}ms"
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    listOf(0.40f to "Icon 40%", 0.70f to "Icon 70%", 0.92f to "Icon 92%").forEach { (op, lbl) ->
                                        GgMiniChip(lbl, selected = kotlin.math.abs(ggOpacity - op) < 0.08f) {
                                            onOpacityChange(op)
                                        }
                                    }
                                }
                            }

                            // 4. Engine Quick Actions + Script Console
                            GgSectionCard("ENGINE QUICK CHEATS & CONSOLE") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    GgMiniChip("God Mode ON") { scope.launch { controller.setCheatFlag("godMode", true); statusBanner = "God Mode enabled" } }
                                    GgMiniChip("Inf MP/TP") { scope.launch { controller.setCheatFlag("infiniteMpTp", true); statusBanner = "Infinite MP/TP enabled" } }
                                    GgMiniChip("1-Hit Kill") { scope.launch { controller.setCheatFlag("oneHitKill", true); statusBanner = "One-Hit Kill enabled" } }
                                    GgMiniChip("No-Clip") { scope.launch { controller.setCheatFlag("noClip", true); statusBanner = "No-Clip enabled" } }
                                    GgMiniChip("+100k Gold") { scope.launch { controller.evalScript("\$gameParty && \$gameParty.gainGold(100000)"); statusBanner = "+100,000 Gold" } }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    GgInputBox(scriptInput, { scriptInput = it }, "JS / Script command…", Modifier.weight(1f))
                                    GgChipBtn("EXEC", selected = true) {
                                        scope.launch {
                                            val r = controller.evalScript(scriptInput)
                                            scriptOutput = r.output
                                            statusBanner = if (r.ok) "Executed" else "Error"
                                        }
                                    }
                                }
                                if (scriptOutput.isNotBlank()) {
                                    Text(scriptOutput, color = GgMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun condStringToNative(cond: String): Int = when (cond.uppercase()) {
    "NOT_EQUAL" -> NativeMemoryScanner.COND_NOT_EQUAL
    "GREATER" -> NativeMemoryScanner.COND_GREATER
    "LESS" -> NativeMemoryScanner.COND_LESS
    "CHANGED" -> NativeMemoryScanner.COND_CHANGED
    "UNCHANGED" -> NativeMemoryScanner.COND_UNCHANGED
    "INCREASED" -> NativeMemoryScanner.COND_INCREASED
    "DECREASED" -> NativeMemoryScanner.COND_DECREASED
    "INC_BY" -> NativeMemoryScanner.COND_INC_BY
    "DEC_BY" -> NativeMemoryScanner.COND_DEC_BY
    "FUZZY" -> NativeMemoryScanner.COND_FUZZY
    else -> NativeMemoryScanner.COND_EXACT
}

@Composable
private fun GgEntryCard(
    entry: ScannerEntry,
    isFrozen: Boolean,
    isEditing: Boolean,
    editVal: String,
    freezeMode: Int,
    rangeMin: String,
    rangeMax: String,
    onEditValChange: (String) -> Unit,
    onFreezeModeChange: (Int) -> Unit,
    onRangeMinChange: (String) -> Unit,
    onRangeMaxChange: (String) -> Unit,
    onToggleExpand: () -> Unit,
    onWrite: () -> Unit,
    onToggleFreeze: () -> Unit,
    onGotoMemory: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeButtonShape)
            .background(if (isFrozen) Color(0xFF1C1C28) else GgCard)
            .border(1.dp, if (isFrozen) GgWhite.copy(alpha = 0.6f) else GgBorder, ForgeButtonShape)
            .clickable(onClick = onToggleExpand)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(ForgeMicroCutShape)
                    .background(Color(0xFF0A0A10))
                    .border(1.dp, GgBorder, ForgeMicroCutShape)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    NativeMemoryScanner.typeShortTag(entry.type),
                    color = GgWhite,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
            }
            Column(Modifier.weight(1f)) {
                Text(entry.label, color = GgText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = if (isFrozen) "${entry.id} · ${NativeMemoryScanner.freezeModeLabel(entry.freezeMode)}" else entry.id
                Text(sub, color = GgMuted, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(entry.value, color = GgWhite, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)

            if (onGotoMemory != null) {
                Box(
                    modifier = Modifier
                        .clip(ForgeMicroCutShape)
                        .background(Color(0xFF0B0B11))
                        .border(1.dp, GgBorder, ForgeMicroCutShape)
                        .clickable(onClick = onGotoMemory)
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                ) {
                    Text("MEM", color = GgMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            }

            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(ForgeMicroCutShape)
                    .background(if (isFrozen) GgWhite else Color(0xFF0A0A10))
                    .border(1.dp, if (isFrozen) GgWhite else GgBorder, ForgeMicroCutShape)
                    .clickable(onClick = onToggleFreeze),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isFrozen) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    "Freeze",
                    tint = if (isFrozen) Color(0xFF060609) else GgMuted,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        if (isEditing) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                GgInputBox(editVal, onEditValChange, "New value", Modifier.weight(1f))
                GgChipBtn("WRITE", selected = true, onClick = onWrite)
            }
            // Authentic GameGuardian 4 Freeze Mode Selector
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    NativeMemoryScanner.FREEZE_NORMAL to "= Lock",
                    NativeMemoryScanner.FREEZE_MAY_INCREASE to "↑ May Inc",
                    NativeMemoryScanner.FREEZE_MAY_DECREASE to "↓ May Dec",
                    NativeMemoryScanner.FREEZE_IN_RANGE to "↔ Range"
                ).forEach { (fm, lbl) ->
                    GgMiniChip(lbl, selected = freezeMode == fm) { onFreezeModeChange(fm) }
                }
            }
            if (freezeMode == NativeMemoryScanner.FREEZE_IN_RANGE) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GgInputBox(rangeMin, onRangeMinChange, "Min", Modifier.weight(1f))
                    GgInputBox(rangeMax, onRangeMaxChange, "Max", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun GgSectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeCardShape)
            .background(GgCard)
            .border(1.dp, GgBorder, ForgeCardShape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(title, color = GgMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 0.6.sp)
        content()
    }
}

@Composable
private fun GgInfoCard(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ForgeButtonShape)
            .background(GgCard)
            .border(1.dp, GgBorder, ForgeButtonShape)
            .padding(11.dp)
    ) {
        Text(text, color = GgMuted, fontSize = 11.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun GgInputBox(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(ForgeChipShape)
            .background(Color(0xFF0A0A10))
            .border(1.dp, GgBorder, ForgeChipShape)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) Text(placeholder, color = GgMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = GgWhite, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(GgWhite),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun GgChipBtn(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(ForgeChipShape)
            .background(if (selected) GgWhite else Color(0xFF1A1A26))
            .border(1.dp, if (selected) GgWhite else GgBorder, ForgeChipShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) Color(0xFF060609) else GgText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
    }
}

@Composable
private fun GgMiniChip(label: String, selected: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(ForgeMicroCutShape)
            .background(if (selected) GgWhite else Color(0xFF14141E))
            .border(1.dp, if (selected) GgWhite else GgBorder, ForgeMicroCutShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(
            label,
            color = if (selected) Color(0xFF060609) else GgText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
    }
}
