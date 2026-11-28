package com.rpgforge.app.engine.web

import android.util.Base64
import android.webkit.JavascriptInterface
import org.json.JSONArray
import java.io.File

/**
 * Kotlin-backed Node.js / NW.js filesystem bridge exposed to MV/MZ WebView
 * as `window.RPGForgeFS`.
 * - For MV projects rooted inside `.../Game/www`, safely allows parent project folder
 *   (`.../Game`) so `../save/`, `package.json`, and `www/...` relative paths work cleanly.
 * - Supports full text + binary (Base64/Buffer) read, write, append, copy, rename, and realpath.
 */
class NwjsNodeBridge(
    private val gameRoot: File,
    private val vfs: CaseInsensitiveVfs,
    private val onRuntimeLog: (String) -> Unit,
    private val onExitRequested: () -> Unit
) {
    private val canonicalGameRoot: File = runCatching { gameRoot.canonicalFile }.getOrDefault(gameRoot)
    private val isInsideWww: Boolean = canonicalGameRoot.name.equals("www", ignoreCase = true)
    private val sandboxRoot: File = if (isInsideWww) {
        canonicalGameRoot.parentFile?.let { runCatching { it.canonicalFile }.getOrDefault(it) } ?: canonicalGameRoot
    } else {
        canonicalGameRoot
    }
    private val canonicalGameRootPath: String = canonicalGameRoot.path
    private val sandboxRootPath: String = sandboxRoot.path

    private fun resolveSandboxed(rawPath: String, forWrite: Boolean): File? {
        val cleaned = rawPath.replace('\\', '/').replace(Regex("/+"), "/").trim()
        val candidate = when {
            cleaned.startsWith(sandboxRootPath) -> File(cleaned)
            cleaned.startsWith(canonicalGameRootPath) -> File(cleaned)
            cleaned.startsWith("/game") -> File(canonicalGameRoot, cleaned.removePrefix("/game").trimStart('/'))
            isInsideWww && (cleaned.equals("www", ignoreCase = true) || cleaned.startsWith("www/", ignoreCase = true) || cleaned.startsWith("./www/", ignoreCase = true)) -> {
                val stripped = cleaned.removePrefix("./").removePrefix("www").trimStart('/')
                File(canonicalGameRoot, stripped)
            }
            cleaned.startsWith("./") -> File(canonicalGameRoot, cleaned.removePrefix("./"))
            else -> File(canonicalGameRoot, cleaned.trimStart('/'))
        }

        val canonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        if (!canonical.path.startsWith(sandboxRootPath)) return null

        if (!forWrite && !canonical.exists()) {
            if (canonical.path.startsWith(canonicalGameRootPath)) {
                val rel = canonical.path.removePrefix(canonicalGameRootPath).trim('/')
                vfs.resolveAny(rel)?.let { return it }
                if (isInsideWww && rel.isNotEmpty()) {
                    val parentAlt = File(sandboxRoot, rel)
                    val parentCanon = runCatching { parentAlt.canonicalFile }.getOrNull()
                    if (parentCanon != null && parentCanon.path.startsWith(sandboxRootPath) && parentCanon.exists()) {
                        return parentCanon
                    }
                }
            }
            if (isInsideWww) {
                val alt = File(sandboxRoot, cleaned.removePrefix("./").trim('/'))
                val altCanon = runCatching { alt.canonicalFile }.getOrNull()
                if (altCanon != null && altCanon.path.startsWith(sandboxRootPath) && altCanon.exists()) {
                    return altCanon
                }
            }
        }
        return canonical
    }

    @JavascriptInterface
    fun getGameRoot(): String = canonicalGameRootPath

    @JavascriptInterface
    fun getProcessCwd(): String = sandboxRootPath

    @JavascriptInterface
    fun realpath(path: String): String {
        return resolveSandboxed(path, forWrite = false)?.path ?: path
    }

    @JavascriptInterface
    fun exists(path: String): Boolean {
        val f = resolveSandboxed(path, forWrite = false) ?: return false
        return f.exists()
    }

    @JavascriptInterface
    fun isDirectory(path: String): Boolean {
        val f = resolveSandboxed(path, forWrite = false) ?: return false
        return f.isDirectory
    }

    @JavascriptInterface
    fun isFile(path: String): Boolean {
        val f = resolveSandboxed(path, forWrite = false) ?: return false
        return f.isFile
    }

    @JavascriptInterface
    fun fileSize(path: String): Long {
        val f = resolveSandboxed(path, forWrite = false) ?: return 0L
        return if (f.exists()) f.length() else 0L
    }

    @JavascriptInterface
    fun lastModified(path: String): Long {
        val f = resolveSandboxed(path, forWrite = false) ?: return 0L
        return if (f.exists()) f.lastModified() else 0L
    }

    @JavascriptInterface
    fun readText(path: String): String? {
        val f = resolveSandboxed(path, forWrite = false) ?: return null
        if (!f.exists() || !f.isFile) return null
        return runCatching { f.readText(Charsets.UTF_8) }.getOrNull()
    }

    @JavascriptInterface
    fun readBase64(path: String): String? {
        val f = resolveSandboxed(path, forWrite = false) ?: return null
        if (!f.exists() || !f.isFile) return null
        return runCatching { Base64.encodeToString(f.readBytes(), Base64.NO_WRAP) }.getOrNull()
    }

    @JavascriptInterface
    fun writeText(path: String, content: String): Boolean {
        val f = resolveSandboxed(path, forWrite = true) ?: return false
        return runCatching {
            f.parentFile?.mkdirs()
            f.writeText(content, Charsets.UTF_8)
            vfs.registerFile(f)
            true
        }.getOrDefault(false)
    }

    @JavascriptInterface
    fun writeBase64(path: String, base64: String): Boolean {
        val f = resolveSandboxed(path, forWrite = true) ?: return false
        return runCatching {
            f.parentFile?.mkdirs()
            f.writeBytes(Base64.decode(base64, Base64.DEFAULT))
            vfs.registerFile(f)
            true
        }.getOrDefault(false)
    }

    @JavascriptInterface
    fun appendText(path: String, content: String): Boolean {
        val f = resolveSandboxed(path, forWrite = true) ?: return false
        return runCatching {
            f.parentFile?.mkdirs()
            f.appendText(content, Charsets.UTF_8)
            vfs.registerFile(f)
            true
        }.getOrDefault(false)
    }

    @JavascriptInterface
    fun appendBase64(path: String, base64: String): Boolean {
        val f = resolveSandboxed(path, forWrite = true) ?: return false
        return runCatching {
            f.parentFile?.mkdirs()
            f.appendBytes(Base64.decode(base64, Base64.DEFAULT))
            vfs.registerFile(f)
            true
        }.getOrDefault(false)
    }

    @JavascriptInterface
    fun copyFile(srcPath: String, dstPath: String): Boolean {
        val src = resolveSandboxed(srcPath, forWrite = false) ?: return false
        val dst = resolveSandboxed(dstPath, forWrite = true) ?: return false
        if (!src.exists() || !src.isFile) return false
        return runCatching {
            dst.parentFile?.mkdirs()
            src.copyTo(dst, overwrite = true)
            vfs.registerFile(dst)
            true
        }.getOrDefault(false)
    }

    @JavascriptInterface
    fun deleteFile(path: String): Boolean {
        val f = resolveSandboxed(path, forWrite = true) ?: return false
        return f.delete()
    }

    @JavascriptInterface
    fun mkdirs(path: String): Boolean {
        val f = resolveSandboxed(path, forWrite = true) ?: return false
        return f.mkdirs()
    }

    @JavascriptInterface
    fun listDir(path: String): String {
        val f = resolveSandboxed(path, forWrite = false) ?: return "[]"
        val arr = JSONArray()
        f.listFiles()?.forEach { arr.put(it.name) }
        return arr.toString()
    }

    @JavascriptInterface
    fun rename(oldPath: String, newPath: String): Boolean {
        val src = resolveSandboxed(oldPath, forWrite = true) ?: return false
        val dst = resolveSandboxed(newPath, forWrite = true) ?: return false
        dst.parentFile?.mkdirs()
        return src.renameTo(dst).also { if (it) vfs.registerFile(dst) }
    }

    @JavascriptInterface
    fun logRuntime(message: String) {
        onRuntimeLog(message)
    }

    @JavascriptInterface
    fun requestExit() {
        onExitRequested()
    }
}
