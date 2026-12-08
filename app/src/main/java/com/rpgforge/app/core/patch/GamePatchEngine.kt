package com.rpgforge.app.core.patch

import android.content.Context
import com.rpgforge.app.core.storage.RpgForgeStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Translation-patch pipeline for RPG Maker MV/MZ (JSON data).
 *
 * Layout, one folder per game inside the shared RPGForge root:
 * ```
 * RPGForge/Patches/<Game Name>/
 *   strings.json      ← extracted strings: "<file>::<json-pointer>" -> original text
 *   strings.fa.json   ← translator output: the same ids, values replaced with Persian
 *   patch/            ← patched copies of the game's data files (originals untouched)
 *   manifest.json     ← which files are patched, how many strings were applied
 * ```
 *
 * Workflow the user asked for: RPGForge extracts the game data → the translator
 * (a person, or a CAT tool) fills `strings.fa.json` → RPGForge writes the patched
 * data files into `patch/` and the game launches from there.
 */
object GamePatchEngine {

    data class PatchSummary(
        val gameTitle: String,
        val engine: String,
        val extractedStrings: Int,
        val translatedStrings: Int,
        val patchedFiles: Int,
        val dir: File,
        val notes: List<String> = emptyList()
    )

    private val TRANSLATABLE_FIELDS = setOf(
        "name", "description", "note", "profile", "nickname", "text",
        "message1", "message2", "message3", "message4"
    )

    fun patchesDir(context: Context, gameTitle: String, rootPath: String): File =
        RpgForgeStorage.gamePatchesDir(context, gameTitle, rootPath)

    fun dataDirFor(root: File): File? = when {
        File(root, "data").isDirectory -> File(root, "data")
        File(root, "www/data").isDirectory -> File(root, "www/data")
        else -> null
    }

    suspend fun extract(
        context: Context,
        gameTitle: String,
        rootPath: String,
        engine: String
    ): Result<PatchSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val root = File(rootPath)
            val dir = patchesDir(context, gameTitle, rootPath).apply { mkdirs() }
            val patchDir = File(dir, "patch").apply { mkdirs() }
            val dataDir = dataDirFor(root)
                ?: return@runCatching PatchSummary(
                    gameTitle, engine, 0, 0, 0, dir,
                    listOf("No data folder found. Extraction supports RPG Maker MV/MZ JSON data.")
                )

            val files = dataDir.listFiles { f -> f.isFile && f.name.lowercase().endsWith(".json") }
                ?.sortedBy { it.name } ?: emptyList()
            if (files.isEmpty()) {
                return@runCatching PatchSummary(
                    gameTitle, engine, 0, 0, 0, dir,
                    listOf("data/ contains no .json files.")
                )
            }

            val strings = JSONObject()
            var count = 0
            for (f in files) {
                val text = runCatching { f.readText() }.getOrNull() ?: continue
                val parsed = runCatching { JSONArray(text) }.getOrNull() ?: continue
                // Keep a pristine copy so applying a patch never edits the game itself.
                File(patchDir, f.name).writeText(text)
                count += collect(parsed, f.name, "", strings)
            }

            File(dir, "strings.json").writeText(strings.toString(2))
            val manifest = JSONObject().apply {
                put("game", gameTitle)
                put("engine", engine)
                put("root", rootPath)
                put("strings", count)
                put("applied", 0)
                put("patchedFiles", 0)
                put("files", JSONArray(files.map { it.name }))
                put("extractedAt", System.currentTimeMillis())
            }
            File(dir, "manifest.json").writeText(manifest.toString(2))

