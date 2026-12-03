package com.rpgforge.app.ui.ingame

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class KeyDefinition(
    val label: String,
    val keyCode: Int,
    val jsKey: String,
    val jsCode: String,
    val category: String
)

enum class VirtualButtonShape { CIRCLE, PILL }

data class VirtualKeyButton(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val keyCode: Int,
    val xFraction: Float,
    val yFraction: Float,
    val sizeDp: Int = 52,
    val shape: VirtualButtonShape = VirtualButtonShape.CIRCLE
)

data class GamepadLayoutConfig(
    val dpadX: Float = 0.11f,
    val dpadY: Float = 0.72f,
    val dpadScale: Float = 1.0f,
    val dpadVisible: Boolean = true,
    val opacity: Float = 0.78f,
    val buttons: List<VirtualKeyButton> = defaultButtons()
) {
    companion object {
        private const val PREFS = "rpgforge_gamepad_prefs"
        private const val KEY_PREFIX = "layout_game_"

        private fun prefKey(gameKey: String): String {
            val clean = gameKey.trim().lowercase().hashCode().toUInt().toString(16)
            return "$KEY_PREFIX$clean"
        }

        fun defaultButtons(): List<VirtualKeyButton> = listOf(
            VirtualKeyButton("btn_enter", "ENTER", 13, 0.93f, 0.50f, 54, VirtualButtonShape.CIRCLE),
            VirtualKeyButton("btn_esc", "ESC", 27, 0.93f, 0.70f, 52, VirtualButtonShape.CIRCLE),
            VirtualKeyButton("btn_z", "Z", 90, 0.81f, 0.80f, 54, VirtualButtonShape.CIRCLE),
            VirtualKeyButton("btn_x", "X", 88, 0.93f, 0.88f, 50, VirtualButtonShape.CIRCLE),
            VirtualKeyButton("btn_shift", "RUN", 16, 0.76f, 0.90f, 44, VirtualButtonShape.PILL)
        )

        fun defaultConfig(): GamepadLayoutConfig = GamepadLayoutConfig()

        fun load(context: Context, gameKey: String = "default"): GamepadLayoutConfig {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString(prefKey(gameKey), null) ?: return defaultConfig()
            return runCatching {
                val obj = JSONObject(raw)
                val arr = obj.optJSONArray("buttons") ?: JSONArray()
                val list = mutableListOf<VirtualKeyButton>()
                for (i in 0 until arr.length()) {
                    val b = arr.getJSONObject(i)
                    list += VirtualKeyButton(
                        id = b.optString("id", UUID.randomUUID().toString()),
                        label = b.optString("label", "Z"),
                        keyCode = b.optInt("keyCode", 90),
                        xFraction = b.optDouble("x", 0.85).toFloat().coerceIn(0.04f, 0.96f),
                        yFraction = b.optDouble("y", 0.80).toFloat().coerceIn(0.06f, 0.94f),
                        sizeDp = b.optInt("size", 52).coerceIn(34, 88),
                        shape = runCatching {
                            VirtualButtonShape.valueOf(b.optString("shape", "CIRCLE"))
                        }.getOrDefault(VirtualButtonShape.CIRCLE)
                    )
                }
                GamepadLayoutConfig(
                    dpadX = obj.optDouble("dpadX", 0.11).toFloat().coerceIn(0.06f, 0.92f),
                    dpadY = obj.optDouble("dpadY", 0.72).toFloat().coerceIn(0.12f, 0.90f),
                    dpadScale = obj.optDouble("dpadScale", 1.0).toFloat().coerceIn(0.65f, 1.45f),
                    dpadVisible = obj.optBoolean("dpadVisible", true),
                    opacity = obj.optDouble("opacity", 0.78).toFloat().coerceIn(0.20f, 1.0f),
                    buttons = list
                )
            }.getOrDefault(defaultConfig())
        }

        fun save(context: Context, gameKey: String, config: GamepadLayoutConfig) {
            val root = JSONObject().apply {
                put("dpadX", config.dpadX.toDouble())
                put("dpadY", config.dpadY.toDouble())
                put("dpadScale", config.dpadScale.toDouble())
                put("dpadVisible", config.dpadVisible)
                put("opacity", config.opacity.toDouble())
                val arr = JSONArray()
                config.buttons.forEach { b ->
                    arr.put(
                        JSONObject().apply {
                            put("id", b.id)
                            put("label", b.label)
                            put("keyCode", b.keyCode)
                            put("x", b.xFraction.toDouble())
                            put("y", b.yFraction.toDouble())
                            put("size", b.sizeDp)
                            put("shape", b.shape.name)
                        }
                    )
                }
                put("buttons", arr)
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(prefKey(gameKey), root.toString())
                .apply()
        }
    }
}

object VirtualKeyCatalog {
    val allKeys: List<KeyDefinition> = buildList {
        // Core Action / System keys
        add(KeyDefinition("ENTER", 13, "Enter", "Enter", "Action"))
        add(KeyDefinition("ESC", 27, "Escape", "Escape", "Action"))
        add(KeyDefinition("SPACE", 32, " ", "Space", "Action"))
        add(KeyDefinition("SHIFT", 16, "Shift", "ShiftLeft", "Action"))
        add(KeyDefinition("CTRL", 17, "Control", "ControlLeft", "Action"))
        add(KeyDefinition("ALT", 18, "Alt", "AltLeft", "Action"))
        add(KeyDefinition("TAB", 9, "Tab", "Tab", "Action"))
        add(KeyDefinition("BKSP", 8, "Backspace", "Backspace", "Action"))
        add(KeyDefinition("PGUP", 33, "PageUp", "PageUp", "Action"))
        add(KeyDefinition("PGDN", 34, "PageDown", "PageDown", "Action"))
        add(KeyDefinition("UP", 38, "ArrowUp", "ArrowUp", "Action"))
        add(KeyDefinition("DOWN", 40, "ArrowDown", "ArrowDown", "Action"))
        add(KeyDefinition("LEFT", 37, "ArrowLeft", "ArrowLeft", "Action"))
        add(KeyDefinition("RIGHT", 39, "ArrowRight", "ArrowRight", "Action"))

        // Letters A-Z (used heavily by RPG Maker plugins: V, L, G, F, E, R, Z, X, C, Q, W...)
        for (ch in 'A'..'Z') {
            add(KeyDefinition(ch.toString(), ch.code, ch.lowercaseChar().toString(), "Key$ch", "Letters"))
        }

        // Digits 0-9
        for (d in 0..9) {
            add(KeyDefinition(d.toString(), 48 + d, d.toString(), "Digit$d", "Numbers"))
        }

        // Function Keys F1-F12
        for (f in 1..12) {
            add(KeyDefinition("F$f", 111 + f, "F$f", "F$f", "Function"))
        }
    }

    fun findByKeyCode(keyCode: Int): KeyDefinition? =
        allKeys.firstOrNull { it.keyCode == keyCode }
}
