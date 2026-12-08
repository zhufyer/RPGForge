package com.rpgforge.app.engine.web

import java.io.File
import java.io.InputStream
import org.json.JSONObject
import org.json.JSONArray

/**
 * RPG Maker MV / MZ "encryption" support — implemented from the real core scripts.
 *
 * ### What the engine actually stores
 * MV `Decrypter.decryptArrayBuffer()` (rpg_core/Decrypter.js) and MZ
 * `Utils.decryptArrayBuffer()` (rmmz_core.js) do *not* swap a plain header for a PNG
 * signature. The file layout is:
 *
 * ```
 * [ 16-byte signature "52 50 47 4D 56 00 00 00 00 03 01 00 00 00 00 00" ]  ("RPGMV"...)
 * [ payload: the XOR of the real asset's first 16 bytes with the key ]    16 bytes
 * [ rest of the real asset, unmodified ]
 * ```
 *
 * so decryption is: verify signature → drop it → XOR the first 16 payload bytes with the
 * `encryptionKey` from `data/System.json` (2 hex chars per byte) → you have the real file.
 *
 * ### Why we do it in the HTTP layer
 * MV asks for `x.png` and rewrites it to `x.rpgmvp`; MZ asks for `x.png_`. Both expect the
 * engine to XHR the encrypted bytes and decrypt them in JS. Any of these break that path:
 * a `Decrypter` removed by a deploy/anti-tamper tool, `Utils.hasEncryptedImages()` left
 * false in a hand-edited `System.json`, a tampered `files.js`, or an MV game whose
 * `plugins.js` loads before the key is set. Serving decrypted bytes with the right
 * `Content-Type` makes the engine's own path irrelevant — and if the engine *does*
 * decrypt successfully we simply never see its request, so nothing is double-decrypted
 * (the signature is only accepted once).
 */
object RpgMakerCrypto {

    /** MV: .rpgmvp/.rpgmvo/.rpgmvm — value is the real extension. */
    private val MV_ENCRYPTED = mapOf(
        "rpgmvp" to "png",
        "rpgmvo" to "ogg",
        "rpgmvm" to "m4a"
    )

    /** MZ: appends an underscore — x.png_ / x.ogg_ / x.m4a_. */
    private val MZ_ENCRYPTED = mapOf(
        "png_" to "png",
        "ogg_" to "ogg",
        "m4a_" to "m4a",
        "webm_" to "webm",
        "wav_" to "wav"
    )

    private val SIGNATURE = byteArrayOf(
        0x52, 0x50, 0x47, 0x4D, 0x56, 0x00, 0x00, 0x00,
        0x00, 0x03, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00
    )

    const val HEADER_LENGTH = 16

