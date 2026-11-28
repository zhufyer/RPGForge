package com.rpgforge.app.ui.ingame

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.rpgforge.app.ui.theme.M3Error
import com.rpgforge.app.ui.theme.M3ErrorContainer
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnPrimaryContainer
import com.rpgforge.app.ui.theme.M3OnSurface
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.M3PrimaryContainer
import com.rpgforge.app.ui.theme.M3Tertiary
import com.rpgforge.app.ui.theme.M3TertiaryContainer
import com.rpgforge.app.ui.theme.SurfaceContainer
import com.rpgforge.app.ui.theme.SurfaceContainerHigh
import com.rpgforge.app.ui.theme.SurfaceContainerLow
import kotlinx.coroutines.launch

private enum class PopupPage(val title: String) {
    ROOT("Game Menu"),
    AUDIO("Audio"),
    CHEATS_HUB("Cheats & Live Data"),
    CHEATS_QUICK("Quick Cheats"),
    CHEATS_PARTY("Party & Stats"),
    CHEATS_ITEMS("Inventory"),
    CHEATS_VARS("Switches & Variables"),
    CHEATS_TELEPORT("Teleport & Map"),
    CHEATS_CONSOLE("Live Console"),
    ROTATION("Screen Rotation"),
    COMPATIBILITY("Compatibility"),
    CONFIRM_RESTART("Restart Game"),
    CONFIRM_EXIT("Exit Game")
}

