package com.rpgforge.app.engine.renpy

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpgforge.app.core.detector.RpaArchiveReader
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.ui.theme.AmoledBackground
import com.rpgforge.app.ui.theme.M3OnPrimary
import com.rpgforge.app.ui.theme.M3OnSurface
import com.rpgforge.app.ui.theme.M3OnSurfaceVariant
import com.rpgforge.app.ui.theme.M3OutlineVariant
import com.rpgforge.app.ui.theme.M3Primary
import com.rpgforge.app.ui.theme.M3PrimaryContainer
import com.rpgforge.app.ui.theme.M3Tertiary
import com.rpgforge.app.ui.theme.M3TertiaryContainer
import com.rpgforge.app.ui.theme.RpgForgeTheme
import com.rpgforge.app.ui.theme.SurfaceContainerLow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Isolated Ren'Py 7 & 8 Launcher Activity.
 * - Immediately hands off to the matching native RPGForge Ren'Py 7 or Ren'Py 8 Plugin APK when installed.
 * - If not yet installed, inspects the game's `.rpa` archives & Python version and lets the user
 *   switch between Ren'Py 7 (Python 2.7) and Ren'Py 8 (Python 3.9+) or re-check plugin installation.
 */
class RenpyLauncherActivity : ComponentActivity() {

    private var selectedEngine by mutableStateOf(EngineType.RENPY_8)
    private var pluginInfo by mutableStateOf<RenpyPluginInfo?>(null)
    private var rpaSummary by mutableStateOf("Inspecting game/ archives...")
    private var launchError by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val gameTitle = intent.getStringExtra(EXTRA_TITLE) ?: "Ren'Py Visual Novel"
        val rootPath = intent.getStringExtra(EXTRA_ROOT_PATH) ?: run { finish(); return }
        val engineName = intent.getStringExtra(EXTRA_ENGINE) ?: EngineType.RENPY_8.name
        val options = RenpyLaunchOptions(
            renderer = intent.getStringExtra(EXTRA_RENDERER) ?: "auto",
            hardwareVideo = intent.getBooleanExtra(EXTRA_HW_VIDEO, true),
            devConsoleCheats = intent.getBooleanExtra(EXTRA_DEV_CONSOLE, true),
            autoSaveOnPause = intent.getBooleanExtra(EXTRA_AUTOSAVE_PAUSE, true),
            isolatedSaves = intent.getBooleanExtra(EXTRA_ISOLATED_SAVES, true)
        )

        selectedEngine = runCatching { EngineType.valueOf(engineName) }.getOrDefault(EngineType.RENPY_8)

        // Fast path: if matching Ren'Py plugin is installed, launch immediately without flashing UI!
        val initialPlugin = RenpyRuntimeBridge.findPluginFor(this, selectedEngine)
        if (initialPlugin != null) {
            val res = RenpyRuntimeBridge.launchWithPlugin(this, initialPlugin, gameTitle, rootPath, options)
            if (res.isSuccess) {
                finish()
                return
            } else {
                launchError = res.exceptionOrNull()?.message
            }
        }
        pluginInfo = initialPlugin

