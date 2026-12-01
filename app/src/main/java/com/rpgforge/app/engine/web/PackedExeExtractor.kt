package com.rpgforge.app.engine.web

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/**
 * Extracts game assets packed inside Windows executables & NW.js packages:
 *  1. Standard ZIP / `package.nw`
 *  2. PE-prefixed NW.js `.exe` (`copy /b nw.exe+package.nw Game.exe` where Central Directory offsets
 *     are relative to the appended ZIP rather than byte 0, which breaks Android's `ZipFile`)
 *  3. Enigma Virtual Box (`EVB\0`) packed `.exe` & external `.evb`/`.dat` packages (both uncompressed
 *     and aPLib-compressed virtual filesystems, EVB 6.x–11.x).
 */
object PackedExeExtractor {

    private const val NODE_TYPE_MAIN = 0
    private const val NODE_TYPE_FILE = 2
    private const val NODE_TYPE_FOLDER = 3

    /**
     * Quick check if [file] has either an appended ZIP EOCD (`PK\x05\x06`) or an `EVB\0` container.
     */
    fun isPackedWebArchive(file: File): Boolean {
        if (!file.isFile || file.length() < 128L) return false
        return findZipBaseOffset(file) != null || findEvbMagicOffset(file) != null
    }

    /**
     * Inspects a packed `.exe` / `package.nw` without extracting to disk, returning `"RMMZ"`,
     * `"RMMV"`, or `null`.
     */
    fun peekWebRpgEngine(file: File): String? {
        // 1. Offset-aware ZIP peek
        val zipBase = findZipBaseOffset(file)
        if (zipBase != null) {
            peekZipStream(file, zipBase)?.let { return it }
        }
        // 2. Enigma Virtual Box peek
        val evbOffset = findEvbMagicOffset(file)
        if (evbOffset != null) {
            runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val entries = parseEvbTree(raf, evbOffset)
                    var hasRmmz = false
                    var hasRmmv = false
                    var hasIndex = false
                    var hasSystem = false
                    for (e in entries) {
                        val low = e.relPath.lowercase()
                        if (low.endsWith("rmmz_core.js")) { hasRmmz = true; break }
                        if (low.endsWith("rpg_core.js")) { hasRmmv = true; break }
                        if (low.endsWith("index.html")) hasIndex = true
                        if (low.endsWith("system.json")) hasSystem = true
                    }
                    when {
                        hasRmmz -> return "RMMZ"
                        hasRmmv -> return "RMMV"
                        hasIndex && hasSystem -> return "RMMV"
                        else -> null
                    }
                }
            }
        }
        return null
    }

    /**
     * Extracts [archive] into [cacheRoot]/<key>/ once (cached via `.rf_extracted_ok` marker).
     * Returns the extracted directory if any files were unpacked, or null.
     */
    fun extractToCache(archive: File, cacheRoot: File, onProgress: (String) -> Unit = {}): File? {
        if (!archive.isFile) return null
        val key = "${archive.canonicalPath}:${archive.length()}:${archive.lastModified()}".hashCode().toUInt().toString(16)
        val outDir = File(cacheRoot, key)
        val doneMarker = File(outDir, ".rf_extracted_ok")
        if (doneMarker.isFile && (outDir.listFiles()?.size ?: 0) > 1) return outDir

        outDir.deleteRecursively()
        outDir.mkdirs()

        // Try 1: Offset-aware ZIP (package.nw or copy /b nw.exe+package.nw Game.exe)
        val zipBase = findZipBaseOffset(archive)
        if (zipBase != null) {
            onProgress("Unpacking NW.js archive (${archive.name})...")
            val count = extractZipAtOffset(archive, zipBase, outDir)
            if (count > 0) {
                doneMarker.writeText("zip:$count")
                return outDir
            }
        }

        // Try 2: Enigma Virtual Box (EVB\0)
        val evbOffset = findEvbMagicOffset(archive)
        if (evbOffset != null) {
            onProgress("Unpacking Enigma Virtual Box (${archive.name})...")
            val count = extractEvbAtOffset(archive, evbOffset, outDir, onProgress)
            if (count > 0) {
                doneMarker.writeText("evb:$count")
                return outDir
            }
        }

        outDir.deleteRecursively()
        return null
    }

    // ────────────────────────────────────────────────────────────────────────
    // 1. Offset-Aware ZIP (handles both normal ZIP & PE-prefixed NW.js .exe)
    // ────────────────────────────────────────────────────────────────────────

    internal fun findZipBaseOffset(file: File): Long? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            if (len < 22L) return null
            val readLen = minOf(len, 65_558L).toInt()
            val startPos = len - readLen
            raf.seek(startPos)
            val buf = ByteArray(readLen)
            raf.readFully(buf)

            for (i in readLen - 22 downTo 0) {
                if (buf[i] == 0x50.toByte() && buf[i + 1] == 0x4B.toByte() &&
                    buf[i + 2] == 0x05.toByte() && buf[i + 3] == 0x06.toByte()
                ) {
                    val bb = ByteBuffer.wrap(buf, i, 22).slice().order(ByteOrder.LITTLE_ENDIAN)
                    val cdSize = bb.getInt(12).toLong() and 0xFFFFFFFFL
                    val cdOffset = bb.getInt(16).toLong() and 0xFFFFFFFFL
                    val eocdPos = startPos + i
                    val base = eocdPos - cdSize - cdOffset
                    if (base in 0 until eocdPos) {
                        // Verify PK\x03\x04 local header at base
                        raf.seek(base)
                        val sig = ByteArray(4)
                        raf.readFully(sig)
                        if (sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte() &&
                            sig[2] == 0x03.toByte() && sig[3] == 0x04.toByte()
                        ) {
                            return base
                        }
                    }
                    // Fallback: maybe ZIP offsets were already adjusted (`zip -A`) so base = 0
                    if (cdOffset in 0 until eocdPos && cdOffset + cdSize <= eocdPos) {
                        raf.seek(cdOffset)
                        val sig = ByteArray(4)
                        raf.readFully(sig)
                        if (sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte() &&
                            sig[2] == 0x01.toByte() && sig[3] == 0x02.toByte()
                        ) {
                            return 0L
                        }
                    }
                }
            }
            null
        }
    }.getOrNull()

    private fun peekZipStream(file: File, baseOffset: Long): String? = runCatching {
        if (baseOffset == 0L) {
            ZipFile(file).use { zf ->
                var hasRmmz = false; var hasRmmv = false; var hasSys = false; var hasIdx = false
                val en = zf.entries()
                var count = 0
                while (en.hasMoreElements() && count < 4000) {
                    val n = en.nextElement().name.lowercase()
                    count++
                    if (n.endsWith("/rmmz_core.js") || n == "rmmz_core.js") { hasRmmz = true; break }
                    if (n.endsWith("/rpg_core.js") || n == "rpg_core.js") { hasRmmv = true; break }
                    if (n.endsWith("/system.json") || n == "system.json") hasSys = true
                    if (n.endsWith("index.html")) hasIdx = true
                }
                return when {
                    hasRmmz -> "RMMZ"
                    hasRmmv -> "RMMV"
                    hasSys && hasIdx -> "RMMV"
                    else -> null
                }
            }
        }
        FileInputStream(file).use { fis ->
            fis.channel.position(baseOffset)
            ZipInputStream(BufferedInputStream(fis, 65536)).use { zis ->
                var hasRmmz = false; var hasRmmv = false; var hasSys = false; var hasIdx = false
                var count = 0
                while (count < 4000) {
                    val e = zis.nextEntry ?: break
                    val n = e.name.lowercase()
                    count++
                    if (n.endsWith("/rmmz_core.js") || n == "rmmz_core.js") { hasRmmz = true; break }
                    if (n.endsWith("/rpg_core.js") || n == "rpg_core.js") { hasRmmv = true; break }
                    if (n.endsWith("/system.json") || n == "system.json") hasSys = true
                    if (n.endsWith("index.html")) hasIdx = true
                }
                when {
                    hasRmmz -> "RMMZ"
                    hasRmmv -> "RMMV"
                    hasSys && hasIdx -> "RMMV"
                    else -> null
                }
            }
        }
    }.getOrNull()

    private fun extractZipAtOffset(file: File, baseOffset: Long, outDir: File): Int {
        var count = 0
        if (baseOffset == 0L) {
            val ok = runCatching {
                ZipFile(file).use { zf ->
                    val en = zf.entries()
                    while (en.hasMoreElements()) {
                        val entry = en.nextElement()
                        val clean = sanitizeRelPath(entry.name) ?: continue
                        val dest = File(outDir, clean)
                        if (entry.isDirectory) {
                            dest.mkdirs()
                        } else {
                            dest.parentFile?.mkdirs()
                            zf.getInputStream(entry).use { input ->
                                dest.outputStream().buffered().use { output -> input.copyTo(output) }
                            }
                            count++
                        }
                    }
                }
                true
            }.getOrDefault(false)
            if (ok && count > 0) return count
        }

        // Stream directly from baseOffset (works for copy /b nw.exe+package.nw Game.exe!)
        return runCatching {
            count = 0
            FileInputStream(file).use { fis ->
                fis.channel.position(baseOffset)
                ZipInputStream(BufferedInputStream(fis, 65536)).use { zis ->
                    val buf = ByteArray(65536)
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        val clean = sanitizeRelPath(entry.name) ?: continue
                        val dest = File(outDir, clean)
                        if (entry.isDirectory) {
                            dest.mkdirs()
                        } else {
                            dest.parentFile?.mkdirs()
                            dest.outputStream().buffered().use { out ->
                                while (true) {
                                    val r = zis.read(buf)
                                    if (r <= 0) break
                                    out.write(buf, 0, r)
                                }
                            }
                            count++
                        }
                    }
                }
            }
            count
        }.getOrDefault(0)
    }

    // ────────────────────────────────────────────────────────────────────────
    // 2. Enigma Virtual Box (EVB\0) Unpacker + Pure-Kotlin aPLib Decompressor
    // ────────────────────────────────────────────────────────────────────────

    private data class EvbFileEntry(
        val relPath: String,
        val dataOffset: Long,
        val originalSize: Long,
        val storedSize: Long
    )

    internal fun findEvbMagicOffset(file: File): Long? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            if (len < 128L) return null
            val chunkSize = 1024 * 1024
            val buf = ByteArray(chunkSize + 16)
            var pos = 0L
            while (pos < len) {
                raf.seek(pos)
                val toRead = minOf(buf.size.toLong(), len - pos).toInt()
                raf.readFully(buf, 0, toRead)
                for (i in 0 until toRead - 68) {
                    if (buf[i] == 'E'.code.toByte() &&
                        buf[i + 1] == 'V'.code.toByte() &&
                        buf[i + 2] == 'B'.code.toByte() &&
                        buf[i + 3] == 0.toByte()
                    ) {
                        // Sanity-check header: main node size (at +64) should be positive and reasonable
                        val candidate = pos + i
                        val mainSize = readUInt32LE(buf, i + 64)
                        if (mainSize in 16L..(len - candidate)) {
                            return candidate
                        }
                    }
                }
                if (pos + toRead >= len) break
                pos += chunkSize
            }
            null
        }
    }.getOrNull()

    private fun parseEvbTree(raf: RandomAccessFile, evbOffset: Long): List<EvbFileEntry> {
        val modern = runCatching { parseEvbModernTree(raf, evbOffset) }.getOrNull().orEmpty()
        if (modern.isNotEmpty()) return modern
        return runCatching { parseEvbLegacyTree(raf, evbOffset) }.getOrNull().orEmpty()
    }

    private fun parseEvbModernTree(raf: RandomAccessFile, evbOffset: Long): List<EvbFileEntry> {
        val fileLen = raf.length()
        raf.seek(evbOffset + 64L) // Skip 64-byte EVB_PACK_HEADER ("EVB\0" + 60 bytes)
        val mainSize = readUInt32LE(raf)
        raf.skipBytes(8)
        val rootCount = readUInt32LE(raf).toInt()
        if (rootCount <= 0 || rootCount > 200_000) return emptyList()

        var absOffset = raf.filePointer + mainSize - 12L
        raf.seek(raf.filePointer - 1L)

        val results = mutableListOf<EvbFileEntry>()
        val dirStack = ArrayDeque<Pair<String, Int>>()
        dirStack.addLast("" to rootCount)

        var safety = 0
        while (dirStack.isNotEmpty() && raf.filePointer < fileLen - 16 && safety < 200_000) {
            safety++
            val (curDir, remaining) = dirStack.removeLast()
            if (remaining <= 0) continue
            dirStack.addLast(curDir to (remaining - 1))

            val hdrSize = readUInt32LE(raf)
            raf.skipBytes(8)
            val objCount = readUInt32LE(raf).toInt()
            if (hdrSize > 65536L) break

            val rawName = readUtf16LeNullTerminated(raf) ?: break
            val nodeType = raf.read()
            if (nodeType < 0) break

            val mappedName = if (rawName.equals("%DEFAULT FOLDER%", ignoreCase = true)) "" else rawName
            val nextRel = when {
                curDir.isEmpty() -> mappedName
                mappedName.isEmpty() -> curDir
                else -> "$curDir/$mappedName"
            }

            when (nodeType) {
                NODE_TYPE_FILE -> {
                    // EVB_NODE_OPTIONAL_FILE: 2s, I origSize, 4s, 8s*3, 15s, I storedSize (total 53 bytes)
                    raf.skipBytes(2)
                    val origSize = readUInt32LE(raf)
                    raf.skipBytes(4 + 24 + 15)
                    val storedSize = readUInt32LE(raf)
                    if (absOffset < 0 || absOffset + storedSize > fileLen) break
                    sanitizeRelPath(nextRel)?.let { clean ->
                        results.add(EvbFileEntry(clean, absOffset, origSize, storedSize))
                    }
                    absOffset += storedSize
                }
                NODE_TYPE_FOLDER -> {
                    raf.skipBytes(25)
                    if (objCount > 0) {
                        dirStack.addLast(nextRel to objCount)
                    }
                }
                else -> break
            }
        }
        return results
    }

    private fun parseEvbLegacyTree(raf: RandomAccessFile, evbOffset: Long): List<EvbFileEntry> {
        val fileLen = raf.length()
        raf.seek(evbOffset + 64L)

        val results = mutableListOf<EvbFileEntry>()
        val dirStack = ArrayDeque<Pair<String, Int>>()
        var safety = 0

        while (raf.filePointer < fileLen - 16 && safety < 200_000) {
            safety++
            val seekOrigin = raf.filePointer
            val hdrSize = readUInt32LE(raf)
            if (hdrSize == 0L || hdrSize > 65536L) break
            raf.skipBytes(8)
            val objCount = readUInt32LE(raf).toInt()

            val rawName = readUtf16LeNullTerminated(raf) ?: break
            val nodeType = raf.read()
            if (nodeType < 0) break

            if (nodeType == NODE_TYPE_MAIN) {
                raf.seek(seekOrigin + hdrSize + 4L)
                if (objCount > 0) dirStack.addLast("" to objCount)
                continue
            }

            if (dirStack.isEmpty()) break
            val (curDir, remaining) = dirStack.removeLast()
            if (remaining > 1) dirStack.addLast(curDir to (remaining - 1))

            val mappedName = if (rawName.equals("%DEFAULT FOLDER%", ignoreCase = true)) "" else rawName
            val nextRel = when {
                curDir.isEmpty() -> mappedName
                mappedName.isEmpty() -> curDir
                else -> "$curDir/$mappedName"
            }

            when (nodeType) {
                NODE_TYPE_FILE -> {
                    // EVB_NODE_OPTIONAL_PE_FILE is 49 bytes right before data
                    val optStart = seekOrigin + hdrSize + 4L - 49L
                    if (optStart < raf.filePointer || optStart + 49L > fileLen) break
                    raf.seek(optStart)
                    raf.skipBytes(2)
                    val origSize = readUInt32LE(raf)
                    raf.skipBytes(4 + 24 + 7)
                    val storedSize = readUInt32LE(raf)
                    raf.skipBytes(4)
                    val dataOffset = raf.filePointer
                    if (dataOffset + storedSize > fileLen) break
                    sanitizeRelPath(nextRel)?.let { clean ->
                        results.add(EvbFileEntry(clean, dataOffset, origSize, storedSize))
                    }
                    raf.seek(dataOffset + storedSize)
                }
                NODE_TYPE_FOLDER -> {
                    raf.seek(seekOrigin + hdrSize + 4L)
                    if (objCount > 0) dirStack.addLast(nextRel to objCount)
                }
                else -> break
            }
        }
        return results
    }

    private fun extractEvbAtOffset(
        archive: File,
        evbOffset: Long,
        outDir: File,
        onProgress: (String) -> Unit
    ): Int = runCatching {
        RandomAccessFile(archive, "r").use { raf ->
            val entries = parseEvbTree(raf, evbOffset)
            if (entries.isEmpty()) return 0
            var count = 0
            val copyBuf = ByteArray(65536)
            for ((idx, e) in entries.withIndex()) {
                if (idx % 100 == 0) {
                    onProgress("Unpacking game assets (${idx}/${entries.size})...")
                }
                val dest = File(outDir, e.relPath)
                dest.parentFile?.mkdirs()
                raf.seek(e.dataOffset)
                dest.outputStream().buffered().use { out ->
                    if (e.originalSize == e.storedSize) {
                        var left = e.storedSize
                        while (left > 0) {
                            val r = raf.read(copyBuf, 0, minOf(copyBuf.size.toLong(), left).toInt())
                            if (r <= 0) break
                            out.write(copyBuf, 0, r)
                            left -= r
                        }
                    } else {
                        // aPLib chunk-compressed EVB stream
                        val chunksBlkSize = readUInt32LE(raf).toInt()
                        raf.skipBytes(4)
                        val metaLen = (chunksBlkSize - 8).coerceAtLeast(0)
                        val metaBytes = ByteArray(metaLen)
                        raf.readFully(metaBytes)
                        val metaBb = ByteBuffer.wrap(metaBytes).order(ByteOrder.LITTLE_ENDIAN)
                        val chunkSizes = mutableListOf<Int>()
                        var wi = 0
                        while (wi * 4 + 4 <= metaLen) {
                            val v = metaBb.getInt(wi * 4)
                            if (wi % 3 == 0 && v > 0) chunkSizes.add(v)
                            wi++
                        }
                        var dataLeft = (e.storedSize - chunksBlkSize).coerceAtLeast(0L)
                        for (cSize in chunkSizes) {
                            if (dataLeft <= 0) break
                            val toRead = minOf(cSize.toLong(), dataLeft).toInt()
                            val compressed = ByteArray(toRead)
                            raf.readFully(compressed)
                            dataLeft -= toRead
                            out.write(aplibDecompress(compressed))
                        }
                    }
                }
                count++
            }
            count
        }
    }.getOrDefault(0)

    /**
     * Pure-Kotlin standard aPLib (Joergen Ibsen) bitstream decompressor for compressed EVB chunks.
     */
    internal fun aplibDecompress(src: ByteArray): ByteArray {
        if (src.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream(src.size * 2)
        var srcIdx = 0
        var tag = 0
        var bitCount = 0

        fun readByte(): Int = if (srcIdx < src.size) src[srcIdx++].toInt() and 0xFF else 0
        fun getBit(): Int {
            if (bitCount == 0) {
                tag = readByte()
                bitCount = 8
            }
            val bit = (tag ushr 7) and 1
            tag = (tag shl 1) and 0xFF
            bitCount--
            return bit
        }
        fun getGamma(): Int {
            var res = 1
            do {
                res = (res shl 1) or getBit()
            } while (getBit() != 0)
            return res
        }

        // First byte is always literal
        val buf = ArrayList<Byte>(src.size * 2)
        buf.add(readByte().toByte())

        var r0 = -1
        var lwm = 0
        while (srcIdx <= src.size) {
            if (getBit() != 0) {
                if (getBit() != 0) {
                    if (getBit() != 0) {
                        // 111: 4-bit short offset or literal 0
                        var offs = 0
                        repeat(4) { offs = (offs shl 1) or getBit() }
                        if (offs != 0) {
                            val pos = buf.size - offs
                            buf.add(if (pos in buf.indices) buf[pos] else 0)
                        } else {
                            buf.add(0)
                        }
                        lwm = 0
                    } else {
                        // 110: 7-bit short match (len 2 or 3)
                        val b = readByte()
                        val offs = b ushr 1
                        if (offs == 0) break // End of stream
                        val len = 2 + (b and 1)
                        repeat(len) {
                            val pos = buf.size - offs
                            buf.add(if (pos in buf.indices) buf[pos] else 0)
                        }
                        r0 = offs
                        lwm = 1
                    }
                } else {
                    // 10: gamma match
                    var offs = getGamma()
                    if (lwm == 0 && offs == 2) {
                        val len = getGamma()
                        repeat(len) {
                            val pos = buf.size - r0
                            buf.add(if (pos in buf.indices) buf[pos] else 0)
                        }
                    } else {
                        offs -= if (lwm == 0) 3 else 2
                        offs = (offs shl 8) or readByte()
                        var len = getGamma()
                        if (offs >= 32000) len++
                        if (offs >= 1280) len++
                        if (offs < 128) len += 2
                        repeat(len) {
                            val pos = buf.size - offs
                            buf.add(if (pos in buf.indices) buf[pos] else 0)
                        }
                        r0 = offs
                    }
                    lwm = 1
                }
            } else {
                // 0: literal byte
                if (srcIdx >= src.size) break
                buf.add(readByte().toByte())
                lwm = 0
            }
        }
        val result = ByteArray(buf.size)
        for (i in buf.indices) result[i] = buf[i]
        return result
    }

    private fun readUInt32LE(raf: RandomAccessFile): Long {
        val b = ByteArray(4)
        raf.readFully(b)
        return readUInt32LE(b, 0)
    }

    private fun readUInt32LE(b: ByteArray, off: Int): Long {
        return (b[off].toLong() and 0xFF) or
            ((b[off + 1].toLong() and 0xFF) shl 8) or
            ((b[off + 2].toLong() and 0xFF) shl 16) or
            ((b[off + 3].toLong() and 0xFF) shl 24)
    }

    private fun readUtf16LeNullTerminated(raf: RandomAccessFile): String? {
        val out = ByteArrayOutputStream(64)
        var count = 0
        while (count < 1024) {
            val lo = raf.read()
            val hi = raf.read()
            if (lo < 0 || hi < 0) return null
            if (lo == 0 && hi == 0) break
            out.write(lo)
            out.write(hi)
            count++
        }
        return String(out.toByteArray(), Charsets.UTF_16LE)
    }

    private fun sanitizeRelPath(raw: String): String? {
        val clean = raw.replace('\\', '/').trim().trimStart('/')
        if (clean.isEmpty()) return null
        val parts = clean.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return null
        return parts.joinToString("/")
    }
}
