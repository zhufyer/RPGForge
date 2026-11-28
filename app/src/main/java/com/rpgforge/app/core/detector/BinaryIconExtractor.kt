package com.rpgforge.app.core.detector

import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Zero-dependency, spec-compliant Windows `.ico` & PE Executable (`Game.exe`) Icon Extractor.
 * Supports:
 *  - PE32 (32-bit) & PE32+ (64-bit) executables (`RT_ICON` resource type = 3)
 *  - Stand-alone `.ico` files (`ICONDIR` + `ICONDIRENTRY`)
 *  - Embedded PNG icons (128x128 / 256x256 modern NW.js / MV / MZ icons)
 *  - Classic DIB (`BITMAPINFOHEADER`) icons: 32-bit BGRA, 24-bit BGR + AND mask, 8-bit & 4-bit palette + AND mask
 *    (used by RPG Maker 2000, 2003, XP, VX, VX Ace, and Windows MV/MZ `Game.exe`)
 */
object BinaryIconExtractor {

    private val PNG_SIG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun extractBestIconToCache(sourceFile: File, cacheDir: File): File? {
        if (!sourceFile.exists() || !sourceFile.isFile || !sourceFile.canRead()) return null
        if (!cacheDir.exists()) cacheDir.mkdirs()

        val key = sha256Short("${sourceFile.absolutePath}:${sourceFile.length()}:${sourceFile.lastModified()}")
        val outFile = File(cacheDir, "icon_$key.png")
        if (outFile.exists() && outFile.length() > 64) return outFile

        val ext = sourceFile.extension.lowercase()
        val ok = when (ext) {
            "ico" -> extractFromIco(sourceFile, outFile)
            "exe", "dll" -> extractFromPeExecutable(sourceFile, outFile)
            else -> false
        }
        return if (ok && outFile.exists() && outFile.length() > 64) outFile else null
    }

    /**
     * Parses a Windows `.ico` file and writes the highest-resolution icon as PNG.
     */
    fun extractFromIco(icoFile: File, outPngFile: File): Boolean = runCatching {
        val bytes = icoFile.readBytes()
        if (bytes.size < 22) return false
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        val reserved = buf.short.toInt() and 0xFFFF
        val type = buf.short.toInt() and 0xFFFF
        val count = buf.short.toInt() and 0xFFFF
        if (reserved != 0 || type != 1 || count <= 0 || count > 128) return false

        var bestBlob: ByteArray? = null
        var bestScore = -1L

        for (i in 0 until count) {
            val entryOff = 6 + i * 16
            if (entryOff + 16 > bytes.size) break
            val rawW = bytes[entryOff].toInt() and 0xFF
            val rawH = bytes[entryOff + 1].toInt() and 0xFF
            val w = if (rawW == 0) 256 else rawW
            val h = if (rawH == 0) 256 else rawH
            val bpp = buf.getShort(entryOff + 6).toInt() and 0xFFFF
            val size = buf.getInt(entryOff + 8)
            val offset = buf.getInt(entryOff + 12)

            if (size <= 16 || offset < 0 || offset + size > bytes.size) continue
            val blob = bytes.copyOfRange(offset, offset + size)
            val isPng = startsWithPng(blob)
            val score = w.toLong() * h.toLong() * (if (isPng) 4L else 1L) * maxOf(bpp, 8).toLong()
            if (score > bestScore) {
                bestScore = score
                bestBlob = blob
            }
        }

        val chosen = bestBlob ?: return false
        writeIconPayloadAsPng(chosen, outPngFile)
    }.getOrDefault(false)

