package com.rpgforge.app.engine.shared

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Full-featured Cheat & Save-Variable Engine for Godot 3 & Godot 4 runtime modules.
 *
 * Capabilities:
 *  1. Runtime Speed / Time-Scale (`--time-scale 0.5..5.0`), Collision/Nav debug overlays,
 *     and `user://override.cfg` FPS/VSync performance overrides.
 *  2. Auto-discovery & live editing of Godot save files in `user://` (`filesDir`) & `gameDir`:
 *     - Recursive JSON (`.json`, `.save`, `.sav`, `.dat`, `.txt`, `.gdsave`)
 *     - Godot ConfigFile / INI (`.cfg`, `.ini`)
 *     - Godot Text Resource (`.tres`)
 *  3. 1-Tap Smart Cheats (Boost Currency, Max Stats/Affection, Unlock Gallery/Flags) +
 *     per-variable quick boosters (`+1K`, `+10K`, `999999`, `Toggle`, `Edit`) + automatic `.rf_bak` backup & restore.
 */
object GodotCheatEngine {

    enum class SaveFormat { JSON, CFG, TRES }

    data class GodotSaveFile(
        val file: File,
        val displayLabel: String,
        val format: SaveFormat
    )

    data class CheatVarItem(
        val path: String,
        val keyName: String,
        val type: String, // "int", "float", "bool", "str"
        val valueStr: String,
        val section: String = ""
    )

    data class GodotCheatRuntimeConfig(
        val timeScale: Float = 1.0f,
        val debugCollisions: Boolean = false,
        val debugNavigation: Boolean = false,
        val unlockFps: Boolean = false
    )

    private val CURRENCY_REGEX = Regex(
        "(gold|money|coin|cash|credit|gem|crystal|diamond|dollar|yen|euro|currency|wallet|bank|balance|rupee|gil|zenny)",
        RegexOption.IGNORE_CASE
    )
    private val STAT_REGEX = Regex(
        "(hp|health|max_hp|mp|mana|stamina|energy|sp|ap|exp|xp|level|lvl|atk|attack|def|defense|str|strength|agi|speed|int|magic|luck|affection|love|lust|trust|heart|favor|relation|friendship|skill_point|stat_point|points)",
        RegexOption.IGNORE_CASE
    )
    private val UNLOCK_REGEX = Regex(
        "(unlock|gallery|cg|scene|ending|cheat|debug|dev_mode|developer|sandbox|completed|achieved|seen_)",
        RegexOption.IGNORE_CASE
    )

    fun loadRuntimeConfig(activity: Activity, gameDir: String): GodotCheatRuntimeConfig {
        val prefs = activity.getSharedPreferences("rf_godot_cheats", Activity.MODE_PRIVATE)
        val p = "g_${gameDir.lowercase().hashCode().toUInt().toString(16)}_"
        return GodotCheatRuntimeConfig(
            timeScale = prefs.getFloat(p + "time_scale", 1.0f),
            debugCollisions = prefs.getBoolean(p + "dbg_col", false),
            debugNavigation = prefs.getBoolean(p + "dbg_nav", false),
            unlockFps = prefs.getBoolean(p + "unlock_fps", false)
        )
    }

    fun saveRuntimeConfig(activity: Activity, gameDir: String, cfg: GodotCheatRuntimeConfig) {
        val prefs = activity.getSharedPreferences("rf_godot_cheats", Activity.MODE_PRIVATE)
        val p = "g_${gameDir.lowercase().hashCode().toUInt().toString(16)}_"
        prefs.edit()
            .putFloat(p + "time_scale", cfg.timeScale)
            .putBoolean(p + "dbg_col", cfg.debugCollisions)
            .putBoolean(p + "dbg_nav", cfg.debugNavigation)
            .putBoolean(p + "unlock_fps", cfg.unlockFps)
            .apply()
        applyOverrideCfg(activity, cfg)
    }

    fun buildCheatCliArgs(cfg: GodotCheatRuntimeConfig): List<String> {
        val args = mutableListOf<String>()
        if (cfg.timeScale != 1.0f && cfg.timeScale in 0.1f..10.0f) {
            args.add("--time-scale")
            args.add(String.format(java.util.Locale.US, "%.2f", cfg.timeScale))
        }
        if (cfg.debugCollisions) args.add("--debug-collisions")
        if (cfg.debugNavigation) args.add("--debug-navigation")
        return args
    }

