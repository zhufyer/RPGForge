package com.rpgforge.app.ui.ingame

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import com.rpgforge.app.ui.theme.ForgeBevelBorderBrush
import com.rpgforge.app.ui.theme.ForgeButtonShape
import com.rpgforge.app.ui.theme.ForgeCardShape
import com.rpgforge.app.ui.theme.ForgeCardSmallShape
import com.rpgforge.app.ui.theme.ForgeChipShape
import com.rpgforge.app.ui.theme.ForgeDialogShape
import com.rpgforge.app.ui.theme.ForgeHexagonShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgforge.app.ui.theme.M3Error
import com.rpgforge.app.ui.theme.M3ErrorContainer
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnSurface
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.M3PrimaryContainer
import com.rpgforge.app.ui.theme.SurfaceContainer
import com.rpgforge.app.ui.theme.SurfaceContainerHigh
import java.util.UUID
import kotlin.math.roundToInt

/**
 * JoiPlay-inspired customizable touch gamepad + live visual grid editor.
 * - Normal Play Mode: renders D-Pad & all user-mapped buttons at their saved coordinates.
 * - Edit Mode: shows alignment grid, drag-to-move, tap-to-edit key/size/shape/opacity,
 *   add ANY PC keyboard key (+), reset, save (✓), and cancel (✕).
 */
