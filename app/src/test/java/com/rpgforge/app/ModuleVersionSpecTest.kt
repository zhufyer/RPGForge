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
    }
}
