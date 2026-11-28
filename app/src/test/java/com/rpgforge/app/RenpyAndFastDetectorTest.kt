package com.rpgforge.app

import com.rpgforge.app.core.detector.GameDetector
import com.rpgforge.app.core.detector.RpaArchiveReader
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.engine.web.CaseInsensitiveVfs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.Deflater

class RenpyAndFastDetectorTest {

    @Test
    fun detectsRenpy8AndRenpy7WithTitleAndIcon() {
        val root = Files.createTempDirectory("rpgforge_renpy_test").toFile()
        try {
            // 1. Synthetic Ren'Py 8 game (Python 3 + options.rpy + window_icon.png)
            val rp8Dir = File(root, "AetherVN").apply { mkdirs() }
            File(rp8Dir, "lib/py3-windows-x86_64").mkdirs()
            File(rp8Dir, "game/gui").mkdirs()
            File(rp8Dir, "game/options.rpy").writeText(
                """
                define config.name = _("Aether Chronicles")
                define build.name = "AetherChronicles"
                """.trimIndent()
            )
            File(rp8Dir, "game/script.rpyc").writeBytes(byteArrayOf(0x52, 0x45, 0x4E, 0x50, 0x59))
            File(rp8Dir, "game/gui/window_icon.png").writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47))

            // 2. Synthetic Ren'Py 7 game (Python 2 + renpy/__init__.py version_tuple = (7, 7, 1))
            val rp7Dir = File(root, "ClassicVN").apply { mkdirs() }
            File(rp7Dir, "renpy").mkdirs()
            File(rp7Dir, "renpy/__init__.py").writeText("version_tuple = (7, 7, 1, 240101)\n")
            File(rp7Dir, "game").mkdirs()
            File(rp7Dir, "game/options.rpy").writeText("define config.name = 'Classic Legacy'\n")
            File(rp7Dir, "ClassicVN.py").writeText("# launcher\n")

            // 3. Heavy media folder that must be skipped by fast nested check
            val dcimDir = File(root, "DCIM/Camera").apply { mkdirs() }
            File(dcimDir, "IMG_001.jpg").writeBytes(byteArrayOf(1, 2, 3))

            GameDetector.clearBrowserCache()

            val hint8 = GameDetector.fastFingerprint(rp8Dir)
            assertNotNull("Expected fast hint for Ren'Py 8", hint8)
            assertEquals(EngineType.RENPY_8, hint8!!.engineType)

            val hint7 = GameDetector.fastFingerprint(rp7Dir)
            assertNotNull("Expected fast hint for Ren'Py 7", hint7)
            assertEquals(EngineType.RENPY_7, hint7!!.engineType)

            assertFalse("DCIM must be skipped by hasNestedGameFast", GameDetector.hasNestedGameFast(File(root, "DCIM")))
            assertTrue("Root must report nested games", GameDetector.hasNestedGameFast(root))

            val all = GameDetector.detectAllInDirectory(root, maxDepth = 3)
            assertEquals(2, all.size)

            val detected8 = all.first { it.engineType == EngineType.RENPY_8 }
            assertEquals("Aether Chronicles", detected8.title)
            assertTrue(detected8.titleAutoDetected)
            assertTrue(detected8.coverImagePath!!.endsWith("window_icon.png"))

            val detected7 = all.first { it.engineType == EngineType.RENPY_7 }
            assertEquals("Classic Legacy", detected7.title)
            assertTrue(detected7.titleAutoDetected)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun readsRpa3AndRpa2ArchiveHeadersAndDecompressesIndex() {
        val root = Files.createTempDirectory("rpgforge_rpa_test").toFile()
        try {
            val payloadText = "synthetic_rpa_index_payload_test"
            val compressed = deflate(payloadText.toByteArray(Charsets.UTF_8))

            // RPA-3.0 format: "RPA-3.0 <16-hex-offset> <8-hex-key>\n" (34 bytes header)
            val rpa3 = File(root, "archive3.rpa")
            val header3 = String.format("RPA-3.0 %016x %08x\n", 34L, 0x42424242L).toByteArray(Charsets.US_ASCII)
            rpa3.writeBytes(header3 + compressed)

            val parsed3 = RpaArchiveReader.readHeader(rpa3)
            assertNotNull(parsed3)
            assertEquals("RPA-3.0", parsed3!!.formatVersion)
            assertEquals(34L, parsed3.indexOffset)
            assertEquals(0x42424242L, parsed3.xorKey)

            val decompressed3 = RpaArchiveReader.readDecompressedIndexBytes(rpa3)
            assertNotNull(decompressed3)
            assertEquals(payloadText, String(decompressed3!!, Charsets.UTF_8))

            // RPA-2.0 format: "RPA-2.0 <16-hex-offset>\n" (25 bytes header)
            val rpa2 = File(root, "archive2.rpa")
            val header2 = String.format("RPA-2.0 %016x\n", 25L).toByteArray(Charsets.US_ASCII)
            rpa2.writeBytes(header2 + compressed)

            val parsed2 = RpaArchiveReader.readHeader(rpa2)
            assertNotNull(parsed2)
            assertEquals("RPA-2.0", parsed2!!.formatVersion)
            assertEquals(25L, parsed2.indexOffset)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun lazyCaseInsensitiveVfsResolvesWithoutFullWalk() {
        val root = Files.createTempDirectory("rpgforge_vfs_test").toFile()
        try {
            File(root, "Locales/EN").mkdirs()
            File(root, "Locales/EN/Common.JSON").writeText("{\"ok\":true}")
            File(root, "audio/bgm").mkdirs()
            File(root, "audio/bgm/Theme1.ogg").writeBytes(byteArrayOf(0x4F, 0x67, 0x67, 0x53))

            // Do NOT call rebuildIndex() — verify pure lazy resolution!
            val vfs = CaseInsensitiveVfs(root)

            val dirMatch = vfs.resolveAny("locales/en")
            assertNotNull("Expected lazy directory hit for locales/en", dirMatch)
            assertTrue(dirMatch!!.isDirectory)

            val fileMatch = vfs.resolve("locales/en/common.json")
            assertNotNull("Expected lazy case-insensitive file hit", fileMatch)
            assertEquals("Common.JSON", fileMatch!!.name)

            val audioFallback = vfs.resolve("audio/bgm/theme1.m4a")
            assertNotNull("Expected lazy cross-codec .m4a -> .ogg hit", audioFallback)
            assertEquals("Theme1.ogg", audioFallback!!.name)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun deflate(input: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }
}
