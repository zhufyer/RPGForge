package com.rpgforge.app.core.detector

import com.rpgforge.app.core.model.EngineType
import org.json.JSONObject
import java.io.File

data class DetectedGame(
    val title: String,
    val rootDir: File,
    val entryFile: File,
    val engineType: EngineType,
    val coverImagePath: String?,
    val titleAutoDetected: Boolean = true
)

/**
 * Smart multi-generation RPG Maker fingerprint detector.
 * - detectAllInDirectory(): Recursively finds ALL RPG Maker games (2000–MZ) inside a folder
 *   without stopping at the first match.
 * - detectInDirectory(): Convenience helper for single-game folders/ZIPs.
 * - detectFromEntryFile(): Directly identifies a game from a user-selected file
 *   (index.html, Game.exe, Game.ini, RPG_RT.ldb, etc.).
 */
object GameDetector {

    @Volatile
    var iconCacheDir: File? = null

    private val IGNORED_DIR_NAMES = setOf(
        "android", ".git", ".cache", "node_modules", "__macosx",
        "img", "audio", "movies", "fonts", "effects", "graphics", "pictures", "music", "sound"
    )

    fun detectAllInDirectory(baseDir: File, maxDepth: Int = 5): List<DetectedGame> {
        val results = mutableListOf<DetectedGame>()
        val seenRoots = HashSet<String>()
        scanRecursive(baseDir, maxDepth, results, seenRoots)
        return results.sortedBy { it.title.lowercase() }
    }

    fun detectInDirectory(baseDir: File, maxDepth: Int = 3): DetectedGame? {
        return detectAllInDirectory(baseDir, maxDepth).firstOrNull()
    }

