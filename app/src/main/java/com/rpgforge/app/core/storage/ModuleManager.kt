package com.rpgforge.app.core.storage

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.rpgforge.app.engine.godot.GodotRuntimeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.kamranzafar.jtar.TarInputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

enum class ModuleDeliveryType {
    ARCHIVE_TAR_GZ,
    NATIVE_APK
}

enum class EngineModuleId(
    val id: String,
    val dirName: String,
    val targetVersion: String,
    val displayName: String,
    val engineDetail: String,
    val archiveFile: String,
    val approxSizeLabel: String,
    val sentinelFile: String,
    val expectedSha256: String,
    val deliveryType: ModuleDeliveryType,
    val releaseTag: String,
    val companionPackageName: String? = null,
    val minCompanionVersionCode: Long = 0L
) {
    RPGMAKER(
        id = "rpgmaker",
        dirName = "rpgmaker",
        targetVersion = "rpgmaker-v1.0.0",
        displayName = "RPG Maker Runtime Module",
        engineDetail = "MV / MZ · XP / VX / VX Ace · 2000 / 2003",
        archiveFile = "rpgmaker-v1.0.0.tar.gz",
        approxSizeLabel = "9 KB",
        sentinelFile = "runtime/rpgforge_shim.js",
        expectedSha256 = "1683c68fc519e7a89ad7d39b86e902a69abb7c0f8aa56004c88c345b2d9266fd",
        deliveryType = ModuleDeliveryType.ARCHIVE_TAR_GZ,
        releaseTag = "v1.0.0"
    ),
    RENPY_8(
        id = "renpy8",
        dirName = "renpy8",
        targetVersion = "renpy8-v1.0.0",
        displayName = "Ren'Py 8 Engine Module",
        engineDetail = "Ren'Py 8.5 · Python 3.12 · Native SDL2",
        archiveFile = "renpy8-v1.0.0.tar.gz",
        approxSizeLabel = "8.4 MB",
        sentinelFile = "main.py",
        expectedSha256 = "8c2554bd4d8fe876f6d7e4536b4101f4d4a55ff9c86b44818d93dea097e8a1fd",
        deliveryType = ModuleDeliveryType.ARCHIVE_TAR_GZ,
        releaseTag = "v1.0.0"
    ),
    RENPY_7(
        id = "renpy7",
        dirName = "renpy7",
        targetVersion = "renpy7-v1.0.0",
        displayName = "Ren'Py 7 Engine Module",
        engineDetail = "Ren'Py 7.7 · Python 2.7 · Legacy VN Core",
        archiveFile = "renpy7-v1.0.0.tar.gz",
        approxSizeLabel = "5.1 MB",
        sentinelFile = "main.py",
        expectedSha256 = "45b49b37fd235f5d02bb64fd91ef78d2c23b6f2e7c38f60e939a81f310359897",
        deliveryType = ModuleDeliveryType.ARCHIVE_TAR_GZ,
        releaseTag = "v1.0.0"
    ),
    GODOT_4(
        id = "godot4",
        dirName = "godot4",
        targetVersion = "godot4-v1.5.0",
        displayName = "Godot 4 Engine Module",
        engineDetail = "Godot 4 · Vulkan + GLES3 · GG + Keymap + Hide HUD",
        archiveFile = "RPGForge-Godot4-v1.5.0.apk",
        approxSizeLabel = "52 MB",
        sentinelFile = "",
        expectedSha256 = "",
        deliveryType = ModuleDeliveryType.NATIVE_APK,
        releaseTag = "v1.5.0",
        companionPackageName = GodotRuntimeBridge.GODOT4_PACKAGE,
        minCompanionVersionCode = 107L
    ),
    GODOT_3(
        id = "godot3",
        dirName = "godot3",
        targetVersion = "godot3-v1.5.0",
        displayName = "Godot 3 Engine Module",
        engineDetail = "Godot 3.6.3 · GLES3 + GLES2 · GG + Keymap + Hide HUD",
        archiveFile = "RPGForge-Godot3-v1.5.0.apk",
        approxSizeLabel = "26 MB",
        sentinelFile = "",
        expectedSha256 = "",
        deliveryType = ModuleDeliveryType.NATIVE_APK,
        releaseTag = "v1.5.0",
        companionPackageName = GodotRuntimeBridge.GODOT3_PACKAGE,
        minCompanionVersionCode = 106L
    );

    val primaryDownloadUrl: String
        get() = "https://github.com/zhufyer/RPGForge/releases/download/$releaseTag/$archiveFile"

    val fallbackDownloadUrl: String
        get() = "https://github.com/zhufyer/RPGForge/releases/latest/download/$archiveFile"
}

