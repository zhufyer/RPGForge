package com.rpgforge.app.engine.web

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight embedded HTTP/1.1 loopback server (127.0.0.1) for MV & MZ games.
 * - Eliminates file:// CORS blocks
 * - Uses CaseInsensitiveVfs to prevent ENOENT crashes
 * - Supports HTTP Range requests (smooth OGG/M4A/WEBM streaming)
 * - Auto-injects RPGForge Shim & Live Cheat Bridge into index.html
 */
class LocalGameHttpServer(
    private val context: Context,
    private val vfs: CaseInsensitiveVfs,
    private val enableNwjsShim: Boolean = true
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val pool: ExecutorService = Executors.newCachedThreadPool()

    var port: Int = 0
        private set

    fun start(): Int {
        if (running.getAndSet(true)) return port
        val socket = ServerSocket(0, 64, InetAddress.getLoopbackAddress())
        serverSocket = socket
        port = socket.localPort

        pool.execute {
            while (running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    pool.execute { handleClient(client) }
                } catch (_: Throwable) {
                    if (!running.get()) break
                }
            }
        }
        return port
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        pool.shutdownNow()
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(BufferedInputStream(s.getInputStream())))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1]

            val headers = HashMap<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            val out = BufferedOutputStream(s.getOutputStream())
            val cleanPath = rawTarget.substringBefore('?').trimStart('/')

            // Serve RPGForge runtime injected scripts
            if (cleanPath == "__rpgforge/shim.js") {
                val bytes = context.assets.open("runtime/rpgforge_shim.js").use { it.readBytes() }
                writeBytesResponse(out, 200, "OK", "application/javascript; charset=utf-8", bytes, method == "HEAD")
                return
            }
            if (cleanPath == "__rpgforge/live_bridge.js") {
                val bytes = context.assets.open("runtime/rpgforge_live_bridge.js").use { it.readBytes() }
                writeBytesResponse(out, 200, "OK", "application/javascript; charset=utf-8", bytes, method == "HEAD")
                return
            }

            val targetPath = if (cleanPath.isEmpty()) "index.html" else cleanPath
            val file = vfs.resolve(targetPath)
            if (file == null || !file.exists()) {
                val body = "Not Found: $targetPath".toByteArray()
                writeBytesResponse(out, 404, "Not Found", "text/plain; charset=utf-8", body, method == "HEAD")
                return
            }

            // Inject runtime scripts cleanly into index.html
            if (targetPath.equals("index.html", ignoreCase = true)) {
                val html = injectScripts(file.readText(Charsets.UTF_8))
                writeBytesResponse(out, 200, "OK", "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8), method == "HEAD")
                return
            }

            val mime = guessMimeType(file.name)
            val rangeHeader = headers["range"]
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                serveRangeFile(out, file, mime, rangeHeader, method == "HEAD")
            } else {
                serveFullFile(out, file, mime, method == "HEAD")
            }
        }
    }

    private fun injectScripts(originalHtml: String): String {
        val scripts = buildString {
            if (enableNwjsShim) {
                append("""<script src="/__rpgforge/shim.js"></script>""")
            }
            append("""<script src="/__rpgforge/live_bridge.js"></script>""")
        }
        val headRegex = Regex("<head[^>]*>", RegexOption.IGNORE_CASE)
        val match = headRegex.find(originalHtml)
        return if (match != null) {
            originalHtml.substring(0, match.range.last + 1) + "\n" + scripts + "\n" +
                originalHtml.substring(match.range.last + 1)
        } else {
            scripts + "\n" + originalHtml
        }
    }

    private fun serveFullFile(out: BufferedOutputStream, file: File, mime: String, headOnly: Boolean) {
        val len = file.length()
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: $len\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: no-cache\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        if (!headOnly) {
            file.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                var n: Int
                while (input.read(buf).also { n = it } != -1) {
                    out.write(buf, 0, n)
                }
            }
        }
        out.flush()
    }

    private fun serveRangeFile(
        out: BufferedOutputStream,
        file: File,
        mime: String,
        rangeHeader: String,
        headOnly: Boolean
    ) {
        val total = file.length()
        val rangeSpec = rangeHeader.removePrefix("bytes=").substringBefore(",")
        val dashIdx = rangeSpec.indexOf('-')
        val start = rangeSpec.substring(0, dashIdx).toLongOrNull() ?: 0L
        val end = rangeSpec.substring(dashIdx + 1).toLongOrNull()?.coerceAtMost(total - 1) ?: (total - 1)
        if (start < 0 || start > end || start >= total) {
            writeBytesResponse(out, 416, "Range Not Satisfiable", "text/plain", ByteArray(0), true)
            return
        }
        val chunkLen = end - start + 1
        val header = buildString {
            append("HTTP/1.1 206 Partial Content\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: $chunkLen\r\n")
            append("Content-Range: bytes $start-$end/$total\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        if (!headOnly) {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(start)
                val buf = ByteArray(16 * 1024)
                var remaining = chunkLen
                while (remaining > 0) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val n = raf.read(buf, 0, toRead)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    remaining -= n
                }
            }
        }
        out.flush()
    }

    private fun writeBytesResponse(
        out: BufferedOutputStream,
        code: Int,
        reason: String,
        mime: String,
        body: ByteArray,
        headOnly: Boolean
    ) {
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: no-cache\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        if (!headOnly && body.isNotEmpty()) out.write(body)
        out.flush()
    }

    private fun guessMimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html; charset=utf-8"
        "js", "mjs" -> "application/javascript; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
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
        "woff2" -> "font/woff2"
        "woff" -> "font/woff"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "wasm" -> "application/wasm"
        else -> "application/octet-stream"
    }
}