    /**
     * Resolves a game directly from a user-selected entry file (e.g. index.html, Game.exe,
     * Game.ini, RPG_RT.ldb) or returns a smart guess based on the file extension.
     */
    fun detectFromEntryFile(file: File): DetectedGame? {
        val parent = if (file.isDirectory) file else (file.parentFile ?: return null)
        // Try standard detection on parent and grandparent (e.g., user picked www/index.html)
        detectDirect(parent)?.let { return it }
        parent.parentFile?.let { gp -> detectDirect(gp)?.let { return it } }

        // Direct fallback by selected filename if heavily modified project
        val lower = file.name.lowercase()
        val guessedEngine = when {
            lower == "index.html" || lower == "index.htm" -> {
                val jsDir = findCaseInsensitive(parent, "js")
                if (jsDir != null && findCaseInsensitive(jsDir, "rmmz_core.js") != null) EngineType.RMMZ
                else EngineType.RMMV
            }
            lower == "rpg_rt.ldb" || lower == "rpg_rt.lmt" || lower == "rpg_rt.exe" -> detect2kOr2k3(parent, findCaseInsensitive(parent, "RPG_RT.ini"))
            lower == "game.rgss3a" -> EngineType.RMVXA
            lower == "game.rgss2a" -> EngineType.RMVX
            lower == "game.rgssad" -> EngineType.RMXP
            lower == "game.exe" || lower == "game.ini" -> detectRgssVersion(parent, findCaseInsensitive(parent, "Game.ini")) ?: EngineType.RMVXA
            else -> null
        } ?: return null

        val autoTitle = readWebTitle(parent)
            ?: readIniValue(findCaseInsensitive(parent, "Game.ini"), "Title")
            ?: readIniValue(findCaseInsensitive(parent, "RPG_RT.ini"), "GameTitle")

        return DetectedGame(
            title = autoTitle ?: "",
            rootDir = parent,
            entryFile = file,
            engineType = guessedEngine,
            coverImagePath = findWebCover(parent) ?: findRgssCover(parent) ?: find2kCover(parent),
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

        val found = detectDirect(dir)
        if (found != null) {
            val canonical = runCatching { found.rootDir.canonicalPath }.getOrDefault(found.rootDir.absolutePath)
            if (seenRoots.add(canonical)) {
                out.add(found)
            }
            // Do not descend into this game's own asset subfolders (img/audio/data/www)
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
        // 1. RPG Maker MZ: index.html + js/rmmz_core.js
        val mzIndex = findCaseInsensitive(dir, "index.html")
        val mzJsDir = findCaseInsensitive(dir, "js")
        if (mzIndex != null && mzJsDir != null && findCaseInsensitive(mzJsDir, "rmmz_core.js") != null) {
            val autoTitle = readWebTitle(dir)
            return DetectedGame(
                title = autoTitle ?: dir.name,
                rootDir = dir,
                entryFile = mzIndex,
                engineType = EngineType.RMMZ,
                coverImagePath = findWebCover(dir),
                titleAutoDetected = autoTitle != null
            )
        }

        // 2. RPG Maker MV (www/index.html or root index.html + js/rpg_core.js)
        val wwwDir = findCaseInsensitive(dir, "www")
        if (wwwDir != null && wwwDir.isDirectory) {
            val mvIndex = findCaseInsensitive(wwwDir, "index.html")
            val mvJs = findCaseInsensitive(wwwDir, "js")
            if (mvIndex != null && mvJs != null && findCaseInsensitive(mvJs, "rpg_core.js") != null) {
                val autoTitle = readWebTitle(wwwDir)
                return DetectedGame(
                    title = autoTitle ?: dir.name,
                    rootDir = wwwDir,
                    entryFile = mvIndex,
                    engineType = EngineType.RMMV,
                    coverImagePath = findWebCover(wwwDir) ?: findWebCover(dir),
                    titleAutoDetected = autoTitle != null
                )
            }
        }
        if (mzIndex != null && mzJsDir != null && findCaseInsensitive(mzJsDir, "rpg_core.js") != null) {
            val autoTitle = readWebTitle(dir)
            return DetectedGame(
                title = autoTitle ?: dir.name,
                rootDir = dir,
                entryFile = mzIndex,
                engineType = EngineType.RMMV,
                coverImagePath = findWebCover(dir),
                titleAutoDetected = autoTitle != null
            )
        }

        // 3. RPG Maker XP / VX / VX Ace
        val gameIni = findCaseInsensitive(dir, "Game.ini")
        val rgssEngine = detectRgssVersion(dir, gameIni)
        if (rgssEngine != null) {
            val gameExe = findCaseInsensitive(dir, "Game.exe") ?: gameIni ?: dir
            val autoTitle = readIniValue(gameIni, "Title")
            return DetectedGame(
                title = autoTitle ?: dir.name,
                rootDir = dir,
                entryFile = gameExe,
                engineType = rgssEngine,
                coverImagePath = findRgssCover(dir),
                titleAutoDetected = autoTitle != null
            )
        }

        // 4. RPG Maker 2000 / 2003
        val ldb = findCaseInsensitive(dir, "RPG_RT.ldb")
        val lmt = findCaseInsensitive(dir, "RPG_RT.lmt")
        if (ldb != null && lmt != null) {
            val ini = findCaseInsensitive(dir, "RPG_RT.ini")
            val engine = detect2kOr2k3(dir, ini)
            val autoTitle = readIniValue(ini, "GameTitle")
            return DetectedGame(
                title = autoTitle ?: dir.name,
                rootDir = dir,
                entryFile = ldb,
                engineType = engine,
                coverImagePath = find2kCover(dir),
                titleAutoDetected = autoTitle != null
            )
        }

        return null
    }

    private fun detectRgssVersion(dir: File, gameIni: File?): EngineType? {
        val lib = readIniValue(gameIni, "Library")?.lowercase().orEmpty()
        if ("rgss3" in lib) return EngineType.RMVXA
        if ("rgss2" in lib) return EngineType.RMVX
        if ("rgss1" in lib) return EngineType.RMXP

        if (findCaseInsensitive(dir, "Game.rgss3a") != null) return EngineType.RMVXA
        if (findCaseInsensitive(dir, "Game.rgss2a") != null) return EngineType.RMVX
        if (findCaseInsensitive(dir, "Game.rgssad") != null) return EngineType.RMXP

        val dataDir = findCaseInsensitive(dir, "Data")
        if (dataDir != null && dataDir.isDirectory) {
            if (findCaseInsensitive(dataDir, "Scripts.rvdata2") != null) return EngineType.RMVXA
            if (findCaseInsensitive(dataDir, "Scripts.rvdata") != null) return EngineType.RMVX
            if (findCaseInsensitive(dataDir, "Scripts.rxdata") != null) return EngineType.RMXP
        }
        return null
    }

    private fun detect2kOr2k3(dir: File, ini: File?): EngineType {
        val battle2 = findCaseInsensitive(dir, "Battle2")
        val battleCharSet = findCaseInsensitive(dir, "BattleCharSet")
        if (battle2 != null || battleCharSet != null) return EngineType.RM2003
        val iniText = ini?.takeIf { it.exists() }?.readText(Charsets.ISO_8859_1).orEmpty()
        if ("2003" in iniText) return EngineType.RM2003
        return EngineType.RM2000
    }

    private fun readWebTitle(webRoot: File): String? {
        val dataDir = findCaseInsensitive(webRoot, "data") ?: return null
        val sysJson = findCaseInsensitive(dataDir, "System.json") ?: return null
        return runCatching {
            val obj = JSONObject(sysJson.readText())
            obj.optString("gameTitle").takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun readIniValue(iniFile: File?, key: String): String? {
        if (iniFile == null || !iniFile.exists()) return null
        return runCatching {
            iniFile.readLines(Charsets.UTF_8)
                .firstOrNull { it.trim().startsWith("$key=", ignoreCase = true) }
                ?.substringAfter("=")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun findWebCover(webRoot: File): String? {
        val searchDirs = listOfNotNull(webRoot, webRoot.parentFile?.takeIf { webRoot.name.equals("www", ignoreCase = true) })

        // 1. Check package.json "window": { "icon": "..." }
        for (dir in searchDirs) {
            val pkg = findCaseInsensitive(dir, "package.json")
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

        // 2. Check index.html <link rel="icon" href="...">
        val idxHtml = findCaseInsensitive(webRoot, "index.html")
        if (idxHtml != null && idxHtml.isFile) {
            runCatching {
                val html = idxHtml.readText()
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

        // 3. Check standard icon/ folder and root icon filenames across webRoot & parent
        for (dir in searchDirs) {
            val iconDir = findCaseInsensitive(dir, "icon")
            if (iconDir != null && iconDir.isDirectory) {
                findCaseInsensitive(iconDir, "icon.png")?.let { return it.absolutePath }
                iconDir.listFiles()?.firstOrNull { it.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp") }
                    ?.let { return it.absolutePath }
            }
            listOf("icon.png", "icon.jpg", "cover.png", "cover.jpg", "game.png", "favicon.png").forEach { name ->
                findCaseInsensitive(dir, name)?.let { return it.absolutePath }
            }
        }

        // 4. Extract icon from Windows .ico or PE executable (Game.exe / nw.exe) via BinaryIconExtractor
        extractBinaryIconFromDirs(searchDirs)?.let { return it }

        // 5. Fallback to unencrypted title artwork if available
        val img = findCaseInsensitive(webRoot, "img") ?: return null
        val titles1 = findCaseInsensitive(img, "titles1")
        return titles1?.listFiles()
            ?.firstOrNull { it.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp") }
            ?.absolutePath
    }

    private fun extractBinaryIconFromDirs(dirs: List<File>): String? {
        val cache = iconCacheDir ?: return null
        // Try .ico files first
        for (dir in dirs) {
            val iconDir = findCaseInsensitive(dir, "icon")
            if (iconDir != null && iconDir.isDirectory) {
                iconDir.listFiles()?.firstOrNull { it.extension.equals("ico", ignoreCase = true) }?.let { ico ->
                    BinaryIconExtractor.extractBestIconToCache(ico, cache)?.let { return it.absolutePath }
                }
            }
            listOf("icon.ico", "Game.ico", "favicon.ico").forEach { icoName ->
                findCaseInsensitive(dir, icoName)?.let { ico ->
                    BinaryIconExtractor.extractBestIconToCache(ico, cache)?.let { return it.absolutePath }
                }
            }
        }
        // Try Windows PE executables (Game.exe, RPG_RT.exe, nw.exe, or any single .exe)
        for (dir in dirs) {
            val exeCandidates = listOfNotNull(
                findCaseInsensitive(dir, "Game.exe"),
                findCaseInsensitive(dir, "RPG_RT.exe"),
                findCaseInsensitive(dir, "nw.exe")
            ) + (dir.listFiles()?.filter { it.isFile && it.extension.equals("exe", ignoreCase = true) }.orEmpty())

            for (exe in exeCandidates.distinctBy { it.absolutePath }) {
                BinaryIconExtractor.extractBestIconToCache(exe, cache)?.let { return it.absolutePath }
            }
        }
        return null
    }

    fun detectIconForExistingGame(rootDir: File, engineType: EngineType): String? {
        return when (engineType) {
            EngineType.RMMZ, EngineType.RMMV -> findWebCover(rootDir)
            EngineType.RMXP, EngineType.RMVX, EngineType.RMVXA -> findRgssCover(rootDir)
            EngineType.RM2000, EngineType.RM2003 -> find2kCover(rootDir)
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
            cur = findCaseInsensitive(cur, seg) ?: return null
        }
        return cur
    }

    private fun findRgssCover(dir: File): String? {
        listOf("icon.png", "icon.jpg", "cover.png", "game.png").forEach { name ->
            findCaseInsensitive(dir, name)?.let { return it.absolutePath }
        }
        extractBinaryIconFromDirs(listOf(dir))?.let { return it }
        val graphics = findCaseInsensitive(dir, "Graphics") ?: return null
        val titles = findCaseInsensitive(graphics, "Titles1") ?: findCaseInsensitive(graphics, "Titles")
        return titles?.listFiles()?.firstOrNull { it.extension.lowercase() in setOf("png", "jpg", "webp") }?.absolutePath
    }

    private fun find2kCover(dir: File): String? {
        listOf("icon.png", "cover.png").forEach { name ->
            findCaseInsensitive(dir, name)?.let { return it.absolutePath }
        }
        extractBinaryIconFromDirs(listOf(dir))?.let { return it }
        val title = findCaseInsensitive(dir, "Title")
        return title?.listFiles()?.firstOrNull { it.extension.lowercase() in setOf("png", "bmp", "jpg") }?.absolutePath
    }

    private fun findCaseInsensitive(parent: File, targetName: String): File? {
        val direct = File(parent, targetName)
        if (direct.exists()) return direct
        return parent.listFiles()?.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
    }
}