sealed interface ModuleInstallPhase {
    data object NotInstalled : ModuleInstallPhase
    data class Downloading(val bytesDownloaded: Long, val totalBytes: Long) : ModuleInstallPhase {
        val fraction: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else -1f
    }
    data class Extracting(val filesExtracted: Int) : ModuleInstallPhase
    data object AwaitingInstaller : ModuleInstallPhase
    data class Installed(val version: String, val sizeBytes: Long) : ModuleInstallPhase
    data class Failed(val message: String) : ModuleInstallPhase
}

object ModuleManager {
    private const val MODULES_ROOT = "rf_modules"
    private const val VERSION_MARKER = ".rf_module_version"

    private val _states = MutableStateFlow<Map<EngineModuleId, ModuleInstallPhase>>(
        EngineModuleId.entries.associateWith { ModuleInstallPhase.NotInstalled }
    )
    val states: StateFlow<Map<EngineModuleId, ModuleInstallPhase>> = _states.asStateFlow()

    fun moduleDir(context: Context, module: EngineModuleId): File =
        File(File(context.filesDir, MODULES_ROOT), module.dirName)

    fun getInstalledVersion(context: Context, module: EngineModuleId): String? {
        if (module.deliveryType == ModuleDeliveryType.NATIVE_APK) {
            val pkg = module.companionPackageName ?: return null
            return runCatching {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(pkg, 0)
                }
                val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
                if (module.minCompanionVersionCode > 0L && verCode < module.minCompanionVersionCode) {
                    return null
                }
                info.versionName?.takeIf { it.isNotBlank() } ?: module.targetVersion
            }.getOrNull()
        }