/**
 * Menu-to-Menu Material Design 3 Pure AMOLED Black In-Game Popup.
 * Rendered inside a focusable Compose Dialog so Android IME keyboard ALWAYS opens
 * cleanly when editing Gold, Stats, Items, Variables, or Console scripts!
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
    onRotationChange: (ScreenRotationMode) -> Unit,
    onToggleTouchControls: (Boolean) -> Unit,
    onToggleVisualKeyboard: (Boolean) -> Unit = {},
    compatOptions: com.rpgforge.app.engine.web.WebCompatOptions? = null,
    onUpdateCompatOptions: ((com.rpgforge.app.engine.web.WebCompatOptions) -> Unit)? = null,
    onOpenRemapEditor: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val backStack = remember { mutableStateListOf(PopupPage.ROOT) }
    val currentPage = backStack.last()

    var audioState by remember { mutableStateOf(AudioControlState()) }
    var cheatFlags by remember { mutableStateOf(LiveCheatFlags()) }
    var snapshot by remember { mutableStateOf(LiveGameSnapshot()) }
    var feedbackToast by remember { mutableStateOf<String?>(null) }
    var consoleInput by remember { mutableStateOf("\$gameParty.gainGold(50000)") }
    var consoleOutput by remember { mutableStateOf("Ready for live evaluation.") }

    fun push(page: PopupPage) {
        feedbackToast = null
        backStack.add(page)
    }

    fun pop() {
        feedbackToast = null
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) else onDismiss()
    }

    fun refreshSnapshot(note: String? = null) {
        scope.launch {
            snapshot = controller.fetchSnapshot()
            if (note != null) feedbackToast = note
        }
    }

    LaunchedEffect(currentPage) {
        if (currentPage.name.startsWith("CHEATS_")) {
            snapshot = controller.fetchSnapshot()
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
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 460.dp)
                    .heightIn(max = 560.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceContainerLow)
                    .border(1.dp, M3OutlineVariant, RoundedCornerShape(20.dp))
                    .clickable(enabled = false) {}
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF060608))
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (backStack.size > 1) {
                        IconButton(onClick = { pop() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = M3OnSurface, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = if (backStack.size == 1) 6.dp else 0.dp)) {
                        Text(currentPage.title, style = MaterialTheme.typography.titleMedium, color = M3OnSurface)
                        Text("$gameTitle · $engineLabel", style = MaterialTheme.typography.bodySmall, color = M3Tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (currentPage.name.startsWith("CHEATS_")) {
                        IconButton(onClick = { refreshSnapshot("Refreshed live data") }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = M3Primary, modifier = Modifier.size(17.dp))
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = M3OnSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }

                HorizontalDivider(color = M3OutlineVariant, thickness = 1.dp)

                feedbackToast?.let { msg ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(M3TertiaryContainer)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(msg, fontSize = 11.sp, color = M3Tertiary, fontWeight = FontWeight.Medium)
                    }
                }

                // Menu-to-Menu Content
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (currentPage) {
                        PopupPage.ROOT -> {
                            MenuNavRow(Icons.AutoMirrored.Rounded.VolumeUp, "Audio", if (audioState.muted) "Muted" else "${(audioState.masterVolume * 100).toInt()}% volume") {
                                push(PopupPage.AUDIO)
                            }
                            MenuNavRow(Icons.Rounded.Bolt, "Cheats & Live Data", "Gold, stats, items/weapons, switches, variables", accent = M3Tertiary) {
                                push(PopupPage.CHEATS_HUB)
                            }
                            MenuNavRow(Icons.Rounded.ScreenRotation, "Rotation", rotationMode.label) {
                                push(PopupPage.ROTATION)
                            }
                            MenuNavRow(Icons.Rounded.Tune, "Remap Buttons (This Game)", "Drag, resize, add custom keys saved per-game", accent = M3Primary) {
                                onDismiss()
                                onOpenRemapEditor()
                            }
                            MenuSwitchRow(
                                icon = Icons.Rounded.Keyboard,
                                title = "Visual Keyboard",
                                subtitle = "On-screen QWERTY & F1–F12 keys",
                                checked = visualKeyboardVisible,
                                onCheckedChange = {
                                    onToggleVisualKeyboard(it)
                                    if (it) onDismiss()
                                }
                            )
                            MenuSwitchRow(
                                icon = Icons.Rounded.SportsEsports,
                                title = "Touch Gamepad",
                                subtitle = "Show or hide virtual buttons",
                                checked = touchControlsVisible,
                                onCheckedChange = onToggleTouchControls
                            )
                            if (compatOptions != null && onUpdateCompatOptions != null) {
                                MenuNavRow(
                                    icon = Icons.Rounded.Code,
                                    title = "Compatibility (This Game)",
                                    subtitle = "NW.js, Error Guard, Missing Assets, Canvas 2D"
                                ) {
                                    push(PopupPage.COMPATIBILITY)
                                }
                            }
                            HorizontalDivider(color = M3OutlineVariant, modifier = Modifier.padding(vertical = 2.dp))
                            MenuNavRow(Icons.Rounded.Refresh, "Restart", "Reload game from title screen") {
                                push(PopupPage.CONFIRM_RESTART)
                            }
                            MenuNavRow(Icons.AutoMirrored.Rounded.ExitToApp, "Exit Game", "Close game & release memory", accent = M3Error) {
                                push(PopupPage.CONFIRM_EXIT)
                            }
                        }

                        PopupPage.AUDIO -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SurfaceContainer)
                                    .border(1.dp, M3OutlineVariant, RoundedCornerShape(14.dp))
                                    .padding(12.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Master Volume", style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                                    Text("${(audioState.masterVolume * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = M3Primary)
                                }
                                Slider(
                                    value = audioState.masterVolume,
                                    onValueChange = { vol ->
                                        audioState = audioState.copy(masterVolume = vol, muted = vol == 0f)
                                        scope.launch { controller.applyAudio(audioState) }
                                    },
                                    colors = SliderDefaults.colors(thumbColor = M3Primary, activeTrackColor = M3Primary)
                                )
                            }
                            ToggleCardRow("Mute All Audio", "Silence music and sound effects", audioState.muted) {
                                audioState = audioState.copy(muted = it)
                                scope.launch { controller.applyAudio(audioState) }
                            }
                            ToggleCardRow("Mute BGM / BGS", "Disable background music only", audioState.bgmMuted) {
                                audioState = audioState.copy(bgmMuted = it)
                                scope.launch { controller.applyAudio(audioState) }
                            }
                            ToggleCardRow("Mute SE / ME", "Disable sound effects only", audioState.seMuted) {
                                audioState = audioState.copy(seMuted = it)
                                scope.launch { controller.applyAudio(audioState) }
                            }
                        }

                        PopupPage.CHEATS_HUB -> {
                            MenuNavRow(Icons.Rounded.Bolt, "Quick Cheats", "God Mode, Infinite MP, 1-Hit Kill, No-Clip, Speed", accent = M3Tertiary) {
                                push(PopupPage.CHEATS_QUICK)
                            }
                            MenuNavRow(Icons.Rounded.Group, "Party & Stats", "Gold: ${snapshot.gold} · ${snapshot.actors.size} actor(s)") {
                                push(PopupPage.CHEATS_PARTY)
                            }
                            MenuNavRow(Icons.Rounded.Inventory2, "Inventory", "${snapshot.items.size} items, weapons & armors") {
                                push(PopupPage.CHEATS_ITEMS)
                            }
                            MenuNavRow(Icons.Rounded.Tune, "Switches & Variables", "${snapshot.variables.size} vars · ${snapshot.switches.size} switches + edit any ID") {
                                push(PopupPage.CHEATS_VARS)
                            }
                            MenuNavRow(Icons.Rounded.Place, "Teleport & Map", "Map #${snapshot.mapId} (${snapshot.playerX}, ${snapshot.playerY}) · ${snapshot.maps.size} maps") {
                                push(PopupPage.CHEATS_TELEPORT)
                            }
                            MenuNavRow(Icons.Rounded.Code, "Live Console", "Run live JS / Ruby code & view logs") {
                                push(PopupPage.CHEATS_CONSOLE)
                            }
                        }

                        PopupPage.CHEATS_QUICK -> {
                            ToggleCardRow("God Mode (Lock HP)", "Keep party HP at 100% each frame", cheatFlags.godMode) {
                                cheatFlags = cheatFlags.copy(godMode = it)
                                scope.launch { controller.setCheatFlag("godMode", it) }
                            }
                            ToggleCardRow("Infinite MP & TP", "Zero skill cost in battle & field", cheatFlags.infiniteMpTp) {
                                cheatFlags = cheatFlags.copy(infiniteMpTp = it)
                                scope.launch { controller.setCheatFlag("infiniteMpTp", it) }
                            }
                            ToggleCardRow("One-Hit Kill", "Drop enemy HP to 1 immediately", cheatFlags.oneHitKill) {
                                cheatFlags = cheatFlags.copy(oneHitKill = it)
                                scope.launch { controller.setCheatFlag("oneHitKill", it) }
                            }
                            ToggleCardRow("Walk Through Walls", "Enable No-Clip passability", cheatFlags.noClip) {
                                cheatFlags = cheatFlags.copy(noClip = it)
                                scope.launch { controller.setCheatFlag("noClip", it) }
                            }
                            ToggleCardRow("No Random Encounters", "Freeze step encounter counter", cheatFlags.noEncounters) {
                                cheatFlags = cheatFlags.copy(noEncounters = it)
                                scope.launch { controller.setCheatFlag("noEncounters", it) }
                            }
                            ToggleCardRow("Force Save & Menu", "Unlock save even on restricted maps", cheatFlags.forceSaveMenu) {
                                cheatFlags = cheatFlags.copy(forceSaveMenu = it)
                                scope.launch { controller.setCheatFlag("forceSaveMenu", it) }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SurfaceContainer)
                                    .border(1.dp, M3OutlineVariant, RoundedCornerShape(14.dp))
                                    .padding(12.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Game Speed Multiplier", style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                                    Text("${"%.1f".format(cheatFlags.gameSpeed)}x", style = MaterialTheme.typography.labelMedium, color = M3Primary)
                                }
                                Slider(
                                    value = cheatFlags.gameSpeed,
                                    valueRange = 0.5f..4.0f,
                                    steps = 6,
                                    onValueChange = { spd ->
                                        cheatFlags = cheatFlags.copy(gameSpeed = spd)
                                        scope.launch { controller.setGameSpeed(spd) }
                                    }
                                )
                            }
                        }

                        PopupPage.CHEATS_PARTY -> {
                            var goldText by remember(snapshot.gold) { mutableStateOf(snapshot.gold.toString()) }
                            LiveValueEditorRow("GOLD", "Party Gold", goldText, { goldText = it }) {
                                val amt = goldText.trim().toIntOrNull() ?: return@LiveValueEditorRow
                                scope.launch {
                                    controller.setGold(amt)
                                    refreshSnapshot("Gold set to $amt")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                QuickChip("+10,000") {
                                    scope.launch { controller.setGold(snapshot.gold + 10000); refreshSnapshot("+10,000 Gold") }
                                }
                                QuickChip("+100,000") {
                                    scope.launch { controller.setGold(snapshot.gold + 100000); refreshSnapshot("+100,000 Gold") }
                                }
                                QuickChip("999,999") {
                                    scope.launch { controller.setGold(999999); refreshSnapshot("Gold = 999,999") }
                                }
                            }

                            if (snapshot.actors.isEmpty()) {
                                EmptyHint("Enter gameplay or load a save, then tap Refresh (↻) above to inspect party actors.")
                            } else {
                                snapshot.actors.forEach { actor ->
                                    var lvl by remember(actor.id, actor.level) { mutableStateOf(actor.level.toString()) }
                                    var hp by remember(actor.id, actor.hp) { mutableStateOf(actor.hp.toString()) }
                                    var atk by remember(actor.id, actor.atk) { mutableStateOf(actor.atk.toString()) }
                                    var def by remember(actor.id, actor.def) { mutableStateOf(actor.def.toString()) }
                                    var agi by remember(actor.id, actor.agi) { mutableStateOf(actor.agi.toString()) }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(SurfaceContainer)
                                            .border(1.dp, M3OutlineVariant, RoundedCornerShape(12.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("${actor.name} · HP ${actor.hp}/${actor.maxHp}", style = MaterialTheme.typography.titleSmall, color = M3Primary)
                                            QuickChip("Max Stats") {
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
                                        LiveValueEditorRow("LVL", "Level", lvl, { lvl = it }) {
                                            lvl.trim().toIntOrNull()?.let { v -> scope.launch { controller.editActorStat(actor.id, "level", v); refreshSnapshot("Level = $v") } }
                                        }
                                        LiveValueEditorRow("HP", "Current HP", hp, { hp = it }) {
                                            hp.trim().toIntOrNull()?.let { v -> scope.launch { controller.editActorStat(actor.id, "hp", v); refreshSnapshot("HP = $v") } }
                                        }
                                        LiveValueEditorRow("ATK", "Attack", atk, { atk = it }) {
                                            atk.trim().toIntOrNull()?.let { v -> scope.launch { controller.editActorStat(actor.id, "atk", v); refreshSnapshot("ATK = $v") } }
                                        }
                                        LiveValueEditorRow("DEF", "Defense", def, { def = it }) {
                                            def.trim().toIntOrNull()?.let { v -> scope.launch { controller.editActorStat(actor.id, "def", v); refreshSnapshot("DEF = $v") } }
                                        }
                                        LiveValueEditorRow("AGI", "Agility", agi, { agi = it }) {
                                            agi.trim().toIntOrNull()?.let { v -> scope.launch { controller.editActorStat(actor.id, "agi", v); refreshSnapshot("AGI = $v") } }
                                        }
                                    }
                                }
                            }
                        }

                        PopupPage.CHEATS_ITEMS -> {
                            var itemQuery by remember { mutableStateOf("") }
                            var kindFilter by remember { mutableStateOf("all") }

                            SlimSearchInput(itemQuery, { itemQuery = it }, "Search ${snapshot.items.size} items, weapons, armors...")

                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("all" to "All", "item" to "Items", "weapon" to "Weapons", "armor" to "Armors").forEach { (k, lbl) ->
                                    QuickChip(lbl, selected = kindFilter == k) { kindFilter = k }
                                }
                            }

                            val filtered = snapshot.items.filter { itm ->
                                (kindFilter == "all" || itm.kind == kindFilter) &&
                                    (itemQuery.isBlank() || itm.name.contains(itemQuery, ignoreCase = true) || itm.id.toString() == itemQuery.trim())
                            }.take(80)

                            if (filtered.isEmpty()) {
                                EmptyHint("No matching items. Enter gameplay and tap Refresh (↻) above.")
                            } else {
                                filtered.forEach { item ->
                                    var qty by remember(item.kind, item.id, item.count) { mutableStateOf(item.count.toString()) }
                                    val prefix = when (item.kind) {
                                        "weapon" -> "W#${item.id}"
                                        "armor" -> "A#${item.id}"
                                        else -> "I#${item.id}"
                                    }
                                    LiveValueEditorRow(
                                        tag = prefix,
                                        label = item.name,
                                        value = qty,
                                        onValueChange = { qty = it },
                                        quickPlusTen = {
                                            val next = (qty.trim().toIntOrNull() ?: item.count) + 10
                                            scope.launch {
                                                controller.setItemCountWithKind(item.id, next, item.kind)
                                                refreshSnapshot("${item.name} = $next")
                                            }
                                        }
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

                        PopupPage.CHEATS_VARS -> {
                            var subTab by remember { mutableStateOf("vars") }
                            var query by remember { mutableStateOf("") }
                            var directId by remember { mutableStateOf("") }
                            var directVal by remember { mutableStateOf("") }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                QuickChip("Variables (${snapshot.variables.size})", selected = subTab == "vars") { subTab = "vars" }
                                QuickChip("Switches (${snapshot.switches.size})", selected = subTab == "switches") { subTab = "switches" }
                            }

                            // Direct edit by ANY ID (even unnamed switches/variables #1..#5000!)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceContainer)
                                    .border(1.dp, M3Primary.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                                    .padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    if (subTab == "vars") "Direct Edit Any Variable ID" else "Direct Toggle Any Switch ID",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = M3Primary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    SlimInlineField(directId, { directId = it }, "ID #", Modifier.width(68.dp))
                                    if (subTab == "vars") {
                                        SlimInlineField(directVal, { directVal = it }, "New Value", Modifier.weight(1f))
                                        QuickChip("Set", selected = true) {
                                            val id = directId.trim().toIntOrNull() ?: return@QuickChip
                                            scope.launch {
                                                controller.setVariable(id, directVal, lock = false)
                                                refreshSnapshot("Var #$id = $directVal")
                                            }
                                        }
                                    } else {
                                        QuickChip("ON", selected = true) {
                                            val id = directId.trim().toIntOrNull() ?: return@QuickChip
                                            scope.launch {
                                                controller.setSwitch(id, true)
                                                refreshSnapshot("Switch #$id = ON")
                                            }
                                        }
                                        QuickChip("OFF") {
                                            val id = directId.trim().toIntOrNull() ?: return@QuickChip
                                            scope.launch {
                                                controller.setSwitch(id, false)
                                                refreshSnapshot("Switch #$id = OFF")
                                            }
                                        }
                                    }
                                }
                            }

                            SlimSearchInput(query, { query = it }, "Filter by name or ID...")

                            if (subTab == "vars") {
                                val filteredVars = snapshot.variables
                                    .filter { query.isBlank() || it.name.contains(query, true) || it.id.toString().contains(query.trim()) }
                                    .take(80)
                                if (filteredVars.isEmpty()) {
                                    EmptyHint("No matching variables. Use 'Direct Edit Any Variable ID' above for unnamed IDs.")
                                } else {
                                    filteredVars.forEach { v ->
                                        var valText by remember(v.id, v.value) { mutableStateOf(v.value) }
                                        LiveValueEditorRow(
                                            tag = "V#${v.id}",
                                            label = v.name,
                                            value = valText,
                                            onValueChange = { valText = it },
                                            isLocked = v.locked,
                                            onToggleLock = {
                                                scope.launch {
                                                    controller.setVariable(v.id, valText, lock = !v.locked)
                                                    refreshSnapshot(if (!v.locked) "Locked V#${v.id}" else "Unlocked V#${v.id}")
                                                }
                                            }
                                        ) {
                                            scope.launch {
                                                controller.setVariable(v.id, valText, lock = v.locked)
                                                refreshSnapshot("V#${v.id} = $valText")
                                            }
                                        }
                                    }
                                }
                            } else {
                                val filteredSw = snapshot.switches
                                    .filter { query.isBlank() || it.name.contains(query, true) || it.id.toString().contains(query.trim()) }
                                    .take(80)
                                if (filteredSw.isEmpty()) {
                                    EmptyHint("No matching switches. Use 'Direct Toggle Any Switch ID' above for unnamed IDs.")
                                } else {
                                    filteredSw.forEach { sw ->
                                        ToggleCardRow("S#${sw.id} · ${sw.name}", if (sw.value) "ON" else "OFF", sw.value) { next ->
                                            scope.launch {
                                                controller.setSwitch(sw.id, next)
                                                refreshSnapshot("S#${sw.id} = ${if (next) "ON" else "OFF"}")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        PopupPage.CHEATS_TELEPORT -> {
                            var mapIdText by remember(snapshot.mapId) { mutableStateOf(snapshot.mapId.toString()) }
                            var xText by remember(snapshot.playerX) { mutableStateOf(snapshot.playerX.toString()) }
                            var yText by remember(snapshot.playerY) { mutableStateOf(snapshot.playerY.toString()) }
                            var mapQuery by remember { mutableStateOf("") }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                SlimInlineField(mapIdText, { mapIdText = it }, "Map ID", Modifier.weight(1f))
                                SlimInlineField(xText, { xText = it }, "X", Modifier.weight(1f))
                                SlimInlineField(yText, { yText = it }, "Y", Modifier.weight(1f))
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        controller.teleport(mapIdText.trim().toIntOrNull() ?: 1, xText.trim().toIntOrNull() ?: 1, yText.trim().toIntOrNull() ?: 1)
                                        onDismiss()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary)
                            ) {
                                Text("Teleport Now")
                            }
                            SlimSearchInput(mapQuery, { mapQuery = it }, "Filter maps...")
                            snapshot.maps
                                .filter { mapQuery.isBlank() || it.name.contains(mapQuery, true) || it.id.toString() == mapQuery.trim() }
                                .take(60)
                                .forEach { m ->
                                    MenuNavRow(Icons.Rounded.Place, "Map #${m.id} · ${m.name}", "Tap to fill Map ID") {
                                        mapIdText = m.id.toString()
                                    }
                                }
                        }

                        PopupPage.CHEATS_CONSOLE -> {
                            OutlinedTextField(
                                value = consoleInput,
                                onValueChange = { consoleInput = it },
                                label = { Text("Live Script (JS / Ruby)") },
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
                                colors = ButtonDefaults.buttonColors(containerColor = M3PrimaryContainer, contentColor = M3OnPrimaryContainer)
                            ) {
                                Text("Execute Live")
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF050507))
                                    .border(1.dp, M3OutlineVariant, RoundedCornerShape(10.dp))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = (listOf(consoleOutput) + runtimeLogs.takeLast(8)).joinToString("\n"),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = M3Tertiary
                                )
                            }
                        }

                        PopupPage.ROTATION -> {
                            ScreenRotationMode.entries.forEach { mode ->
                                val selected = mode == rotationMode
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) M3PrimaryContainer else SurfaceContainer)
                                        .border(1.dp, if (selected) M3Primary.copy(alpha = 0.4f) else M3OutlineVariant, RoundedCornerShape(12.dp))
                                        .clickable { onRotationChange(mode) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(mode.label, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
                                        Text(mode.subtitle, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
                                    }
                                    if (selected) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = M3Primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        PopupPage.COMPATIBILITY -> {
                            val opts = compatOptions
                            val update = onUpdateCompatOptions
                            if (opts != null && update != null) {
                                Text(
                                    "Saved independently for this game. Changing an option reloads the runtime.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = M3OnSurfaceVariant
                                )
                                MenuSwitchRow(
                                    icon = Icons.Rounded.Code,
                                    title = "NW.js Desktop Shim",
                                    subtitle = if (opts.nwjsShim) "ON · PC fs/Buffer/nw.gui emulation" else "OFF · Pure HTML5 mobile mode",
                                    checked = opts.nwjsShim,
                                    onCheckedChange = {
                                        update(opts.copy(nwjsShim = it))
                                        onDismiss()
                                    }
                                )
                                MenuSwitchRow(
                                    icon = Icons.Rounded.Shield,
                                    title = "Plugin Error Guard",
                                    subtitle = "Shield non-fatal plugin TypeErrors (rate-limited)",
                                    checked = opts.errorGuard,
                                    onCheckedChange = {
                                        update(opts.copy(errorGuard = it))
                                        onDismiss()
                                    }
                                )
                                MenuSwitchRow(
                                    icon = Icons.Rounded.VisibilityOff,
                                    title = "Missing Asset Guard",
                                    subtitle = "Fallback transparent image / silent audio on 404",
                                    checked = opts.missingAssetGuard,
                                    onCheckedChange = {
                                        update(opts.copy(missingAssetGuard = it))
                                        onDismiss()
                                    }
                                )
                                MenuSwitchRow(
                                    icon = Icons.Rounded.Memory,
                                    title = "Force Canvas 2D Mode",
                                    subtitle = "Turn ON if WebGL causes black screen or GPU glitches",
                                    checked = opts.forceCanvas,
                                    onCheckedChange = {
                                        update(opts.copy(forceCanvas = it))
                                        onDismiss()
                                    }
                                )
                            }
                        }

                        PopupPage.CONFIRM_RESTART -> {
                            EmptyHint("Reload the game immediately? Any unsaved progress will be lost.")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = { pop() }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                                Button(
                                    onClick = {
                                        onDismiss()
                                        controller.restartGame()
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary)
                                ) { Text("Restart") }
                            }
                        }

                        PopupPage.CONFIRM_EXIT -> {
                            EmptyHint("Exit back to RPGForge Library? The isolated engine process will terminate cleanly.")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = { pop() }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                                Button(
                                    onClick = { controller.exitGame() },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = M3ErrorContainer, contentColor = M3Error)
                                ) { Text("Exit") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlimSearchInput(value: String, onChange: (String) -> Unit, placeholder: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF060609))
            .border(1.dp, M3OutlineVariant, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = 12.sp, color = Color(0xFF6B6A76))
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = M3OnSurface, fontSize = 12.5.sp),
            cursorBrush = SolidColor(M3Primary),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SlimInlineField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF060609))
            .border(1.dp, M3OutlineVariant, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = 11.sp, color = Color(0xFF6B6A76))
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = M3OnSurface, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(M3Primary),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun QuickChip(label: String, selected: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) M3PrimaryContainer else SurfaceContainerHigh)
            .border(1.dp, if (selected) M3Primary.copy(alpha = 0.45f) else M3OutlineVariant, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) M3OnPrimaryContainer else M3OnSurface
        )
    }
}

@Composable
private fun MenuNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color = M3Primary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .border(1.dp, M3OutlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = M3OnSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun MenuSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .border(1.dp, M3OutlineVariant, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = M3Primary, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = M3OnSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = M3OnPrimary, checkedTrackColor = M3Primary)
        )
    }
}

@Composable
private fun ToggleCardRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .border(1.dp, M3OutlineVariant, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = M3OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = M3OnPrimary, checkedTrackColor = M3Primary)
        )
    }
}

@Composable
private fun LiveValueEditorRow(
    tag: String,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    isLocked: Boolean = false,
    onToggleLock: (() -> Unit)? = null,
    quickPlusTen: (() -> Unit)? = null,
    onApply: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(SurfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(tag, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = M3Primary, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = M3OnSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onToggleLock != null) {
            Icon(
                imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = "Lock variable",
                tint = if (isLocked) M3Tertiary else M3OnSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .clickable(onClick = onToggleLock)
                    .padding(2.dp)
            )
        }
        SlimInlineField(value, onValueChange, "0", Modifier.width(72.dp))
        if (quickPlusTen != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(SurfaceContainer)
                    .border(1.dp, M3OutlineVariant, RoundedCornerShape(8.dp))
                    .clickable(onClick = quickPlusTen)
                    .padding(horizontal = 7.dp, vertical = 7.dp)
            ) {
                Text("+10", fontSize = 10.5.sp, color = M3Tertiary, fontWeight = FontWeight.SemiBold)
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(M3PrimaryContainer)
                .clickable(onClick = onApply)
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Text("Set", fontSize = 11.sp, color = M3OnPrimaryContainer, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .border(1.dp, M3OutlineVariant, RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant)
    }
}
