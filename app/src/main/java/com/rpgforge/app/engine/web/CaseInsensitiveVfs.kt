package com.rpgforge.app.engine.web

import java.io.File
import java.net.URLDecoder
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Case-Insensitive & Unicode-NFC-Normalized Virtual File System (VFS) for RPG Maker MV & MZ.
 * Fixes Windows->Android ENOENT bugs, preserves '+' in filenames, collapses double slashes & backslashes,
 * handles relative '..' safely inside canonicalRoot, supports NFC/NFD Japanese/CJK/accented filenames,
 * and resolves cross-codec audio fallbacks (.ogg <-> .m4a <-> .wav).
 */
class CaseInsensitiveVfs(val rootDir: File) {
    private val index = ConcurrentHashMap<String, File>()
    private val dirIndex = ConcurrentHashMap<String, File>()
    private val canonicalRoot: File = runCatching { rootDir.canonicalFile }.getOrDefault(rootDir)
    private val canonicalRootPath: String = canonicalRoot.path

    private fun normalizeKey(path: String): String =
        Normalizer.normalize(path, Normalizer.Form.NFC)
            .replace('\\', '/')
            .replace(Regex("/+"), "/")
            .trim('/')
            .lowercase()

    fun rebuildIndex() {
        index.clear()
        dirIndex.clear()
        if (!canonicalRoot.exists() || !canonicalRoot.isDirectory) return
        dirIndex[""] = canonicalRoot

        runCatching {
            canonicalRoot.walkTopDown()
                .onFail { _, _ -> /* skip unreadable subfolders safely */ }
                .forEach { file ->
                    val rel = file.relativeToOrNull(canonicalRoot)?.path
                    if (!rel.isNullOrEmpty()) {
                        val key = normalizeKey(rel)
                        if (file.isFile) {
                            index[key] = file
                        } else if (file.isDirectory) {
                            dirIndex[key] = file
                        }
                    }
                }
        }
    }

    /**
     * Resolves either a file OR a directory case-insensitively (used by NW.js/Node `fs` bridge
     * for plugins like DKTools_Localization that check directory existence / lstat / readdir).
     */
    fun resolveAny(rawPath: String): File? {
        val cleaned = rawPath.substringBefore('?').substringBefore('#')
            .replace('\\', '/')
            .replace(Regex("/+"), "/")
            .trim('/')
        if (cleaned.isEmpty()) return canonicalRoot

        val candidate = File(canonicalRoot, cleaned)
        val canonicalCandidate = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        if (!canonicalCandidate.path.startsWith(canonicalRootPath)) return null
        if (canonicalCandidate.exists()) return canonicalCandidate

        val relPath = canonicalCandidate.relativeToOrNull(canonicalRoot)?.path ?: cleaned
        val key = normalizeKey(relPath)
        dirIndex[key]?.takeIf { it.exists() }?.let { return it }
        index[key]?.takeIf { it.exists() }?.let { return it }

        // Segment-by-segment case-insensitive walk for newly created dirs/files
        var cur = canonicalRoot
        for (seg in cleaned.split('/')) {
            if (seg.isEmpty() || seg == ".") continue
            val direct = File(cur, seg)
            if (direct.exists()) {
                cur = direct
                continue
            }
            val segNfc = Normalizer.normalize(seg, Normalizer.Form.NFC)
            val match = cur.listFiles()?.firstOrNull {
                Normalizer.normalize(it.name, Normalizer.Form.NFC).equals(segNfc, ignoreCase = true)
            } ?: return null
            cur = match
        }
        val finalCanon = runCatching { cur.canonicalFile }.getOrNull() ?: return null
        if (!finalCanon.path.startsWith(canonicalRootPath)) return null
        if (finalCanon.isDirectory) dirIndex[key] = finalCanon else if (finalCanon.isFile) index[key] = finalCanon
        return finalCanon
    }

    fun resolve(rawPath: String): File? {
        // Preserve literal '+' characters before URL decoding (URLDecoder turns '+' into ' '!)
        val stripped = rawPath.substringBefore('?').substringBefore('#')
        val decoded = runCatching {
            URLDecoder.decode(stripped.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(stripped)

        val cleaned = decoded
            .replace('\\', '/')
            .replace(Regex("/+"), "/")
            .trimStart('/')

        // Safely resolve relative '..' segments inside canonicalRoot
        val candidate = File(canonicalRoot, cleaned)
        val canonicalCandidate = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        if (!canonicalCandidate.path.startsWith(canonicalRootPath)) return null

        // 1. Direct exact hit
        if (canonicalCandidate.exists() && canonicalCandidate.isFile) return canonicalCandidate

        // 2. Normalized case-insensitive + Unicode-NFC index hit
        val relPath = canonicalCandidate.relativeToOrNull(canonicalRoot)?.path ?: cleaned
        val lower = normalizeKey(relPath)
        index[lower]?.takeIf { it.exists() }?.let { return it }

        // 3. Cross-codec audio fallback (.m4a <-> .ogg <-> .wav, encrypted .ogg_ <-> .m4a_)
        when {
            lower.endsWith(".m4a") -> {
                index[lower.removeSuffix(".m4a") + ".ogg"]?.takeIf { it.exists() }?.let { return it }
                index[lower.removeSuffix(".m4a") + ".wav"]?.takeIf { it.exists() }?.let { return it }
            }
            lower.endsWith(".ogg") -> {
                index[lower.removeSuffix(".ogg") + ".m4a"]?.takeIf { it.exists() }?.let { return it }
                index[lower.removeSuffix(".ogg") + ".wav"]?.takeIf { it.exists() }?.let { return it }
            }
            lower.endsWith(".m4a_") -> index[lower.removeSuffix(".m4a_") + ".ogg_"]?.takeIf { it.exists() }?.let { return it }
            lower.endsWith(".ogg_") -> index[lower.removeSuffix(".ogg_") + ".m4a_"]?.takeIf { it.exists() }?.let { return it }
        }

        // 4. Direct parent scan fallback for newly written files or NFD names
        val parent = canonicalCandidate.parentFile
        if (parent != null && parent.exists() && parent.isDirectory) {
            val targetNameNfc = Normalizer.normalize(canonicalCandidate.name, Normalizer.Form.NFC)
            val match = parent.listFiles()?.firstOrNull { child ->
                Normalizer.normalize(child.name, Normalizer.Form.NFC).equals(targetNameNfc, ignoreCase = true)
            }
            if (match != null && match.isFile) {
                index[lower] = match
                return match
            }
        }
        return null
    }

    fun registerFile(file: File) {
        runCatching {
            val target = file.canonicalFile
            val rel = target.relativeToOrNull(canonicalRoot)?.path
            if (!rel.isNullOrEmpty()) {
                index[normalizeKey(rel)] = target
            }
        }
    }
}