        setContent {
            RpgForgeTheme {
                LaunchedEffect(rootPath) {
                    rpaSummary = withContext(Dispatchers.IO) { inspectRenpyGame(File(rootPath)) }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AmoledBackground)
                        .statusBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { finish() }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = M3OnSurface)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(gameTitle, style = MaterialTheme.typography.titleLarge, color = M3OnSurface)
                            Text(selectedEngine.displayName, style = MaterialTheme.typography.bodySmall, color = M3Primary)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Engine Version Switcher (Ren'Py 8 vs Ren'Py 7)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(EngineType.RENPY_8 to "Ren'Py 8 (Py3)", EngineType.RENPY_7 to "Ren'Py 7 (Py2)").forEach { (eng, label) ->
                            val active = selectedEngine == eng
                            OutlinedButton(
                                onClick = {
                                    selectedEngine = eng
                                    pluginInfo = RenpyRuntimeBridge.findPluginFor(this@RenpyLauncherActivity, eng)
                                    launchError = null
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (active) M3PrimaryContainer else Color.Transparent,
                                    contentColor = if (active) M3Primary else M3OnSurfaceVariant
                                )
                            ) {
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Status Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SurfaceContainerLow)
                            .border(1.dp, M3OutlineVariant, RoundedCornerShape(16.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val activePlugin = pluginInfo
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (activePlugin != null) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = if (activePlugin != null) M3Tertiary else M3Primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = if (activePlugin != null) "${activePlugin.label} Ready (v${activePlugin.versionName})"
                                    else "${selectedEngine.coreName} APK Not Installed",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = M3OnSurface
                                )
                                Text(
                                    text = if (activePlugin != null) "Tap Launch to start this game natively via SDL2 + Python."
                                    else "Install ${if (selectedEngine == EngineType.RENPY_7) "RPGForge-RenPy7-Plugin.apk" else "RPGForge-RenPy8-Plugin.apk"} to run ${selectedEngine.displayName} games natively.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = M3OnSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(color = M3OutlineVariant)

                        Text("PROJECT DIAGNOSTICS", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF777684), letterSpacing = 0.7.sp)
                        Text(rpaSummary, style = MaterialTheme.typography.bodySmall, color = M3OnSurfaceVariant, lineHeight = 18.sp)
                        Text("Path: $rootPath", fontSize = 11.sp, color = Color(0xFF7B7A88))

                        launchError?.let { err ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF2B1215))
                                    .padding(10.dp)
                            ) {
                                Text("Launch Error: $err", fontSize = 11.5.sp, color = Color(0xFFF2B8B5))
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    val currentPlugin = pluginInfo
                    if (currentPlugin != null) {
                        Button(
                            onClick = {
                                val res = RenpyRuntimeBridge.launchWithPlugin(this@RenpyLauncherActivity, currentPlugin, gameTitle, rootPath, options)
                                if (res.isSuccess) finish()
                                else launchError = res.exceptionOrNull()?.message
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = M3Primary, contentColor = M3OnPrimary)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Launch with ${selectedEngine.displayName}", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = {
                                pluginInfo = RenpyRuntimeBridge.findPluginFor(this@RenpyLauncherActivity, selectedEngine)
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = M3TertiaryContainer, contentColor = M3Tertiary)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Re-Check Installed Plugin", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceContainerLow)
                            .border(1.dp, M3OutlineVariant, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = M3Primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Why separate Ren'Py 7 & 8 plugins? Ren'Py 7 uses Python 2.7 and Ren'Py 8 uses Python 3.9+, both shipping librenpython.so. Keeping them as side-by-side plugins keeps RPGForge tiny (~19 MB) and lets both engines coexist cleanly.",
                            fontSize = 11.5.sp,
                            lineHeight = 16.5.sp,
                            color = M3OnSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    private fun inspectRenpyGame(root: File): String {
        val gameDir = File(root, "game")
        if (!gameDir.exists() || !gameDir.isDirectory) return "game/ directory not found inside selected root."
        val files = gameDir.listFiles().orEmpty()
        val rpaFiles = files.filter { it.isFile && it.extension.equals("rpa", ignoreCase = true) }
        val rpycCount = files.count { it.isFile && it.extension.equals("rpyc", ignoreCase = true) }
        val rpyCount = files.count { it.isFile && it.extension.equals("rpy", ignoreCase = true) }
        val validRpas = rpaFiles.mapNotNull { f -> RpaArchiveReader.readHeader(f)?.let { "${f.name} (${it.formatVersion})" } }
        return buildString {
            append("Scripts in game/: $rpyCount .rpy, $rpycCount .rpyc")
            if (rpaFiles.isNotEmpty()) {
                append("\nArchives: ${validRpas.size}/${rpaFiles.size} valid RPA")
                if (validRpas.isNotEmpty()) append(" [${validRpas.take(3).joinToString(", ")}]")
            }
        }
    }

    companion object {
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_ROOT_PATH = "extra_root_path"
        private const val EXTRA_ENGINE = "extra_engine"
        private const val EXTRA_RENDERER = "extra_renderer"
        private const val EXTRA_HW_VIDEO = "extra_hw_video"
        private const val EXTRA_DEV_CONSOLE = "extra_dev_console"
        private const val EXTRA_AUTOSAVE_PAUSE = "extra_autosave_pause"
        private const val EXTRA_ISOLATED_SAVES = "extra_isolated_saves"

        fun createIntent(
            context: Context,
            title: String,
            rootPath: String,
            engineType: EngineType,
            options: RenpyLaunchOptions
        ): Intent = Intent(context, RenpyLauncherActivity::class.java).apply {
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_ROOT_PATH, rootPath)
            putExtra(EXTRA_ENGINE, engineType.name)
            putExtra(EXTRA_RENDERER, options.renderer)
            putExtra(EXTRA_HW_VIDEO, options.hardwareVideo)
            putExtra(EXTRA_DEV_CONSOLE, options.devConsoleCheats)
            putExtra(EXTRA_AUTOSAVE_PAUSE, options.autoSaveOnPause)
            putExtra(EXTRA_ISOLATED_SAVES, options.isolatedSaves)
        }
    }
}
