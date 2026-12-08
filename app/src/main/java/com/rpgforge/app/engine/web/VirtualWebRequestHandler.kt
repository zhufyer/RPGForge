package com.rpgforge.app.engine.web

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

data class WebCompatOptions(
    val nwjsShim: Boolean = true,
    val errorGuard: Boolean = true,
    val missingAssetGuard: Boolean = true,
    val forceCanvas: Boolean = false,
    /** Strict mode: never substitute, never shield — surface the real error. */
    val strict: Boolean = false
)

/**
 * Serves an entire RPG Maker MV / MZ game directly inside WebView via
 * `shouldInterceptRequest` on a deterministic PER-GAME isolated HTTPS origin:
 *   `https://g-<8hex>.rpgforge.local/`
 *
 * Advantages:
 *  - ZERO TCP sockets -> impossible to hit ERR_CONNECTION_REFUSED, IPv4/IPv6 mismatch,
 *    VPN/Proxy interference, or cleartext HTTP blocks.
 *  - Isolated HTTPS origin per game -> localStorage & IndexedDB saves NEVER collide across games!
 *  - Full CaseInsensitiveVfs resolution (Windows->Android ENOENT, '+', NFC/NFD Unicode, audio codec fallback).
 *  - Optional Missing Asset Guard (serves valid 1x1 transparent PNG / silent WAV instead of scene-crashing 404).
 *  - Full HTTP 206 Partial Content Range streaming for OGG/M4A/WEBM audio & video.
 */
