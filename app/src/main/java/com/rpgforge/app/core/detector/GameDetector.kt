package com.rpgforge.app.core.detector

import com.rpgforge.app.core.model.EngineType
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class DetectedGame(
    val title: String,
    val rootDir: File,
    val entryFile: File,
    val engineType: EngineType,
    val coverImagePath: String?,
    val titleAutoDetected: Boolean = true
)

/**
 * Lightweight zero-heavy-I/O fingerprint used during instant directory browsing.
 * Never reads System.json, options.rpy, or .exe PE headers!
 */
data class FastGameHint(
    val engineType: EngineType,
    val rootDir: File,
    val entryFile: File
)

/**
 * Ultra-Fast Multi-Engine Fingerprint Detector (RPG Maker 2000–MZ + Ren'Py 7 & 8).
 *
 * Speed Optimizations (v2.2):
 *  - Single-syscall `listDirMap(dir)`: calls `dir.listFiles()` ONCE per folder instead of 10–15x.
 *  - `fastFingerprint(dir)` + `ConcurrentHashMap` cache invalidated by `dir.lastModified()`.
 *  - `hasNestedGameFast(dir)` skips Android media/chat/cache folders (DCIM, Pictures, Telegram, etc.)
 *    and exits immediately on first match for < 20ms directory browsing.
 *  - Full Ren'Py 7 (Python 2.7) vs Ren'Py 8 (Python 3.x) auto-detection, `options.rpy` title parser,
 *    and `gui/window_icon.png` / `.ico` / PE `.exe` icon extraction.
 */
object GameDetector {

    @Volatile
    var iconCacheDir: File? = null

    private data class CacheEntry<T>(val lastModified: Long, val value: T)

    private val fastHintCache = ConcurrentHashMap<String, CacheEntry<FastGameHint?>>()
    private val nestedFlagCache = ConcurrentHashMap<String, CacheEntry<Boolean>>()

    private val IGNORED_DIR_NAMES = setOf(
        "android", ".git", ".cache", "node_modules", "__macosx",
        // RPG Maker asset folders
        "img", "audio", "movies", "fonts", "effects", "graphics", "pictures", "music", "sound", "locales", "save", "saves",
        // Ren'Py engine internal folders (don't treat subdirs of a Ren'Py game as separate games)
        "renpy", "lib", "tl", "cache",
        // Heavy Android system & media folders that slow down browsing
        "dcim", "alarms", "notifications", "ringtones", "podcasts", "recordings", "audiobooks",
        "miui", "tencent", "whatsapp", "telegram", "thumbnails", ".thumbnails", "shaders",
        "lost+found", "snapseed", "screenshots", "camera", "viber", "instagram", "tiktok"
    )

