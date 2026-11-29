package com.rpgforge.app.core.detector

import com.rpgforge.app.core.model.EngineType
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class GodotPackInfo(
    val engineType: EngineType,
    val formatVersion: Int,
    val major: Int,
    val minor: Int,
    val patch: Int,
    val isEmbeddedInExe: Boolean,
    val pckStartOffset: Long,
    val pckByteLength: Long
)

/**
 * Zero-dependency binary inspector for Godot 3 & Godot 4 PCK packs (standalone `.pck` AND
 * self-contained PC `.exe` executables with appended `GDPC` footer).
 */
object GodotPckInspector {

    private val MAGIC = byteArrayOf('G'.code.toByte(), 'D'.code.toByte(), 'P'.code.toByte(), 'C'.code.toByte())

    fun inspectFile(file: File): GodotPackInfo? {
        if (!file.isFile || !file.canRead()) return null
        val len = file.length()
        if (len < 24L) return null

        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                // 1. Check standalone PCK header at offset 0
                val head = ByteArray(20)
                raf.seek(0L)
                raf.readFully(head)
                if (hasMagic(head, 0)) {
                    return@use parseHeader(head, isEmbedded = false, startOffset = 0L, byteLength = len)
                }

                // 2. Check embedded GDPC pack at tail of executable (.exe / .x86_64)
                val footer = ByteArray(12)
                raf.seek(len - 12L)
                raf.readFully(footer)
                if (!hasMagic(footer, 8)) return@use null

                val pckSize = ByteBuffer.wrap(footer, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long
                if (pckSize <= 20L || pckSize > len - 12L) return@use null

                val pckStart = len - 12L - pckSize
                raf.seek(pckStart)
                raf.readFully(head)
                if (!hasMagic(head, 0)) return@use null

                parseHeader(head, isEmbedded = true, startOffset = pckStart, byteLength = pckSize)
            }
        }.getOrNull()
    }

    fun inspectProjectGodot(file: File): Pair<EngineType, String?>? {
        if (!file.isFile || !file.canRead()) return null
        return runCatching {
            val text = file.inputStream().use { inp ->
                val buf = ByteArray(12 * 1024)
                val n = inp.read(buf)
                if (n > 0) String(buf, 0, n, Charsets.UTF_8) else ""
            }
            val cfgVer = Regex("""config_version\s*=\s*(\d+)""").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val title = Regex("""config/name\s*=\s*"([^"\r\n]+)"""").find(text)?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.isNotBlank() }
            val engine = when {
                cfgVer != null && cfgVer >= 5 -> EngineType.GODOT_4
                cfgVer != null && cfgVer == 4 -> EngineType.GODOT_3
                text.contains("godot_4", ignoreCase = true) || text.contains("4.0") || text.contains("4.1") ||
                    text.contains("4.2") || text.contains("4.3") || text.contains("4.4") || text.contains("4.5") -> EngineType.GODOT_4
                else -> EngineType.GODOT_3
            }
            engine to title
        }.getOrNull()
    }

    private fun parseHeader(
        head: ByteArray,
        isEmbedded: Boolean,
        startOffset: Long,
        byteLength: Long
    ): GodotPackInfo? {
        val bb = ByteBuffer.wrap(head, 4, 16).order(ByteOrder.LITTLE_ENDIAN)
        val fmtVer = bb.int
        val major = bb.int
        val minor = bb.int
        val patch = bb.int
        if (fmtVer !in 1..4) return null
        if (major !in 2..5) return null

        val engineType = if (major >= 4 || fmtVer >= 2) EngineType.GODOT_4 else EngineType.GODOT_3
        return GodotPackInfo(
            engineType = engineType,
            formatVersion = fmtVer,
            major = major,
            minor = minor,
            patch = patch,
            isEmbeddedInExe = isEmbedded,
            pckStartOffset = startOffset,
            pckByteLength = byteLength
        )
    }

    private fun hasMagic(buf: ByteArray, offset: Int): Boolean =
        buf[offset] == MAGIC[0] &&
            buf[offset + 1] == MAGIC[1] &&
            buf[offset + 2] == MAGIC[2] &&
            buf[offset + 3] == MAGIC[3]
}
