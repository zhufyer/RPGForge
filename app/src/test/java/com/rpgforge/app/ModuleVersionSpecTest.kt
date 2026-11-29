package com.rpgforge.app

import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.storage.EngineModuleId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleVersionSpecTest {

    @Test
    fun moduleExactVersionNamesMatchSpec() {
        assertEquals("renpy8-rf01.1", EngineModuleId.RENPY_8.targetVersion)
        assertEquals("renpy7-rf0.1.1", EngineModuleId.RENPY_7.targetVersion)
        assertEquals("rpgmaker-rf01.5", EngineModuleId.RPGMAKER.targetVersion)

        assertEquals("renpy8-rf01.1.tar.gz", EngineModuleId.RENPY_8.archiveFile)
        assertEquals("renpy7-rf0.1.1.tar.gz", EngineModuleId.RENPY_7.archiveFile)
        assertEquals("rpgmaker-rf01.5.tar.gz", EngineModuleId.RPGMAKER.archiveFile)
    }

    @Test
    fun engineTypesRouteToExpectedModule() {
        assertEquals(EngineModuleId.RENPY_8, EngineType.RENPY_8.requiredModule)
        assertEquals(EngineModuleId.RENPY_7, EngineType.RENPY_7.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RMMZ.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RMMV.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RMVXA.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RMVX.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RMXP.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RM2003.requiredModule)
        assertEquals(EngineModuleId.RPGMAKER, EngineType.RM2000.requiredModule)
    }

    @Test
    fun downloadUrlsPointToZhufyerReleaseV3() {
        EngineModuleId.entries.forEach { mod ->
            assertTrue(mod.primaryDownloadUrl.startsWith("https://github.com/zhufyer/RPGForge/releases/download/v3.0.0/"))
            assertTrue(mod.primaryDownloadUrl.endsWith(".tar.gz"))
            assertEquals(64, mod.expectedSha256.length)
        }
        assertEquals("main.py", EngineModuleId.RENPY_8.sentinelFile)
        assertEquals("main.py", EngineModuleId.RENPY_7.sentinelFile)
        assertEquals("runtime/rpgforge_shim.js", EngineModuleId.RPGMAKER.sentinelFile)
    }

    @Test
    fun realArchivesExtractWithJtarAndContainSentinel() {
        val modulesDir = java.io.File("/home/user/rf-modules")
        if (!modulesDir.isDirectory) return
        EngineModuleId.entries.forEach { mod ->
            val archive = java.io.File(modulesDir, mod.archiveFile)
            assertTrue("Missing archive ${archive.path}", archive.isFile)
            val tmpDir = java.nio.file.Files.createTempDirectory("rf_mod_test_${mod.id}").toFile()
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
                        val outFile = java.io.File(tmpDir, rawName)
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            java.io.FileOutputStream(outFile).use { fos ->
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
                val sentinel = java.io.File(tmpDir, mod.sentinelFile)
                assertTrue(
                    "Sentinel ${mod.sentinelFile} missing after jtar extraction of ${mod.archiveFile} ($count files)",
                    sentinel.isFile && sentinel.length() > 0L
                )
            } finally {
                tmpDir.deleteRecursively()
            }
        }
    }
}