    /** Real extension for an encrypted asset name, or null if the name is not encrypted. */
    fun decryptedExtension(fileName: String): String? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return MV_ENCRYPTED[ext] ?: MZ_ENCRYPTED[ext]
    }

    fun isEncryptedName(fileName: String): Boolean = decryptedExtension(fileName) != null

    /** True when [header] is the RPGMV signature block. */
    fun hasSignature(header: ByteArray): Boolean {
        if (header.size < HEADER_LENGTH) return false
        for (i in SIGNATURE.indices) if (header[i] != SIGNATURE[i]) return false
        return true
    }

    /**
     * Decrypts a *whole* encrypted file into memory: verifies the signature, drops it and
     * restores the first 16 payload bytes. Returns null when the signature is absent or the
     * key is unusable — callers then serve the raw file and let the engine try.
     *
     * Assets are at most a few MB (an MV/MZ picture or a short BGM), so reading them whole is
     * cheap and avoids a streaming mistake: the 16 restored bytes must precede the remainder.
     */
    fun decryptLossless(input: InputStream, key: ByteArray): InputStream? {
        if (key.size < HEADER_LENGTH) return null
        val all = input.use { it.readBytes() }
        // needs the 16-byte signature *plus* the 16 obfuscated bytes it protects
        if (all.size <= HEADER_LENGTH * 2) return null
        val header = all.copyOfRange(0, HEADER_LENGTH)
        if (!hasSignature(header)) return null
        val restored = ByteArray(HEADER_LENGTH)
        for (i in 0 until HEADER_LENGTH) {
            restored[i] = (all[HEADER_LENGTH + i].toInt() xor key[i].toInt()).toByte()
        }
        val out = java.io.ByteArrayOutputStream(all.size)
        out.write(restored)
        out.write(all, HEADER_LENGTH * 2, all.size - HEADER_LENGTH * 2)
        return java.io.ByteArrayInputStream(out.toByteArray())
    }

    /** Reads `encryptionKey` (32 hex chars) from data/System.json. */
    fun readKey(rootDir: File): ByteArray? {
        for (f in systemJsonCandidates(rootDir)) {
            if (!f.isFile) continue
            val raw = runCatching {
                JSONObject(stripBom(f.readText(Charsets.UTF_8))).optString("encryptionKey", "").trim()
            }.getOrNull() ?: continue
            parseKey(raw)?.let { return it }
        }
        return null
    }

    fun parseKey(raw: String): ByteArray? {
        if (raw.length < 32) return null
        return runCatching { ByteArray(16) { i -> raw.substring(i * 2, i * 2 + 2).toInt(16).toByte() } }.getOrNull()
    }

    /** True when the project actually shipped encrypted assets. */
    fun isEncryptedProject(rootDir: File): Boolean {
        val data = dataDir(rootDir) ?: return false
        return data.listFiles()?.any { isEncryptedName(it.name) } == true
    }

    private fun dataDir(rootDir: File): File? =
        File(rootDir, "data").takeIf { it.isDirectory }
            ?: File(rootDir, "www/data").takeIf { it.isDirectory }

    private fun systemJsonCandidates(rootDir: File): List<File> = listOf(
        File(rootDir, "data/System.json"),
        File(rootDir, "www/data/System.json"),
        File(rootDir, "data/system.json"),
        File(rootDir, "www/data/system.json")
    )

    fun stripBom(text: String): String =
        if (text.isNotEmpty() && text[0] == '\uFEFF') text.substring(1) else text

    // ---------------------------------------------------------------------
    // System.json normalisation
    // ---------------------------------------------------------------------

    /**
     * MZ `Scene_Boot.loadGameFonts()` reads `$dataSystem.advanced.mainFontFilename`
     * unconditionally, and `setEncryptionInfo()` reads `hasEncryptedImages` /
     * `hasEncryptedAudio` / `encryptionKey`. A `System.json` written by an older MZ build,
     * or round-tripped through a converter/deploy tool, often has no `advanced` block at
     * all — which aborts the boot sequence with a bare `TypeError` and a black screen.
     *
     * We patch the JSON on the way out so the engine always sees a complete object, and we
     * report what was missing instead of hiding it.
     */
    fun normalizeSystemJson(text: String, isMz: Boolean, encrypted: Boolean, key: ByteArray?): String {
        val obj = runCatching { JSONObject(stripBom(text)) }.getOrNull() ?: return text
        var changed = false

        if (isMz) {
            val adv = obj.optJSONObject("advanced")
            if (adv == null) {
                val defaults = JSONObject()
                    .put("gameId", 0)
                    .put("screenWidth", obj.optInt("screenWidth", 816))
                    .put("screenHeight", obj.optInt("screenHeight", 624))
                    .put("mainFontFilename", "")
                    .put("numberFontFilename", "")
                    .put("fallbackFonts", "")
                    .put("fontSize", 26)
                    .put("screenScale", 1.0)
                    .put("windowOpacity", 1.0)
                obj.put("advanced", defaults)
                changed = true
                normalizedNotes += "advanced:block-missing"
            } else {
                for (p in listOf(
                    "mainFontFilename" to "",
                    "numberFontFilename" to "",
                    "fallbackFonts" to ""
                )) {
                    if (!adv.has(p.first)) {
                        adv.put(p.first, p.second)
                        changed = true
                        normalizedNotes += "advanced:${p.first}-missing"
                    }
                }
                if (!adv.has("fontSize")) { adv.put("fontSize", 26); changed = true }
                if (!adv.has("screenWidth")) { adv.put("screenWidth", obj.optInt("screenWidth", 816)); changed = true }
                if (!adv.has("screenHeight")) { adv.put("screenHeight", obj.optInt("screenHeight", 624)); changed = true }
            }
        }

        if (!obj.has("encryptionKey")) {
            obj.put("encryptionKey", if (encrypted && key != null) hex(key) else "")
            changed = true
            normalizedNotes += "encryptionKey:missing"
        }
        if (!obj.has("hasEncryptedImages")) {
            obj.put("hasEncryptedImages", encrypted)
            changed = true
            normalizedNotes += "hasEncryptedImages:missing"
        }
        if (!obj.has("hasEncryptedAudio")) {
            obj.put("hasEncryptedAudio", encrypted)
            changed = true
            normalizedNotes += "hasEncryptedAudio:missing"
        }
        if (!obj.has("gameTitle")) {
            obj.put("gameTitle", "RPG Maker Game")
            changed = true
        }
        return if (changed) obj.toString() else text
    }

    private val normalizedNotes = java.util.Collections.synchronizedList(mutableListOf<String>())

    fun takeNormalizationNotes(): List<String> = synchronized(normalizedNotes) {
        val copy = normalizedNotes.toList()
        normalizedNotes.clear()
        copy
    }

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    /** Pretty-prints a plugin list for the diagnostics panel. */
    fun describePlugins(pluginsJson: String): String {
        val arr = runCatching { JSONArray(pluginsJson) }.getOrNull() ?: return "plugins.js unreadable"
        val enabled = (0 until arr.length()).mapNotNull { i ->
            val p = arr.optJSONObject(i) ?: return@mapNotNull null
            if (p.optBoolean("status", false)) p.optString("name") else null
        }
        return if (enabled.isEmpty()) "no plugins enabled" else enabled.joinToString(", ")
    }
}
