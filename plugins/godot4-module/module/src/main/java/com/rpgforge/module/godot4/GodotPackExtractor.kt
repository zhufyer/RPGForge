package com.rpgforge.module.godot4

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Resolves and validates a Godot 4 `.pck`, self-contained `.exe` (tail `GDPC` footer — passed
 * directly to Godot 4's native `PackedSourcePCK::try_open_pack` so `file_base` offsets remain
 * 100% intact with zero copying), or unpacked `project.godot` directory.
 */
object BundleCompat {
    /** Engine version bundled in this module (set at build time from -PgodotEngineLabel). */
    val ENGINE_LABEL: String = BuildConfig.GODOT_ENGINE_LABEL

    /** Highest Godot 4 minor whose packs this runtime can load (-PgodotMaxMinor). */
    val MAX_MINOR: Int = BuildConfig.GODOT_MAX_MINOR

    /**
     * True when the embedded runtime is our own template built with
     * `disable_path_overrides=no`, i.e. the 4.6+ "external --main-pack" lock was compiled
     * out. Then a 4.7 pack runs fine and refusing it would be a false negative.
     */
    val UNRESTRICTED: Boolean = BuildConfig.GODOT_UNRESTRICTED
}

object GodotPackExtractor {
    private val MAGIC = byteArrayOf('G'.code.toByte(), 'D'.code.toByte(), 'P'.code.toByte(), 'C'.code.toByte())

    data class PackMeta(
        val formatVersion: Int,
        val major: Int,
        val minor: Int,
        val patch: Int,
        val encryptedDirectory: Boolean,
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

        // 1. Direct .pck file
        if (entry.isFile && entry.name.endsWith(".pck", ignoreCase = true)) {
            return validatePackFile(entry)
        }

        // 2. Sibling .pck inside game folder (prefer matching basename of entryFile if any)
        if (dir.isDirectory) {
            val children = dir.listFiles().orEmpty()
            val pcks = children.filter { it.isFile && it.name.endsWith(".pck", ignoreCase = true) }
            if (pcks.isNotEmpty()) {
                val base = entry.nameWithoutExtension
                val best = pcks.firstOrNull { it.nameWithoutExtension.equals(base, ignoreCase = true) }
                    ?: pcks.maxByOrNull { it.length() }!!
                return validatePackFile(best)
            }
        }

        // 3. Direct project.godot folder
        if (entry.isFile && entry.name.equals("project.godot", ignoreCase = true)) {
            val projDir = entry.parentFile ?: dir
            return LaunchTarget.ProjectDir(projDir.absolutePath)
        }
        if (dir.isDirectory && File(dir, "project.godot").isFile) {
            return LaunchTarget.ProjectDir(dir.absolutePath)
        }

        // 4. Self-contained executable (.exe / .x86_64) with embedded GDPC footer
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
            if (meta != null) {
                return validatePackMeta(exe, meta)
            }
        }

        // 5. Fallback: search 1 subfolder deep for .pck or project.godot
        if (dir.isDirectory) {
            dir.listFiles().orEmpty().filter { it.isDirectory }.forEach { sub ->
                sub.listFiles().orEmpty().firstOrNull { it.isFile && it.name.endsWith(".pck", ignoreCase = true) }?.let { pck ->
                    return validatePackFile(pck)
                }
                if (File(sub, "project.godot").isFile) {
                    return LaunchTarget.ProjectDir(sub.absolutePath)
                }
            }
        }