@Composable
fun CustomizableGamepadOverlay(
    config: GamepadLayoutConfig,
    editMode: Boolean,
    onConfigChange: (GamepadLayoutConfig) -> Unit,
    onSaveEdit: (GamepadLayoutConfig) -> Unit,
    onCancelEdit: () -> Unit,
    onKeyAction: (keyCode: Int, pressed: Boolean) -> Unit
) {
    var selectedTargetId by remember(editMode) { mutableStateOf<String?>(null) }
    var showKeyPickerForId by remember(editMode) { mutableStateOf<String?>(null) }
    var showAddKeyPicker by remember(editMode) { mutableStateOf(false) }

    // Always read LIVE config inside drag/tap pointerInput lambdas (fixes stale closure snap-back & resurrected buttons!)
    val currentConfig by rememberUpdatedState(config)
    val currentOnConfigChange by rememberUpdatedState(onConfigChange)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val maxWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val maxHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        // 1. JoiPlay-style translucent alignment grid in Edit Mode
        if (editMode) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { selectedTargetId = null })
                    }
            ) {
                val step = 22.dp.toPx()
                val lineColor = Color.White.copy(alpha = 0.14f)
                var x = 0f
                while (x <= size.width) {
                    drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = 0f
                while (y <= size.height) {
                    drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
            }
        }

        // 2. D-Pad (100% smooth drag with live state!)
        if (config.dpadVisible || editMode) {
            val dpadBasePx = with(density) { (134.dp * config.dpadScale).toPx() }
            val centerX = config.dpadX * maxWidthPx
            val centerY = config.dpadY * maxHeightPx
            val isSelected = editMode && selectedTargetId == "DPAD"

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (centerX - dpadBasePx / 2f).roundToInt(),
                            (centerY - dpadBasePx / 2f).roundToInt()
                        )
                    }
                    .alpha(if (config.dpadVisible) config.opacity else 0.30f)
                    .then(
                        if (editMode) {
                            Modifier
                                .clip(ForgeCardShape)
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) M3Primary else Color.White.copy(alpha = 0.25f),
                                    shape = ForgeCardShape
                                )
                                .pointerInput(editMode, maxWidthPx, maxHeightPx) {
                                    detectTapGestures(onTap = { selectedTargetId = "DPAD" })
                                }
                                .pointerInput(editMode, maxWidthPx, maxHeightPx) {
                                    detectDragGestures(
                                        onDragStart = { selectedTargetId = "DPAD" },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val cfg = currentConfig
                                            val nx = (cfg.dpadX + dragAmount.x / maxWidthPx).coerceIn(0.06f, 0.92f)
                                            val ny = (cfg.dpadY + dragAmount.y / maxHeightPx).coerceIn(0.12f, 0.90f)
                                            currentOnConfigChange(cfg.copy(dpadX = nx, dpadY = ny))
                                        }
                                    )
                                }
                        } else {
                            Modifier
                        }
                    )
            ) {
                val keyDp = (42f * config.dpadScale).dp
                val gap = (3f * config.dpadScale).dp
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(gap),
                    modifier = Modifier.padding(2.dp)
                ) {
                    DpadArrowButton("▲", 38, keyDp, editMode, onKeyAction)
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        DpadArrowButton("◀", 37, keyDp, editMode, onKeyAction)
                        Spacer(Modifier.size(keyDp))
                        DpadArrowButton("▶", 39, keyDp, editMode, onKeyAction)
                    }
                    DpadArrowButton("▼", 40, keyDp, editMode, onKeyAction)
                }
            }
        }

        // 3. Customizable Action / Plugin Key Buttons (keyed by btn.id + live currentConfig!)
        config.buttons.forEach { btn ->
            key(btn.id) {
                val wDp = if (btn.shape == VirtualButtonShape.PILL) (btn.sizeDp * 1.45f).dp else btn.sizeDp.dp
                val hDp = if (btn.shape == VirtualButtonShape.PILL) (btn.sizeDp * 0.72f).dp else btn.sizeDp.dp
                val wPx = with(density) { wDp.toPx() }
                val hPx = with(density) { hDp.toPx() }
                val cx = btn.xFraction * maxWidthPx
                val cy = btn.yFraction * maxHeightPx
                val isSelected = editMode && selectedTargetId == btn.id
                val shape = if (btn.shape == VirtualButtonShape.PILL) ForgeButtonShape else ForgeHexagonShape
                val accent = when (btn.keyCode) {
                    13, 90 -> M3Primary
                    27, 88 -> Color(0xFFB8B6C4)
                    else -> Color(0xFFE6E1E5)
                }

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (cx - wPx / 2f).roundToInt(),
                                (cy - hPx / 2f).roundToInt()
                            )
                        }
                        .size(width = wDp, height = hDp)
                        .alpha(config.opacity)
                        .clip(shape)
                        .background(Color(0xFF0E0E13).copy(alpha = 0.78f))
                        .border(
                            width = if (isSelected) 2.2.dp else 1.2.dp,
                            color = if (isSelected) M3Primary else accent.copy(alpha = 0.48f),
                            shape = shape
                        )
                        .then(
                            if (editMode) {
                                Modifier
                                    .pointerInput(btn.id, editMode) {
                                        detectTapGestures(onTap = { selectedTargetId = btn.id })
                                    }
                                    .pointerInput(btn.id, editMode, maxWidthPx, maxHeightPx) {
                                        detectDragGestures(
                                            onDragStart = { selectedTargetId = btn.id },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val cfg = currentConfig
                                                val updated = cfg.buttons.map { item ->
                                                    if (item.id == btn.id) {
                                                        item.copy(
                                                            xFraction = (item.xFraction + dragAmount.x / maxWidthPx).coerceIn(0.04f, 0.96f),
                                                            yFraction = (item.yFraction + dragAmount.y / maxHeightPx).coerceIn(0.06f, 0.94f)
                                                        )
                                                    } else item
                                                }
                                                currentOnConfigChange(cfg.copy(buttons = updated))
                                            }
                                        )
                                    }
                            } else {
                                Modifier.pointerInput(btn.id, btn.keyCode) {
                                    detectTapGestures(
                                        onPress = {
                                            onKeyAction(btn.keyCode, true)
                                            tryAwaitRelease()
                                            onKeyAction(btn.keyCode, false)
                                        }
                                    )
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = btn.label,
                        color = accent.copy(alpha = 0.94f),
                        fontSize = if (btn.label.length >= 4) 10.sp else 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        // 4. JoiPlay-style Right-Edge Edit Toolbar (Save / Add Key / Reset / Cancel)
        if (editMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 14.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                EditActionIcon(Icons.Rounded.Check, "Save", M3Primary) {
                    onSaveEdit(config)
                }
                EditActionIcon(Icons.Rounded.Add, "Add Key", Color(0xFF93E2A8)) {
                    showAddKeyPicker = true
                }
                EditActionIcon(Icons.Rounded.Refresh, "Reset", M3OnSurface) {
                    selectedTargetId = null
                    onConfigChange(GamepadLayoutConfig.defaultConfig())
                }
                EditActionIcon(Icons.Rounded.Close, "Cancel", M3Error) {
                    onCancelEdit()
                }
            }

            // 5. Floating Inspector Bar at Top-Center
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp, start = 12.dp, end = 66.dp),
                shape = ForgeCardShape,
                color = Color(0xFF0D0D12).copy(alpha = 0.94f),
                border = androidx.compose.foundation.BorderStroke(1.dp, M3OutlineVariant)
            ) {
                val selectedBtn = config.buttons.firstOrNull { it.id == selectedTargetId }
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        selectedBtn != null -> {
                            Text(
                                "Key: ${selectedBtn.label}",
                                style = MaterialTheme.typography.labelLarge,
                                color = M3Primary
                            )
                            InspectorChip("Bind") { showKeyPickerForId = selectedBtn.id }
                            InspectorChip("Size −") {
                                onConfigChange(
                                    config.copy(
                                        buttons = config.buttons.map {
                                            if (it.id == selectedBtn.id) it.copy(sizeDp = (it.sizeDp - 4).coerceAtLeast(36)) else it
                                        }
                                    )
                                )
                            }
                            InspectorChip("Size +") {
                                onConfigChange(
                                    config.copy(
                                        buttons = config.buttons.map {
                                            if (it.id == selectedBtn.id) it.copy(sizeDp = (it.sizeDp + 4).coerceAtMost(84)) else it
                                        }
                                    )
                                )
                            }
                            InspectorChip(if (selectedBtn.shape == VirtualButtonShape.CIRCLE) "Pill" else "Circle") {
                                onConfigChange(
                                    config.copy(
                                        buttons = config.buttons.map {
                                            if (it.id == selectedBtn.id) {
                                                it.copy(
                                                    shape = if (it.shape == VirtualButtonShape.CIRCLE)
                                                        VirtualButtonShape.PILL else VirtualButtonShape.CIRCLE
                                                )
                                            } else it
                                        }
                                    )
                                )
                            }
                            InspectorChip("Delete", tint = M3Error) {
                                selectedTargetId = null
                                onConfigChange(config.copy(buttons = config.buttons.filterNot { it.id == selectedBtn.id }))
                            }
                        }

                        selectedTargetId == "DPAD" -> {
                            Text("D-Pad", style = MaterialTheme.typography.labelLarge, color = M3Primary)
                            InspectorChip("Size −") {
                                onConfigChange(config.copy(dpadScale = (config.dpadScale - 0.1f).coerceAtLeast(0.65f)))
                            }
                            InspectorChip("Size +") {
                                onConfigChange(config.copy(dpadScale = (config.dpadScale + 0.1f).coerceAtMost(1.45f)))
                            }
                            InspectorChip(if (config.dpadVisible) "Hide" else "Show") {
                                onConfigChange(config.copy(dpadVisible = !config.dpadVisible))
                            }
                        }

                        else -> {
                            Text(
                                "Drag controls · Tap to edit",
                                style = MaterialTheme.typography.labelMedium,
                                color = M3OnSurfaceVariant
                            )
                            InspectorChip("Opacity ${(config.opacity * 100).roundToInt()}%") {
                                val next = when {
                                    config.opacity >= 0.95f -> 0.40f
                                    config.opacity >= 0.75f -> 1.0f
                                    config.opacity >= 0.55f -> 0.78f
                                    else -> 0.60f
                                }
                                onConfigChange(config.copy(opacity = next))
                            }
                            InspectorChip("+ Add Key", tint = Color(0xFF93E2A8)) {
                                showAddKeyPicker = true
                            }
                        }
                    }
                }
            }
        }

        // 6. Key Picker Dialog (for adding a new button OR rebinding an existing button)
        if (showAddKeyPicker || showKeyPickerForId != null) {
            KeyPickerDialog(
                title = if (showAddKeyPicker) "Add Virtual Key Button" else "Change Key Binding",
                onPick = { keyDef ->
                    if (showAddKeyPicker) {
                        val newBtn = VirtualKeyButton(
                            id = UUID.randomUUID().toString(),
                            label = keyDef.label,
                            keyCode = keyDef.keyCode,
                            xFraction = 0.50f,
                            yFraction = 0.50f,
                            sizeDp = 48,
                            shape = if (keyDef.label.length >= 4) VirtualButtonShape.PILL else VirtualButtonShape.CIRCLE
                        )
                        onConfigChange(config.copy(buttons = config.buttons + newBtn))
                        selectedTargetId = newBtn.id
                        showAddKeyPicker = false
                    } else {
                        val targetId = showKeyPickerForId
                        onConfigChange(
                            config.copy(
                                buttons = config.buttons.map {
                                    if (it.id == targetId) it.copy(label = keyDef.label, keyCode = keyDef.keyCode) else it
                                }
                            )
                        )
                        showKeyPickerForId = null
                    }
                },
                onDismiss = {
                    showAddKeyPicker = false
                    showKeyPickerForId = null
                }
            )
        }
    }
}