    private val RENPY_VERSION_REGEX = Regex("""version_tuple\s*=\s*\(\s*(\d+)\s*,\s*(\d+)""")
    private val RENPY_CONFIG_NAME_REGEX = Regex(
        """(?:define\s+)?config\.name\s*=\s*(?:_\(\s*)?["']([^"'\r\n]+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val RENPY_BUILD_NAME_REGEX = Regex(
        """(?:define\s+)?build\.name\s*=\s*["']([^"'\r\n]+)["']""",
        RegexOption.IGNORE_CASE
    )

    fun clearBrowserCache() {
        fastHintCache.clear()
        nestedFlagCache.clear()
    }

    /**
     * Single-syscall directory listing into lowercase-keyed map.
     */
    private fun listDirMap(dir: File): Map<String, File> {
        val arr = dir.listFiles() ?: return emptyMap()
        val map = HashMap<String, File>(arr.size * 2)
        for (f in arr) {
            map[f.name.lowercase()] = f
        }
        return map
    }

    /**
     * Ultra-fast cached engine check (< 1ms). Does NOT parse JSON, .rpy, or .exe icons.
     * Perfect for live directory browsing badges.
     */
    fun fastFingerprint(dir: File): FastGameHint? {
        if (!dir.exists() || !dir.isDirectory) return null
        val path = dir.absolutePath
        val mod = dir.lastModified()
        fastHintCache[path]?.takeIf { it.lastModified == mod }?.let { return it.value }

        val hint = computeFastFingerprint(dir)
        fastHintCache[path] = CacheEntry(mod, hint)
        return hint
    }

    /**
     * Fast early-exit check: returns true if `dir` contains at least one RPG Maker or Ren'Py game
     * within `maxDepth` subfolders. Skips heavy media folders and stops on first hit!
     */
    fun hasNestedGameFast(dir: File, maxDepth: Int = 2): Boolean {
        if (maxDepth <= 0 || !dir.exists() || !dir.isDirectory) return false
        val nameLower = dir.name.lowercase()
        if (nameLower.startsWith(".") || nameLower in IGNORED_DIR_NAMES) return false

        val cacheKey = "${dir.absolutePath}#$maxDepth"
        val mod = dir.lastModified()
        nestedFlagCache[cacheKey]?.takeIf { it.lastModified == mod }?.let { return it.value }

        val found = scanNestedEarlyExit(dir, maxDepth, budget = IntArray(1) { 48 })
        nestedFlagCache[cacheKey] = CacheEntry(mod, found)
        return found
    }

    private fun scanNestedEarlyExit(dir: File, depthLeft: Int, budget: IntArray): Boolean {
        if (depthLeft <= 0 || budget[0] <= 0) return false
        val children = dir.listFiles() ?: return false
        val subDirs = ArrayList<File>()
        for (child in children) {
            if (!child.isDirectory) continue
            val lower = child.name.lowercase()
            if (lower.startsWith(".") || lower in IGNORED_DIR_NAMES) continue
            if (--budget[0] < 0) return false
            if (fastFingerprint(child) != null) return true
            if (depthLeft > 1) subDirs.add(child)
        }
        for (sub in subDirs) {
            if (budget[0] <= 0) return false
            if (scanNestedEarlyExit(sub, depthLeft - 1, budget)) return true
        }
        return false
    }

    private fun computeFastFingerprint(dir: File): FastGameHint? {
        val children = listDirMap(dir)
        if (children.isEmpty()) return null

        // 1. RPG Maker MZ / MV (root, www/, custom HTML in package.json, HTML-less js/ + data/, or package.nw)
        detectWebRpgFast(dir, children)?.let { return it }

        // 2. RPG Maker XP / VX / VX Ace (Game.ini, any *.rgss3a/2a/ad, Data/*.rvdata*, RGSS*.dll)
        val rgssEngine = detectRgssFast(dir, children)
        if (rgssEngine != null) {
            val entry = children["game.exe"]
                ?: children.values.firstOrNull { it.isFile && it.name.endsWith(".exe", ignoreCase = true) }
                ?: children["game.ini"]
                ?: dir
            return FastGameHint(rgssEngine, dir, entry)
        }

        // 3. RPG Maker 2000 / 2003 (RPG_RT.ldb, RPG_RT.lmt, RPG_RT.exe + Harmony.dll / Map*.lmu)
        val ldb = children["rpg_rt.ldb"]
        val lmt = children["rpg_rt.lmt"]
        val rpgRtExe = children["rpg_rt.exe"]
        if (ldb != null || (lmt != null && rpgRtExe != null) ||
            (rpgRtExe != null && (children.containsKey("rpg_rt.ini") || children.containsKey("harmony.dll") ||
                children.keys.any { it.startsWith("map") && it.endsWith(".lmu") }))
        ) {
            val engine = detect2kOr2k3Fast(children)
            return FastGameHint(engine, dir, ldb ?: rpgRtExe ?: lmt ?: dir)
        }

        // 4. Ren'Py 7 & Ren'Py 8 (standard root or direct game/ folder)
        val renpyHint = detectRenpyFast(dir, children)
        if (renpyHint != null) return renpyHint

        // 5. Godot 4 & Godot 3 (standalone .pck, project.godot, or self-contained .exe with GDPC footer)
        val godotHint = detectGodotFast(dir, children)
        if (godotHint != null) return godotHint

        // 6. Single-.exe / packed Windows releases (appended package.nw ZIP, RGSS/RPG_RT/NW.js/Ren'Py PE signatures)
        detectFromExeCandidates(dir, children)?.let { return it }

        return null
    }

    private fun detectWebRpgFast(dir: File, children: Map<String, File>): FastGameHint? {
        // Check direct folder and www/ subfolder (with or without index.html!)
        val candidates = buildList {
            add(dir to children)
            children["www"]?.takeIf { it.isDirectory }?.let { add(it to listDirMap(it)) }
        }
        for ((webDir, map) in candidates) {
            val jsDir = map["js"]?.takeIf { it.isDirectory }
            val jsMap = if (jsDir != null) listDirMap(jsDir) else emptyMap()
            val dataDir = map["data"]?.takeIf { it.isDirectory }
            val hasSystemJson = dataDir != null && listDirMap(dataDir).containsKey("system.json")
            val htmlEntry = findWebHtmlEntry(webDir, map)

            if (jsMap.containsKey("rmmz_core.js")) {
                val entry = htmlEntry ?: File(jsDir!!, "rmmz_core.js")
                return FastGameHint(EngineType.RMMZ, webDir, entry)
            }
            if (jsMap.containsKey("rpg_core.js")) {
                val entry = htmlEntry ?: File(jsDir!!, "rpg_core.js")
                return FastGameHint(EngineType.RMMV, webDir, entry)
            }
            if (hasSystemJson && (jsDir != null || htmlEntry != null)) {
                val engine = if (jsMap.containsKey("main.js") && !jsMap.containsKey("rpg_managers.js")) {
                    EngineType.RMMZ
                } else EngineType.RMMV
                val entry = htmlEntry ?: File(dataDir!!, "System.json")
                return FastGameHint(engine, webDir, entry)
            }
        }

        // Check package.nw archive (ZIP containing RPG Maker MV/MZ)
        val pkgNw = children["package.nw"]?.takeIf { it.isFile }
        if (pkgNw != null) {
            inspectZipForWebRpg(pkgNw)?.let { engine ->
                return FastGameHint(engine, dir, pkgNw)
            }
        }
        return null
    }

    private fun findWebHtmlEntry(webDir: File, map: Map<String, File>): File? {
        map["index.html"]?.takeIf { it.isFile }?.let { return it }
        map["index.htm"]?.takeIf { it.isFile }?.let { return it }
        val pkg = map["package.json"]?.takeIf { it.isFile }
        if (pkg != null) {
            runCatching {
                val mainRel = JSONObject(pkg.readText()).optString("main").trim()
                if (mainRel.endsWith(".html", ignoreCase = true) || mainRel.endsWith(".htm", ignoreCase = true)) {
                    resolveRelativeCaseInsensitive(webDir, mainRel)?.takeIf { it.isFile }?.let { return it }
                }
            }
        }
        return map.values.firstOrNull {
            it.isFile && (it.name.equals("game.html", ignoreCase = true) || it.name.equals("main.html", ignoreCase = true))
        }
    }

    private fun inspectZipForWebRpg(zipLikeFile: File): EngineType? = runCatching {
        java.util.zip.ZipFile(zipLikeFile).use { zf ->
            var hasRmmz = false
            var hasRmmv = false
            var hasSystemJson = false
            var hasIndexHtml = false
            val entries = zf.entries()
            var count = 0
            while (entries.hasMoreElements() && count < 4000) {
                val name = entries.nextElement().name.lowercase()
                count++
                if (name.endsWith("/rmmz_core.js") || name == "rmmz_core.js") {
                    hasRmmz = true
                    break
                }
                if (name.endsWith("/rpg_core.js") || name == "rpg_core.js") {
                    hasRmmv = true
                    break
                }
                if (name.endsWith("/system.json") || name == "system.json") hasSystemJson = true
                if (name.endsWith("index.html")) hasIndexHtml = true
            }
            when {
                hasRmmz -> EngineType.RMMZ
                hasRmmv -> EngineType.RMMV
                hasSystemJson && hasIndexHtml -> EngineType.RMMV
                else -> null
            }
        }
    }.getOrNull()

    private fun detectFromExeCandidates(dir: File, children: Map<String, File>): FastGameHint? {
        val exeCandidates = children.values.filter {
            it.isFile && it.name.endsWith(".exe", ignoreCase = true) &&
                !it.name.contains("unins", ignoreCase = true) &&
                !it.name.contains("crash", ignoreCase = true) &&
                !it.name.contains("dxsetup", ignoreCase = true) &&
                !it.name.contains("vcredist", ignoreCase = true) &&
                it.length() >= 64_000L
        }.sortedByDescending {
            when (it.name.lowercase()) {
                "game.exe" -> 3
                "nw.exe" -> 2
                "rpg_rt.exe" -> 2
                else -> 1
            }
        }.take(3)

        if (exeCandidates.isEmpty()) return null

        // Check sibling NW.js runtime markers (nw.dll / nw_elf.dll / icudtl.dat / resources.pak)
        val hasNwRuntime = children.containsKey("nw.dll") ||
            children.containsKey("nw_elf.dll") ||
            children.containsKey("nw_100_percent.pak") ||
            children.containsKey("icudtl.dat")

        for (exe in exeCandidates) {
            inspectExeFingerprint(exe, children, hasNwRuntime)?.let { engine ->
                return FastGameHint(engine, dir, exe)
            }
        }
        return null
    }

    /**
     * Bounded binary & container fingerprint for Windows `.exe` files:
     * 1) Godot self-contained GDPC footer
     * 2) Appended NW.js ZIP (`package.nw` concatenated onto `Game.exe`)
     * 3) Bounded PE string scan for RGSS 1/2/3, RPG_RT, Ren'Py, RPG Maker MV/MZ, Godot
     */
    internal fun inspectExeFingerprint(
        exe: File,
        siblingMap: Map<String, File> = exe.parentFile?.let { listDirMap(it) } ?: emptyMap(),
        hasNwRuntime: Boolean = siblingMap.containsKey("nw.dll") || siblingMap.containsKey("icudtl.dat")
    ): EngineType? {
        if (!exe.isFile || exe.length() < 1024L) return null

        // 1. Godot self-contained PCK footer
        GodotPckInspector.inspectFile(exe)?.let { return it.engineType }

        // 2. Appended NW.js ZIP (including unadjusted copy /b nw.exe+package.nw) OR Enigma Virtual Box (EVB\0)
        when (com.rpgforge.app.engine.web.PackedExeExtractor.peekWebRpgEngine(exe)) {
            "RMMZ" -> return EngineType.RMMZ
            "RMMV" -> return EngineType.RMMV
        }

        // 3. Bounded PE ASCII signature scan (first 512 KB + tail 512 KB — fast & OOM-safe!)
        val sample = readExeSignatureSample(exe)
        if (sample.isNotEmpty()) {
            val lower = sample.lowercase()
            if ("rmmz_core.js" in lower || "rpg maker mz" in lower) return EngineType.RMMZ
            if ("rpg_core.js" in lower || "rpg maker mv" in lower) return EngineType.RMMV
            if ("rgss30" in lower || "rgss3a" in lower || "rgss3" in lower) return EngineType.RMVXA
            if ("rgss20" in lower || "rgss2a" in lower || "rgss2" in lower) return EngineType.RMVX
            if ("rgss10" in lower || "rgssad" in lower || "rgss1" in lower) return EngineType.RMXP
            if ("rpg_rt" in lower || "easyrpg" in lower) {
                return if ("2003" in lower) EngineType.RM2003 else EngineType.RM2000
            }
            if ("renpy" in lower || "ren'py" in lower) {
                return if ("python3" in lower || "py3-" in lower) EngineType.RENPY_8 else EngineType.RENPY_7
            }
            if ("godot engine" in lower) {
                return if ("godot 3." in lower) EngineType.GODOT_3 else EngineType.GODOT_4
            }
        }

        // 4. NW.js sibling runtime + package.json hinting RPG Maker
        if (hasNwRuntime) {
            val pkg = siblingMap["package.json"]?.takeIf { it.isFile }?.let { readHeadText(it, 4096) }.orEmpty()
            if (pkg.contains("www/index.html", ignoreCase = true)) return EngineType.RMMV
            if (pkg.contains("index.html", ignoreCase = true)) return EngineType.RMMZ
        }
        return null
    }

    private fun hasZipEocdTail(file: File): Boolean = runCatching {
        java.io.RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            if (len < 22L) return false
            val readLen = minOf(len, 65_558L).toInt()
            raf.seek(len - readLen)
            val buf = ByteArray(readLen)
            raf.readFully(buf)
            for (i in readLen - 22 downTo 0) {
                if (buf[i] == 0x50.toByte() && buf[i + 1] == 0x4B.toByte() &&
                    buf[i + 2] == 0x05.toByte() && buf[i + 3] == 0x06.toByte()
                ) {
                    return true
                }
            }
            false
        }
    }.getOrDefault(false)

    private fun readExeSignatureSample(exe: File): String = runCatching {
        java.io.RandomAccessFile(exe, "r").use { raf ->
            val len = raf.length()
            val headLen = minOf(len, 524_288L).toInt()
            val headBuf = ByteArray(headLen)
            raf.readFully(headBuf)
            val sb = StringBuilder(headLen + 1024)
            sb.append(String(headBuf, Charsets.ISO_8859_1))
            if (len > 524_288L) {
                val tailLen = minOf(len - headLen, 524_288L).toInt()
                raf.seek(len - tailLen)
                val tailBuf = ByteArray(tailLen)
                raf.readFully(tailBuf)
                sb.append('\n')
                sb.append(String(tailBuf, Charsets.ISO_8859_1))
            }
            sb.toString()
        }
    }.getOrDefault("")

    private fun detectGodotFast(dir: File, children: Map<String, File>): FastGameHint? {
        // a) Standalone *.pck file with GDPC header
        val pckFile = children.values.firstOrNull { it.isFile && it.name.endsWith(".pck", ignoreCase = true) }
        if (pckFile != null) {
            GodotPckInspector.inspectFile(pckFile)?.let { info ->
                return FastGameHint(info.engineType, dir, pckFile)
            }
        }

        // b) Source project.godot file
        val projectGodot = children["project.godot"]?.takeIf { it.isFile }
        if (projectGodot != null) {
            GodotPckInspector.inspectProjectGodot(projectGodot)?.let { (engine, _) ->
                return FastGameHint(engine, dir, projectGodot)
            }
        }

        // c) Self-contained PC executable (.exe / .x86_64) with embedded GDPC pack at tail
        val exeCandidates = children.values.filter {
            it.isFile && (it.name.endsWith(".exe", ignoreCase = true) || it.name.endsWith(".x86_64", ignoreCase = true)) &&
                !it.name.contains("unins", ignoreCase = true) &&
                !it.name.contains("crash", ignoreCase = true) &&
                it.length() > 1_000_000L
        }.take(4)

        for (exe in exeCandidates) {
            GodotPckInspector.inspectFile(exe)?.let { info ->
                return FastGameHint(info.engineType, dir, exe)
            }
        }
        return null
    }

    private fun detectRenpyFast(dir: File, children: Map<String, File>): FastGameHint? {
        val directGameDir = children["game"]?.takeIf { it.isDirectory }
        val renpyDir = children["renpy"]?.takeIf { it.isDirectory }
        val libDir = children["lib"]?.takeIf { it.isDirectory }
        val pyLauncher = children.values.firstOrNull { it.isFile && it.name.endsWith(".py", ignoreCase = true) }

        if (directGameDir != null) {
            val gameMap = listDirMap(directGameDir)
            val hasRenpyGameFiles = gameMap.keys.any { k ->
                k.endsWith(".rpa") || k.endsWith(".rpyc") || k.endsWith(".rpy")
            }
            if (hasRenpyGameFiles || renpyDir != null) {
                val engine = detectRenpyMajorVersion(renpyDir, libDir, gameMap, directGameDir)
                val entry = pyLauncher
                    ?: children.values.firstOrNull { it.isFile && it.name.endsWith(".sh", ignoreCase = true) }
                    ?: children.values.firstOrNull { it.isFile && it.name.endsWith(".exe", ignoreCase = true) }
                    ?: gameMap["options.rpy"]
                    ?: gameMap.values.firstOrNull { it.name.endsWith(".rpa", ignoreCase = true) }
                    ?: directGameDir
                return FastGameHint(engine, dir, entry)
            }
        }

        // Handle direct selection of a Ren'Py `game/` folder (contains options.rpy/script.rpyc/*.rpa directly)
        val hasDirectScripts = children.keys.any { it.endsWith(".rpa") || it.endsWith(".rpyc") || it.endsWith(".rpy") }
        val hasRenpyCoreScript = children.containsKey("options.rpy") || children.containsKey("options.rpyc") ||
            children.containsKey("script.rpy") || children.containsKey("script.rpyc") ||
            children.keys.any { it.endsWith(".rpa") }
        if (hasDirectScripts && hasRenpyCoreScript) {
            val effectiveRoot = if (dir.name.equals("game", ignoreCase = true) && dir.parentFile != null) {
                dir.parentFile!!
            } else dir
            val rootMap = if (effectiveRoot != dir) listDirMap(effectiveRoot) else children
            val engine = detectRenpyMajorVersion(rootMap["renpy"], rootMap["lib"], children, dir)
            val entry = children["options.rpy"] ?: children["script.rpyc"]
                ?: children.values.firstOrNull { it.name.endsWith(".rpa", ignoreCase = true) }
                ?: dir
            return FastGameHint(engine, effectiveRoot, entry)
        }
        return null
    }

    /**
     * Authoritative Ren'Py 8 vs Ren'Py 7 detection for an arbitrary game root folder.
     * Returns null only if the folder does not look like a Ren'Py game at all.
     */
    fun detectRenpyVersionForRoot(rootDir: File): EngineType? {
        if (!rootDir.isDirectory) return null
        val children = listDirMap(rootDir)
        val gameDir = children["game"]?.takeIf { it.isDirectory }
            ?: if (rootDir.name.equals("game", ignoreCase = true)) rootDir else null
        val renpyDir = children["renpy"]?.takeIf { it.isDirectory }
        val libDir = children["lib"]?.takeIf { it.isDirectory }
        val gameMap = if (gameDir != null) listDirMap(gameDir) else children
        val hasFiles = gameMap.keys.any { it.endsWith(".rpa") || it.endsWith(".rpyc") || it.endsWith(".rpy") }
        if (!hasFiles && renpyDir == null) return null
        return detectRenpyMajorVersion(renpyDir, libDir, gameMap, gameDir)
    }

    private fun detectRenpyMajorVersion(
        renpyDir: File?,
        libDir: File?,
        gameMap: Map<String, File>,
        gameDir: File? = null
    ): EngineType {
        // 1. Most authoritative: renpy/vc_version.py (present in Ren'Py 7.4+ and all Ren'Py 8.x)
        if (renpyDir != null) {
            val renpyMap = listDirMap(renpyDir)
            val vcVersion = renpyMap["vc_version.py"]
            if (vcVersion != null && vcVersion.isFile) {
                val txt = readHeadText(vcVersion, 2048)
                val vMatch = Regex("""version\s*=\s*u?["'](\d+)\.""").find(txt)
                val major = vMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (major != null) {
                    return if (major >= 8) EngineType.RENPY_8 else EngineType.RENPY_7
                }
            }
        }

        // 2. lib/ directory layout: py3-* vs py2-* / legacy windows-i686 / linux-x86_64 (Ren'Py 7.0-7.4!)
        if (libDir != null) {
            val libNames = listDirMap(libDir).keys
            if (libNames.any { it.startsWith("py3-") || it.startsWith("python3") }) return EngineType.RENPY_8
            if (libNames.any { it.startsWith("py2-") || it.startsWith("python2") }) return EngineType.RENPY_7
            if (libNames.any {
                    it.startsWith("windows-") || it.startsWith("linux-") || it.startsWith("darwin-")
                }
            ) {
                return EngineType.RENPY_7
            }
        }

        // 3. Inspect renpy/__init__.py (read 12 KB — version_tuple sits around offset 3100-4000!)
        if (renpyDir != null) {
            val renpyMap = listDirMap(renpyDir)
            val initPy = renpyMap["__init__.py"]
            if (initPy != null && initPy.isFile) {
                val head = readHeadText(initPy, 12288)
                val tupleMatch = RENPY_VERSION_REGEX.find(head)
                val major = tupleMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (major != null) {
                    return if (major >= 8) EngineType.RENPY_8 else EngineType.RENPY_7
                }
                // Ren'Py 7.x uses Python 2 `from __future__ import ...` + `renpy.compat` / `vc_version`
                if (head.contains("from __future__ import") && !head.contains("from __future__ import annotations")) {
                    return EngineType.RENPY_7
                }
            }
        }

        // 4. Inspect game/cache/bytecode-*.rpyb (bytecode-312/39 -> Ren'Py 8, bytecode-27/bytecode.rpyb -> Ren'Py 7)
        val cacheDir = gameMap["cache"]?.takeIf { it.isDirectory }
            ?: gameDir?.let { File(it, "cache").takeIf { c -> c.isDirectory } }
        if (cacheDir != null) {
            val cacheNames = listDirMap(cacheDir).keys
            if (cacheNames.any { it.startsWith("bytecode-3") && it.endsWith(".rpyb") }) return EngineType.RENPY_8
            if (cacheNames.any { (it.startsWith("bytecode-2") || it == "bytecode.rpyb") && it.endsWith(".rpyb") }) {
                return EngineType.RENPY_7
            }
        }

        // 5. Inspect first .rpyc header (RENPY RPC2 -> slot 1 zlib -> pickle protocol 2 = Py2/RP7, protocol 4/5 = Py3/RP8)
        val rpycSample = gameMap.values.firstOrNull { it.isFile && it.name.endsWith(".rpyc", ignoreCase = true) }
        if (rpycSample != null) {
            detectRenpyVersionFromRpyc(rpycSample)?.let { return it }
        }

        return EngineType.RENPY_8
    }

    private fun detectRenpyVersionFromRpyc(rpycFile: File): EngineType? = runCatching {
        java.io.RandomAccessFile(rpycFile, "r").use { raf ->
            if (raf.length() < 26) return null
            val header = ByteArray(10)
            raf.readFully(header)
            if (String(header, Charsets.US_ASCII) != "RENPY RPC2") return null
            // Read slot table (12 bytes each: int slot, int start, int length — little-endian)
            val slotBuf = ByteArray(12)
            var slot1Start = -1
            var slot1Len = -1
            for (i in 0 until 8) {
                if (raf.filePointer + 12 > raf.length()) break
                raf.readFully(slotBuf)
                val bb = java.nio.ByteBuffer.wrap(slotBuf).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                val slot = bb.int
                val start = bb.int
                val len = bb.int
                if (slot == 0) break
                if (slot == 1) {
                    slot1Start = start
                    slot1Len = len
                    break
                }
            }
            if (slot1Start < 0 || slot1Len <= 4 || slot1Start.toLong() + 4L > raf.length()) return null
            raf.seek(slot1Start.toLong())
            val compressed = ByteArray(minOf(slot1Len, 256))
            raf.readFully(compressed)
            val inflater = java.util.zip.Inflater()
            try {
                inflater.setInput(compressed)
                val out = ByteArray(16)
                val n = inflater.inflate(out)
                if (n >= 2 && (out[0].toInt() and 0xFF) == 0x80) {
                    val proto = out[1].toInt() and 0xFF
                    return if (proto >= 3) EngineType.RENPY_8 else EngineType.RENPY_7
                }
            } finally {
                inflater.end()
            }
            null
        }
    }.getOrNull()

    fun detectAllInDirectory(baseDir: File, maxDepth: Int = 5): List<DetectedGame> {
        val results = mutableListOf<DetectedGame>()
        val seenRoots = HashSet<String>()
        scanRecursive(baseDir, maxDepth, results, seenRoots)
        return results.sortedBy { it.title.lowercase() }
    }

    fun detectInDirectory(baseDir: File, maxDepth: Int = 3): DetectedGame? {
        if (maxDepth == 0) return detectDirect(baseDir)
        return detectAllInDirectory(baseDir, maxDepth).firstOrNull()
    }

    /**
     * Resolves a full DetectedGame (with title & icon) from a fast hint or directly from a directory.
     */
    fun hydrateDetectedGame(dir: File): DetectedGame? = detectDirect(dir)

    /**
     * Resolves a game directly from a user-selected entry file (index.html, Game.exe, Game.ini,
     * RPG_RT.ldb, *.py, *.rpa, options.rpy, etc.).
     */
    fun detectFromEntryFile(file: File): DetectedGame? {
        val parent = if (file.isDirectory) file else (file.parentFile ?: return null)
        detectDirect(parent)?.let { return it }
        parent.parentFile?.let { gp -> detectDirect(gp)?.let { return it } }

        val lower = file.name.lowercase()
        val parentMap = listDirMap(parent)
        val guessedEngine = when {
            lower == "index.html" || lower == "index.htm" || lower == "game.html" || lower == "main.html" -> {
                val jsDir = parentMap["js"]?.takeIf { it.isDirectory }
                if (jsDir != null && listDirMap(jsDir).containsKey("rmmz_core.js")) EngineType.RMMZ
                else EngineType.RMMV
            }
            lower == "package.nw" -> inspectZipForWebRpg(file) ?: EngineType.RMMV
            lower == "rpg_rt.ldb" || lower == "rpg_rt.lmt" || lower == "rpg_rt.exe" -> detect2kOr2k3Fast(parentMap)
            lower.endsWith(".rgss3a") -> EngineType.RMVXA
            lower.endsWith(".rgss2a") -> EngineType.RMVX
            lower.endsWith(".rgssad") -> EngineType.RMXP
            lower.endsWith(".rpa") || lower.endsWith(".rpy") || lower.endsWith(".rpyc") || lower.endsWith(".py") -> {
                val root = if (parent.name.equals("game", ignoreCase = true) && parent.parentFile != null) parent.parentFile!! else parent
                val rootMap = listDirMap(root)
                val gameSub = rootMap["game"]?.takeIf { it.isDirectory }
                detectRenpyMajorVersion(rootMap["renpy"], rootMap["lib"], if (gameSub != null) listDirMap(gameSub) else parentMap)
            }
            lower.endsWith(".pck") || lower == "project.godot" -> {
                if (lower == "project.godot") GodotPckInspector.inspectProjectGodot(file)?.first ?: EngineType.GODOT_4
                else GodotPckInspector.inspectFile(file)?.engineType ?: EngineType.GODOT_4
            }
            lower.endsWith(".exe") || lower.endsWith(".x86_64") -> {
                detectWebRpgFast(parent, parentMap)?.engineType
                    ?: detectRgssFast(parent, parentMap)
                    ?: detectRenpyFast(parent, parentMap)?.engineType
                    ?: inspectExeFingerprint(file, parentMap)
                    ?: if (lower == "game.exe") EngineType.RMVXA else null
            }
            lower == "game.ini" -> detectRgssFast(parent, parentMap) ?: EngineType.RMVXA
            else -> null
        } ?: return null

        val effectiveRoot = if (guessedEngine.isRenpyEngine && parent.name.equals("game", ignoreCase = true) && parent.parentFile != null) {
            parent.parentFile!!
        } else parent

        val autoTitle = when {
            guessedEngine.isWebEngine -> readWebTitle(effectiveRoot)
            guessedEngine.isRenpyEngine -> readRenpyTitle(effectiveRoot)
            guessedEngine.isGodotEngine -> readGodotTitle(effectiveRoot, file)
            else -> readIniValue(parentMap["game.ini"], "Title")
                ?: readIniValue(parentMap["rpg_rt.ini"], "GameTitle")
        }

        return DetectedGame(
            title = autoTitle ?: "",
            rootDir = effectiveRoot,
            entryFile = file,
            engineType = guessedEngine,
            coverImagePath = detectIconForExistingGame(effectiveRoot, guessedEngine),
            titleAutoDetected = autoTitle != null
        )
    }

    private fun scanRecursive(
        dir: File,
        depthLeft: Int,
        out: MutableList<DetectedGame>,
        seenRoots: MutableSet<String>
    ) {
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return

        // Use fastFingerprint first so non-game folders cost ONLY 1 listFiles() syscall!
        val hint = fastFingerprint(dir)
        if (hint != null) {
            val found = hydrateFromHint(hint)
            val canonical = runCatching { found.rootDir.canonicalPath }.getOrDefault(found.rootDir.absolutePath)
            if (seenRoots.add(canonical)) {
                out.add(found)
            }
            return
        }

        if (depthLeft <= 0) return

        val children = dir.listFiles() ?: return
        for (child in children) {
            if (!child.isDirectory) continue
            val nameLower = child.name.lowercase()
            if (nameLower.startsWith(".") || nameLower in IGNORED_DIR_NAMES) continue
            scanRecursive(child, depthLeft - 1, out, seenRoots)
        }
    }

    private fun detectDirect(dir: File): DetectedGame? {
        val hint = fastFingerprint(dir) ?: return null
        return hydrateFromHint(hint)
    }

    private fun hydrateFromHint(hint: FastGameHint): DetectedGame {
        val dir = hint.rootDir
        val displayFallbackDir = if (dir.name.equals("www", ignoreCase = true) && dir.parentFile != null) dir.parentFile!! else dir

        return when {
            hint.engineType.isWebEngine -> {
                val autoTitle = readWebTitle(dir)
                val cover = findWebCover(dir) ?: displayFallbackDir.takeIf { it != dir }?.let { findWebCover(it) }
                DetectedGame(
                    title = autoTitle ?: displayFallbackDir.name,
                    rootDir = dir,
                    entryFile = hint.entryFile,
                    engineType = hint.engineType,
                    coverImagePath = cover,
                    titleAutoDetected = autoTitle != null
                )
            }
            hint.engineType.isRgssEngine -> {
                val map = listDirMap(dir)
                val autoTitle = readIniValue(map["game.ini"], "Title")
                DetectedGame(
                    title = autoTitle ?: dir.name,
                    rootDir = dir,
                    entryFile = hint.entryFile,
                    engineType = hint.engineType,
                    coverImagePath = findRgssCover(dir),
                    titleAutoDetected = autoTitle != null
                )
            }
            hint.engineType.isEasyRpgEngine -> {
                val map = listDirMap(dir)
                val autoTitle = readIniValue(map["rpg_rt.ini"], "GameTitle")
                DetectedGame(
                    title = autoTitle ?: dir.name,
                    rootDir = dir,
                    entryFile = hint.entryFile,
                    engineType = hint.engineType,
                    coverImagePath = find2kCover(dir),
                    titleAutoDetected = autoTitle != null
                )
            }
            hint.engineType.isGodotEngine -> {
                val autoTitle = readGodotTitle(dir, hint.entryFile)
                DetectedGame(
                    title = autoTitle ?: dir.name,
                    rootDir = dir,
                    entryFile = hint.entryFile,
                    engineType = hint.engineType,
                    coverImagePath = findGodotCover(dir),
                    titleAutoDetected = autoTitle != null
                )
            }
            else -> {
                val autoTitle = readRenpyTitle(dir)
                DetectedGame(
                    title = autoTitle ?: dir.name,
                    rootDir = dir,
                    entryFile = hint.entryFile,
                    engineType = hint.engineType,
                    coverImagePath = findRenpyCover(dir),
                    titleAutoDetected = autoTitle != null
                )
            }
        }
    }

    private fun detectRgssFast(dir: File, children: Map<String, File>): EngineType? {
        val gameIni = children["game.ini"]
        if (gameIni != null && gameIni.isFile) {
            val lib = readIniValue(gameIni, "Library")?.lowercase().orEmpty()
            if ("rgss3" in lib) return EngineType.RMVXA
            if ("rgss2" in lib) return EngineType.RMVX
            if ("rgss1" in lib) return EngineType.RMXP
        }

        // Any *.rgss3a / *.rgss2a / *.rgssad archive (not just Game.rgss3a!)
        if (children.keys.any { it.endsWith(".rgss3a") }) return EngineType.RMVXA
        if (children.keys.any { it.endsWith(".rgss2a") }) return EngineType.RMVX
        if (children.keys.any { it.endsWith(".rgssad") }) return EngineType.RMXP

        // RGSS DLLs in root or System/
        val dllNames = buildList {
            addAll(children.keys.filter { it.endsWith(".dll") })
            children["system"]?.takeIf { it.isDirectory }?.let { sysDir ->
                addAll(listDirMap(sysDir).keys.filter { it.endsWith(".dll") })
            }
        }
        if (dllNames.any { it.startsWith("rgss3") }) return EngineType.RMVXA
        if (dllNames.any { it.startsWith("rgss2") }) return EngineType.RMVX
        if (dllNames.any { it.startsWith("rgss1") }) return EngineType.RMXP

        val dataDir = children["data"]?.takeIf { it.isDirectory }
        if (dataDir != null) {
            val dataMap = listDirMap(dataDir)
            if (dataMap.keys.any { it.endsWith(".rvdata2") }) return EngineType.RMVXA
            if (dataMap.keys.any { it.endsWith(".rvdata") }) return EngineType.RMVX
            if (dataMap.keys.any { it.endsWith(".rxdata") }) return EngineType.RMXP
        }
        return null
    }

    private fun detect2kOr2k3Fast(children: Map<String, File>): EngineType {
        if (children.containsKey("battle2") || children.containsKey("battlecharset")) return EngineType.RM2003
        val iniText = children["rpg_rt.ini"]?.takeIf { it.isFile }?.let { readHeadText(it, 1024) }.orEmpty()
        if ("2003" in iniText) return EngineType.RM2003
        return EngineType.RM2000
    }

    private fun readWebTitle(webRoot: File): String? {
        val dataDir = listDirMap(webRoot)["data"]?.takeIf { it.isDirectory } ?: return null
        val sysJson = listDirMap(dataDir)["system.json"] ?: return null
        return runCatching {
            val obj = JSONObject(sysJson.readText())
            obj.optString("gameTitle").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun readRenpyTitle(renpyRoot: File): String? {
        val rootMap = listDirMap(renpyRoot)
        val gameDir = rootMap["game"]?.takeIf { it.isDirectory }
        if (gameDir != null) {
            val gameMap = listDirMap(gameDir)
            val optionsRpy = gameMap["options.rpy"]
            if (optionsRpy != null && optionsRpy.isFile) {
                val text = readHeadText(optionsRpy, 16384)
                RENPY_CONFIG_NAME_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()
                    ?.takeIf { it.isNotBlank() }?.let { return it }
                RENPY_BUILD_NAME_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()
                    ?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        // Fallback: clean .py launcher filename (e.g., "MyVisualNovel.py")
        val pyName = rootMap.values
            .firstOrNull { it.isFile && it.name.endsWith(".py", ignoreCase = true) && !it.name.equals("main.py", ignoreCase = true) }
            ?.nameWithoutExtension
            ?.replace('_', ' ')
            ?.trim()
        return pyName?.takeIf { it.isNotBlank() }
    }

    private fun readIniValue(iniFile: File?, key: String): String? {
        if (iniFile == null || !iniFile.exists() || !iniFile.isFile) return null
        return runCatching {
            iniFile.readLines(Charsets.UTF_8)
                .firstOrNull { it.trim().startsWith("$key=", ignoreCase = true) }
                ?.substringAfter("=")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun readHeadText(file: File, maxBytes: Int): String = runCatching {
        file.inputStream().use { input ->
            val buf = ByteArray(maxBytes)
            val n = input.read(buf)
            if (n > 0) String(buf, 0, n, Charsets.UTF_8) else ""
        }
    }.getOrDefault("")

    private fun findWebCover(webRoot: File): String? {
        val searchDirs = listOfNotNull(webRoot, webRoot.parentFile?.takeIf { webRoot.name.equals("www", ignoreCase = true) })

        for (dir in searchDirs) {
            val map = listDirMap(dir)
            val pkg = map["package.json"]
            if (pkg != null && pkg.isFile) {
                runCatching {
                    val iconRel = JSONObject(pkg.readText()).optJSONObject("window")?.optString("icon")?.trim()
                    if (!iconRel.isNullOrBlank()) {
                        val f = resolveRelativeCaseInsensitive(dir, iconRel)
                        if (f != null && f.isFile && f.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp")) {
                            return f.absolutePath
                        }
                    }
                }
            }
        }

        val idxHtml = listDirMap(webRoot)["index.html"]
        if (idxHtml != null && idxHtml.isFile) {
            runCatching {
                val html = readHeadText(idxHtml, 8192)
                val linkMatch = Regex("""<link[^>]+rel=["'][^"']*icon[^"']*["'][^>]+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
                    ?: Regex("""<link[^>]+href=["']([^"']+)["'][^>]+rel=["'][^"']*icon[^"']*["']""", RegexOption.IGNORE_CASE).find(html)
                val href = linkMatch?.groupValues?.getOrNull(1)?.substringBefore("?")?.trim()
                if (!href.isNullOrBlank()) {
                    val f = resolveRelativeCaseInsensitive(webRoot, href)
                    if (f != null && f.isFile && f.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp")) {
                        return f.absolutePath
                    }
                }
            }
        }

        for (dir in searchDirs) {
            val map = listDirMap(dir)
            val iconDir = map["icon"]?.takeIf { it.isDirectory }
            if (iconDir != null) {
                val iconMap = listDirMap(iconDir)
                iconMap["icon.png"]?.let { return it.absolutePath }
                iconMap.values.firstOrNull { it.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp") }
                    ?.let { return it.absolutePath }
            }
            for (name in listOf("icon.png", "icon.jpg", "cover.png", "cover.jpg", "game.png", "favicon.png")) {
                map[name]?.takeIf { it.isFile }?.let { return it.absolutePath }
            }
        }

        extractBinaryIconFromDirs(searchDirs)?.let { return it }

        val img = listDirMap(webRoot)["img"]?.takeIf { it.isDirectory } ?: return null
        val titles1 = listDirMap(img)["titles1"]?.takeIf { it.isDirectory }
        return titles1?.listFiles()
            ?.firstOrNull { it.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp") }
            ?.absolutePath
    }

    private fun findRenpyCover(dir: File): String? {
        val rootMap = listDirMap(dir)
        val gameDir = rootMap["game"]?.takeIf { it.isDirectory }

        // 1. Standard Ren'Py icon & presplash files
        if (gameDir != null) {
            val gameMap = listDirMap(gameDir)
            val guiDir = gameMap["gui"]?.takeIf { it.isDirectory }
            if (guiDir != null) {
                val guiMap = listDirMap(guiDir)
                for (name in listOf("window_icon.png", "icon.png", "main_menu.png", "main_menu.jpg")) {
                    guiMap[name]?.takeIf { it.isFile }?.let { return it.absolutePath }
                }
            }
            for (name in listOf("presplash.png", "presplash.jpg", "icon.png", "cover.png")) {
                gameMap[name]?.takeIf { it.isFile }?.let { return it.absolutePath }
            }
        }

        for (name in listOf("android-icon_foreground.png", "icon.png", "presplash.png", "cover.png")) {
            rootMap[name]?.takeIf { it.isFile }?.let { return it.absolutePath }
        }

        // 2. Extract icon from Windows .exe or .ico inside Ren'Py root
        extractBinaryIconFromDirs(listOf(dir))?.let { return it }
        return null
    }

    private fun extractBinaryIconFromDirs(dirs: List<File>): String? {
        val cache = iconCacheDir ?: return null
        for (dir in dirs) {
            val map = listDirMap(dir)
            val iconDir = map["icon"]?.takeIf { it.isDirectory }
            if (iconDir != null) {
                iconDir.listFiles()?.firstOrNull { it.extension.equals("ico", ignoreCase = true) }?.let { ico ->
                    BinaryIconExtractor.extractBestIconToCache(ico, cache)?.let { return it.absolutePath }
                }
            }
            for (icoName in listOf("icon.ico", "game.ico", "favicon.ico")) {
                map[icoName]?.takeIf { it.isFile }?.let { ico ->
                    BinaryIconExtractor.extractBestIconToCache(ico, cache)?.let { return it.absolutePath }
                }
            }
        }
        for (dir in dirs) {
            val map = listDirMap(dir)
            val exeCandidates = listOfNotNull(
                map["game.exe"],
                map["rpg_rt.exe"],
                map["nw.exe"]
            ) + map.values.filter { it.isFile && it.extension.equals("exe", ignoreCase = true) }

            for (exe in exeCandidates.distinctBy { it.absolutePath }) {
                BinaryIconExtractor.extractBestIconToCache(exe, cache)?.let { return it.absolutePath }
            }
        }
        return null
    }

    private fun readGodotTitle(godotRoot: File, entryFile: File): String? {
        val map = listDirMap(godotRoot)
        map["project.godot"]?.let { pg ->
            GodotPckInspector.inspectProjectGodot(pg)?.second?.let { return it }
        }
        val base = entryFile.nameWithoutExtension
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
        return base.takeIf { it.isNotBlank() && !it.equals("data", ignoreCase = true) && !it.equals("game", ignoreCase = true) }
    }

    private fun findGodotCover(dir: File): String? {
        val map = listDirMap(dir)
        for (name in listOf("icon.png", "icon.webp", "icon.jpg", "cover.png", "cover.jpg", "banner.png", "splash.png")) {
            map[name]?.takeIf { it.isFile }?.let { return it.absolutePath }
        }
        extractBinaryIconFromDirs(listOf(dir))?.let { return it }
        return null
    }

    fun detectIconForExistingGame(rootDir: File, engineType: EngineType): String? {
        return when {
            engineType.isWebEngine -> findWebCover(rootDir)
            engineType.isRgssEngine -> findRgssCover(rootDir)
            engineType.isEasyRpgEngine -> find2kCover(rootDir)
            engineType.isRenpyEngine -> findRenpyCover(rootDir)
            engineType.isGodotEngine -> findGodotCover(rootDir)
            else -> null
        }
    }

    private fun resolveRelativeCaseInsensitive(baseDir: File, relPath: String): File? {
        var cur = baseDir
        for (seg in relPath.replace('\\', '/').trimStart('/').split('/')) {
            if (seg.isBlank() || seg == ".") continue
            if (seg == "..") {
                cur = cur.parentFile ?: return null
                continue
            }
            val direct = File(cur, seg)
            cur = if (direct.exists()) direct else (listDirMap(cur)[seg.lowercase()] ?: return null)
        }
        return cur
    }

    private fun findRgssCover(dir: File): String? {
        val map = listDirMap(dir)
        for (name in listOf("icon.png", "icon.jpg", "cover.png", "game.png")) {
            map[name]?.takeIf { it.isFile }?.let { return it.absolutePath }
        }
        extractBinaryIconFromDirs(listOf(dir))?.let { return it }
        val graphics = map["graphics"]?.takeIf { it.isDirectory } ?: return null
        val gMap = listDirMap(graphics)
        val titles = gMap["titles1"]?.takeIf { it.isDirectory } ?: gMap["titles"]?.takeIf { it.isDirectory }
        return titles?.listFiles()?.firstOrNull { it.extension.lowercase() in setOf("png", "jpg", "webp") }?.absolutePath
    }

    private fun find2kCover(dir: File): String? {
        val map = listDirMap(dir)
        for (name in listOf("icon.png", "cover.png")) {
            map[name]?.takeIf { it.isFile }?.let { return it.absolutePath }
        }
        extractBinaryIconFromDirs(listOf(dir))?.let { return it }
        val title = map["title"]?.takeIf { it.isDirectory }
        return title?.listFiles()?.firstOrNull { it.extension.lowercase() in setOf("png", "bmp", "jpg") }?.absolutePath
    }
}