        return LaunchTarget.Error(
            title = "Godot Pack Not Found",
            reason = "No readable .pck, project.godot, or self-contained Godot executable found.\nDir: $gameDirPath\nEntry: $entryFilePath"
        )
    }

    private fun validatePackFile(file: File): LaunchTarget {
        if (!file.exists() || !file.canRead()) {
            return LaunchTarget.Error(
                title = "Cannot Read Pack File",
                reason = "Storage access denied or file missing:\n${file.absolutePath}"
            )
        }
        val meta = inspectPackFile(file)
            ?: return LaunchTarget.Error(
                title = "Invalid Godot Pack",
                reason = "File does not contain a valid GDPC header:\n${file.name}"
            )
        return validatePackMeta(file, meta)
    }

    private fun validatePackMeta(file: File, meta: PackMeta): LaunchTarget {
        if (meta.encryptedDirectory) {
            return LaunchTarget.Error(
                title = "Encrypted Godot PCK",
                reason = "${file.name} uses AES-256 encrypted directory headers (Godot ${meta.major}.${meta.minor}.${meta.patch}). Encrypted commercial packs require the original developer's encryption key."
            )
        }
        if (meta.major == 3 || meta.formatVersion == 1) {
            return LaunchTarget.Error(
                title = "Godot 3 Game Detected",
                reason = "${file.name} was exported with Godot ${meta.major}.${meta.minor}.${meta.patch} (pack v${meta.formatVersion}). Please run it with the RPGForge Godot 3 module."
            )
        }
        // Version gate.
        //
        // With the OFFICIAL 4.5.2 AAR the engine itself aborts on a newer pack, and the
        // 4.6+ stock templates refuse an external --main-pack outright, so refusing early
        // with an explanation is the honest answer.
        //
        // With OUR template (UNRESTRICTED) there is no such lock: 4.6.x and 4.7.x packs
        // load, so the gate must not invent a limit. Anything the runtime turns out not to
        // understand will surface as the engine's own error, which is more useful than a
        // dialog that blocks a game which would have run.
        val overLimit = isOverLimit(meta.major, meta.minor, BundleCompat.MAX_MINOR)
        if (overLimit) {
            // Kept for both branches: on an unrestricted build it is logged instead of shown.
            val reason = if (BundleCompat.UNRESTRICTED) {
                "${file.name} was exported with Godot ${meta.major}.${meta.minor}.${meta.patch} " +
                    "and this module embeds ${BundleCompat.ENGINE_LABEL} (custom template, " +
                    "external packs allowed up to 4.${BundleCompat.MAX_MINOR}).\n\n" +
                    "The runtime will try to load it, but a pack from a newer engine can fail " +
                    "inside Godot itself."
            } else {
                "${file.name} was exported with Godot ${meta.major}.${meta.minor}.${meta.patch}, " +
                    "but this module embeds the official Godot ${BundleCompat.ENGINE_LABEL} runtime, " +
                    "which refuses packs newer than 4.${BundleCompat.MAX_MINOR}.\n\n" +
                    "Install the RPGForge Godot 4 module built from the custom template, or ask " +
                    "the developer to export the game as an APK."
            }
            if (BundleCompat.UNRESTRICTED) {
                // Try it. The engine gets the final word.
                android.util.Log.w(
                    "RPGForgeGodot4",
                    "pack ${meta.major}.${meta.minor}.${meta.patch} on runtime " +
                        "${BundleCompat.ENGINE_LABEL}: $reason"
                )
            } else {
                return LaunchTarget.Error(
                    title = "Godot ${meta.major}.${meta.minor} Game Not Supported",
                    reason = reason
                )
            }
        }
        return LaunchTarget.MainPack(file.absolutePath, meta)
    }

    /**
     * Pure version gate, kept separate so it can be reasoned about (and unit tested) without
     * Android. A pack is "over limit" only when its engine is newer than the runtime can be
     * expected to load: anything in 4.x up to [maxMinor]. 3.x is handled earlier as a
     * Godot 3 game, so it is never "over limit" here.
     */
    fun isOverLimit(packMajor: Int, packMinor: Int, maxMinor: Int): Boolean {
        if (packMajor > 4) return true
        if (packMajor == 4) return packMinor > maxMinor
        return false
    }

    fun inspectPackFile(file: File): PackMeta? {
        if (!file.isFile || !file.canRead() || file.length() < 28L) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val len = raf.length()
                val head = ByteArray(24)
                raf.seek(0L)
                raf.readFully(head)
                if (hasMagic(head, 0)) {
                    return@use parseMeta(head, embedded = false)
                }

                // Check tail GDPC footer (self-contained PC executable)
                if (len >= 40L) {
                    val footer = ByteArray(12)
                    raf.seek(len - 12L)
                    raf.readFully(footer)
                    if (hasMagic(footer, 8)) {
                        val pckSize = ByteBuffer.wrap(footer, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long
                        if (pckSize in 24L..(len - 12L)) {
                            val start = len - 12L - pckSize
                            raf.seek(start)
                            raf.readFully(head)
                            if (hasMagic(head, 0)) {
                                return@use parseMeta(head, embedded = true)
                            }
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
        val flags = bb.int
        if (fmt !in 0..5 || major !in 2..6) return null
        val encrypted = fmt >= 2 && (flags and 1) != 0
        return PackMeta(fmt, major, minor, patch, encrypted, embedded)
    }

    private fun hasMagic(buf: ByteArray, offset: Int): Boolean =
        buf[offset] == MAGIC[0] && buf[offset + 1] == MAGIC[1] && buf[offset + 2] == MAGIC[2] && buf[offset + 3] == MAGIC[3]
}