    /**
     * Parses a Windows PE32 / PE32+ executable (`Game.exe`, `RPG_RT.exe`) `.rsrc` tree
     * for `RT_ICON` (type 3) entries and writes the highest-resolution icon as PNG.
     */
    fun extractFromPeExecutable(exeFile: File, outPngFile: File): Boolean = runCatching {
        RandomAccessFile(exeFile, "r").use { raf ->
            val fileLen = raf.length()
            if (fileLen < 256 || fileLen > 512L * 1024L * 1024L) return false

            // 1. DOS Header ("MZ")
            if (readU16(raf, 0) != 0x5A4D) return false
            val peOffset = readU32(raf, 0x3C)
            if (peOffset <= 0 || peOffset + 24 >= fileLen) return false

            // 2. PE Signature ("PE\0\0")
            if (readU32(raf, peOffset) != 0x00004550L) return false

            val coffOff = peOffset + 4
            val numSections = readU16(raf, coffOff + 2)
            val optHeaderSize = readU16(raf, coffOff + 16)
            if (numSections <= 0 || numSections > 96 || optHeaderSize < 96) return false

            val optOff = coffOff + 20
            val optMagic = readU16(raf, optOff)
            // PE32 (0x10B): DataDirectories start at optOff + 96; PE32+ (0x20B): optOff + 112
            val dataDirBase = when (optMagic) {
                0x010B -> optOff + 96
                0x020B -> optOff + 112
                else -> return false
            }
            // Resource Table is DataDirectory[2] (each entry = 8 bytes: RVA + Size)
            val rsrcRva = readU32(raf, dataDirBase + 16)
            val rsrcSize = readU32(raf, dataDirBase + 20)
            if (rsrcRva == 0L || rsrcSize == 0L) return false

            // 3. Parse Section Table to map RVAs -> File Offsets
            data class Section(val vAddr: Long, val vSize: Long, val rawPtr: Long, val rawSize: Long)
            val sections = ArrayList<Section>(numSections)
            val secTableOff = optOff + optHeaderSize
            for (i in 0 until numSections) {
                val off = secTableOff + i * 40L
                if (off + 40 > fileLen) break
                val vSize = readU32(raf, off + 8)
                val vAddr = readU32(raf, off + 12)
                val rawSize = readU32(raf, off + 16)
                val rawPtr = readU32(raf, off + 20)
                sections.add(Section(vAddr, maxOf(vSize, rawSize), rawPtr, rawSize))
            }

            fun rvaToFileOffset(rva: Long): Long? {
                for (s in sections) {
                    if (rva >= s.vAddr && rva < s.vAddr + s.vSize) {
                        val delta = rva - s.vAddr
                        if (delta < s.rawSize) return s.rawPtr + delta
                    }
                }
                return null
            }

            val rsrcFileBase = rvaToFileOffset(rsrcRva) ?: return false

            // 4. Walk Resource Directory Level 1 -> find Type == 3 (RT_ICON)
            fun readDirEntries(dirOffset: Long): List<Pair<Long, Long>> {
                if (dirOffset < 0 || dirOffset + 16 > fileLen) return emptyList()
                val namedCount = readU16(raf, dirOffset + 12)
                val idCount = readU16(raf, dirOffset + 14)
                val total = (namedCount + idCount).coerceAtMost(256)
                val list = ArrayList<Pair<Long, Long>>(total)
                for (i in 0 until total) {
                    val eOff = dirOffset + 16 + i * 8L
                    if (eOff + 8 > fileLen) break
                    val nameOrId = readU32(raf, eOff)
                    val offsetToData = readU32(raf, eOff + 4)
                    list.add(nameOrId to offsetToData)
                }
                return list
            }

            val level1 = readDirEntries(rsrcFileBase)
            val rtIconEntry = level1.firstOrNull { (id, off) -> id == 3L && (off and 0x80000000L) != 0L }
                ?: return false
            val level2Off = rsrcFileBase + (rtIconEntry.second and 0x7FFFFFFFL)

            var bestBlob: ByteArray? = null
            var bestScore = -1L

            // Level 2: Icon IDs -> Level 3: Language entries -> Data entry
            for ((_, idSubOff) in readDirEntries(level2Off)) {
                if ((idSubOff and 0x80000000L) == 0L) continue
                val level3Off = rsrcFileBase + (idSubOff and 0x7FFFFFFFL)
                for ((_, dataEntryRel) in readDirEntries(level3Off)) {
                    if ((dataEntryRel and 0x80000000L) != 0L) continue
                    val dataEntryOff = rsrcFileBase + (dataEntryRel and 0x7FFFFFFFL)
                    if (dataEntryOff + 16 > fileLen) continue
                    val dataRva = readU32(raf, dataEntryOff)
                    val dataSize = readU32(raf, dataEntryOff + 4)
                    if (dataSize < 40 || dataSize > 4L * 1024L * 1024L) continue
                    val dataFileOff = rvaToFileOffset(dataRva) ?: continue
                    if (dataFileOff + dataSize > fileLen) continue

                    val blob = ByteArray(dataSize.toInt())
                    raf.seek(dataFileOff)
                    raf.readFully(blob)

                    val score = scoreIconPayload(blob)
                    if (score > bestScore) {
                        bestScore = score
                        bestBlob = blob
                    }
                }
            }

            val chosen = bestBlob ?: return false
            writeIconPayloadAsPng(chosen, outPngFile)
        }
    }.getOrDefault(false)

