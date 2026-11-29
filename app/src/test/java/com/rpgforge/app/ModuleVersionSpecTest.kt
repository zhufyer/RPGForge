package com.rpgforge.app

import com.rpgforge.app.core.detector.GodotPckInspector
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.ModuleDeliveryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class ModuleVersionSpecTest {

    @Test
    fun moduleExactVersionNamesMatchSpec() {
        assertEquals("rpgmaker-rf01.5", EngineModuleId.RPGMAKER.targetVersion)
        assertEquals("renpy8-rf01.1", EngineModuleId.RENPY_8.targetVersion)
        assertEquals("renpy7-rf0.1.1", EngineModuleId.RENPY_7.targetVersion)
        assertEquals("godot4-rf01.0", EngineModuleId.GODOT_4.targetVersion)
        assertEquals("godot3-rf01.0", EngineModuleId.GODOT_3.targetVersion)

        assertEquals("rpgmaker-rf01.5.tar.gz", EngineModuleId.RPGMAKER.archiveFile)
        assertEquals("renpy8-rf01.1.tar.gz", EngineModuleId.RENPY_8.archiveFile)
        assertEquals("renpy7-rf0.1.1.tar.gz", EngineModuleId.RENPY_7.archiveFile)
        assertEquals("RPGForge-Godot4-rf01.0.apk", EngineModuleId.GODOT_4.archiveFile)
        assertEquals("RPGForge-Godot3-rf01.0.apk", EngineModuleId.GODOT_3.archiveFile)
    }

    @Test
    fun engineTypesRouteToExpectedModule() {
        assertEquals(EngineModuleId.RENPY_8, EngineType.RENPY_8.requiredModule)
        assertEquals(EngineModuleId.RENPY_7, EngineType.RENPY_7.requiredModule)
        assertEquals(EngineModuleId.GODOT_4, EngineType.GODOT_4.requiredModule)
        assertEquals(EngineModuleId.GODOT_3, EngineType.GODOT_3.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RMMZ.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RMMV.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RMVXA.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RMVX.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RMXP.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RM2003.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RM2000.requiredModule)
    }

    @Test
    fun downloadUrlsAndChecksumsAreValidForV4() {
        EngineModuleId.entries.forEach { mod ->
            assertTrue(mod.primaryDownloadUrl.startsWith("https://github.com/zhufyer/RPGForge/releases/download/v4.0.0/"))
            assertEquals(64, mod.expectedSha256.length)
            if (mod.deliveryType == ModuleDeliveryType.ARCHIVE_TAR_GZ) {
                assertTrue(mod.primaryDownloadUrl.endsWith(".tar.gz"))
            } else {
                assertTrue(mod.primaryDownloadUrl.endsWith(".apk"))
                assertNotNull(mod.companionPackageName)
            }
        }
        assertEquals("main.py", EngineModuleId.RENPY_8.sentinelFile)
        assertEquals("main.py", EngineModuleId.RENPY_7.sentinelFile)
        assertEquals("runtime/rpgforge_shim.js", EngineModuleId.RPGMAKER.sentinelFile)
    }

    @Test
    fun godotPckInspectorDetectsGodot4AndGodot3PacksAndEmbeddedExe() {
        val tmpDir = Files.createTempDirectory("rf_godot_test").toFile()
        try {
            // Standalone Godot 4.5.2 PCK (format v2)
            val g4Pck = File(tmpDir, "CyberQuest.pck")
            g4Pck.writeBytes(buildSyntheticPck(formatVersion = 2, major = 4, minor = 5, patch = 2))
            val info4 = GodotPckInspector.inspectFile(g4Pck)
            assertNotNull(info4)
            assertEquals(EngineType.GODOT_4, info4!!.engineType)
            assertEquals(4, info4.major)

            // Standalone Godot 3.6.3 PCK (format v1)
            val g3Pck = File(tmpDir, "RetroDungeon.pck")
            g3Pck.writeBytes(buildSyntheticPck(formatVersion = 1, major = 3, minor = 6, patch = 3))
            val info3 = GodotPckInspector.inspectFile(g3Pck)
            assertNotNull(info3)
            assertEquals(EngineType.GODOT_3, info3!!.engineType)
            assertEquals(3, info3.major)

            // Self-contained Windows .exe with embedded Godot 4 GDPC pack at tail
            val exeFile = File(tmpDir, "StandaloneGame.exe")
            val dummyPe = ByteArray(1024) { 0x4D }
            val pckBytes = buildSyntheticPck(formatVersion = 2, major = 4, minor = 3, patch = 0)
            val footer = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(pckBytes.size.toLong())
                .put('G'.code.toByte()).put('D'.code.toByte()).put('P'.code.toByte()).put('C'.code.toByte())
                .array()
            FileOutputStream(exeFile).use { fos ->
                fos.write(dummyPe)
                fos.write(pckBytes)
                fos.write(footer)
            }
            val exeInfo = GodotPckInspector.inspectFile(exeFile)
            assertNotNull(exeInfo)
            assertEquals(EngineType.GODOT_4, exeInfo!!.engineType)
            assertTrue(exeInfo.isEmbeddedInExe)
            assertEquals(dummyPe.size.toLong(), exeInfo.pckStartOffset)

            // project.godot detection (config_version=5 -> Godot 4, config_version=4 -> Godot 3)
            val g4Proj = File(tmpDir, "project_g4.godot")
            g4Proj.writeText("config_version=5\n[application]\nconfig/name=\"Forge Demo 4\"\n")
            val (e4, t4) = GodotPckInspector.inspectProjectGodot(g4Proj)!!
            assertEquals("Forge Demo 4", t4)
            assertEquals(EngineType.GODOT_4, e4)

            val g3Proj = File(tmpDir, "project_g3.godot")
            g3Proj.writeText("config_version=4\n[application]\nconfig/name=\"Forge Demo 3\"\n")
            val (e3, t3) = GodotPckInspector.inspectProjectGodot(g3Proj)!!
            assertEquals("Forge Demo 3", t3)
            assertEquals(EngineType.GODOT_3, e3)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun realArchivesExtractWithJtarAndContainSentinel() {
        val modulesDir = File("/home/user/rf-modules")
        if (!modulesDir.isDirectory) return
        EngineModuleId.entries.filter { it.deliveryType == ModuleDeliveryType.ARCHIVE_TAR_GZ }.forEach { mod ->
            val archive = File(modulesDir, mod.archiveFile)
            assertTrue("Missing archive ${archive.path}", archive.isFile)
            val tmpDir = Files.createTempDirectory("rf_mod_test_${mod.id}").toFile()
            try {
                var count = 0
                org.kamranzafar.jtar.TarInputStream(
                    java.util.zip.GZIPInputStream(java.io.BufferedInputStream(java.io.FileInputStream(archive)))
                ).use { tis ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val entry = tis.nextEntry ?: break
                        val rawName = entry.name?.trimStart('/') ?: continue
                        if (rawName.isBlank()) continue
                        val outFile = File(tmpDir, rawName)
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                while (true) {
                                    val n = tis.read(buf)
                                    if (n <= 0) break
                                    fos.write(buf, 0, n)
                                }
                            }
                            count++
                        }
                    }
                }
                val sentinel = File(tmpDir, mod.sentinelFile)
                assertTrue(
                    "Sentinel ${mod.sentinelFile} missing after jtar extraction of ${mod.archiveFile} ($count files)",
                    sentinel.isFile && sentinel.length() > 0L
                )
            } finally {
                tmpDir.deleteRecursively()
            }
        }
    }

    private fun buildSyntheticPck(formatVersion: Int, major: Int, minor: Int, patch: Int): ByteArray {
        val buf = ByteBuffer.allocate(96).order(ByteOrder.LITTLE_ENDIAN)
        buf.put('G'.code.toByte()).put('D'.code.toByte()).put('P'.code.toByte()).put('C'.code.toByte())
        buf.putInt(formatVersion)
        buf.putInt(major)
        buf.putInt(minor)
        buf.putInt(patch)
        return buf.array()
    }
}