@Composable
private fun DpadArrowButton(
    label: String,
    keyCode: Int,
    sizeDp: androidx.compose.ui.unit.Dp,
    editMode: Boolean,
    onKeyAction: (Int, Boolean) -> Unit
) {
    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(ForgeButtonShape)
            .background(Color(0xFF0E0E13).copy(alpha = 0.78f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), ForgeButtonShape)
            .then(
                if (!editMode) {
                    Modifier.pointerInput(keyCode) {
                        detectTapGestures(
                            onPress = {
                                onKeyAction(keyCode, true)
                                tryAwaitRelease()
                                onKeyAction(keyCode, false)
                            }
                        )
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
    }
}

@Composable
private fun EditActionIcon(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .size(42.dp)
            .clip(ForgeCardSmallShape)
            .clickable(onClick = onClick),
        color = Color(0xFF0F0F15).copy(alpha = 0.92f),
        border = androidx.compose.foundation.BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
        shape = ForgeCardSmallShape
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun InspectorChip(label: String, tint: Color = M3OnSurface, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .clip(ForgeButtonShape)
            .clickable(onClick = onClick),
        color = SurfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(1.dp, M3OutlineVariant),
        shape = ForgeButtonShape
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyPickerDialog(
    title: String,
    onPick: (KeyDefinition) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf("Letters") }
    val categories = listOf("Letters", "Action", "Numbers", "Function")
    val filtered = remember(selectedCategory) {
        VirtualKeyCatalog.allKeys.filter { it.category == selectedCategory }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF09090D),
        titleContentColor = M3OnSurface,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        val active = cat == selectedCategory
                        Surface(
                            modifier = Modifier
                                .clip(ForgeButtonShape)
                                .clickable { selectedCategory = cat },
                            color = if (active) M3PrimaryContainer else SurfaceContainerHigh,
                            shape = ForgeButtonShape
                        ) {
                            Text(
                                text = cat,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) M3Primary else M3OnSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        filtered.forEach { keyDef ->
                            Surface(
                                modifier = Modifier
                                    .clip(ForgeButtonShape)
                                    .clickable { onPick(keyDef) },
                                color = SurfaceContainer,
                                border = androidx.compose.foundation.BorderStroke(1.dp, M3OutlineVariant),
                                shape = ForgeButtonShape
                            ) {
                                Text(
                                    text = keyDef.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = M3OnSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

/**
 * Full compact translucent on-screen Visual Keyboard for RPG Maker games
 * (useful for custom plugin hotkeys like V/L/G/F/E/R, F1-F12, numbers, or name entry).
 */
@Composable
fun BoxScope.VisualKeyboardOverlay(
    onKeyAction: (keyCode: Int, pressed: Boolean) -> Unit,
    onClose: () -> Unit
) {
    var fnMode by remember { mutableStateOf(false) }

    val rows = if (fnMode) {
        listOf(
            listOf("F1" to 112, "F2" to 113, "F3" to 114, "F4" to 115, "F5" to 116, "F6" to 117),
            listOf("F7" to 118, "F8" to 119, "F9" to 120, "F10" to 121, "F11" to 122, "F12" to 123),
            listOf("ESC" to 27, "TAB" to 9, "SHIFT" to 16, "CTRL" to 17, "PGUP" to 33, "PGDN" to 34)
        )
    } else {
        listOf(
            listOf("1" to 49, "2" to 50, "3" to 51, "4" to 52, "5" to 53, "6" to 54, "7" to 55, "8" to 56, "9" to 57, "0" to 48),
            listOf("Q" to 81, "W" to 87, "E" to 69, "R" to 82, "T" to 84, "Y" to 89, "U" to 85, "I" to 73, "O" to 79, "P" to 80),
            listOf("A" to 65, "S" to 83, "D" to 68, "F" to 70, "G" to 71, "H" to 72, "J" to 74, "K" to 75, "L" to 76, "BKSP" to 8),
            listOf("SHIFT" to 16, "Z" to 90, "X" to 88, "C" to 67, "V" to 86, "B" to 66, "N" to 78, "M" to 77, "ESC" to 27, "ENT" to 13)
        )
    }

    Surface(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        color = Color(0xFF07070B).copy(alpha = 0.92f),
        border = androidx.compose.foundation.BorderStroke(1.dp, M3OutlineVariant),
        shape = ForgeCardShape
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = M3Primary, modifier = Modifier.size(16.dp))
                    Text("Visual Keyboard", style = MaterialTheme.typography.labelMedium, color = M3OnSurface)
                    InspectorChip(if (fnMode) "ABC" else "F1–F12", tint = M3Primary) { fnMode = !fnMode }
                    InspectorChip("SPACE") {
                        onKeyAction(32, true)
                        onKeyAction(32, false)
                    }
                }
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Close keyboard",
                    tint = M3OnSurfaceVariant,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(ForgeHexagonShape)
                        .clickable(onClick = onClose)
                        .padding(2.dp)
                )
            }

            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    row.forEach { (label, code) ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(ForgeChipShape)
                                .background(SurfaceContainerHigh)
                                .border(1.dp, Color.White.copy(alpha = 0.08f), ForgeChipShape)
                                .pointerInput(code) {
                                    detectTapGestures(
                                        onPress = {
                                            onKeyAction(code, true)
                                            tryAwaitRelease()
                                            onKeyAction(code, false)
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (label in listOf("ENT", "SHIFT")) M3Primary else M3OnSurface,
                                fontSize = if (label.length >= 4) 9.sp else 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sleek dark glass confirmation modal shown when pressing Back / Swiping back OR tapping Exit.
 */
@Composable
fun ExitGameConfirmDialog(
    gameTitle: String,
    onConfirmExit: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.58f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .width(340.dp)
                    .clip(ForgeDialogShape)
                    .background(Color(0xF5111720))
                    .border(1.dp, Color(0xFF2E2E3C), ForgeDialogShape)
                    .clickable(enabled = false) {}
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Exit game?",
                        color = Color(0xFFF3F6FA),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = Color(0xFF8E9AA8),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(22.dp)
                            .clickable(onClick = onDismiss)
                    )
                }

                Spacer(Modifier.height(24.dp))

                Text(
                    text = "Unsaved game data may be lost",
                    color = Color(0xFFD5DCE6),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(28.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(ForgeCardSmallShape)
                            .background(Color(0xFF14141C))
                            .border(1.dp, Color(0xFF3A3A48), ForgeCardSmallShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Cancel", color = Color(0xFFE6ECF4), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(ForgeCardSmallShape)
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    colors = listOf(Color(0xFF2DB6FF), Color(0xFF0E7AE2))
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.55f), ForgeCardSmallShape)
                            .clickable(onClick = onConfirmExit),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Confirm", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

