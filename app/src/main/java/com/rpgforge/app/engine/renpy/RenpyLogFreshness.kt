package com.rpgforge.app.engine.renpy

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Ren'Py writes traceback.txt/log.txt into the game directory. That directory is often shared
 * with JoiPlay, so old Python-2/3 tracebacks can otherwise be presented as the current RPGForge
 * failure. Fingerprint only the tail: the UI also only displays a bounded tail of these logs.
 */
internal object RenpyLogFreshness {
    private const val FINGERPRINT_TAIL_BYTES = 16 * 1024

    fun snapshot(file: File): String? = runCatching {
        if (!file.isFile) return null
        val length = file.length()
        val start = (length - FINGERPRINT_TAIL_BYTES).coerceAtLeast(0L)
        val tailSize = (length - start).toInt()
        val tail = ByteArray(tailSize)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            raf.readFully(tail)
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(tail)
            .joinToString("") { "%02x".format(it) }
        "$length:${file.lastModified()}:$digest"
    }.getOrNull()

    /** True when this log was created or changed after the pre-launch snapshot. */
    fun changedSinceSnapshot(file: File, before: Map<String, String?>): Boolean {
        val path = file.absolutePath
        if (!before.containsKey(path)) return true
        return snapshot(file) != before[path]
    }
}
