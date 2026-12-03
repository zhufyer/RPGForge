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
        assertEquals("rpgmaker-v1.0.0", EngineModuleId.RPGMAKER.targetVersion)
        assertEquals("renpy8-v1.0.0", EngineModuleId.RENPY_8.targetVersion)
        assertEquals("renpy7-v1.0.0", EngineModuleId.RENPY_7.targetVersion)
        assertEquals("godot4-v1.0.0", EngineModuleId.GODOT_4.targetVersion)
        assertEquals("godot3-v1.0.0", EngineModuleId.GODOT_3.targetVersion)

        assertEquals("rpgmaker-v1.0.0.tar.gz", EngineModuleId.RPGMAKER.archiveFile)
        assertEquals("renpy8-v1.0.0.tar.gz", EngineModuleId.RENPY_8.archiveFile)
        assertEquals("renpy7-v1.0.0.tar.gz", EngineModuleId.RENPY_7.archiveFile)
        assertEquals("RPGForge-Godot4-v1.0.0.apk", EngineModuleId.GODOT_4.archiveFile)
        assertEquals("RPGForge-Godot3-v1.0.0.apk", EngineModuleId.GODOT_3.archiveFile)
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
    fun downloadUrlsAndChecksumsAreValidForV1() {
        EngineModuleId.entries.forEach { mod ->
            assertTrue(
                mod.primaryDownloadUrl.startsWith("https://github.com/zhufyer/RPGForge/releases/download/v1.")
            )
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

    @Test
    fun renpyDetectorAccuratelySeparatesRenpy7AndRenpy8() {
        val tmpDir = Files.createTempDirectory("rf_renpy_detect_test").toFile()
        try {
            // 1. Ren'Py 7.7 via vc_version.py
            val rp7Vc = File(tmpDir, "rp7_vc").apply {
                File(this, "game").mkdirs()
                File(this, "game/script.rpy").writeText("label start:\n    return\n")
                File(this, "renpy").mkdirs()
                File(this, "renpy/vc_version.py").writeText("version = u'7.7.1.24030407'\n")
            }
            assertEquals(EngineType.RENPY_7, com.rpgforge.app.core.detector.GameDetector.detectRenpyVersionForRoot(rp7Vc))

            // 2. Ren'Py 8.5 via vc_version.py
            val rp8Vc = File(tmpDir, "rp8_vc").apply {
                File(this, "game").mkdirs()
                File(this, "game/script.rpy").writeText("label start:\n    return\n")
                File(this, "renpy").mkdirs()
                File(this, "renpy/vc_version.py").writeText("version = '8.5.3.26051504'\n")
            }
            assertEquals(EngineType.RENPY_8, com.rpgforge.app.core.detector.GameDetector.detectRenpyVersionForRoot(rp8Vc))

            // 3. Legacy Ren'Py 7.3 with lib/windows-i686 (no py2- prefix)
            val rp7Legacy = File(tmpDir, "rp7_legacy").apply {
                File(this, "game").mkdirs()
                File(this, "game/archive.rpa").writeBytes(ByteArray(32))
                File(this, "lib/windows-i686").mkdirs()
            }
            assertEquals(EngineType.RENPY_7, com.rpgforge.app.core.detector.GameDetector.detectRenpyVersionForRoot(rp7Legacy))

            // 4. Ren'Py 7 via cache/bytecode-27.rpyb
            val rp7Cache = File(tmpDir, "rp7_cache").apply {
                File(this, "game/cache").mkdirs()
                File(this, "game/script.rpyc").writeBytes(ByteArray(16))
                File(this, "game/cache/bytecode-27.rpyb").writeBytes(ByteArray(16))
            }
            assertEquals(EngineType.RENPY_7, com.rpgforge.app.core.detector.GameDetector.detectRenpyVersionForRoot(rp7Cache))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun bootstrapPatcherIsIdempotentAndSelfHealsDoublePatch() {
        val original = """
    # Make game/ on Android.
    if renpy.android:
        if not os.path.exists(basedir + "/game"):
            os.mkdir(basedir + "/game", 0o777)

    sys.path.insert(0, basedir)

                sys.path = list(original_sys_path)
                if basedir not in sys.path:
                    sys.path.insert(0, basedir)
""".trimStart()

        val once = com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchBootstrapPySource(original)
        val twice = com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchBootstrapPySource(once)
        val thrice = com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchBootstrapPySource(twice)
        assertEquals(once, twice)
        assertEquals(once, thrice)

        // Simulate 2x and 3x repeated corruption from v102 -> v103
        val buggyBlock =
            "    if os.path.abspath(basedir) == os.path.abspath(renpy_base):\n" +
            "        sys.path.insert(0, basedir)\n" +
            "    elif basedir not in sys.path:\n" +
            "        sys.path.append(basedir)\n"
        val broken2x = once.replace("    sys.path.insert(0, basedir)\n", buggyBlock)
        val broken3x = broken2x.replace("    sys.path.insert(0, basedir)\n", buggyBlock)
        assertTrue(broken2x != once)
        assertTrue(broken3x != broken2x)
        assertEquals(once, com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchBootstrapPySource(broken2x))
        assertEquals(once, com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchBootstrapPySource(broken3x))
    }

    @Test
    fun renpyCrashReasonDiagnosisCategorizesCommonFailures() {
        val pyMismatch = com.rpgforge.app.engine.renpy.RenpySessionTracker.diagnoseReason(
            firstFrame = false,
            exitCode = 1,
            engineType = EngineType.RENPY_8,
            combinedError = "SyntaxError: Missing parentheses in call to 'print'"
        )
        assertTrue(pyMismatch.contains("Ren'Py 7"))

        val nativeCrash = com.rpgforge.app.engine.renpy.RenpySessionTracker.diagnoseReason(
            firstFrame = false,
            exitCode = null,
            engineType = EngineType.RENPY_8,
            combinedError = "Fatal signal 11 (SIGSEGV), code 1 (SEGV_MAPERR)"
        )
        assertTrue(nativeCrash.contains("SIGSEGV"))

        val scriptErr = com.rpgforge.app.engine.renpy.RenpySessionTracker.diagnoseReason(
            firstFrame = false,
            exitCode = 0,
            engineType = EngineType.RENPY_8,
            combinedError = "Traceback (most recent call last):\n  File \"game/script.rpy\", line 12\nTypeError: expected string"
        )
        assertTrue(scriptErr.contains("TypeError"))
    }

    @Test
    fun live2dAndShaderPatchersWorkOnRealRenpy8SourcesAndAreIdempotent() {
        val archive = File("/home/user/rf-modules/renpy8-v1.0.0.tar.gz")
        if (!archive.isFile) return
        var live2dSrc: String? = null
        var shaderSrc: String? = null
        org.kamranzafar.jtar.TarInputStream(
            java.util.zip.GZIPInputStream(java.io.BufferedInputStream(java.io.FileInputStream(archive)))
        ).use { tis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val entry = tis.nextEntry ?: break
                val name = entry.name?.trimStart('/') ?: continue
                if (name == "renpy/gl2/live2d.py" || name == "renpy/gl2/gl2shadercache.py") {
                    val out = java.io.ByteArrayOutputStream()
                    while (true) {
                        val n = tis.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    if (name == "renpy/gl2/live2d.py") live2dSrc = out.toString("UTF-8")
                    if (name == "renpy/gl2/gl2shadercache.py") shaderSrc = out.toString("UTF-8")
                }
            }
        }
        assertNotNull("live2d.py missing in renpy8 tarball", live2dSrc)
        assertNotNull("gl2shadercache.py missing in renpy8 tarball", shaderSrc)

        val patchedL2d = com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchLive2dPySource(live2dSrc!!)
        assertTrue("live2d.py was not patched", patchedL2d != live2dSrc)
        assertTrue(patchedL2d.contains("RPGFORGE_NATIVE_LIB_DIR"))
        assertTrue(patchedL2d.contains("raise _err"))
        assertEquals(patchedL2d, com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchLive2dPySource(patchedL2d))

        val patchedSc = com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchGl2ShaderCachePySource(shaderSrc!!)
        assertTrue("gl2shadercache.py was not patched", patchedSc != shaderSrc)
        assertTrue(patchedSc.contains("glsl=None"))
        assertTrue(patchedSc.contains("default_"))
        assertTrue(patchedSc.contains("_rpgforge_to_gles100"))
        assertEquals(patchedSc, com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchGl2ShaderCachePySource(patchedSc))
    }

    @Test
    fun astWithNullPatcherWorksOnRealRenpy8SourceAndIsIdempotent() {
        val archive = File("/home/user/rf-modules/renpy8-v1.0.0.tar.gz")
        if (!archive.isFile) return
        var astSrc: String? = null
        org.kamranzafar.jtar.TarInputStream(
            java.util.zip.GZIPInputStream(java.io.BufferedInputStream(java.io.FileInputStream(archive)))
        ).use { tis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val entry = tis.nextEntry ?: break
                val name = entry.name?.trimStart('/') ?: continue
                if (name == "renpy/ast.py") {
                    val out = java.io.ByteArrayOutputStream()
                    while (true) {
                        val n = tis.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    astSrc = out.toString("UTF-8")
                    break
                }
            }
        }
        assertNotNull("ast.py missing in renpy8 tarball", astSrc)
        val patched = com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchAstPySource(astSrc!!)
        assertTrue("ast.py was not patched", patched != astSrc)
        assertTrue(patched.contains("if self.expr is not None:"))
        assertEquals(patched, com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchAstPySource(patched))
    }

    @Test
    fun pgrenderWebpFallbackPatcherWorksOnRealRenpy8SourceAndIsIdempotent() {
        val archive = File("/home/user/rf-modules/renpy8-v1.0.0.tar.gz")
        if (!archive.isFile) return
        var pgrSrc: String? = null
        org.kamranzafar.jtar.TarInputStream(
            java.util.zip.GZIPInputStream(java.io.BufferedInputStream(java.io.FileInputStream(archive)))
        ).use { tis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val entry = tis.nextEntry ?: break
                val name = entry.name?.trimStart('/') ?: continue
                if (name == "renpy/display/pgrender.py") {
                    val out = java.io.ByteArrayOutputStream()
                    while (true) {
                        val n = tis.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    pgrSrc = out.toString("UTF-8")
                    break
                }
            }
        }
        assertNotNull("pgrender.py missing in renpy8 tarball", pgrSrc)
        val patched = com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchPgRenderPySource(pgrSrc!!)
        assertTrue("pgrender.py was not patched", patched != pgrSrc)
        assertTrue(patched.contains("# RPGFORGE_WEBP_FALLBACK_PATCH_V2"))
        assertTrue(patched.contains("_rpgforge_read_raw_bytes"))
        assertTrue(patched.contains("_rpgforge_unwrap_webp_surface"))
        assertTrue(patched.contains("decodeImageFileToPng"))
        assertEquals(patched, com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchPgRenderPySource(patched))

        // Verify self-healing upgrade from v109's # RPGFORGE_WEBP_FALLBACK_PATCH to V2
        val simulatedV109 = pgrSrc!!.replace(
            "def load_image(f, filename, size=None):",
            "# RPGFORGE_WEBP_FALLBACK_PATCH\n_old = 1\n\ndef load_image(f, filename, size=None):"
        ).replace(
            "    except Exception as e:\n        extra = \"\"",
            "    except Exception as e:\n        surf = _rpgforge_fallback_load_image(f, filename, size=size)\n        if surf is not None:\n            return copy_surface_unscaled(surf)\n\n        extra = \"\""
        )
        val upgraded = com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity.patchPgRenderPySource(simulatedV109)
        assertEquals(patched, upgraded)
    }

    @Test
    fun gameDetectorHandlesHtmlLessRpgMakerExeAndOtherEngines() {
        val base = java.nio.file.Files.createTempDirectory("rf_detect_test").toFile()
        try {
            // 1. HTML-less RPG Maker MZ folder (no index.html, only Game.exe + js/rmmz_core.js + data/System.json)
            val mzNoHtml = File(base, "MzNoHtml").apply { mkdirs() }
            File(mzNoHtml, "js").apply { mkdirs() }.let { File(it, "rmmz_core.js").writeText("// mz") }
            File(mzNoHtml, "data").apply { mkdirs() }.let { File(it, "System.json").writeText("""{"gameTitle":"Test MZ"}""") }
            val mzExe = File(mzNoHtml, "Game.exe").apply { writeBytes(ByteArray(2048)) }
            val mzHint = com.rpgforge.app.core.detector.GameDetector.fastFingerprint(mzNoHtml)
            assertEquals(com.rpgforge.app.core.model.EngineType.RMMZ, mzHint?.engineType)
            assertEquals(
                com.rpgforge.app.core.model.EngineType.RMMZ,
                com.rpgforge.app.core.detector.GameDetector.detectFromEntryFile(mzExe)?.engineType
            )

            // 2. Single-.exe packed RGSS3 (VX Ace) with renamed archive & PE marker
            val vxaDir = File(base, "VxaPacked").apply { mkdirs() }
            val vxaExe = File(vxaDir, "MyRpg.exe").apply {
                val payload = ByteArray(70_000)
                val sig = "RGSS301.dll\u0000Enterbrain".toByteArray(Charsets.US_ASCII)
                System.arraycopy(sig, 0, payload, 1024, sig.size)
                writeBytes(payload)
            }
            val vxaHint = com.rpgforge.app.core.detector.GameDetector.fastFingerprint(vxaDir)
            assertEquals(com.rpgforge.app.core.model.EngineType.RMVXA, vxaHint?.engineType)
            assertEquals(
                com.rpgforge.app.core.model.EngineType.RMVXA,
                com.rpgforge.app.core.detector.GameDetector.detectFromEntryFile(vxaExe)?.engineType
            )

            // 3. package.nw ZIP archive (HTML-less folder with package.nw)
            val pkgDir = File(base, "MvPackageNw").apply { mkdirs() }
            val pkgFile = File(pkgDir, "package.nw")
            java.util.zip.ZipOutputStream(pkgFile.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("js/rpg_core.js"))
                zos.write("// mv".toByteArray())
                zos.closeEntry()
            }
            assertEquals(
                com.rpgforge.app.core.model.EngineType.RMMV,
                com.rpgforge.app.core.detector.GameDetector.fastFingerprint(pkgDir)?.engineType
            )
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun packedExeExtractorHandlesPrefixedNwjsZipAndGodotCheatEngineEditsSaves() {
        val base = java.nio.file.Files.createTempDirectory("rf_pack_godot_test").toFile()
        try {
            // 1. PE-prefixed NW.js .exe (`copy /b nw.exe+package.nw Game.exe` with unadjusted ZIP offsets!)
            val rawZip = java.io.ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(rawZip).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("www/index.html"))
                zos.write("<html><body>MZ</body></html>".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("www/js/rmmz_core.js"))
                zos.write("// rmmz".toByteArray())
                zos.closeEntry()
            }
            val fakePeExe = File(base, "Game.exe")
            fakePeExe.outputStream().use { out ->
                val stub = ByteArray(4096)
                stub[0] = 'M'.code.toByte(); stub[1] = 'Z'.code.toByte()
                out.write(stub)
                out.write(rawZip.toByteArray())
            }
            assertEquals("RMMZ", com.rpgforge.app.engine.web.PackedExeExtractor.peekWebRpgEngine(fakePeExe))
            val outDir = com.rpgforge.app.engine.web.PackedExeExtractor.extractToCache(fakePeExe, File(base, "cache"))
            assertTrue(outDir != null && File(outDir, "www/index.html").isFile)

            // 2. GodotCheatEngine JSON + CFG discovery, editing, smart batch cheat, and backup/restore
            val gdSaves = File(base, "godot_user").apply { mkdirs() }
            val cfgSave = File(gdSaves, "save1.cfg").apply {
                writeText(
                    """
                    [player]
                    gold=150
                    hp=80
                    gallery_unlocked=false
                    name="Hero"
                    """.trimIndent() + "\n"
                )
            }
            val found = com.rpgforge.app.engine.shared.GodotCheatEngine.discoverSaveFiles(listOf(gdSaves))
            assertEquals(1, found.size)
            val save = found.first()
            assertEquals(com.rpgforge.app.engine.shared.GodotCheatEngine.SaveFormat.CFG, save.format)
            val vars = com.rpgforge.app.engine.shared.GodotCheatEngine.readVariables(save)
            assertEquals(4, vars.size)

            val currencyChanged = com.rpgforge.app.engine.shared.GodotCheatEngine.applySmartBatchCheat(save, "currency")
            val unlockChanged = com.rpgforge.app.engine.shared.GodotCheatEngine.applySmartBatchCheat(save, "unlock")
            assertEquals(1, currencyChanged)
            assertEquals(1, unlockChanged)
            val after = com.rpgforge.app.engine.shared.GodotCheatEngine.readVariables(save).associateBy { it.keyName }
            assertEquals("999999", after["gold"]?.valueStr)
            assertEquals("true", after["gallery_unlocked"]?.valueStr)

            // Restore backup returns original gold=150
            assertTrue(com.rpgforge.app.engine.shared.GodotCheatEngine.restoreBackup(save))
            val restored = com.rpgforge.app.engine.shared.GodotCheatEngine.readVariables(save).associateBy { it.keyName }
            assertEquals("150", restored["gold"]?.valueStr)
        } finally {
            base.deleteRecursively()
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
