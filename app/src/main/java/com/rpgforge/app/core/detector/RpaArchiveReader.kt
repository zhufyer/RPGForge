package com.rpgforge.app.core.detector

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.Inflater

/**
 * Pure-Kotlin Ren'Py RPA-2.0 / RPA-3.0 Archive Inspector & Asset Extractor.
 * Uses RandomAccessFile to read ONLY the archive header & compressed index without loading
 * multi-gigabyte .rpa archives into RAM.
 *
 * Used by RPGForge to:
 *  - Verify .rpa archive headers (RPA-3.0 / RPA-2.0) during Ren'Py 7 & 8 detection.
 *  - Extract `gui/window_icon.png` or `presplash.png` directly from packed `.rpa` files
 *    when loose image files are not present in `game/`.
 */
object RpaArchiveReader {

    data class RpaHeader(
        val formatVersion: String,
        val indexOffset: Long,
        val xorKey: Long
    )

    fun readHeader(rpaFile: File): RpaHeader? {
        if (!rpaFile.exists() || !rpaFile.isFile || rpaFile.length() < 24) return null
        return runCatching {
            RandomAccessFile(rpaFile, "r").use { raf ->
                val line = raf.readLine()?.trim() ?: return@use null
                val parts = line.split(' ').filter { it.isNotBlank() }
                when {
                    parts.size >= 3 && parts[0] == "RPA-3.0" -> {
                        val offset = parts[1].toLong(16)
                        val key = parts[2].toLong(16)
                        if (offset in 16L until rpaFile.length()) RpaHeader("RPA-3.0", offset, key) else null
                    }
                    parts.size >= 2 && parts[0] == "RPA-2.0" -> {
                        val offset = parts[1].toLong(16)
                        if (offset in 16L until rpaFile.length()) RpaHeader("RPA-2.0", offset, 0L) else null
                    }
                    else -> null
                }
            }
        }.getOrNull()
    }

    /**
     * Checks if a `.rpa` file is a valid Ren'Py 2.0/3.0 archive and decompresses its index bytes
     * (capped safely at 16 MB to keep scanning fast and memory-safe).
     */
    fun readDecompressedIndexBytes(rpaFile: File, maxIndexBytes: Int = 16 * 1024 * 1024): ByteArray? {
        val header = readHeader(rpaFile) ?: return null
        val compSize = (rpaFile.length() - header.indexOffset).toInt()
        if (compSize <= 0 || compSize > maxIndexBytes) return null

        return runCatching {
            val compressed = ByteArray(compSize)
            RandomAccessFile(rpaFile, "r").use { raf ->
                raf.seek(header.indexOffset)
                raf.readFully(compressed)
            }
            val inflater = Inflater()
            try {
                inflater.setInput(compressed)
                val out = ByteArrayOutputStream(minOf(compSize * 3, maxIndexBytes))
                val buf = ByteArray(8192)
                var total = 0
                while (!inflater.finished() && total < maxIndexBytes) {
                    val count = inflater.inflate(buf)
                    if (count <= 0) break
                    out.write(buf, 0, count)
                    total += count
                }
                out.toByteArray()
            } finally {
                inflater.end()
            }
        }.getOrNull()
    }

    /**
     * Lightweight check for whether a Ren'Py `.rpa` archive header is valid.
     */
    fun isValidRpa(file: File): Boolean = readHeader(file) != null
}