class VirtualWebRequestHandler(
    private val context: Context,
    private val vfs: CaseInsensitiveVfs,
    private val compat: WebCompatOptions = WebCompatOptions(),
    private val onMissingAsset: (String) -> Unit = {}
) {
    companion object {
        const val BASE_DOMAIN = "rpgforge.local"

        fun computeGameHost(gameRoot: File): String {
            val canonical = runCatching { gameRoot.canonicalPath }.getOrDefault(gameRoot.absolutePath)
            val digest = MessageDigest.getInstance("SHA-256").digest(canonical.lowercase().toByteArray(Charsets.UTF_8))
            val hex8 = digest.take(4).joinToString("") { "%02x".format(it) }
            return "g-$hex8.$BASE_DOMAIN"
        }

        // Valid 67-byte 1x1 transparent PNG
        private val TRANSPARENT_PNG_1X1 = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
            0x89.toByte(), 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
            0x54, 0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00,
            0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, 0xB4.toByte(), 0x00,
            0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(),
            0x42, 0x60, 0x82.toByte()
        )

        // Valid 46-byte silent mono 8-bit PCM WAV (1 sample)
        private val SILENT_WAV_BYTES = byteArrayOf(
            0x52, 0x49, 0x46, 0x46, 0x26, 0x00, 0x00, 0x00,
            0x57, 0x41, 0x56, 0x45, 0x66, 0x6D, 0x74, 0x20,
            0x10, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00,
            0x44, 0xAC.toByte(), 0x00, 0x00, 0x44, 0xAC.toByte(), 0x00, 0x00,
            0x01, 0x00, 0x08, 0x00, 0x64, 0x61, 0x74, 0x61,
            0x02, 0x00, 0x00, 0x00, 0x80.toByte(), 0x80.toByte()
        )
    }

    val virtualHost: String = computeGameHost(vfs.rootDir)
    val entryUrl: String = "https://$virtualHost/index.html"

    private val baseHeaders = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS",
        "Access-Control-Allow-Headers" to "*",
        "Cache-Control" to "no-cache"
    )

    fun intercept(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url ?: return null
        val host = url.host?.lowercase() ?: return null
        if (host != virtualHost && host != BASE_DOMAIN) return null

        val rawPath = url.encodedPath
            ?.replace('\\', '/')
            ?.replace(Regex("/+"), "/")
            ?.trimStart('/')
            .orEmpty()
        val targetPath = if (rawPath.isEmpty()) "index.html" else rawPath

        // 1. Serve injected RPGForge runtime scripts
        if (targetPath == "__rpgforge/shim.js") {
            return assetScriptResponse("runtime/rpgforge_shim.js")
        }
        if (targetPath == "__rpgforge/live_bridge.js") {
            return assetScriptResponse("runtime/rpgforge_live_bridge.js")
        }

        // 2. Resolve file via CaseInsensitiveVfs.
        //
        // IMPORTANT: the engine already maps plain names to encrypted ones itself —
        // MV `Decrypter.extToEncryptExt("x.png") -> "x.rpgmvp"`, MZ `Bitmap._startDecrypting`
        // requests `this._url + "_"` i.e. "x.png_" — and then decrypts in JS. Adding our own
        // .png -> .rpgmvp remap would feed the engine *encrypted* bytes for a request that it
        // intends to load as a plain image, which is worse (undecryptable garbage, no error).
        // Only the explicit encrypted names are served pre-decrypted, see 3b.
        val file = vfs.resolve(targetPath)
        if (file == null) {
            // Auto-resolve custom HTML entry (game.html/package.json main) or synthesize MV/MZ index.html
            if (targetPath.equals("index.html", ignoreCase = true)) {
                val altHtml = resolveAlternateOrSynthesizeIndexHtml()
                if (altHtml != null) {
                    val htmlBytes = injectScripts(altHtml).toByteArray(Charsets.UTF_8)
                    return WebResourceResponse(
                        "text/html",
                        "utf-8",
                        200,
                        "OK",
                        baseHeaders + mapOf("Content-Length" to htmlBytes.size.toString()),
                        ByteArrayInputStream(htmlBytes)
                    )
                }
            }
            // Optional Missing Asset Guard: prevent scene crash on missing decorative image/audio
            if (compat.missingAssetGuard) {
                val lower = targetPath.substringBefore('?').lowercase()
                if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp")) {
                    onMissingAsset("[ASSET] Missing image substituted (1x1 transparent): $targetPath")
                    return WebResourceResponse(
                        "image/png",
                        null,
                        200,
                        "OK",
                        baseHeaders + mapOf("Content-Length" to TRANSPARENT_PNG_1X1.size.toString(), "X-RPGForge-Fallback" to "1"),
                        ByteArrayInputStream(TRANSPARENT_PNG_1X1)
                    )
                }
                if (lower.endsWith(".ogg") || lower.endsWith(".m4a") || lower.endsWith(".wav")) {
                    onMissingAsset("[ASSET] Missing audio substituted (silent): $targetPath")
                    return WebResourceResponse(
                        "audio/wav",
                        null,
                        200,
                        "OK",
                        baseHeaders + mapOf("Content-Length" to SILENT_WAV_BYTES.size.toString(), "X-RPGForge-Fallback" to "1"),
                        ByteArrayInputStream(SILENT_WAV_BYTES)
                    )
                }
            }
            return WebResourceResponse(
                "text/plain",
                "utf-8",
                404,
                "Not Found",
                baseHeaders,
                ByteArrayInputStream("Not Found: $targetPath".toByteArray())
            )
        }

        // 3. Inject runtime config + shims into index.html
        if (targetPath.equals("index.html", ignoreCase = true)) {
            val html = runCatching { injectScripts(file.readText(Charsets.UTF_8)) }.getOrElse {
                return WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    500,
                    "Internal Error",
                    baseHeaders,
                    ByteArrayInputStream("Failed to read index.html: ${it.message}".toByteArray())
                )
            }
            val bytes = html.toByteArray(Charsets.UTF_8)
            val headers = baseHeaders + mapOf("Content-Length" to bytes.size.toString())
            return WebResourceResponse("text/html", "utf-8", 200, "OK", headers, ByteArrayInputStream(bytes))
        }

        // 3b. RPG Maker encrypted assets.
        //
        // Two different requests exist for the same file and they must be served differently:
        //
        //   GET /img/pictures/100.rpgmvp   (MV Decrypter.decryptImg / MZ Bitmap+'_')
        //        -> the engine expects the file BYTES, signature included, and decrypts in JS.
        //           Strip the header here and it throws "Header is wrong" / "Decryption error".
        //        -> served untouched, unless the engine cannot decrypt at all (see below).
        //
        //   GET /img/pictures/100.png
        //        -> only happens when the engine will NOT decrypt (System.json says
        //           hasEncryptedImages:false, a de-obfuscated build, a plugin replacing Bitmap).
        //           MZ's Utils.effectCheck() even spends a round trip proving such files are
        //           "not encrypted". For this request the only way to show an image is to
        //           decrypt ourselves and strip the signature, so we do exactly that.
        //
        // The signature check makes both paths safe to attempt.
        if (!RpgMakerCrypto.isEncryptedName(file.name)) {
            // a plain name that the engine will treat as plain: decrypt only if the bytes on
            // disk are secretly encrypted (the hasEncryptedImages:false / stripped-Decrypter case)
            val raw = runCatching { file.inputStream() }.getOrNull()
            if (raw != null) {
                decryptedAssetResponse(file, raw)?.let { return it }
            }
        }

        val mime = guessMimeType(file.name)
        val encoding = if (isTextMime(mime)) "utf-8" else null

        // 4. Support HTTP Range requests (for smooth audio/video playback)
        val rangeHeader = request.requestHeaders["Range"] ?: request.requestHeaders["range"]
        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            return serveRange(file, mime, rangeHeader)
        }

        // 5. data/System.json: repair fields MZ assumes exist (advanced.*, encryption flags),
        //    otherwise a converter/deploy tool's output aborts Scene_Boot with a bare TypeError.
        if (file.name.equals("System.json", ignoreCase = true) && mime == "application/json") {
            val patched = buildPatchedSystemJson(file)
            if (patched != null) {
                val bytes = patched.toByteArray(Charsets.UTF_8)
                return WebResourceResponse(
                    "application/json",
                    "utf-8",
                    200,
                    "OK",
                    baseHeaders + mapOf(
                        "Content-Length" to bytes.size.toString(),
                        "X-RPGForge-SystemJson" to "normalized"
                    ),
                    ByteArrayInputStream(bytes)
                )
            }
        }

        val len = file.length()
        val headers = baseHeaders + mapOf(
            "Accept-Ranges" to "bytes",
            "Content-Length" to len.toString()
        )
        return runCatching {
            WebResourceResponse(mime, encoding, 200, "OK", headers, file.inputStream())
        }.getOrElse {
            WebResourceResponse(
                "text/plain",
                "utf-8",
                500,
                "Read Error",
                baseHeaders,
                ByteArrayInputStream("Cannot read ${file.name}: ${it.message}".toByteArray())
            )
        }
    }

    private fun assetScriptResponse(assetPath: String): WebResourceResponse {
        val fileName = assetPath.substringAfterLast('/')
        val moduleByRelPath = File(context.filesDir, "rf_modules/rpgmaker/$assetPath")
        val moduleByName = File(context.filesDir, "rf_modules/rpgmaker/$fileName")
        val bytes = when {
            moduleByRelPath.isFile && moduleByRelPath.length() > 0L -> moduleByRelPath.readBytes()
            moduleByName.isFile && moduleByName.length() > 0L -> moduleByName.readBytes()
            else -> context.assets.open(assetPath).use { it.readBytes() }
        }
        val headers = baseHeaders + mapOf("Content-Length" to bytes.size.toString())
        return WebResourceResponse(
            "application/javascript",
            "utf-8",
            200,
            "OK",
            headers,
            ByteArrayInputStream(bytes)
        )
    }

    private fun serveRange(file: File, mime: String, rangeHeader: String): WebResourceResponse {
        val total = file.length()
        val spec = rangeHeader.removePrefix("bytes=").substringBefore(",")
        val dash = spec.indexOf('-')
        val start = spec.substring(0, dash).toLongOrNull() ?: 0L
        val end = spec.substring(dash + 1).toLongOrNull()?.coerceAtMost(total - 1) ?: (total - 1)

        if (total <= 0L || start < 0 || start > end || start >= total) {
            return WebResourceResponse(
                "text/plain",
                "utf-8",
                416,
                "Range Not Satisfiable",
                baseHeaders,
                ByteArrayInputStream(ByteArray(0))
            )
        }

        val chunkLen = end - start + 1
        val raf = RandomAccessFile(file, "r")
        raf.seek(start)
        val boundedStream = BoundedRafInputStream(raf, chunkLen)

        val headers = baseHeaders + mapOf(
            "Accept-Ranges" to "bytes",
            "Content-Range" to "bytes $start-$end/$total",
            "Content-Length" to chunkLen.toString()
        )
        return WebResourceResponse(mime, null, 206, "Partial Content", headers, boundedStream)
    }

    private fun resolveAlternateOrSynthesizeIndexHtml(): String? {
        // 1. Check package.json "main" HTML or alternate HTML filenames (index.htm / game.html / main.html)
        vfs.resolve("package.json")?.let { pkgFile ->
            runCatching {
                val mainRel = org.json.JSONObject(pkgFile.readText(Charsets.UTF_8)).optString("main").trim()
                if (mainRel.endsWith(".html", ignoreCase = true) || mainRel.endsWith(".htm", ignoreCase = true)) {
                    vfs.resolve(mainRel)?.let { return it.readText(Charsets.UTF_8) }
                }
            }
        }
        for (alt in listOf("index.htm", "game.html", "main.html")) {
            vfs.resolve(alt)?.let { return it.readText(Charsets.UTF_8) }
        }
        // Fallback: any single *.html / *.htm file directly in rootDir (e.g. Harem_in_Another_World.html)
        vfs.rootDir.listFiles()?.firstOrNull {
            it.isFile && (it.name.endsWith(".html", ignoreCase = true) || it.name.endsWith(".htm", ignoreCase = true))
        }?.let { return it.readText(Charsets.UTF_8) }

        // 2. Synthesize standard RPG Maker MZ index.html if js/rmmz_core.js or js/main.js exists
        if (vfs.resolve("js/rmmz_core.js") != null) {
            return """<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<link rel="stylesheet" type="text/css" href="css/game.css">
<title>RPG Maker MZ</title>
</head>
<body style="background-color: black">
<script type="text/javascript" src="js/main.js"></script>
</body>
</html>"""
        }

        // 3. Synthesize standard RPG Maker MV index.html if js/rpg_core.js exists
        if (vfs.resolve("js/rpg_core.js") != null) {
            val mvScripts = listOf(
                "js/libs/pixi.js", "js/libs/pixi-tilemap.js", "js/libs/pixi-picture.js",
                "js/libs/fpsmeter.js", "js/libs/lz-string.js", "js/libs/iphone-inline-video.browser.js",
                "js/rpg_core.js", "js/rpg_managers.js", "js/rpg_objects.js", "js/rpg_scenes.js",
                "js/rpg_sprites.js", "js/rpg_windows.js", "js/plugins.js", "js/main.js"
            ).filter { vfs.resolve(it) != null }
            val tags = mvScripts.joinToString("\n") { """<script type="text/javascript" src="$it"></script>""" }
            return """<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8">
<link rel="stylesheet" type="text/css" href="fonts/gamefont.css">
<title>RPG Maker MV</title>
</head>
<body style="background-color: black">
$tags
</body>
</html>"""
        }
        return null
    }

    private fun injectScripts(originalHtml: String): String {
        val cleanedHtml = originalHtml.replace(
            Regex("""<meta[^>]+name\s*=\s*["']viewport["'][^>]*>""", RegexOption.IGNORE_CASE),
            ""
        )
        val configScript =
            """<script>window.__RPGFORGE_CONFIG__={nwjsShim:${compat.nwjsShim},errorGuard:${compat.errorGuard},missingAssetGuard:${compat.missingAssetGuard},forceCanvas:${compat.forceCanvas},strict:${compat.strict},origin:"$virtualHost"};</script>"""

        val injectedHead = buildString {
            append("""<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover">""")
            append("\n")
            append("""<style id="rpgforge-fit">html, body { margin: 0; padding: 0; background: #000000; overflow: hidden; touch-action: none; }</style>""")
            append("\n")
            append(configScript)
            append("\n")
            if (compat.nwjsShim) {
                append("""<script src="/__rpgforge/shim.js"></script>""")
                append("\n")
            }
            append("""<script src="/__rpgforge/live_bridge.js"></script>""")
            append("\n")
        }

        val headRegex = Regex("<head[^>]*>", RegexOption.IGNORE_CASE)
        val match = headRegex.find(cleanedHtml)
        return if (match != null) {
            cleanedHtml.substring(0, match.range.last + 1) + "\n" + injectedHead + cleanedHtml.substring(match.range.last + 1)
        } else {
            injectedHead + cleanedHtml
        }
    }

    private fun isTextMime(mime: String): Boolean =
        mime.startsWith("text/") || mime == "application/javascript" || mime == "application/json"

    private var cachedKey: ByteArray? = null
    private var keyResolved = false

    private fun encryptionKey(): ByteArray? {
        if (!keyResolved) {
            cachedKey = runCatching { RpgMakerCrypto.readKey(vfs.rootDir) }.getOrNull()
            keyResolved = true
            if (RpgMakerCrypto.isEncryptedProject(vfs.rootDir)) {
                onMissingAsset(
                    if (cachedKey != null) "[CRYPTO] encrypted assets detected — decrypting in the HTTP layer"
                    else "[CRYPTO] encrypted assets detected but System.json has no encryptionKey"
                )
            }
        }
        return cachedKey
    }

    /**
     * Peeks the first 16 bytes: returns a decrypted response for a *plain-name* request whose
     * bytes carry the RPGMV signature, or null to let the normal path serve the raw file.
     */
    private fun decryptedAssetResponse(file: File, probe: java.io.InputStream): WebResourceResponse? {
        return runCatching {
            probe.use { input ->
                val head = ByteArray(RpgMakerCrypto.HEADER_LENGTH)
                var read = 0
                while (read < head.size) {
                    val n = input.read(head, read, head.size - read)
                    if (n <= 0) break
                    read += n
                }
                if (read < head.size || !RpgMakerCrypto.hasSignature(head)) return null
                val key = encryptionKey() ?: run {
                    onMissingAsset("[CRYPTO] ${file.name} is encrypted but System.json has no key")
                    return null
                }
                val stream = file.inputStream().use { RpgMakerCrypto.decryptLossless(it, key) }
                    ?: return null
                val mime = guessMimeType(file.name)
                onMissingAsset("[CRYPTO] ${file.name}: decrypted in the HTTP layer (engine had no key)")
                WebResourceResponse(
                    mime,
                    null,
                    200,
                    "OK",
                    baseHeaders + mapOf("Accept-Ranges" to "none", "X-RPGForge-Decrypted" to "1"),
                    stream
                )
            }
        }.getOrNull()
    }

    private fun buildPatchedSystemJson(file: File): String? = runCatching {
        val encrypted = RpgMakerCrypto.isEncryptedProject(vfs.rootDir)
        val isMz = vfs.resolve("js/rmmz_core.js") != null
        RpgMakerCrypto.normalizeSystemJson(
            file.readText(Charsets.UTF_8),
            isMz = isMz,
            encrypted = encrypted,
            key = encryptionKey()
        ).takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun guessMimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "application/javascript"
        "json" -> "application/json"
        "css" -> "text/css"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "ogg" -> "audio/ogg"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "webm" -> "video/webm"
        "mp4" -> "video/mp4"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "wasm" -> "application/wasm"
        "rpgmvp", "rpgmvo", "rpgmvm", "png_", "ogg_", "m4a_" -> "application/octet-stream"
        else -> "application/octet-stream"
    }

    private class BoundedRafInputStream(
        private val raf: RandomAccessFile,
        private var remaining: Long
    ) : FilterInputStream(object : InputStream() {
        override fun read(): Int = raf.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = raf.read(b, off, len)
        override fun close() = raf.close()
    }) {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val b = super.read()
            if (b != -1) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = super.read(b, off, toRead)
            if (n > 0) remaining -= n
            return n
        }
    }
}