    private fun applyOverrideCfg(activity: Activity, cfg: GodotCheatRuntimeConfig) {
        runCatching {
            val targets = buildList {
                add(File(activity.filesDir, "override.cfg"))
                activity.getExternalFilesDir(null)?.let { add(File(it, "override.cfg")) }
            }
            for (f in targets) {
                if (cfg.unlockFps) {
                    f.writeText(
                        """
                        [application]
                        run/max_fps=120

                        [display]
                        window/vsync/vsync_mode=0
                        window/vsync/use_vsync=false
                        """.trimIndent() + "\n"
                    )
                } else if (f.isFile && f.readText().contains("run/max_fps=120")) {
                    f.delete()
                }
            }
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // Save Discovery & Multi-Format Parsing (JSON / CFG / TRES)
    // ────────────────────────────────────────────────────────────────────────

    fun discoverSaveFiles(roots: List<File>): List<GodotSaveFile> {
        val found = LinkedHashMap<String, GodotSaveFile>()
        val skipDirs = setOf(".import", ".godot", "logs", "shader_cache", "vulkan", "tmp", "cache")

        for (root in roots) {
            if (!root.exists() || !root.isDirectory) continue
            scanDirRecursive(root, root, 0, skipDirs, found)
        }
        return found.values.sortedByDescending { it.file.lastModified() }
    }

    private fun scanDirRecursive(
        base: File,
        dir: File,
        depth: Int,
        skipDirs: Set<String>,
        out: MutableMap<String, GodotSaveFile>
    ) {
        if (depth > 4 || out.size >= 40) return
        val list = dir.listFiles() ?: return
        for (f in list) {
            if (f.isDirectory) {
                if (f.name.lowercase() !in skipDirs && !f.name.startsWith(".")) {
                    scanDirRecursive(base, f, depth + 1, skipDirs, out)
                }
            } else if (f.isFile && f.length() in 2L..(4 * 1024 * 1024L)) {
                val low = f.name.lowercase()
                if (low.endsWith(".rf_bak") || low == "override.cfg" || low.endsWith(".pck") ||
                    low.endsWith(".exe") || low.endsWith(".png") || low.endsWith(".ogg") ||
                    low.endsWith(".mp3") || low.endsWith(".wav") || low.endsWith(".ttf")
                ) continue

                val fmt = detectSaveFormat(f) ?: continue
                val key = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
                val rel = f.relativeToOrNull(base)?.path ?: f.name
                val label = if (rel.length <= 28) rel else f.name
                out[key] = GodotSaveFile(f, label, fmt)
            }
        }
    }

    internal fun detectSaveFormat(file: File): SaveFormat? {
        val low = file.name.lowercase()
        val head = runCatching {
            file.inputStream().use { ins ->
                val b = ByteArray(minOf(file.length(), 1024L).toInt())
                val n = ins.read(b)
                if (n <= 0) "" else String(b, 0, n, Charsets.UTF_8)
            }
        }.getOrDefault("").trimStart('\uFEFF', ' ', '\t', '\r', '\n')

        if (head.isEmpty()) return null
        // Reject binary files (lots of NUL bytes)
        if (head.take(256).count { it == '\u0000' } > 4) return null

        if (head.startsWith("{") || head.startsWith("[")) {
            // Check JSON first (wait: `[section]` is INI/CFG or `[gd_resource` is TRES!)
            if (head.startsWith("[gd_resource")) return SaveFormat.TRES
            if (low.endsWith(".tres")) return SaveFormat.TRES
            if (head.startsWith("{")) {
                val ok = runCatching { JSONObject(file.readText(Charsets.UTF_8)); true }.getOrDefault(false)
                if (ok) return SaveFormat.JSON
            }
            if (head.startsWith("[") && !head.startsWith("[\"") && !head.startsWith("[{")) {
                if (low.endsWith(".cfg") || low.endsWith(".ini") || Regex("^\\[[A-Za-z0-9_./ -]+\\]").containsMatchIn(head)) {
                    return SaveFormat.CFG
                }
            }
            if (head.startsWith("[")) {
                val ok = runCatching { JSONArray(file.readText(Charsets.UTF_8)); true }.getOrDefault(false)
                if (ok) return SaveFormat.JSON
            }
        }
        if (low.endsWith(".cfg") || low.endsWith(".ini")) return SaveFormat.CFG
        if (low.endsWith(".tres")) return SaveFormat.TRES
        if (low.endsWith(".json") || low.endsWith(".save") || low.endsWith(".sav")) {
            if (head.contains("=") && !head.startsWith("{")) return SaveFormat.CFG
        }
        return null
    }

    fun readVariables(save: GodotSaveFile): List<CheatVarItem> = runCatching {
        val text = save.file.readText(Charsets.UTF_8)
        when (save.format) {
            SaveFormat.JSON -> parseJsonVars(text)
            SaveFormat.CFG, SaveFormat.TRES -> parseKeyValueVars(text)
        }
    }.getOrDefault(emptyList())

    private fun parseJsonVars(text: String): List<CheatVarItem> {
        val out = mutableListOf<CheatVarItem>()
        val trimmed = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        fun walk(prefix: String, keyName: String, value: Any?, depth: Int) {
            if (depth > 5 || out.size >= 800 || value == null || value === JSONObject.NULL) return
            when (value) {
                is JSONObject -> {
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val nextPath = if (prefix.isEmpty()) k else "$prefix.$k"
                        walk(nextPath, k, value.opt(k), depth + 1)
                    }
                }
                is JSONArray -> {
                    val max = minOf(value.length(), 40)
                    for (i in 0 until max) {
                        val nextPath = "$prefix[$i]"
                        walk(nextPath, "$keyName[$i]", value.opt(i), depth + 1)
                    }
                }
                is Boolean -> out.add(CheatVarItem(prefix, keyName, "bool", value.toString()))
                is Int, is Long -> out.add(CheatVarItem(prefix, keyName, "int", value.toString()))
                is Double, is Float -> {
                    val d = (value as Number).toDouble()
                    val isInt = d == d.toLong().toDouble()
                    out.add(CheatVarItem(prefix, keyName, if (isInt) "int" else "float", if (isInt) d.toLong().toString() else d.toString()))
                }
                is String -> {
                    if (value.length <= 160) out.add(CheatVarItem(prefix, keyName, "str", value))
                }
            }
        }
        if (trimmed.startsWith("{")) walk("", "", JSONObject(trimmed), 0)
        else if (trimmed.startsWith("[")) walk("", "root", JSONArray(trimmed), 0)
        return out
    }

    private fun parseKeyValueVars(text: String): List<CheatVarItem> {
        val out = mutableListOf<CheatVarItem>()
        var section = ""
        val kvRegex = Regex("^([A-Za-z0-9_./-]+)\\s*=\\s*(.+)$")
        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(";") || line.startsWith("#")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim()
                continue
            }
            val m = kvRegex.matchEntire(line) ?: continue
            val k = m.groupValues[1].trim()
            val v = m.groupValues[2].trim()
            if (v.startsWith("ExtResource") || v.startsWith("SubResource") || v.startsWith("Packed") || v.length > 160) continue
            val path = if (section.isNotEmpty()) "$section::$k" else k
            val (type, cleanVal) = when {
                v.equals("true", true) || v.equals("false", true) -> "bool" to v.lowercase()
                v.toLongOrNull() != null -> "int" to v
                v.toDoubleOrNull() != null -> "float" to v
                v.startsWith("\"") && v.endsWith("\"") && v.length >= 2 -> "str" to v.substring(1, v.length - 1)
                else -> "str" to v
            }
            out.add(CheatVarItem(path, k, type, cleanVal, section))
        }
        return out
    }

    fun updateVariable(save: GodotSaveFile, item: CheatVarItem, newRawValue: String): Boolean {
        return runCatching {
            ensureBackup(save.file)
            val text = save.file.readText(Charsets.UTF_8)
            val updated = when (save.format) {
                SaveFormat.JSON -> updateJsonPath(text, item.path, item.type, newRawValue) ?: return false
                SaveFormat.CFG, SaveFormat.TRES -> updateKeyValueText(text, item.section, item.keyName, item.type, newRawValue) ?: return false
            }
            atomicWrite(save.file, updated)
            true
        }.getOrDefault(false)
    }

    fun applySmartBatchCheat(save: GodotSaveFile, mode: String): Int {
        val vars = readVariables(save)
        var changed = 0
        ensureBackup(save.file)
        var text = save.file.readText(Charsets.UTF_8)

        for (v in vars) {
            val newVal: String? = when (mode) {
                "currency" -> if ((v.type == "int" || v.type == "float") && CURRENCY_REGEX.containsMatchIn(v.path)) {
                    val cur = v.valueStr.toDoubleOrNull() ?: 0.0
                    val next = maxOf(cur + 99_999.0, 999_999.0)
                    if (v.type == "int") next.toLong().toString() else next.toString()
                } else null
                "stats" -> if ((v.type == "int" || v.type == "float") && STAT_REGEX.containsMatchIn(v.path)) {
                    val cur = v.valueStr.toDoubleOrNull() ?: 0.0
                    val next = when {
                        v.keyName.contains("level", true) || v.keyName.equals("lvl", true) -> maxOf(cur, 99.0)
                        v.keyName.contains("affection", true) || v.keyName.contains("love", true) || v.keyName.contains("trust", true) -> maxOf(cur, 100.0)
                        else -> maxOf(cur * 5.0, 9999.0)
                    }
                    if (v.type == "int") next.toLong().toString() else next.toString()
                } else null
                "unlock" -> if (v.type == "bool" && v.valueStr != "true" && UNLOCK_REGEX.containsMatchIn(v.path)) {
                    "true"
                } else null
                else -> null
            }
            if (newVal != null) {
                val nextText = when (save.format) {
                    SaveFormat.JSON -> updateJsonPath(text, v.path, v.type, newVal)
                    SaveFormat.CFG, SaveFormat.TRES -> updateKeyValueText(text, v.section, v.keyName, v.type, newVal)
                }
                if (nextText != null) {
                    text = nextText
                    changed++
                }
            }
        }
        if (changed > 0) atomicWrite(save.file, text)
        return changed
    }

    fun restoreBackup(save: GodotSaveFile): Boolean {
        val bak = File(save.file.parentFile, "${save.file.name}.rf_bak")
        if (!bak.isFile) return false
        return runCatching {
            bak.copyTo(save.file, overwrite = true)
            true
        }.getOrDefault(false)
    }

    fun hasBackup(save: GodotSaveFile): Boolean =
        File(save.file.parentFile, "${save.file.name}.rf_bak").isFile

    private fun ensureBackup(file: File) {
        val bak = File(file.parentFile, "${file.name}.rf_bak")
        if (!bak.exists()) runCatching { file.copyTo(bak, overwrite = false) }
    }

    private fun atomicWrite(file: File, content: String) {
        val tmp = File(file.parentFile, "${file.name}.rf_tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun coerceTypedValue(type: String, raw: String): Any = when (type) {
        "bool" -> raw.trim().lowercase() in setOf("true", "1", "yes", "on")
        "int" -> raw.trim().toLongOrNull() ?: raw.trim().toDoubleOrNull()?.toLong() ?: 0L
        "float" -> raw.trim().toDoubleOrNull() ?: 0.0
        else -> raw
    }

    private fun updateJsonPath(text: String, path: String, type: String, rawValue: String): String? {
        val trimmed = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        val root: Any = if (trimmed.startsWith("{")) JSONObject(trimmed) else JSONArray(trimmed)
        val tokens = tokenizeJsonPath(path)
        if (tokens.isEmpty()) return null

        var cur: Any = root
        for (i in 0 until tokens.size - 1) {
            val t = tokens[i]
            cur = when {
                t is Int && cur is JSONArray -> cur.get(t)
                t is String && cur is JSONObject -> cur.get(t)
                else -> return null
            }
        }
        val last = tokens.last()
        val typed = coerceTypedValue(type, rawValue)
        when {
            last is Int && cur is JSONArray -> cur.put(last, typed)
            last is String && cur is JSONObject -> cur.put(last, typed)
            else -> return null
        }
        return if (root is JSONObject) root.toString(2) else (root as JSONArray).toString(2)
    }

    private fun tokenizeJsonPath(path: String): List<Any> {
        val out = mutableListOf<Any>()
        var i = 0
        val sb = StringBuilder()
        while (i < path.length) {
            when (val ch = path[i]) {
                '.' -> {
                    if (sb.isNotEmpty()) { out.add(sb.toString()); sb.clear() }
                    i++
                }
                '[' -> {
                    if (sb.isNotEmpty()) { out.add(sb.toString()); sb.clear() }
                    val end = path.indexOf(']', i + 1)
                    if (end < 0) break
                    val idx = path.substring(i + 1, end).toIntOrNull()
                    if (idx != null) out.add(idx)
                    i = end + 1
                }
                else -> { sb.append(ch); i++ }
            }
        }
        if (sb.isNotEmpty()) out.add(sb.toString())
        return out
    }

    private fun updateKeyValueText(
        text: String,
        targetSection: String,
        targetKey: String,
        type: String,
        rawValue: String
    ): String? {
        val formattedVal = when (type) {
            "bool" -> if (rawValue.trim().lowercase() in setOf("true", "1", "yes", "on")) "true" else "false"
            "int" -> (rawValue.trim().toLongOrNull() ?: rawValue.trim().toDoubleOrNull()?.toLong() ?: 0L).toString()
            "float" -> (rawValue.trim().toDoubleOrNull() ?: 0.0).toString()
            else -> "\"${rawValue.replace("\"", "\\\"")}\""
        }
        val lines = text.lines().toMutableList()
        var curSec = ""
        var replaced = false
        val keyRegex = Regex("^(\\s*)${Regex.escape(targetKey)}(\\s*=\\s*)(.+)$")
        for (i in lines.indices) {
            val t = lines[i].trim()
            if (t.startsWith("[") && t.endsWith("]")) {
                curSec = t.substring(1, t.length - 1).trim()
                continue
            }
            if (curSec == targetSection) {
                val m = keyRegex.matchEntire(lines[i])
                if (m != null) {
                    lines[i] = "${m.groupValues[1]}$targetKey${m.groupValues[2]}$formattedVal"
                    replaced = true
                    break
                }
            }
        }
        return if (replaced) lines.joinToString("\n") else null
    }

    // ────────────────────────────────────────────────────────────────────────
    // Glassmorphic Godot Cheat Tab UI (Inside NativeGameOverlayHelper Drawer)
    // ────────────────────────────────────────────────────────────────────────

    fun buildGodotCheatsTab(
        activity: Activity,
        container: LinearLayout,
        gameDir: String,
        onRelaunchWithCheats: (GodotCheatRuntimeConfig) -> Unit,
        closeDrawer: () -> Unit
    ) {
        fun dp(v: Int): Int =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), activity.resources.displayMetrics).toInt()
        fun box(bgHex: String, strokeHex: String? = null, r: Float = 12f): GradientDrawable =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, r, activity.resources.displayMetrics)
                setColor(Color.parseColor(bgHex))
                if (strokeHex != null) setStroke(dp(1), Color.parseColor(strokeHex))
            }

        val sansBold = NativeGameOverlayHelper.loadGoogleFont(activity, bold = true)
        val sansReg = NativeGameOverlayHelper.loadGoogleFont(activity, bold = false)
        val monoFont = NativeGameOverlayHelper.loadGoogleFont(activity, mono = true)

        var activeSubTab = "saves" // "saves" | "runtime"
        var runtimeCfg = loadRuntimeConfig(activity, gameDir)
        var saveFiles = discoverSaveFiles(
            listOfNotNull(activity.filesDir, activity.getExternalFilesDir(null), File(gameDir).takeIf { it.isDirectory })
        )
        var selectedSave: GodotSaveFile? = saveFiles.firstOrNull()
        var currentVars: List<CheatVarItem> = selectedSave?.let { readVariables(it) }.orEmpty()
        var searchQuery = ""
        var typeFilter = "all" // all | num | bool | str

        // Top Sub-tab Switcher (Save & Variable Cheats | Speed & Runtime)
        val subTabRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = box("#101720", "#263342", 12f)
        }
        val savesTabBtn = TextView(activity).apply {
            text = "Save & Var Cheats"
            textSize = 12f
            typeface = sansBold
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val runtimeTabBtn = TextView(activity).apply {
            text = "Speed & Engine"
            textSize = 12f
            typeface = sansBold
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        subTabRow.addView(savesTabBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        subTabRow.addView(runtimeTabBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        container.addView(subTabRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        val statusBanner = TextView(activity).apply {
            textSize = 11.5f
            typeface = sansReg
            setTextColor(Color.parseColor("#7DD3FC"))
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = box("#122334", "#244361", 10f)
            visibility = View.GONE
        }
        container.addView(statusBanner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        fun showStatus(msg: String, isError: Boolean = false) {
            statusBanner.text = msg
            statusBanner.setTextColor(Color.parseColor(if (isError) "#FCA5A5" else "#7DD3FC"))
            statusBanner.background = box(if (isError) "#2B1518" else "#122334", if (isError) "#5E262E" else "#244361", 10f)
            statusBanner.visibility = View.VISIBLE
        }

        val bodyHost = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        container.addView(bodyHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        fun styleSubTabs() {
            val isSaves = activeSubTab == "saves"
            savesTabBtn.setTextColor(Color.parseColor(if (isSaves) "#081018" else "#9BA7B6"))
            savesTabBtn.background = if (isSaves) box("#38BDF8", null, 9f) else null
            runtimeTabBtn.setTextColor(Color.parseColor(if (!isSaves) "#081018" else "#9BA7B6"))
            runtimeTabBtn.background = if (!isSaves) box("#38BDF8", null, 9f) else null
        }

        lateinit var renderBody: () -> Unit

        fun buildSmallBtn(label: String, bg: String, fg: String, onClick: () -> Unit): TextView =
            TextView(activity).apply {
                text = label
                textSize = 11f
                typeface = sansBold
                setTextColor(Color.parseColor(fg))
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = box(bg, "#33475C", 8f)
                setOnClickListener { onClick() }
            }

        fun promptEditVar(save: GodotSaveFile, item: CheatVarItem) {
            val input = EditText(activity).apply {
                setText(item.valueStr)
                setTextColor(Color.WHITE)
                typeface = monoFont
                setSelection(text.length)
            }
            AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Edit ${item.keyName}")
                .setMessage("Path: ${item.path} (${item.type})")
                .setView(input)
                .setPositiveButton("Apply") { _, _ ->
                    val nv = input.text?.toString().orEmpty()
                    if (updateVariable(save, item, nv)) {
                        currentVars = readVariables(save)
                        showStatus("Updated ${item.keyName} = $nv (Load Save or Restart to apply in-game)")
                        renderBody()
                    } else {
                        showStatus("Failed to update ${item.path}", isError = true)
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        renderBody = render@ {
            styleSubTabs()
            bodyHost.removeAllViews()

            if (activeSubTab == "runtime") {
                // Speed & Time Scale card
                val speedCard = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    background = box("#151F2B", "#263342", 14f)
                }
                speedCard.addView(TextView(activity).apply {
                    text = "Game Speed / Time Scale (${String.format(java.util.Locale.US, "%.1fx", runtimeCfg.timeScale)})"
                    setTextColor(Color.parseColor("#F1F5FA"))
                    textSize = 13.5f
                    typeface = sansBold
                })
                speedCard.addView(TextView(activity).apply {
                    text = "Applies Godot --time-scale natively on reload."
                    setTextColor(Color.parseColor("#8C99A8"))
                    textSize = 11f
                    typeface = sansReg
                    setPadding(0, dp(2), 0, dp(10))
                })
                val speedsRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                for (spd in listOf(0.5f, 1.0f, 1.5f, 2.0f, 3.0f, 5.0f)) {
                    val active = kotlin.math.abs(runtimeCfg.timeScale - spd) < 0.05f
                    val chip = TextView(activity).apply {
                        text = "${if (spd == spd.toInt().toFloat()) spd.toInt() else spd}x"
                        textSize = 11.5f
                        typeface = sansBold
                        gravity = Gravity.CENTER
                        setTextColor(Color.parseColor(if (active) "#081018" else "#CBD5E1"))
                        setPadding(dp(8), dp(7), dp(8), dp(7))
                        background = box(if (active) "#38BDF8" else "#1D2836", if (active) "#38BDF8" else "#2F3E4F", 9f)
                        setOnClickListener {
                            runtimeCfg = runtimeCfg.copy(timeScale = spd)
                            saveRuntimeConfig(activity, gameDir, runtimeCfg)
                            renderBody()
                        }
                    }
                    speedsRow.addView(chip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(5) })
                }
                speedCard.addView(speedsRow)
                bodyHost.addView(speedCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

                // Toggle switches
                fun addToggle(title: String, sub: String, checked: Boolean, onFlip: (Boolean) -> Unit) {
                    val card = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), dp(11), dp(12), dp(11))
                        background = box("#151F2B", "#263342", 12f)
                        setOnClickListener { onFlip(!checked) }
                    }
                    val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                    col.addView(TextView(activity).apply {
                        text = title
                        setTextColor(Color.parseColor("#F1F5FA"))
                        textSize = 13f
                        typeface = sansBold
                    })
                    col.addView(TextView(activity).apply {
                        text = sub
                        setTextColor(Color.parseColor("#8C99A8"))
                        textSize = 11f
                        typeface = sansReg
                    })
                    card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    card.addView(TextView(activity).apply {
                        text = if (checked) "ON" else "OFF"
                        textSize = 11.5f
                        typeface = sansBold
                        setTextColor(Color.parseColor(if (checked) "#081018" else "#9BA7B6"))
                        setPadding(dp(12), dp(5), dp(12), dp(5))
                        background = box(if (checked) "#22C55E" else "#1E2936", null, 8f)
                    })
                    bodyHost.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
                }

                addToggle("Unlock 120 FPS / Disable VSync", "Writes user://override.cfg max_fps=120", runtimeCfg.unlockFps) {
                    runtimeCfg = runtimeCfg.copy(unlockFps = it)
                    saveRuntimeConfig(activity, gameDir, runtimeCfg)
                    renderBody()
                }
                addToggle("Show Hitboxes & Collisions", "Passes --debug-collisions to Godot", runtimeCfg.debugCollisions) {
                    runtimeCfg = runtimeCfg.copy(debugCollisions = it)
                    saveRuntimeConfig(activity, gameDir, runtimeCfg)
                    renderBody()
                }
                addToggle("Show AI Navigation Paths", "Passes --debug-navigation to Godot", runtimeCfg.debugNavigation) {
                    runtimeCfg = runtimeCfg.copy(debugNavigation = it)
                    saveRuntimeConfig(activity, gameDir, runtimeCfg)
                    renderBody()
                }

                val applyBtn = TextView(activity).apply {
                    text = "Apply & Quick Restart Godot"
                    textSize = 13f
                    typeface = sansBold
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#081018"))
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background = box("#38BDF8", null, 12f)
                    setOnClickListener {
                        saveRuntimeConfig(activity, gameDir, runtimeCfg)
                        closeDrawer()
                        onRelaunchWithCheats(runtimeCfg)
                    }
                }
                bodyHost.addView(applyBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
            } else {
                // Save & Variable Cheats Sub-Tab
                val topTools = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                topTools.addView(buildSmallBtn("Rescan Saves", "#1C2A3A", "#7DD3FC") {
                    saveFiles = discoverSaveFiles(
                        listOfNotNull(activity.filesDir, activity.getExternalFilesDir(null), File(gameDir).takeIf { it.isDirectory })
                    )
                    selectedSave = saveFiles.firstOrNull { it.file.absolutePath == selectedSave?.file?.absolutePath } ?: saveFiles.firstOrNull()
                    currentVars = selectedSave?.let { readVariables(it) }.orEmpty()
                    showStatus("Found ${saveFiles.size} save file(s), ${currentVars.size} variables.")
                    renderBody()
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })

                selectedSave?.let { sel ->
                    if (hasBackup(sel)) {
                        topTools.addView(buildSmallBtn("Restore Backup", "#2A1F18", "#FBBF24") {
                            if (restoreBackup(sel)) {
                                currentVars = readVariables(sel)
                                showStatus("Restored original backup of ${sel.displayLabel}")
                                renderBody()
                            }
                        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
                    }
                }
                topTools.addView(buildSmallBtn("Quick Restart", "#1C2A3A", "#A7F3D0") {
                    closeDrawer()
                    onRelaunchWithCheats(runtimeCfg)
                })
                bodyHost.addView(topTools, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

                if (saveFiles.isEmpty()) {
                    val emptyCard = TextView(activity).apply {
                        text = "No Godot save files found yet.\n\n1. Play until the game creates a save (or save manually in-game).\n2. Tap 'Rescan Saves' above to detect JSON / CFG / TRES save variables in user:// and edit gold, stats, affection & unlocks!"
                        setTextColor(Color.parseColor("#9BA7B6"))
                        textSize = 12f
                        typeface = sansReg
                        setPadding(dp(12), dp(12), dp(12), dp(12))
                        background = box("#151F2B", "#263342", 12f)
                    }
                    bodyHost.addView(emptyCard)
                    return@render
                }

                // Save File Picker Chips
                val fileScroll = HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false }
                val fileRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                for (sf in saveFiles) {
                    val sel = sf.file.absolutePath == selectedSave?.file?.absolutePath
                    val chip = TextView(activity).apply {
                        text = "${sf.displayLabel} (${sf.format.name})"
                        textSize = 11f
                        typeface = if (sel) sansBold else sansReg
                        setTextColor(Color.parseColor(if (sel) "#081018" else "#CBD5E1"))
                        setPadding(dp(10), dp(6), dp(10), dp(6))
                        background = box(if (sel) "#38BDF8" else "#1A2533", if (sel) "#38BDF8" else "#2D3D50", 9f)
                        setOnClickListener {
                            selectedSave = sf
                            currentVars = readVariables(sf)
                            renderBody()
                        }
                    }
                    fileRow.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
                }
                fileScroll.addView(fileRow)
                bodyHost.addView(fileScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

                val activeSave = selectedSave ?: return@render

                // 1-Tap Smart Cheat Boosters
                val quickRow = HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false }
                val quickInner = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                listOf(
                    Triple("+99K Currency", "currency", "#22C55E"),
                    Triple("Max Stats/Love", "stats", "#38BDF8"),
                    Triple("Unlock Flags", "unlock", "#F59E0B")
                ).forEach { (label, mode, fg) ->
                    quickInner.addView(buildSmallBtn(label, "#162230", fg) {
                        val n = applySmartBatchCheat(activeSave, mode)
                        currentVars = readVariables(activeSave)
                        showStatus(
                            if (n > 0) "Boosted $n variable(s) in ${activeSave.displayLabel}! Reload your save in-game."
                            else "No matching $mode keys found — search & edit any key below.",
                            isError = n == 0
                        )
                        renderBody()
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
                }
                quickRow.addView(quickInner)
                bodyHost.addView(quickRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

                // Search + Type Filter
                val searchEt = EditText(activity).apply {
                    hint = "Search variable name or value..."
                    setHintTextColor(Color.parseColor("#6B7A8C"))
                    setTextColor(Color.WHITE)
                    textSize = 12.5f
                    typeface = sansReg
                    setText(searchQuery)
                    setSelection(searchQuery.length)
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    background = box("#101720", "#2A394A", 10f)
                    isSingleLine = true
                }
                bodyHost.addView(searchEt, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(7) })

                val typeRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                listOf("all" to "All", "num" to "Numbers", "bool" to "Booleans", "str" to "Text").forEach { (id, lbl) ->
                    val active = typeFilter == id
                    val chip = TextView(activity).apply {
                        text = lbl
                        textSize = 11f
                        typeface = if (active) sansBold else sansReg
                        gravity = Gravity.CENTER
                        setTextColor(Color.parseColor(if (active) "#081018" else "#9BA7B6"))
                        setPadding(dp(8), dp(5), dp(8), dp(5))
                        background = box(if (active) "#7DD3FC" else "#17222E", null, 8f)
                        setOnClickListener {
                            typeFilter = id
                            renderBody()
                        }
                    }
                    typeRow.addView(chip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
                }
                bodyHost.addView(typeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

                val listContainer = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                bodyHost.addView(listContainer)

                fun populateVars() {
                    listContainer.removeAllViews()
                    val q = searchQuery.trim().lowercase()
                    val filtered = currentVars.filter { v ->
                        val typeOk = when (typeFilter) {
                            "num" -> v.type == "int" || v.type == "float"
                            "bool" -> v.type == "bool"
                            "str" -> v.type == "str"
                            else -> true
                        }
                        val qOk = q.isEmpty() || v.path.lowercase().contains(q) || v.valueStr.lowercase().contains(q)
                        typeOk && qOk
                    }.take(160)

                    if (filtered.isEmpty()) {
                        listContainer.addView(TextView(activity).apply {
                            text = "No matching variables in ${activeSave.displayLabel}."
                            setTextColor(Color.parseColor("#8C99A8"))
                            textSize = 12f
                            typeface = sansReg
                            setPadding(dp(6), dp(8), dp(6), dp(8))
                        })
                        return
                    }

                    for (item in filtered) {
                        val card = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(11), dp(9), dp(11), dp(9))
                            background = box("#151F2B", "#263342", 11f)
                        }
                        card.addView(TextView(activity).apply {
                            text = item.path
                            setTextColor(Color.parseColor("#E2E8F0"))
                            textSize = 12f
                            typeface = sansBold
                        })
                        card.addView(TextView(activity).apply {
                            text = "${item.type.uppercase()}  =  ${item.valueStr}"
                            setTextColor(Color.parseColor("#38BDF8"))
                            textSize = 11.5f
                            typeface = monoFont
                            setPadding(0, dp(2), 0, dp(7))
                        })
                        val actRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                        when (item.type) {
                            "int", "float" -> {
                                val cur = item.valueStr.toDoubleOrNull() ?: 0.0
                                listOf("+1K" to (cur + 1000.0), "+10K" to (cur + 10000.0), "999K" to 999999.0).forEach { (lbl, nv) ->
                                    actRow.addView(buildSmallBtn(lbl, "#1B2A3A", "#7DD3FC") {
                                        val s = if (item.type == "int") nv.toLong().toString() else nv.toString()
                                        if (updateVariable(activeSave, item, s)) {
                                            currentVars = readVariables(activeSave)
                                            showStatus("${item.keyName} -> $s")
                                            populateVars()
                                        }
                                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(5) })
                                }
                                actRow.addView(buildSmallBtn("Edit", "#243447", "#F8FAFC") { promptEditVar(activeSave, item) })
                            }
                            "bool" -> {
                                val nextBool = if (item.valueStr == "true") "false" else "true"
                                actRow.addView(buildSmallBtn("Toggle -> ${nextBool.uppercase()}", "#1B2A3A", if (nextBool == "true") "#4ADE80" else "#F87171") {
                                    if (updateVariable(activeSave, item, nextBool)) {
                                        currentVars = readVariables(activeSave)
                                        showStatus("${item.keyName} -> $nextBool")
                                        populateVars()
                                    }
                                })
                            }
                            else -> {
                                actRow.addView(buildSmallBtn("Edit Text", "#243447", "#F8FAFC") { promptEditVar(activeSave, item) })
                            }
                        }
                        card.addView(actRow)
                        listContainer.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(7) })
                    }
                }

                populateVars()
                searchEt.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        searchQuery = s?.toString().orEmpty()
                        populateVars()
                    }
                    override fun afterTextChanged(s: Editable?) {}
                })
            }
        }

        savesTabBtn.setOnClickListener { activeSubTab = "saves"; renderBody() }
        runtimeTabBtn.setOnClickListener { activeSubTab = "runtime"; renderBody() }
        renderBody()
    }
}