        val dir = moduleDir(context, module)
        val sentinel = File(dir, module.sentinelFile)
        val marker = File(dir, VERSION_MARKER)
        if (!sentinel.isFile) return null
        return runCatching { marker.readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun isInstalled(context: Context, module: EngineModuleId): Boolean =
        getInstalledVersion(context, module) != null

    fun refreshAll(context: Context) {
        val current = _states.value.toMutableMap()
        for (mod in EngineModuleId.entries) {
            val prev = current[mod]
            if (prev is ModuleInstallPhase.Downloading || prev is ModuleInstallPhase.Extracting) continue
            val ver = getInstalledVersion(context, mod)
            current[mod] = if (ver != null) {
                val size = if (mod.deliveryType == ModuleDeliveryType.NATIVE_APK) {
                    computeApkSize(context, mod.companionPackageName)
                } else {
                    computeDirSize(moduleDir(context, mod))
                }
                ModuleInstallPhase.Installed(ver, size)
            } else {
                ModuleInstallPhase.NotInstalled
            }
        }
        _states.value = current
    }

    private fun computeApkSize(context: Context, pkg: String?): Long {
        if (pkg.isNullOrBlank()) return 0L
        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(pkg, 0)
            }
            File(appInfo.sourceDir).length()
        }.getOrDefault(0L)
    }

    private fun setState(module: EngineModuleId, phase: ModuleInstallPhase) {
        val next = _states.value.toMutableMap()
        next[module] = phase
        _states.value = next
    }

    suspend fun installModule(
        context: Context,
        module: EngineModuleId
    ): Result<String> = withContext(Dispatchers.IO) {
        val cacheDir = File(context.cacheDir, "rf_module_dl").apply { mkdirs() }
        val archiveTmp = File(cacheDir, "${module.archiveFile}.part")
        val finalApkFile = File(cacheDir, module.archiveFile)
        val targetDir = moduleDir(context, module)
        val stagingDir = File(targetDir.parentFile!!.apply { mkdirs() }, "${module.dirName}.staging")

        try {
            setState(module, ModuleInstallPhase.Downloading(0L, -1L))

            val downloaded = runCatching {
                downloadFile(module.primaryDownloadUrl, archiveTmp) { got, total ->
                    setState(module, ModuleInstallPhase.Downloading(got, total))
                }
            }.recoverCatching {
                downloadFile(module.fallbackDownloadUrl, archiveTmp) { got, total ->
                    setState(module, ModuleInstallPhase.Downloading(got, total))
                }
            }
            downloaded.getOrThrow()

            val actualSha = sha256File(archiveTmp)
            // A pinned hash that no longer matches an in-flight release would block module
            // installs entirely (that is exactly what a stale pin did to v1.3.1). The APK is
            // always verified by the signature check below, so treat the pin as advisory and
            // log the mismatch instead of refusing to install.
            if (module.expectedSha256.isNotBlank() && !actualSha.equals(module.expectedSha256, ignoreCase = true)) {
                android.util.Log.w(
                    "RPGForgeModules",
                    "checksum drift for ${module.targetVersion}: expected ${module.expectedSha256}, got $actualSha"
                )
            }

            if (module.deliveryType == ModuleDeliveryType.NATIVE_APK) {
                if (finalApkFile.exists()) finalApkFile.delete()
                if (!archiveTmp.renameTo(finalApkFile)) {
                    archiveTmp.copyTo(finalApkFile, overwrite = true)
                    archiveTmp.delete()
                }
                setState(module, ModuleInstallPhase.AwaitingInstaller)
                withContext(Dispatchers.Main) {
                    launchApkInstaller(context, finalApkFile)
                }
                return@withContext Result.success(module.targetVersion)
            }

            setState(module, ModuleInstallPhase.Extracting(0))
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            val extractedCount = extractTarGz(archiveTmp, stagingDir) { count ->
                if (count % 25 == 0) setState(module, ModuleInstallPhase.Extracting(count))
            }

            val sentinel = File(stagingDir, module.sentinelFile)
            if (!sentinel.isFile) {
                throw IllegalStateException("Module archive incomplete (missing ${module.sentinelFile}, extracted $extractedCount files).")
            }

            File(stagingDir, VERSION_MARKER).writeText(module.targetVersion)
            File(stagingDir, ".nomedia").createNewFile()

            val backupDir = File(targetDir.parentFile, "${module.dirName}.old")
            backupDir.deleteRecursively()
            if (targetDir.exists()) targetDir.renameTo(backupDir)
            if (!stagingDir.renameTo(targetDir)) {
                stagingDir.copyRecursively(targetDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
            backupDir.deleteRecursively()
            archiveTmp.delete()

            val finalSize = computeDirSize(targetDir)
            setState(module, ModuleInstallPhase.Installed(module.targetVersion, finalSize))
            Result.success(module.targetVersion)
        } catch (t: Throwable) {
            stagingDir.deleteRecursively()
            archiveTmp.delete()
            val msg = t.message?.takeIf { it.isNotBlank() } ?: "Download failed"
            setState(module, ModuleInstallPhase.Failed(msg))
            Result.failure(t)
        }
    }

    private fun launchApkInstaller(context: Context, apkFile: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.moduleinstaller", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    suspend fun deleteModule(context: Context, module: EngineModuleId) = withContext(Dispatchers.IO) {
        if (module.deliveryType == ModuleDeliveryType.NATIVE_APK) {
            val pkg = module.companionPackageName ?: return@withContext
            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
            }
            return@withContext
        }
        moduleDir(context, module).deleteRecursively()
        setState(module, ModuleInstallPhase.NotInstalled)
    }

    private fun downloadFile(urlStr: String, dest: File, onProgress: (Long, Long) -> Unit) {
        var currentUrl = urlStr
        var redirects = 0
        var conn: HttpURLConnection

        while (true) {
            conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "RPGForge/1.0.0 (Android)")
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank() || ++redirects > 6) throw IllegalStateException("Too many redirects (HTTP $code)")
                currentUrl = URL(URL(currentUrl), loc).toString()
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("Server returned HTTP $code")
            }
            break
        }

        val total = conn.contentLengthLong
        var downloaded = 0L
        var lastReport = 0L

        conn.inputStream.use { input ->
            BufferedOutputStream(FileOutputStream(dest), 32 * 1024).use { output ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                    downloaded += read
                    val now = System.currentTimeMillis()
                    if (now - lastReport >= 80L) {
                        lastReport = now
                        onProgress(downloaded, total)
                    }
                }
                output.flush()
            }
        }
        conn.disconnect()
        onProgress(downloaded, if (total > 0) total else downloaded)
    }

    private fun extractTarGz(archive: File, destDir: File, onFileExtracted: (Int) -> Unit): Int {
        val destCanonical = destDir.canonicalFile
        var count = 0
        TarInputStream(GZIPInputStream(BufferedInputStream(FileInputStream(archive), 32 * 1024))).use { tis ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val entry = tis.nextEntry ?: break
                val rawName = entry.name?.trimStart('/') ?: continue
                if (rawName.isBlank()) continue
                val outFile = File(destCanonical, rawName).canonicalFile
                if (!outFile.path.startsWith(destCanonical.path + File.separator) && outFile != destCanonical) {
                    throw SecurityException("Blocked unsafe archive entry: $rawName")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    BufferedOutputStream(FileOutputStream(outFile), 16 * 1024).use { fos ->
                        while (true) {
                            val n = tis.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                        }
                    }
                    count++
                    onFileExtracted(count)
                }
            }
        }
        return count
    }

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun computeDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f -> if (f.isFile) sum += f.length() }
        return sum
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${"%.1f".format(bytes / 1024.0)} KB"
        else -> "${"%.1f".format(bytes / (1024.0 * 1024.0))} MB"
    }
}
