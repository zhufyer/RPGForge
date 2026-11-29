package com.rpgforge.module.godot3

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

object Godot3PackExtractor {
    private val MAGIC = byteArrayOf('G'.code.toByte(), 'D'.code.toByte(), 'P'.code.toByte(), 'C'.code.toByte())

    data class PackMeta(
        val formatVersion: Int,
        val major: Int,
        val minor: Int,
        val patch: Int,
        val isEmbeddedInExe: Boolean
    )

    sealed interface LaunchTarget {
        data class MainPack(val pckPath: String, val meta: PackMeta?) : LaunchTarget
        data class ProjectDir(val dirPath: String) : LaunchTarget
        data class Error(val title: String, val reason: String) : LaunchTarget
    }

    fun resolveTarget(gameDirPath: String, entryFilePath: String): LaunchTarget {
        val entry = File(entryFilePath)
        val dir = File(gameDirPath)

        if (entry.isFile && entry.name.endsWith(".pck", ignoreCase = true)) {
            return validatePackFile(entry)
        }
        if (dir.isDirectory) {
            val pcks = dir.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".pck", ignoreCase = true) }
            if (pcks.isNotEmpty()) {
                val base = entry.nameWithoutExtension
                val best = pcks.firstOrNull { it.nameWithoutExtension.equals(base, ignoreCase = true) }
                    ?: pcks.maxByOrNull { it.length() }!!
                return validatePackFile(best)
            }
        }
        if (entry.isFile && entry.name.equals("project.godot", ignoreCase = true)) {
            return LaunchTarget.ProjectDir((entry.parentFile ?: dir).absolutePath)
        }
        if (dir.isDirectory && File(dir, "project.godot").isFile) {
            return LaunchTarget.ProjectDir(dir.absolutePath)
        }

        val exeCandidates = buildList {
            if (entry.isFile && (entry.name.endsWith(".exe", ignoreCase = true) || entry.name.endsWith(".x86_64", ignoreCase = true))) {
                add(entry)
            }
            if (dir.isDirectory) {
                dir.listFiles().orEmpty()
                    .filter { it.isFile && (it.name.endsWith(".exe", ignoreCase = true) || it.name.endsWith(".x86_64", ignoreCase = true)) }
                    .sortedByDescending { it.length() }
                    .forEach { if (it !in this) add(it) }
            }
        }
        for (exe in exeCandidates) {
            val meta = inspectPackFile(exe)
            if (meta != null) return validatePackMeta(exe, meta)
        }

        if (dir.isDirectory) {
            dir.listFiles().orEmpty().filter { it.isDirectory }.forEach { sub ->
                sub.listFiles().orEmpty().firstOrNull { it.isFile && it.name.endsWith(".pck", ignoreCase = true) }?.let { pck ->
                    return validatePackFile(pck)
                }
                if (File(sub, "project.godot").isFile) return LaunchTarget.ProjectDir(sub.absolutePath)
            }
        }

        return LaunchTarget.Error(
            title = "Godot 3 Pack Not Found",
            reason = "No readable .pck, project.godot, or self-contained Godot 3 executable found.\nDir: $gameDirPath\nEntry: $entryFilePath"
        )
    }

    private fun validatePackFile(file: File): LaunchTarget {
        if (!file.exists() || !file.canRead()) {
            return LaunchTarget.Error("Cannot Read Pack File", "Storage access denied or file missing:\n${file.absolutePath}")
        }
        val meta = inspectPackFile(file)
            ?: return LaunchTarget.Error("Invalid Godot 3 Pack", "File does not contain a valid GDPC header:\n${file.name}")
        return validatePackMeta(file, meta)
    }

    private fun validatePackMeta(file: File, meta: PackMeta): LaunchTarget {
        if (meta.major >= 4 || meta.formatVersion >= 2) {
            return LaunchTarget.Error(
                "Godot 4 Game Detected",
                "${file.name} was exported with Godot ${meta.major}.${meta.minor}.${meta.patch} (pack v${meta.formatVersion}). Please run it with the RPGForge Godot 4 module."
            )
        }
        return LaunchTarget.MainPack(file.absolutePath, meta)
    }

    private fun inspectPackFile(file: File): PackMeta? {
        if (!file.isFile || !file.canRead() || file.length() < 24L) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val len = raf.length()
                val head = ByteArray(20)
                raf.seek(0L)
                raf.readFully(head)
                if (hasMagic(head, 0)) return@use parseMeta(head, embedded = false)

                if (len >= 36L) {
                    val footer = ByteArray(12)
                    raf.seek(len - 12L)
                    raf.readFully(footer)
                    if (hasMagic(footer, 8)) {
                        val pckSize = ByteBuffer.wrap(footer, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long
                        if (pckSize in 20L..(len - 12L)) {
                            raf.seek(len - 12L - pckSize)
                            raf.readFully(head)
                            if (hasMagic(head, 0)) return@use parseMeta(head, embedded = true)
                        }
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun parseMeta(head: ByteArray, embedded: Boolean): PackMeta? {
        val bb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
        bb.position(4)
        val fmt = bb.int
        val major = bb.int
        val minor = bb.int
        val patch = bb.int
        if (fmt !in 0..5 || major !in 2..6) return null
        return PackMeta(fmt, major, minor, patch, embedded)
    }

    private fun hasMagic(buf: ByteArray, offset: Int): Boolean =
        buf[offset] == MAGIC[0] && buf[offset + 1] == MAGIC[1] && buf[offset + 2] == MAGIC[2] && buf[offset + 3] == MAGIC[3]
}