            PatchSummary(
                gameTitle = gameTitle,
                engine = engine,
                extractedStrings = count,
                translatedStrings = 0,
                patchedFiles = 0,
                dir = dir,
                notes = listOf(
                    "$count strings extracted",
                    "Translate RPGForge/Patches/${dir.name}/strings.json and save it as strings.fa.json",
                    "Then tap “Apply patch” in RPGForge"
                )
            )
        }
    }

    /**
     * Walks the data array and records every human-readable CJK/Japanese string.
     * RPG Maker stores dialogue as `{code: 401, parameters: ["text"]}` entries inside
     * event command lists, plus name/description fields on items, actors and skills.
     */
    private fun collect(value: Any?, file: String, pointer: String, out: JSONObject): Int {
        var found = 0
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val child = value.opt(k)
                    val childPointer = "$pointer/$k"
                    if (child is String && k in TRANSLATABLE_FIELDS && isTranslatable(child)) {
                        out.put("$file::$childPointer", child)
                        found++
                    } else if (child is JSONObject || child is JSONArray) {
                        found += collect(child, file, childPointer, out)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    val child = value.opt(i)
                    val childPointer = "$pointer/$i"
                    when {
                        child is JSONObject || child is JSONArray ->
                            found += collect(child, file, childPointer, out)
                        // 401/405 command lines: parameters[0] is the visible text.
                        child is String && pointer.endsWith("/parameters/0") && isTranslatable(child) -> {
                            out.put("$file::$childPointer", child)
                            found++
                        }
                    }
                }
            }
        }
        return found
    }

    private fun isTranslatable(text: String): Boolean {
        if (text.isBlank() || text.length < 2) return false
        // Keep CJK / Japanese / Korean text; skip pure ASCII ids, code and numbers.
        return text.any { ch ->
            (ch.code in 0x3040..0x30FF) || // kana
                (ch.code in 0x3400..0x4DBF) || // CJK ext A
                (ch.code in 0x4E00..0x9FFF) || // CJK unified
                (ch.code in 0xAC00..0xD7AF) || // Hangul
                (ch.code in 0xFF00..0xFFEF)    // full-width punctuation
        }
    }

    suspend fun apply(context: Context, gameTitle: String, rootPath: String): Result<PatchSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = patchesDir(context, gameTitle, rootPath)
                val patchDir = File(dir, "patch")
                val translatedFile = File(dir, "strings.fa.json")
                if (!translatedFile.exists()) {
                    error("strings.fa.json not found in ${dir.absolutePath} — import the translated file first.")
                }
                if (!patchDir.isDirectory) {
                    error("Run “Extract game data” first (patch/ folder is missing).")
                }
                val translated = JSONObject(translatedFile.readText())
                val original = runCatching {
                    if (File(dir, "strings.json").exists()) JSONObject(File(dir, "strings.json").readText()) else JSONObject()
                }.getOrDefault(JSONObject())

                // Group ids per file so each data file is parsed/written once.
                val byFile = mutableMapOf<String, MutableList<Pair<String, String>>>()
                translated.keys().forEach { id ->
                    val sep = id.indexOf("::")
                    if (sep <= 0) return@forEach
                    val file = id.substring(0, sep)
                    val pointer = id.substring(sep + 2)
                    val value = translated.optString(id, "")
                    if (value.isBlank()) return@forEach
                    // Ignore untouched entries (identical to the original text).
                    if (original.optString(id, value) == value) return@forEach
                    byFile.getOrPut(file) { mutableListOf() }.add(pointer to value)
                }

                var applied = 0
                var patchedFiles = 0
                byFile.forEach { (file, entries) ->
                    val target = File(patchDir, file)
                    if (!target.exists()) return@forEach
                    val arr = runCatching { JSONArray(target.readText()) }.getOrNull() ?: return@forEach
                    var touched = 0
                    entries.forEach { (pointer, value) ->
                        if (setAtPointer(arr, pointer, value)) touched++
                    }
                    if (touched > 0) {
                        target.writeText(arr.toString())
                        patchedFiles++
                        applied += touched
                    }
                }

                val manifest = runCatching {
                    JSONObject(File(dir, "manifest.json").readText())
                }.getOrDefault(JSONObject())
                manifest.put("applied", applied)
                manifest.put("patchedFiles", patchedFiles)
                manifest.put("appliedAt", System.currentTimeMillis())
                File(dir, "manifest.json").writeText(manifest.toString(2))

                PatchSummary(
                    gameTitle = gameTitle,
                    engine = manifest.optString("engine"),
                    extractedStrings = manifest.optInt("strings", original.length()),
                    translatedStrings = applied,
                    patchedFiles = patchedFiles,
                    dir = dir,
                    notes = if (applied == 0) {
                        listOf("Nothing applied — every value in strings.fa.json equals the original text.")
                    } else {
                        listOf("$applied translated strings applied in $patchedFiles file(s)")
                    }
                )
            }
        }

    /** Sets `pointer` (in the `/a/b/0/c` form produced by [collect]) inside [root]. */
    private fun setAtPointer(root: JSONArray, pointer: String, value: String): Boolean {
        val parts = pointer.trim('/').split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return false
        return runCatching {
            var current: Any = root
            for (i in 0 until parts.size - 1) {
                val key = parts[i]
                current = when (val c = current) {
                    is JSONArray -> c.get(key.toIntOrNull() ?: return false)
                    is JSONObject -> c.get(key)
                    else -> return false
                }
            }
            val last = parts.last()
            when (val c = current) {
                is JSONArray -> {
                    val idx = last.toIntOrNull() ?: return false
                    if (idx < 0 || idx >= c.length()) return false
                    c.put(idx, value)
                    true
                }
                is JSONObject -> {
                    c.put(last, value)
                    true
                }
                else -> false
            }
        }.getOrDefault(false)
    }

    /** Folder the engine must load data from: patched copy when a patch is applied. */
    fun activeDataDir(context: Context, gameTitle: String, rootPath: String): File? {
        val dir = patchesDir(context, gameTitle, rootPath)
        val manifest = File(dir, "manifest.json")
        val patchDir = File(dir, "patch")
        if (!patchDir.isDirectory || !manifest.exists()) return null
        val applied = runCatching { JSONObject(manifest.readText()).optInt("applied", 0) }.getOrDefault(0)
        return if (applied > 0) patchDir else null
    }

    /** Removes the applied patch, restoring the untouched originals. */
    suspend fun clearPatch(context: Context, gameTitle: String, rootPath: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = patchesDir(context, gameTitle, rootPath)
                File(dir, "patch").deleteRecursively()
                val manifest = File(dir, "manifest.json")
                if (manifest.exists()) {
                    val obj = JSONObject(manifest.readText())
                    obj.put("applied", 0)
                    obj.put("patchedFiles", 0)
                    manifest.writeText(obj.toString(2))
                }
            }
        }
}