    private fun startsWithPng(blob: ByteArray): Boolean {
        if (blob.size < 24) return false
        for (i in PNG_SIG.indices) {
            if (blob[i] != PNG_SIG[i]) return false
        }
        return true
    }

    private fun scoreIconPayload(blob: ByteArray): Long {
        if (startsWithPng(blob)) {
            val bb = ByteBuffer.wrap(blob).order(ByteOrder.BIG_ENDIAN)
            val w = bb.getInt(16).coerceIn(1, 1024)
            val h = bb.getInt(20).coerceIn(1, 1024)
            return w.toLong() * h.toLong() * 128L
        }
        if (blob.size >= 40) {
            val bb = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN)
            val hdrSize = bb.getInt(0)
            if (hdrSize == 40) {
                val w = kotlin.math.abs(bb.getInt(4)).coerceIn(1, 512)
                val h = (kotlin.math.abs(bb.getInt(8)) / 2).coerceIn(1, 512)
                val bpp = (bb.getShort(14).toInt() and 0xFFFF).coerceIn(1, 32)
                return w.toLong() * h.toLong() * bpp.toLong()
            }
        }
        return -1L
    }

    private fun writeIconPayloadAsPng(blob: ByteArray, outPngFile: File): Boolean {
        outPngFile.parentFile?.mkdirs()
        // Case 1: Embedded PNG — write verbatim!
        if (startsWithPng(blob)) {
            outPngFile.writeBytes(blob)
            return true
        }
        // Case 2: Classic Windows DIB (`BITMAPINFOHEADER` + XOR pixels + 1-bit AND mask)
        val decoded = decodeDibToArgb(blob) ?: return false
        val (w, h, pixels) = decoded
        val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        return try {
            FileOutputStream(outPngFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Decodes a Windows ICO/RT_ICON DIB blob (32/24/8/4-bit) into top-down ARGB pixels.
     */
    internal fun decodeDibToArgb(blob: ByteArray): Triple<Int, Int, IntArray>? {
        if (blob.size < 40) return null
        val bb = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN)
        val hdrSize = bb.getInt(0)
        if (hdrSize < 40 || hdrSize > blob.size) return null

        val width = bb.getInt(4)
        val rawHeight = bb.getInt(8)
        val height = kotlin.math.abs(rawHeight) / 2
        val bpp = bb.getShort(14).toInt() and 0xFFFF
        val compression = bb.getInt(16)
        val colorsUsed = bb.getInt(32)

        if (width <= 0 || width > 512 || height <= 0 || height > 512) return null
        if (compression != 0 && compression != 3) return null

        val paletteCount = when {
            bpp <= 8 -> if (colorsUsed > 0) colorsUsed else (1 shl bpp)
            else -> 0
        }
        val paletteOffset = hdrSize
        val xorOffset = paletteOffset + paletteCount * 4
        val xorRowStride = ((width * bpp + 31) / 32) * 4
        val xorSize = xorRowStride * height
        if (xorOffset + xorSize > blob.size) return null

        val andOffset = xorOffset + xorSize
        val andRowStride = ((width + 31) / 32) * 4
        val hasAndMask = andOffset + andRowStride * height <= blob.size

        val palette = IntArray(paletteCount) { idx ->
            val pOff = paletteOffset + idx * 4
            val b = blob[pOff].toInt() and 0xFF
            val g = blob[pOff + 1].toInt() and 0xFF
            val r = blob[pOff + 2].toInt() and 0xFF
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val pixels = IntArray(width * height)
        var anyNonZeroAlpha = false

        for (y in 0 until height) {
            val srcRow = if (rawHeight > 0) (height - 1 - y) else y
            val rowOff = xorOffset + srcRow * xorRowStride
            val andRowOff = andOffset + srcRow * andRowStride

            for (x in 0 until width) {
                val isTransparentByAnd = if (hasAndMask) {
                    val maskByte = blob[andRowOff + (x ushr 3)].toInt() and 0xFF
                    ((maskByte ushr (7 - (x and 7))) and 1) == 1
                } else false

                val argb = when (bpp) {
                    32 -> {
                        val p = rowOff + x * 4
                        val b = blob[p].toInt() and 0xFF
                        val g = blob[p + 1].toInt() and 0xFF
                        val r = blob[p + 2].toInt() and 0xFF
                        val a = blob[p + 3].toInt() and 0xFF
                        if (a != 0) anyNonZeroAlpha = true
                        (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    24 -> {
                        val p = rowOff + x * 3
                        val b = blob[p].toInt() and 0xFF
                        val g = blob[p + 1].toInt() and 0xFF
                        val r = blob[p + 2].toInt() and 0xFF
                        val a = if (isTransparentByAnd) 0 else 0xFF
                        (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    8 -> {
                        val idx = blob[rowOff + x].toInt() and 0xFF
                        val rgb = if (idx < palette.size) palette[idx] and 0x00FFFFFF else 0
                        val a = if (isTransparentByAnd) 0 else 0xFF
                        (a shl 24) or rgb
                    }
                    4 -> {
                        val byteVal = blob[rowOff + (x ushr 1)].toInt() and 0xFF
                        val idx = if ((x and 1) == 0) (byteVal ushr 4) else (byteVal and 0x0F)
                        val rgb = if (idx < palette.size) palette[idx] and 0x00FFFFFF else 0
                        val a = if (isTransparentByAnd) 0 else 0xFF
                        (a shl 24) or rgb
                    }
                    else -> return null
                }
                pixels[y * width + x] = argb
            }
        }

        // Some legacy 32-bit ICOs store 0 in every alpha byte and rely on the AND mask
        if (bpp == 32 && !anyNonZeroAlpha && hasAndMask) {
            for (y in 0 until height) {
                val srcRow = if (rawHeight > 0) (height - 1 - y) else y
                val andRowOff = andOffset + srcRow * andRowStride
                for (x in 0 until width) {
                    val maskByte = blob[andRowOff + (x ushr 3)].toInt() and 0xFF
                    val transparent = ((maskByte ushr (7 - (x and 7))) and 1) == 1
                    val idx = y * width + x
                    pixels[idx] = (if (transparent) 0 else 0xFF000000.toInt()) or (pixels[idx] and 0x00FFFFFF)
                }
            }
        }

        return Triple(width, height, pixels)
    }

    private fun readU16(raf: RandomAccessFile, off: Long): Int {
        raf.seek(off)
        val b0 = raf.read()
        val b1 = raf.read()
        return (b0 and 0xFF) or ((b1 and 0xFF) shl 8)
    }

    private fun readU32(raf: RandomAccessFile, off: Long): Long {
        raf.seek(off)
        val b0 = raf.read().toLong() and 0xFF
        val b1 = raf.read().toLong() and 0xFF
        val b2 = raf.read().toLong() and 0xFF
        val b3 = raf.read().toLong() and 0xFF
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun sha256Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
