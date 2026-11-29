package com.rpgforge.module.godot4

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Resolves a Godot game's playable `.pck` file or `project.godot` directory.
 * If the PC game is a single self-contained `.exe` with an appended `GDPC` pack at the tail,
 * extracts the clean `.pck` payload once into app cache so `--main-pack` loads it cleanly on Android.
 */
object GodotPackExtractor {
    private val MAGIC = byteArrayOf('G'.code.toByte(), 'D'.code.toByte(), 'P'.code.toByte(), 'C'.code.toByte())

    sealed interface LaunchTarget {
        data class MainPack(val pckPath: String) : LaunchTarget
        data class ProjectDir(val dirPath: String) : LaunchTarget
        data class Error(val reason: String) : LaunchTarget
    }

    fun resolveTarget(context: Context, gameDirPath: String, entryFilePath: String): LaunchTarget {
        val entry = File(entryFilePath)
        val dir = File(gameDirPath)

        // 1. Direct .pck file
        if (entry.isFile && entry.name.endsWith(".pck", ignoreCase = true)) {
            return LaunchTarget.MainPack(entry.absolutePath)
        }

        // 2. Sibling .pck inside game folder
        if (dir.isDirectory) {
            dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".pck", ignoreCase = true) }?.let { pck ->
                return LaunchTarget.MainPack(pck.absolutePath)
            }
        }

        // 3. Direct project.godot folder
        if (entry.isFile && entry.name.equals("project.godot", ignoreCase = true)) {
            return LaunchTarget.ProjectDir(entry.parentFile?.absolutePath ?: dir.absolutePath)
        }
        if (dir.isDirectory && File(dir, "project.godot").isFile) {
            return LaunchTarget.ProjectDir(dir.absolutePath)
        }

        // 4. Embedded GDPC pack inside Windows .exe / Linux .x86_64 executable
        val exeFile = when {
            entry.isFile -> entry
            dir.isDirectory -> dir.listFiles()?.firstOrNull {
                it.isFile && (it.name.endsWith(".exe", ignoreCase = true) || it.name.endsWith(".x86_64", ignoreCase = true))
            }
            else -> null
        } ?: return LaunchTarget.Error("No Godot .pck, project.godot, or embedded PCK executable found in $gameDirPath")

        val extracted = extractEmbeddedPck(context, exeFile)
            ?: return LaunchTarget.Error("Executable ${exeFile.name} does not contain a valid GDPC pack.")
        return LaunchTarget.MainPack(extracted.absolutePath)
    }

    private fun extractEmbeddedPck(context: Context, exeFile: File): File? {
        if (!exeFile.isFile || exeFile.length() < 32L) return null
        return runCatching {
            RandomAccessFile(exeFile, "r").use { raf ->
                val len = raf.length()
                val footer = ByteArray(12)
                raf.seek(len - 12L)
                raf.readFully(footer)
                if (!hasMagic(footer, 8)) return@use null

                val pckSize = ByteBuffer.wrap(footer, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long
                if (pckSize <= 20L || pckSize > len - 12L) return@use null

                val pckStart = len - 12L - pckSize
                val head = ByteArray(4)
                raf.seek(pckStart)
                raf.readFully(head)
                if (!hasMagic(head, 0)) return@use null

                val cacheDir = File(context.cacheDir, "rf_godot_packs").apply { mkdirs() }
                val key = "${exeFile.name.hashCode().toUInt().toString(16)}_${exeFile.length()}_${exeFile.lastModified()}"
                val outPck = File(cacheDir, "$key.pck")
                if (outPck.isFile && outPck.length() == pckSize) return@use outPck

                val tmp = File(cacheDir, "$key.pck.tmp")
                raf.seek(pckStart)
                FileOutputStream(tmp).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    var remaining = pckSize
                    while (remaining > 0L) {
                        val toRead = minOf(buf.size.toLong(), remaining).toInt()
                        val n = raf.read(buf, 0, toRead)
                        if (n <= 0) break
                        fos.write(buf, 0, n)
                        remaining -= n
                    }
                }
                if (outPck.exists()) outPck.delete()
                tmp.renameTo(outPck)
                outPck
            }
        }.getOrNull()
    }

    private fun hasMagic(buf: ByteArray, offset: Int): Boolean =
        buf[offset] == MAGIC[0] && buf[offset + 1] == MAGIC[1] && buf[offset + 2] == MAGIC[2] && buf[offset + 3] == MAGIC[3]
}
