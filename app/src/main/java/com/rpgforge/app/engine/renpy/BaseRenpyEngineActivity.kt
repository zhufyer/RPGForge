package com.rpgforge.app.engine.renpy

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.rpgforge.app.R
import com.rpgforge.app.core.detector.GameDetector
import com.rpgforge.app.core.model.EngineType
import com.rpgforge.app.core.storage.EngineModuleId
import com.rpgforge.app.core.storage.ModuleManager
import com.rpgforge.app.core.storage.SafPathResolver
import com.rpgforge.app.core.storage.SettingsStore
import com.rpgforge.app.engine.shared.FrameGenEngine
import com.rpgforge.app.engine.shared.FrameGenMode
import com.rpgforge.app.engine.shared.FrameGenStats
import com.rpgforge.app.engine.shared.NativeCustomKeymapOverlay
import com.rpgforge.app.engine.shared.NativeDrawerAction
import com.rpgforge.app.engine.shared.NativeDrawerCallbacks
import com.rpgforge.app.engine.shared.NativeFrameGenController
import com.rpgforge.app.engine.shared.NativeGameGuardianOverlay
import com.rpgforge.app.engine.shared.NativeGameOverlayHelper
import com.rpgforge.app.engine.shared.NativeGgEngineBridge
import org.json.JSONArray
import org.json.JSONObject
import org.libsdl.app.SDLActivity
import org.renpy.android.PythonSDLActivity
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.math.abs

abstract class BaseRenpyEngineActivity : PythonSDLActivity() {

    private var gameDir: String = ""
    private var gameTitle: String = "Ren'Py Game"
    private var coverPath: String = ""
    private var rendererPref: String = "auto"
    private var hwVideo: Boolean = true
    private var devConsole: Boolean = true
    private var autoSavePause: Boolean = true
    private var isolatedSaves: Boolean = true
    private var forceEngineVersion: Boolean = false

    private var loadingOverlay: FrameLayout? = null
    private var quickBarView: View? = null
    private var menuFabView: View? = null
    private var hideHudFabView: View? = null
    private var hudRestoreEdgeView: View? = null
    private var hudHidden: Boolean = false
    private var quickBarWasVisibleBeforeHide: Boolean = false
    private var activeDrawerView: View? = null
    private var nativeFrameGen: NativeFrameGenController? = null
    private var customKeymapOverlay: NativeCustomKeymapOverlay? = null
    private var ggOverlay: NativeGameGuardianOverlay? = null
    private var currentFrameGenMode: FrameGenMode = FrameGenMode.OFF
    @Volatile
    private var latestFrameGenStats: FrameGenStats = FrameGenStats()
    private val uiHandler = Handler(Looper.getMainLooper())
    private val bridgeExecutor = Executors.newSingleThreadExecutor()
    @Volatile
    private var bridgePort: Int = 0
    @Volatile
    private var presplashHidden = false
    @Volatile
    private var showingErrorDialog = false
    private var skipProcessKillOnDestroy = false
    private val preLaunchRenpyLogFingerprints = mutableMapOf<String, String?>()

    /** Called via pyjnius from renpy_main.py when the local Python control/data bridge starts. */
    @Suppress("unused")
    fun setRenpyBridgePort(port: Int) {
        if (port in 1..65535) {
            bridgePort = port
            Log.i("RPGForgeRenPy", "Connected to Live Ren'Py Bridge on 127.0.0.1:$port")
        }
    }

    abstract val moduleVersionLabel: String
    abstract val engineShortBadge: String
    abstract val engineAccentHex: String

    private fun resolveGameRootDir(raw: String): File? {
        if (raw.isBlank()) return null
        var f = File(raw)
        if (f.isFile) f = f.parentFile ?: return null
        if (!f.isDirectory) return null
        if (f.name.equals("game", ignoreCase = true) && !File(f, "game").isDirectory) {
            val parent = f.parentFile
            if (parent != null && parent.isDirectory) return parent
        }
        return f
    }

    /**
     * Syncs our latest bundled renpy_main.py bootloader and patches bootstrap.py / loader.py
     * inside the already-extracted module dir so existing installs get the fix immediately.
     */
    private fun syncRenpyBootloader(privateDir: File) {
        runCatching {
            val bundledMain = assets.open("renpy_main.py").bufferedReader().use { it.readText() }
            val targetMain = File(privateDir, "main.py")
            if (!targetMain.isFile || runCatching { targetMain.readText() }.getOrNull() != bundledMain) {
                targetMain.writeText(bundledMain)
            }
            File(privateDir, "main.pyo").delete()
            File(privateDir, "main.pyc").delete()
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to sync renpy_main.py: ${it.message}")
        }

        // Patch renpy/bootstrap.py idempotently (and self-heal any double-patched block from earlier builds)
        runCatching {
            val bs = File(privateDir, "renpy/bootstrap.py")
            if (bs.isFile) {
                val orig = bs.readText()
                val patched = patchBootstrapPySource(orig)
                if (patched != orig) {
                    bs.writeText(patched)
                    File(privateDir, "renpy/bootstrap.pyc").delete()
                    File(privateDir, "renpy/bootstrap.pyo").delete()
                    File(privateDir, "renpy/__pycache__").deleteRecursively()
                }
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to patch bootstrap.py: ${it.message}")
        }

        // Patch renpy/__init__.py so built-in _renpy.__file__ == None never crashes os.path.dirname()
        runCatching {
            val initPy = File(privateDir, "renpy/__init__.py")
            if (initPy.isFile) {
                var src = initPy.readText()
                var changed = false
                val old8 = "if getattr(_renpy, \"__file__\", \"built-in\") != \"built-in\":"
                val new8 = "if getattr(_renpy, \"__file__\", None) not in (None, \"\", \"built-in\"):"
                if (src.contains(old8)) {
                    src = src.replace(old8, new8)
                    changed = true
                }
                val old7 = "if hasattr(_renpy, '__file__') and _renpy.__file__ != \"built-in\":"
                val new7 = "if getattr(_renpy, '__file__', None) not in (None, '', 'built-in'):"
                if (src.contains(old7)) {
                    src = src.replace(old7, new7)
                    changed = true
                }
                if (changed) {
                    initPy.writeText(src)
                    File(privateDir, "renpy/__init__.pyc").delete()
                    File(privateDir, "renpy/__init__.pyo").delete()
                    File(privateDir, "renpy/__pycache__").deleteRecursively()
                }
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to patch renpy/__init__.py: ${it.message}")
        }

        // Guard android.apk.APK calls in renpy/loader.py
        runCatching {
            val ld = File(privateDir, "renpy/loader.py")
            if (ld.isFile) {
                var src = ld.readText()
                var changed = false
                val target8 = "    apks.append(android.apk.APK(prefix=\"assets/x-renpy/x-common/\"))\n"
                if (src.contains(target8) && !src.contains("    try:\n        apks.append(android.apk.APK(prefix=\"assets/x-renpy/x-common/\"))")) {
                    src = src.replace(
                        target8,
                        "    try:\n        apks.append(android.apk.APK(prefix=\"assets/x-renpy/x-common/\"))\n    except Exception:\n        pass\n"
                    )
                    changed = true
                }
                val target7 =
                    "    if renpy.config.renpy_base == renpy.config.basedir:\n" +
                    "        # Read the game data from the APK.\n\n" +
                    "        apks.append(android.apk.APK(prefix='assets/x-game/'))\n" +
                    "        game_apks.append(apks[0])\n\n" +
                    "    apks.append(android.apk.APK(prefix='assets/x-renpy/x-common/'))"
                if (src.contains(target7)) {
                    src = src.replace(
                        target7,
                        "    try:\n" +
                        "        if renpy.config.renpy_base == renpy.config.basedir and not os.environ.get('RPGFORGE_GAME_DIR'):\n" +
                        "            apks.append(android.apk.APK(prefix='assets/x-game/'))\n" +
                        "            game_apks.append(apks[0])\n" +
                        "        apks.append(android.apk.APK(prefix='assets/x-renpy/x-common/'))\n" +
                        "    except Exception:\n" +
                        "        pass"
                    )
                    changed = true
                }
                if (changed) {
                    ld.writeText(src)
                    File(privateDir, "renpy/loader.pyc").delete()
                    File(privateDir, "renpy/loader.pyo").delete()
                    File(privateDir, "renpy/__pycache__").deleteRecursively()
                }
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to patch loader.py: ${it.message}")
        }

        // Patch renpy/gl2/live2d.py: search RPGFORGE_NATIVE_LIB_DIR for libLive2DCubismCore.so
        // and fix upstream Ren'Py 8.5.3 bug where failed load swallowed the exception and SIGSEGV'd.
        runCatching {
            val l2d = File(privateDir, "renpy/gl2/live2d.py")
            if (l2d.isFile) {
                val orig = l2d.readText()
                val patched = patchLive2dPySource(orig)
                if (patched != orig) {
                    l2d.writeText(patched)
                    File(privateDir, "renpy/gl2/live2d.pyc").delete()
                    File(privateDir, "renpy/gl2/live2d.pyo").delete()
                    File(privateDir, "renpy/gl2/__pycache__").deleteRecursively()
                }
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to patch renpy/gl2/live2d.py: ${it.message}")
        }

        // Patch renpy/gl2/gl2shadercache.py: backport Ren'Py 8.6 glsl=/default_* kwargs,
        // GLSL 300->100 translation, and guard non-string kwargs so register_shader never crashes with TypeError.
        runCatching {
            val sc = File(privateDir, "renpy/gl2/gl2shadercache.py")
            if (sc.isFile) {
                val orig = sc.readText()
                val patched = patchGl2ShaderCachePySource(orig)
                if (patched != orig) {
                    sc.writeText(patched)
                    File(privateDir, "renpy/gl2/gl2shadercache.pyc").delete()
                    File(privateDir, "renpy/gl2/gl2shadercache.pyo").delete()
                    File(privateDir, "renpy/gl2/__pycache__").deleteRecursively()
                }
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to patch renpy/gl2/gl2shadercache.py: ${it.message}")
        }

        // Patch renpy/ast.py: backport Ren'Py 8.6 With(expr=None) handling so 8.6 .rpyc scripts
        // never crash with TypeError: eval() arg 1 must be a string, bytes or code object.
        runCatching {
            val astFile = File(privateDir, "renpy/ast.py")
            if (astFile.isFile) {
                val orig = astFile.readText()
                val patched = patchAstPySource(orig)
                if (patched != orig) {
                    astFile.writeText(patched)
                    File(privateDir, "renpy/ast.pyc").delete()
                    File(privateDir, "renpy/ast.pyo").delete()
                    File(privateDir, "renpy/__pycache__").deleteRecursively()
                }
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to patch renpy/ast.py: ${it.message}")
        }

        // Patch renpy/display/pgrender.py: add pure-Python WebP RIFF/ANMF/VP8X demuxer +
        // Android ImageDecoder/BitmapFactory fallback so animated/extended WebP & AVIF never fail to load.
        runCatching {
            val pgr = File(privateDir, "renpy/display/pgrender.py")
            if (pgr.isFile) {
                val orig = pgr.readText()
                val patched = patchPgRenderPySource(orig)
                if (patched != orig) {
                    pgr.writeText(patched)
                    File(privateDir, "renpy/display/pgrender.pyc").delete()
                    File(privateDir, "renpy/display/pgrender.pyo").delete()
                    File(privateDir, "renpy/display/__pycache__").deleteRecursively()
                }
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "Failed to patch renpy/display/pgrender.py: ${it.message}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val rawGameDir = intent.getStringExtra(EXTRA_GAME_DIR).orEmpty()
        gameTitle = intent.getStringExtra(EXTRA_GAME_TITLE)?.takeIf { it.isNotBlank() } ?: "Ren'Py Game"
        coverPath = intent.getStringExtra(EXTRA_COVER_PATH).orEmpty()
        rendererPref = intent.getStringExtra(EXTRA_RENDERER) ?: "auto"
        hwVideo = intent.getBooleanExtra(EXTRA_HW_VIDEO, true)
        devConsole = intent.getBooleanExtra(EXTRA_DEV_CONSOLE, true)
        autoSavePause = intent.getBooleanExtra(EXTRA_AUTOSAVE_PAUSE, true)
        isolatedSaves = intent.getBooleanExtra(EXTRA_ISOLATED_SAVES, true)
        forceEngineVersion = intent.getBooleanExtra(EXTRA_FORCE_ENGINE_VERSION, false)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        // 1. Storage permission preflight (Android 11+ external game directories)
        val isExternalPath = rawGameDir.startsWith("/storage/") || rawGameDir.startsWith("/sdcard/")
        if (isExternalPath && !SafPathResolver.hasFullStorageAccess(this)) {
            super.onCreate(savedInstanceState)
            showStoragePermissionDialog()
            return
        }

        val resolvedRoot = resolveGameRootDir(rawGameDir)
        gameDir = resolvedRoot?.absolutePath ?: rawGameDir

        val privateDir = File(filesDir, "rf_modules/${getModuleSubdir()}")
        if (!File(privateDir, "main.py").isFile || resolvedRoot == null || !resolvedRoot.isDirectory) {
            super.onCreate(savedInstanceState)
            Toast.makeText(
                this,
                if (resolvedRoot == null) "Game folder missing: $rawGameDir" else "Module $moduleVersionLabel is not installed.",
                Toast.LENGTH_LONG
            ).show()
            finish()
            return
        }

        // 2. Verify actual read access on game directory (catches scoped-storage blocks cleanly)
        val probeDir = File(resolvedRoot, "game").takeIf { it.isDirectory } ?: resolvedRoot
        if (probeDir.listFiles() == null) {
            super.onCreate(savedInstanceState)
            showStoragePermissionDialog()
            return
        }

        // 3. Auto-recheck Ren'Py 7 vs 8 mismatch for games imported under older detection logic
        if (!forceEngineVersion) {
            val detected = GameDetector.detectRenpyVersionForRoot(resolvedRoot)
            val thisIsRenpy7 = getModuleSubdir() == EngineModuleId.RENPY_7.dirName
            if (detected == EngineType.RENPY_7 && !thisIsRenpy7 && ModuleManager.isInstalled(this, EngineModuleId.RENPY_7)) {
                Log.i("RPGForgeRenPy", "Auto-routing Ren'Py 7 game to Renpy7EngineActivity: $gameDir")
                skipProcessKillOnDestroy = true
                super.onCreate(savedInstanceState)
                launchAlternateRenpyEngine(targetRenpy7 = true)
                return
            } else if (detected == EngineType.RENPY_8 && thisIsRenpy7 && ModuleManager.isInstalled(this, EngineModuleId.RENPY_8)) {
                Log.i("RPGForgeRenPy", "Auto-routing Ren'Py 8 game to Renpy8EngineActivity: $gameDir")
                skipProcessKillOnDestroy = true
                super.onCreate(savedInstanceState)
                launchAlternateRenpyEngine(targetRenpy7 = false)
                return
            }
        }

        // 4. Keep on-device bootloader & bootstrap.py/loader.py up to date
        syncRenpyBootloader(privateDir)

        val currentEngine = if (getModuleSubdir() == EngineModuleId.RENPY_7.dirName) EngineType.RENPY_7 else EngineType.RENPY_8
        RenpySessionTracker.updateActiveSession(
            context = this,
            moduleLabel = moduleVersionLabel,
            engineType = currentEngine,
            gameTitle = gameTitle,
            gameDir = gameDir
        )

        // Preserve but fingerprint existing game-folder diagnostics before Ren'Py starts.
        // Games imported from JoiPlay often already have traceback.txt/log.txt from a different
        // Python runtime; never present those stale files as the current RPGForge crash.
        snapshotPreLaunchRenpyLogs()

        super.onCreate(savedInstanceState)
        applyImmersiveFullscreen()
        installRpgForgeOverlays()

        uiHandler.postDelayed({
            if (!presplashHidden && !isFinishing && !showingErrorDialog) {
                hideLoadingOverlay()
                checkAndReportStartupError()
            }
        }, 12_000L)
    }

    private fun showStoragePermissionDialog() {
        showingErrorDialog = true
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Storage Access Required")
            .setMessage("RPGForge needs All Files Access to read external Ren'Py game files at:\n$gameDir")
            .setCancelable(false)
            .setPositiveButton("Open Settings") { _, _ ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    } else {
                        startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                        )
                    }
                }
                finish()
            }
            .setNegativeButton("Close") { _, _ -> finish() }
            .show()
    }

    private fun launchAlternateRenpyEngine(targetRenpy7: Boolean) {
        val opts = RenpyLaunchOptions(
            renderer = rendererPref,
            hardwareVideo = hwVideo,
            devConsoleCheats = devConsole,
            autoSaveOnPause = autoSavePause,
            isolatedSaves = isolatedSaves
        )
        val targetIntent = if (targetRenpy7) {
            Renpy7EngineActivity.createIntent(this, gameTitle, gameDir, opts, coverPath.ifBlank { null })
        } else {
            Renpy8EngineActivity.createIntent(this, gameTitle, gameDir, opts, coverPath.ifBlank { null })
        }.apply {
            putExtra(EXTRA_FORCE_ENGINE_VERSION, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(targetIntent)
        finish()
    }

    override fun onPreparePythonExtra(privateDir: File, publicDir: File) {
        Log.i("RPGForgeRenPy", "Injecting env for $gameTitle ($moduleVersionLabel) -> $gameDir")
        // Preload bundled Live2D Cubism Core 5-r.5 so SDL_LoadObject("libLive2DCubismCore.so") always succeeds
        runCatching { System.loadLibrary("Live2DCubismCore") }
            .onSuccess { Log.i("RPGForgeRenPy", "Preloaded libLive2DCubismCore.so") }
            .onFailure { Log.i("RPGForgeRenPy", "libLive2DCubismCore.so not loaded for ABI: ${it.message}") }

        nativeSetEnv("RPGFORGE_NATIVE_LIB_DIR", applicationInfo.nativeLibraryDir)
        val expectedPythonMajor = if (getModuleSubdir() == EngineModuleId.RENPY_7.dirName) "2" else "3"
        nativeSetEnv("RPGFORGE_EXPECTED_PY_MAJOR", expectedPythonMajor)
        nativeSetEnv("RPGFORGE_GAME_DIR", gameDir)
        nativeSetEnv("RPGFORGE_GAME_TITLE", gameTitle)
        // Every save lives in RPGForge/Saves/<Game Name>/ on the shared public root.
        runCatching {
            val saveDir = com.rpgforge.app.core.storage.RpgForgeStorage
                .gameSavesDir(this, gameTitle, gameDir)
            nativeSetEnv("RPGFORGE_SAVE_DIR", saveDir.absolutePath)
            nativeSetEnv("RPGFORGE_ROOT", com.rpgforge.app.core.storage.RpgForgeStorage.root(this).absolutePath)
        }
        nativeSetEnv("RPGFORGE_ISOLATED_SAVES", if (isolatedSaves) "1" else "0")
        nativeSetEnv("RPGFORGE_DEV_CONSOLE", if (devConsole) "1" else "0")
        nativeSetEnv("RPGFORGE_AUTOSAVE_PAUSE", if (autoSavePause) "1" else "0")
        nativeSetEnv("RENPY_PERFORMANCE_TEST", "0")
        nativeSetEnv("RENPY_GL_VSYNC", "1")
        nativeSetEnv("SDL_ANDROID_BLOCK_ON_PAUSE", "0")

        // Android Ren'Py only supports gles2; never pass desktop angle2/gl2/sw!
        nativeSetEnv("RENPY_RENDERER", "gles2")

        if (!hwVideo) {
            nativeSetEnv("RENPY_DISABLE_HW_VIDEO", "1")
        }

        runCatching { File(gameDir, "rpgforge_renpy_error.txt").delete() }
        runCatching { File(publicDir, "rpgforge_renpy_error.txt").delete() }
        runCatching { File(publicDir, "rpgforge_renpy_session.log").delete() }
        runCatching { File(publicDir, "rpgforge_renpy_bridge.port").delete() }
        bridgePort = 0
    }

    override fun reportStartupError(summary: String?, detail: String?) {
        super.reportStartupError(summary, detail)
        RenpySessionTracker.updateActiveSession(
            context = this,
            errorSummary = summary,
            errorDetail = detail
        )
    }

    override fun onNativeMainFinished(exitCode: Int) {
        RenpySessionTracker.updateActiveSession(context = this, exitCode = exitCode)
        val pubErr = File(getExternalFilesDir(null), "rpgforge_renpy_error.txt")
        val gameErr = File(gameDir, "rpgforge_renpy_error.txt")
        val hadStartupError = exitCode != 0 ||
            !presplashHidden ||
            !mLastStartupErrorSummary.isNullOrBlank() ||
            (pubErr.isFile && pubErr.length() > 0L) ||
            (gameErr.isFile && gameErr.length() > 0L)

        if (hadStartupError && !isFinishing) {
            Log.e("RPGForgeRenPy", "Ren'Py exited abnormally (rc=$exitCode, presplashHidden=$presplashHidden)")
            runOnUiThread {
                hideLoadingOverlay()
                showRenpyLogViewer(exitCode = exitCode, isFatalExit = true)
            }
        } else {
            runOnUiThread { finish() }
        }
    }

    override fun onRenpyPresplashHidden() {
        presplashHidden = true
        RenpySessionTracker.markFirstFrameShown(this)
        hideLoadingOverlay()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullscreen()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            val root = mFrameLayout
            if (root != null) {
                if (activeDrawerView != null) {
                    root.removeView(activeDrawerView)
                    activeDrawerView = null
                } else {
                    NativeGameOverlayHelper.showExitConfirmModal(
                        activity = this,
                        hostContainer = root,
                        onConfirm = {
                            RenpySessionTracker.markUserExit(this)
                            finish()
                        },
                        onCancel = { applyImmersiveFullscreen() }
                    )
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        // Ren'Py writes into RPGForge/Saves/<Game> directly (RPGFORGE_SAVE_DIR), but a
        // game may also keep saves next to itself; mirror both so nothing is lost.
        runCatching {
            val shared = com.rpgforge.app.core.storage.RpgForgeStorage
                .gameSavesDir(this, gameTitle, gameDir)
            listOf(File(gameDir, "saves"), File(gameDir, "game/saves"))
                .filter { it.isDirectory }
                .forEach { src -> runCatching { src.copyRecursively(shared, overwrite = true) } }
        }
        super.onPause()
    }

    override fun onDestroy() {
        runCatching { nativeFrameGen?.stop() }
        nativeFrameGen = null
        runCatching { customKeymapOverlay?.destroy() }
        customKeymapOverlay = null
        runCatching { ggOverlay?.destroy() }
        ggOverlay = null
        uiHandler.removeCallbacksAndMessages(null)
        runCatching { bridgeExecutor.shutdownNow() }
        super.onDestroy()
        if (!skipProcessKillOnDestroy) {
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    private fun applyImmersiveFullscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun installRpgForgeOverlays() {
        val root = mFrameLayout ?: return

        // 1. GameFusion-style Blurred Cover Launch Screen
        val overlay = NativeGameOverlayHelper.createLaunchOverlay(
            activity = this,
            gameTitle = gameTitle,
            engineShortTag = engineShortBadge,
            accentHex = engineAccentHex,
            coverPath = coverPath.ifBlank { null },
            fallbackEmblemResId = R.drawable.rpgforge_emblem
        )
        root.addView(overlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        loadingOverlay = overlay

        // 2. Quick Controls Bar (toggled from Glassmorphic Drawer)
        val qBar = buildQuickControlsBar()
        qBar.visibility = View.GONE
        root.addView(
            qBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = dp(12) }
        )
        quickBarView = qBar

        // 3. Draggable Pure Hexagonal 3-Line Menu Handle
        val fab = buildDraggableMenuPill()
        root.addView(
            fab,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(14)
                marginEnd = dp(14)
            }
        )
        menuFabView = fab

        // 4. Universal Per-Game Custom Keymap Overlay (drag/resize/add any PC key)
        customKeymapOverlay = NativeCustomKeymapOverlay(
            activity = this,
            hostContainer = root,
            gameKey = gameDir.ifBlank { gameTitle },
            onKeyEvent = { androidKeyCode, pressed ->
                runCatching {
                    if (pressed) SDLActivity.onNativeKeyDown(androidKeyCode)
                    else SDLActivity.onNativeKeyUp(androidKeyCode)
                }
            }
        )

        // 5. Separate Draggable GameGuardian Floating Button + 4-Tab Overlay
        ggOverlay = NativeGameGuardianOverlay(
            activity = this,
            hostContainer = root,
            bridge = object : NativeGgEngineBridge {
                override val gameTitle: String get() = this@BaseRenpyEngineActivity.gameTitle
                override val engineLabel: String get() = "Ren'Py ($engineShortBadge)"
                override fun setSpeed(multiplier: Float) {
                    triggerRenpyAction("speed:$multiplier", showToast = false)
                }
                override fun timeJump(seconds: Double) {
                    triggerRenpyAction("time_jump:$seconds", showToast = true)
                }
                override fun openConsole() {
                    openRenpyConsoleReliably()
                }
                override fun evalScript(code: String, onResult: (String) -> Unit) {
                    evalRenpyPythonDirect(code, onResult)
                }
                override fun quickActions(): List<Pair<String, () -> Unit>> = listOf(
                    "Dev Mode" to { triggerRenpyAction("toggle_developer", showToast = true) },
                    "Skip Unseen" to { triggerRenpyAction("toggle_skip_unseen", showToast = true) },
                    "Unlock Rollback" to { triggerRenpyAction("unlock_rollback", showToast = true) },
                    "Open Console" to { openRenpyConsoleReliably() },
                    "Live Python REPL" to { showLivePythonConsoleDialog() }
                )
            }
        ).also { it.attachFloatingButton() }

        // 6. Draggable Compact Hexagonal Hide-HUD Button + Minimal Edge Restore Tab
        val hideFab = buildDraggableHideHudFab()
        root.addView(
            hideFab,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(122)
                marginEnd = dp(18)
            }
        )
        hideHudFabView = hideFab

        val restoreEdge = NativeGameOverlayHelper.createHiddenHudRestoreEdge(this) {
            setHudHidden(false)
        }.apply { visibility = View.GONE }
        root.addView(restoreEdge)
        hudRestoreEdgeView = restoreEdge
    }

    private fun buildDraggableHideHudFab(): View {
        val btn = NativeGameOverlayHelper.createHideHudButtonView(this)
        var downX = 0f
        var downY = 0f
        var dX = 0f
        var dY = 0f
        var moved = false
        btn.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    dX = v.x - ev.rawX; dY = v.y - ev.rawY
                    moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(ev.rawX - downX) > dp(6) || abs(ev.rawY - downY) > dp(6)) moved = true
                    if (moved) {
                        val p = v.parent as? View
                        v.x = (ev.rawX + dX).coerceIn(0f, ((p?.width ?: 1000) - v.width).coerceAtLeast(0).toFloat())
                        v.y = (ev.rawY + dY).coerceIn(0f, ((p?.height ?: 600) - v.height).coerceAtLeast(0).toFloat())
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) setHudHidden(true)
                    true
                }
                else -> false
            }
        }
        return btn
    }

    private fun setHudHidden(hidden: Boolean) {
        hudHidden = hidden
        if (hidden) {
            quickBarWasVisibleBeforeHide = quickBarView?.visibility == View.VISIBLE
            menuFabView?.visibility = View.GONE
            hideHudFabView?.visibility = View.GONE
            quickBarView?.visibility = View.GONE
            ggOverlay?.setFloatingVisible(false)
            customKeymapOverlay?.setHudSuppressed(true)
            hudRestoreEdgeView?.visibility = View.VISIBLE
            Toast.makeText(this, "HUD hidden — tap right edge to restore", Toast.LENGTH_SHORT).show()
        } else {
            menuFabView?.visibility = View.VISIBLE
            hideHudFabView?.visibility = View.VISIBLE
            if (quickBarWasVisibleBeforeHide) quickBarView?.visibility = View.VISIBLE
            ggOverlay?.setFloatingVisible(true)
            customKeymapOverlay?.setHudSuppressed(false)
            hudRestoreEdgeView?.visibility = View.GONE
        }
    }

    private fun hideLoadingOverlay() {
        runOnUiThread {
            val ov = loadingOverlay ?: return@runOnUiThread
            ov.animate()
                .alpha(0f)
                .setDuration(280L)
                .withEndAction {
                    mFrameLayout?.removeView(ov)
                    loadingOverlay = null
                }
                .start()
        }
    }

    private fun buildDraggableMenuPill(): View {
        val pill = NativeGameOverlayHelper.createMenuPillView(this, "#5522D3EE")

        var downRawX = 0f
        var downRawY = 0f
        var dX = 0f
        var dY = 0f
        var moved = false

        pill.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dX = v.x - event.rawX
                    dY = v.y - event.rawY
                    moved = false
                    v.alpha = 1f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.rawX - downRawX) > dp(6) || abs(event.rawY - downRawY) > dp(6)) moved = true
                    if (moved) {
                        val parent = v.parent as? View
                        val maxX = (parent?.width ?: 1000) - v.width
                        val maxY = (parent?.height ?: 600) - v.height
                        v.x = (event.rawX + dX).coerceIn(0f, maxX.coerceAtLeast(0).toFloat())
                        v.y = (event.rawY + dY).coerceIn(0f, maxY.coerceAtLeast(0).toFloat())
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.alpha = 0.84f
                    if (!moved) openInGameMenu()
                    true
                }
                else -> false
            }
        }
        return pill
    }

    private fun buildQuickControlsBar(): View {
        val container = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#DF10161E"))
                setStroke(dp(1), Color.parseColor("#33445566"))
            }
        }

        val actions = listOf(
            Triple("Back", "rollback", KeyEvent.KEYCODE_PAGE_UP),
            Triple("Menu", "game_menu", KeyEvent.KEYCODE_ESCAPE),
            Triple("Next", "advance", KeyEvent.KEYCODE_ENTER),
            Triple("Skip", "toggle_skip", KeyEvent.KEYCODE_TAB),
            Triple("Auto", "toggle_auto", KeyEvent.KEYCODE_A),
            Triple("Hide", "hide_ui", KeyEvent.KEYCODE_H),
            Triple("Q.Save", "quick_save", KeyEvent.KEYCODE_F5),
            Triple("Q.Load", "quick_load", KeyEvent.KEYCODE_F9)
        )

        actions.forEach { (label, bridgeAction, keyCode) ->
            val btn = TextView(this).apply {
                text = label
                setTextColor(Color.parseColor("#E6EAF2"))
                textSize = 11.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setPadding(dp(11), dp(7), dp(11), dp(7))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.parseColor("#1D2632"))
                }
                setOnClickListener { triggerRenpyAction(bridgeAction, keyCode) }
            }
            row.addView(btn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) })
        }
        container.addView(row)
        return container
    }

    private fun resolveBridgePort(): Int {
        if (bridgePort in 1..65535) return bridgePort
        val pubDir = getExternalFilesDir(null) ?: return 0
        val portFile = File(pubDir, "rpgforge_renpy_bridge.port")
        if (portFile.isFile) {
            val parsed = runCatching { portFile.readText().trim().toInt() }.getOrDefault(0)
            if (parsed in 1..65535) {
                bridgePort = parsed
                return parsed
            }
        }
        return 0
    }

    private fun callRenpyBridge(
        method: String,
        endpoint: String,
        body: JSONObject? = null,
        onResult: (JSONObject?) -> Unit
    ) {
        val port = resolveBridgePort()
        if (port <= 0) {
            uiHandler.post { onResult(null) }
            return
        }
        bridgeExecutor.execute {
            val result = runCatching {
                val conn = (URL("http://127.0.0.1:$port$endpoint").openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 2000
                    readTimeout = 3000
                    doInput = true
                    if (body != null) {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                }
                if (body != null) {
                    val bytes = body.toString().toByteArray(Charsets.UTF_8)
                    conn.outputStream.use { it.write(bytes) }
                }
                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                if (text.isNotBlank()) JSONObject(text) else null
            }.getOrNull()
            uiHandler.post { onResult(result) }
        }
    }

    private fun triggerRenpyAction(actionName: String, fallbackKeyCode: Int? = null, showToast: Boolean = false) {
        val port = resolveBridgePort()
        if (port <= 0) {
            if (fallbackKeyCode != null) sendSdlKeyTap(fallbackKeyCode)
            else Toast.makeText(this, "Ren'Py engine is still starting...", Toast.LENGTH_SHORT).show()
            return
        }
        callRenpyBridge("POST", "/action", JSONObject().put("action", actionName)) { resp ->
            val ok = resp?.optBoolean("ok", false) == true
            if (ok) {
                if (showToast) {
                    val msg = resp?.optString("message").orEmpty()
                    if (msg.isNotBlank()) Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            } else if (fallbackKeyCode != null) {
                sendSdlKeyTap(fallbackKeyCode)
            } else {
                val err = resp?.optString("error").orEmpty().ifBlank { "Action unavailable right now" }
                Toast.makeText(this, err, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openRenpyConsoleReliably() {
        val port = resolveBridgePort()
        if (port > 0) {
            callRenpyBridge("POST", "/action", JSONObject().put("action", "console")) { resp ->
                val ok = resp?.optBoolean("ok", false) == true
                if (ok) {
                    Toast.makeText(this, resp?.optString("message").orEmpty().ifBlank { "Ren'Py Console opened" }, Toast.LENGTH_SHORT).show()
                    uiHandler.postDelayed({ toggleSoftKeyboard() }, 220L)
                } else {
                    sendShiftOCombo()
                    showLivePythonConsoleDialog()
                }
            }
        } else {
            sendShiftOCombo()
            Toast.makeText(this, "Sent Shift+O (Ren'Py starting…)", Toast.LENGTH_SHORT).show()
        }
    }

    private fun sendShiftOCombo() {
        runCatching {
            SDLActivity.onNativeKeyDown(KeyEvent.KEYCODE_SHIFT_LEFT)
            uiHandler.postDelayed({
                runCatching { SDLActivity.onNativeKeyDown(KeyEvent.KEYCODE_O) }
                uiHandler.postDelayed({
                    runCatching {
                        SDLActivity.onNativeKeyUp(KeyEvent.KEYCODE_O)
                        SDLActivity.onNativeKeyUp(KeyEvent.KEYCODE_SHIFT_LEFT)
                    }
                }, 70L)
            }, 35L)
        }
    }

    private fun evalRenpyPythonDirect(code: String, onResult: (String) -> Unit) {
        val port = resolveBridgePort()
        if (port <= 0) {
            onResult("Error: Ren'Py bridge not ready yet")
            return
        }
        callRenpyBridge("POST", "/exec", JSONObject().put("code", code)) { resp ->
            val ok = resp?.optBoolean("ok", false) == true
            val out = if (ok) {
                resp?.optString("output").orEmpty().ifBlank { resp?.optString("message").orEmpty().ifBlank { "OK" } }
            } else {
                "Error: " + resp?.optString("error").orEmpty().ifBlank { "Execution failed" }
            }
            onResult(out)
        }
    }

    private fun showLivePythonConsoleDialog() {
        val history = StringBuilder(">>> RPGForge Live Ren'Py Python Console (renpy.store)\n")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(Color.parseColor("#0A0A10"))
        }
        val outScroll = ScrollView(this)
        val outTv = TextView(this).apply {
            text = history.toString()
            setTextColor(Color.parseColor("#E6E6F2"))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        outScroll.addView(outTv)
        box.addView(outScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(190)))

        val input = EditText(this).apply {
            hint = "e.g. money = 99999  or  renpy.jump('start')"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7A7A8C"))
            textSize = 12.5f
            typeface = Typeface.MONOSPACE
            setSingleLine(true)
        }
        box.addView(input)

        val dlg = AlertDialog.Builder(this)
            .setTitle("Ren'Py Live Console")
            .setView(box)
            .setPositiveButton("Execute", null)
            .setNeutralButton("Native Shift+O") { _, _ -> openRenpyConsoleReliably() }
            .setNegativeButton("Close", null)
            .create()

        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val cmd = input.text.toString().trim()
                if (cmd.isEmpty()) return@setOnClickListener
                history.append(">>> ").append(cmd).append('\n')
                outTv.text = history.toString()
                input.setText("")
                evalRenpyPythonDirect(cmd) { res ->
                    history.append(res).append('\n')
                    outTv.text = history.toString()
                    outScroll.post { outScroll.fullScroll(View.FOCUS_DOWN) }
                }
            }
        }
        dlg.show()
    }

    private fun sendSdlKeyTap(androidKeyCode: Int) {
        runCatching {
            SDLActivity.onNativeKeyDown(androidKeyCode)
            uiHandler.postDelayed({
                runCatching { SDLActivity.onNativeKeyUp(androidKeyCode) }
            }, 65L)
        }
    }

    private fun openInGameMenu() {
        val root = mFrameLayout ?: return
        activeDrawerView?.let {
            root.removeView(it)
            activeDrawerView = null
            return
        }

        activeDrawerView = NativeGameOverlayHelper.showGlassmorphicDrawer(
            activity = this,
            hostContainer = root,
            callbacks = NativeDrawerCallbacks(
                gameTitle = gameTitle,
                engineLabel = "Ren'Py ($engineShortBadge)",
                moduleVersion = moduleVersionLabel,
                gameDir = gameDir,
                quickBarVisible = { quickBarView?.visibility == View.VISIBLE },
                onToggleQuickBar = { show -> quickBarView?.visibility = if (show) View.VISIBLE else View.GONE },
                onToggleKeyboard = { toggleSoftKeyboard() },
                onShowLogs = { showRenpyLogViewer() },
                onExitConfirmed = {
                    RenpySessionTracker.markUserExit(this)
                    finish()
                },
                onDismissDrawer = {
                    activeDrawerView = null
                    applyImmersiveFullscreen()
                },
                onHideHud = { setHudHidden(true) },
                controlActions = listOf(
                    NativeDrawerAction(
                        title = "Design Custom Keymap",
                        subtitle = "Add, drag, resize & bind any PC key for this game",
                        badge = "EDIT"
                    ) { customKeymapOverlay?.enterEditMode() },
                    NativeDrawerAction(
                        title = if (customKeymapOverlay?.isVisible() == true) "Hide Custom Keymap" else "Show Custom Keymap",
                        subtitle = "Toggle your per-game custom touch keys overlay",
                        badge = if (customKeymapOverlay?.isVisible() == true) "ON" else "OFF"
                    ) {
                        val next = !(customKeymapOverlay?.isVisible() ?: false)
                        customKeymapOverlay?.setVisible(next)
                    },
                    NativeDrawerAction("Game Menu", "Open in-game pause / save menu", "MENU") { triggerRenpyAction("game_menu", KeyEvent.KEYCODE_ESCAPE) },
                    NativeDrawerAction("Advance / Confirm", "Next dialogue line or select", "NEXT") { triggerRenpyAction("advance", KeyEvent.KEYCODE_ENTER) },
                    NativeDrawerAction("Rollback Dialogue", "Step back one scene/line", "BACK") { triggerRenpyAction("rollback", KeyEvent.KEYCODE_PAGE_UP) },
                    NativeDrawerAction("Toggle Skip", "Fast-forward dialogue text", "SKIP") { triggerRenpyAction("toggle_skip", KeyEvent.KEYCODE_TAB, showToast = true) },
                    NativeDrawerAction("Toggle Auto-Read", "Hands-free auto-forward mode", "AUTO") { triggerRenpyAction("toggle_auto", KeyEvent.KEYCODE_A, showToast = true) },
                    NativeDrawerAction("Hide / Show UI", "Clean screenshot / CG view", "HIDE") { triggerRenpyAction("hide_ui", KeyEvent.KEYCODE_H) }
                ),
                settingActions = listOf(
                    NativeDrawerAction("Developer Console (Shift+O)", "Open native Ren'Py interactive console", "CON") { openRenpyConsoleReliably() },
                    NativeDrawerAction("Live Python Console (Direct)", "Guaranteed live REPL on renpy.store", "REPL") { showLivePythonConsoleDialog() },
                    NativeDrawerAction("Quick Save", "Save immediately to quick slot", "SAVE") { triggerRenpyAction("quick_save", KeyEvent.KEYCODE_F5, showToast = true) },
                    NativeDrawerAction("Quick Load", "Reload latest quick save", "LOAD") { triggerRenpyAction("quick_load", KeyEvent.KEYCODE_F9, showToast = true) },
                    NativeDrawerAction("Toggle Developer Mode", "Unlock Shift+D dev menu & cheats", "DEV") { triggerRenpyAction("toggle_developer", showToast = true) },
                    NativeDrawerAction("Force Skip Unseen Text", "Allow skipping unread dialogue", "SKIP+") { triggerRenpyAction("toggle_skip_unseen", showToast = true) },
                    NativeDrawerAction("Unlock Rollback Everywhere", "Force-enable dialogue rollback", "ROLL") { triggerRenpyAction("unlock_rollback", showToast = true) }
                ),
                onBuildDataTab = { container, _ -> buildRenpyDataEditorTab(container) },
                frameGenMode = { currentFrameGenMode },
                frameGenStats = { latestFrameGenStats },
                onSelectFrameGenMode = { mode ->
                    currentFrameGenMode = mode
                    SettingsStore(this).frameGenMode = mode.code
                    FrameGenEngine.applyHighRefreshRate(this, mode)
                    val host = mFrameLayout
                    if (host != null) {
                        val ctrl = nativeFrameGen ?: NativeFrameGenController(
                            activity = this,
                            targetSurfaceViewProvider = { mSurface },
                            overlayContainer = host,
                            onTelemetry = { st -> latestFrameGenStats = st }
                        ).also { nativeFrameGen = it }
                        ctrl.setMode(mode)
                    }
                    Toast.makeText(this, "Frame Gen: ${mode.title}", Toast.LENGTH_SHORT).show()
                }
            )
        )
    }

    private fun roundedChipBg(fillHex: String, strokeHex: String? = null, radiusDp: Float = 10f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) setStroke(dp(1), Color.parseColor(strokeHex))
        }

    private fun buildRenpyDataEditorTab(container: LinearLayout) {
        var activeSubTab = "vars" // "vars" | "console"
        var currentScope = "all"  // "all" | "store" | "named" | "persistent"
        var currentTypeFilter = "all" // "all" | "num" | "bool" | "str" | "changed"
        var currentQuery = ""
        val consoleHistory = StringBuilder(">>> RPGForge Live Python Console ready.\nType any Python expression or statement (e.g. money = 9999, print(dir(store))).\n")

        // 1. Quick Cheat Toggles Row
        val quickScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "Dev Mode" to "toggle_developer",
            "Skip Unseen" to "toggle_skip_unseen",
            "Unlock Rollback" to "unlock_rollback",
            "Quick Save" to "quick_save",
            "Quick Load" to "quick_load",
            "Shift+O Console" to "console"
        ).forEach { (label, action) ->
            val chip = TextView(this).apply {
                text = label
                setTextColor(Color.parseColor("#E6F4FF"))
                textSize = 11f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = roundedChipBg("#162636", "#2B5B78", 9f)
                setOnClickListener { triggerRenpyAction(action, showToast = true) }
            }
            quickRow.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) })
        }
        quickScroll.addView(quickRow)
        container.addView(quickScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        // 2. Primary Sub-Tab Switcher: Variables vs Interactive Console
        val mainTabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val mainTabViews = mutableListOf<Pair<String, TextView>>()
        val varsSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val consoleSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        fun updateMainTabStyles() {
            mainTabViews.forEach { (id, tv) ->
                val active = id == activeSubTab
                tv.setTextColor(Color.parseColor(if (active) "#FFFFFF" else "#8C99A8"))
                tv.background = roundedChipBg(
                    if (active) "#0E7AE2" else "#141C25",
                    if (active) "#FFFFFF" else "#2A2A36",
                    9f
                )
            }
            varsSection.visibility = if (activeSubTab == "vars") View.VISIBLE else View.GONE
            consoleSection.visibility = if (activeSubTab == "console") View.VISIBLE else View.GONE
        }

        listOf("vars" to "Variables & Stores", "console" to "Python Console").forEach { (id, title) ->
            val btn = TextView(this).apply {
                text = title
                textSize = 12f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setOnClickListener {
                    activeSubTab = id
                    updateMainTabStyles()
                }
            }
            mainTabViews.add(id to btn)
            mainTabRow.addView(btn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        }
        container.addView(mainTabRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        // === VARIABLES SECTION ===
        val scopeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val scopeButtons = mutableListOf<Pair<String, TextView>>()
        val typeScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val typeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val typeButtons = mutableListOf<Pair<String, TextView>>()

        val statusTv = TextView(this).apply {
            text = "Loading live Ren'Py variables..."
            setTextColor(Color.parseColor("#8C99A8"))
            textSize = 11f
            setPadding(dp(2), dp(2), dp(2), dp(6))
        }
        val listHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val searchInput = EditText(this).apply {
            hint = "Search name, store, or value..."
            setHintTextColor(Color.parseColor("#6E7C8D"))
            setTextColor(Color.parseColor("#F1F5FA"))
            textSize = 12f
            isSingleLine = true
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = roundedChipBg("#121922", "#243140", 9f)
        }
        val refreshBtn = TextView(this).apply {
            text = "Refresh"
            setTextColor(Color.parseColor("#E6F4FF"))
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = roundedChipBg("#1C2A38", "#2B4054", 9f)
        }

        fun updateScopeStyles() {
            scopeButtons.forEach { (sc, tv) ->
                val active = sc == currentScope
                tv.setTextColor(Color.parseColor(if (active) "#FFFFFF" else "#8C99A8"))
                tv.background = roundedChipBg(
                    if (active) "#0E64B5" else "#151D27",
                    if (active) "#FFFFFF" else "#2A2A36",
                    8f
                )
            }
        }

        fun updateTypeStyles() {
            typeButtons.forEach { (tf, tv) ->
                val active = tf == currentTypeFilter
                tv.setTextColor(Color.parseColor(if (active) "#FFFFFF" else "#8C99A8"))
                tv.background = roundedChipBg(
                    if (active) "#1F3B52" else "#131A23",
                    if (active) "#22D3EE" else "#243140",
                    8f
                )
            }
        }

        lateinit var loadVars: () -> Unit

        fun applyVarEdit(scope: String, path: String, type: String, newVal: Any) {
            val payload = JSONObject()
                .put("scope", scope)
                .put("path", path)
                .put("type", type)
                .put("value", newVal)
            callRenpyBridge("POST", "/set_var", payload) { r ->
                if (r?.optBoolean("ok", false) == true) {
                    Toast.makeText(this, "Applied: $path = ${r.opt("value")}", Toast.LENGTH_SHORT).show()
                    loadVars()
                } else {
                    val err = r?.optString("error").orEmpty().ifBlank { "Bridge failed to apply change" }
                    Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                }
            }
        }

        fun showEditVarDialog(scope: String, path: String, type: String, curVal: String) {
            val input = EditText(this).apply {
                setText(curVal)
                setSelection(text.length)
                setTextColor(Color.WHITE)
                inputType = when (type) {
                    "int" -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
                    "float" -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    else -> InputType.TYPE_CLASS_TEXT
                }
            }
            val displayLabel = if (scope == "store") path else "$scope.$path"
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Edit $displayLabel ($type)")
                .setView(input)
                .setPositiveButton("Apply") { _, _ ->
                    applyVarEdit(scope, path, type, input.text.toString())
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        fun renderVarRows(items: JSONArray, total: Int, scanned: Int, namedCount: Int) {
            listHost.removeAllViews()
            if (items.length() == 0) {
                statusTv.text = when {
                    currentTypeFilter == "changed" -> "No changed variables yet — play 1 step then tap Refresh."
                    currentQuery.isBlank() -> "No variables in '$currentScope' ($scanned scanned, $namedCount named stores). Start/load a save then tap Refresh."
                    else -> "No variables matching \"$currentQuery\" ($scanned scanned)."
                }
                return
            }
            statusTv.text = "Showing ${items.length()} / $total matching ($scanned total scanned · $namedCount named stores)"

            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val scope = obj.optString("scope", "store")
                val path = obj.optString("path", "")
                val type = obj.optString("type", "str")
                val rawVal = obj.opt("value")
                val valStr = rawVal?.toString() ?: ""

                val rowCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundedChipBg("#151E28", "#23303E", 10f)
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                }

                // Header line: [TYPE] full.variable.path (wraps cleanly, never truncated!)
                val topLine = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val typeColor = when (type) {
                    "int" -> "#22D3EE"
                    "float" -> "#34D399"
                    "bool" -> "#C084FC"
                    else -> "#FBBF24"
                }
                val badge = TextView(this).apply {
                    text = type.uppercase()
                    setTextColor(Color.parseColor(typeColor))
                    textSize = 9.5f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    setPadding(dp(6), dp(2), dp(6), dp(2))
                    background = roundedChipBg("#0E151E", typeColor, 6f)
                }
                val displayPath = when {
                    scope == "store" -> path
                    scope == "persistent" -> "persistent.$path"
                    else -> "$scope.$path"
                }
                val nameTv = TextView(this).apply {
                    text = displayPath
                    setTextColor(Color.parseColor("#E6ECF4"))
                    textSize = 11.5f
                    typeface = Typeface.MONOSPACE
                    setPadding(dp(7), 0, dp(4), 0)
                }
                topLine.addView(badge)
                topLine.addView(nameTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                rowCard.addView(topLine)

                // Value + action buttons line
                val bottomLine = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(6), 0, 0)
                }
                val valTv = TextView(this).apply {
                    text = "= $valStr"
                    setTextColor(Color.parseColor("#7DD3FC"))
                    textSize = 12f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                bottomLine.addView(valTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })

                fun addMiniBtn(label: String, fill: String, onClick: () -> Unit) {
                    val b = TextView(this).apply {
                        text = label
                        setTextColor(Color.parseColor("#E6F4FF"))
                        textSize = 10.5f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        setPadding(dp(9), dp(4), dp(9), dp(4))
                        background = roundedChipBg(fill, "#2B3D50", 7f)
                        setOnClickListener { onClick() }
                    }
                    bottomLine.addView(b, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = dp(4) })
                }

                when (type) {
                    "int", "float" -> {
                        val curNum = valStr.toDoubleOrNull() ?: 0.0
                        addMiniBtn("+100", "#1A2C3B") {
                            val nextVal: Any = if (type == "int") (curNum.toLong() + 100L) else (curNum + 100.0)
                            applyVarEdit(scope, path, type, nextVal)
                        }
                        addMiniBtn("+1000", "#1A2C3B") {
                            val nextVal: Any = if (type == "int") (curNum.toLong() + 1000L) else (curNum + 1000.0)
                            applyVarEdit(scope, path, type, nextVal)
                        }
                        addMiniBtn("Edit", "#0E4C7A") { showEditVarDialog(scope, path, type, valStr) }
                    }
                    "bool" -> {
                        val curBool = rawVal == true || valStr.equals("true", ignoreCase = true)
                        addMiniBtn(if (curBool) "Set False" else "Set True", "#2B1E44") {
                            applyVarEdit(scope, path, "bool", !curBool)
                        }
                    }
                    else -> {
                        addMiniBtn("Edit", "#0E4C7A") { showEditVarDialog(scope, path, type, valStr) }
                    }
                }
                rowCard.addView(bottomLine)
                listHost.addView(rowCard, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) })
            }
        }

        loadVars = {
            currentQuery = searchInput.text?.toString()?.trim().orEmpty()
            val encodedQ = runCatching { URLEncoder.encode(currentQuery, "UTF-8") }.getOrDefault("")
            statusTv.text = "Scanning live Ren'Py memory..."
            callRenpyBridge("GET", "/vars?scope=$currentScope&type=$currentTypeFilter&q=$encodedQ") { resp ->
                if (resp == null || !resp.optBoolean("ok", false)) {
                    listHost.removeAllViews()
                    statusTv.text = resp?.optString("error").orEmpty().ifBlank {
                        "Bridge not ready yet — wait until game reaches main menu, then tap Refresh."
                    }
                } else {
                    val items = resp.optJSONArray("items") ?: JSONArray()
                    val named = resp.optJSONArray("named_stores")?.length() ?: 0
                    renderVarRows(items, resp.optInt("total", items.length()), resp.optInt("scanned", items.length()), named)
                }
            }
        }

        listOf("all" to "All", "store" to "Store", "named" to "Named", "persistent" to "Persist").forEach { (sc, title) ->
            val btn = TextView(this).apply {
                text = title
                textSize = 11f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(6), dp(8), dp(6))
                setOnClickListener {
                    currentScope = sc
                    updateScopeStyles()
                    loadVars()
                }
            }
            scopeButtons.add(sc to btn)
            scopeRow.addView(btn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
        }
        updateScopeStyles()

        listOf("all" to "Any Type", "num" to "Numbers", "bool" to "Booleans", "str" to "Text", "changed" to "Changed").forEach { (tf, title) ->
            val btn = TextView(this).apply {
                text = title
                textSize = 10.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setPadding(dp(9), dp(5), dp(9), dp(5))
                setOnClickListener {
                    currentTypeFilter = tf
                    updateTypeStyles()
                    loadVars()
                }
            }
            typeButtons.add(tf to btn)
            typeRow.addView(btn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(5) })
        }
        typeScroll.addView(typeRow)
        updateTypeStyles()

        refreshBtn.setOnClickListener { loadVars() }
        searchRow.addView(searchInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        searchRow.addView(refreshBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        varsSection.addView(scopeRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
        varsSection.addView(typeScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
        varsSection.addView(searchRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
        varsSection.addView(statusTv)
        varsSection.addView(listHost)

        // === INTERACTIVE PYTHON CONSOLE SECTION ===
        val consoleOutScroll = ScrollView(this).apply {
            background = roundedChipBg("#0A1017", "#233447", 10f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val consoleOutTv = TextView(this).apply {
            text = consoleHistory.toString()
            setTextColor(Color.parseColor("#86EFAC"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        consoleOutScroll.addView(consoleOutTv)

        val cmdInput = EditText(this).apply {
            hint = "Enter Python (e.g. money = 99999 or print(stores.keys()))"
            setHintTextColor(Color.parseColor("#6E7C8D"))
            setTextColor(Color.parseColor("#F1F5FA"))
            textSize = 12f
            minLines = 2
            maxLines = 4
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedChipBg("#0F151D", "#253445", 9f)
        }

        fun runConsoleCommand(rawCode: String) {
            val code = rawCode.trim()
            if (code.isBlank()) return
            consoleHistory.append("\n>>> ").append(code).append("\n")
            consoleOutTv.text = consoleHistory.toString()
            consoleOutScroll.post { consoleOutScroll.fullScroll(View.FOCUS_DOWN) }

            callRenpyBridge("POST", "/exec", JSONObject().put("code", code)) { r ->
                if (r?.optBoolean("ok", false) == true) {
                    consoleHistory.append(r.optString("output", "OK")).append("\n")
                    loadVars()
                } else {
                    val err = r?.optString("error").orEmpty().ifBlank { "Bridge unavailable" }
                    consoleHistory.append("[ERR] ").append(err).append("\n")
                }
                if (consoleHistory.length > 12_000) {
                    consoleHistory.delete(0, consoleHistory.length - 10_000)
                }
                consoleOutTv.text = consoleHistory.toString()
                consoleOutScroll.post { consoleOutScroll.fullScroll(View.FOCUS_DOWN) }
            }
        }

        val consoleActionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val runBtn = TextView(this).apply {
            text = "Run Python"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = roundedChipBg("#0E7AE2", "#2DB6FF", 8f)
            setOnClickListener { runConsoleCommand(cmdInput.text?.toString().orEmpty()) }
        }
        val clearBtn = TextView(this).apply {
            text = "Clear"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11.5f
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = roundedChipBg("#192330", "#2B3D50", 8f)
            setOnClickListener {
                consoleHistory.clear()
                consoleHistory.append(">>> Console cleared.\n")
                consoleOutTv.text = consoleHistory.toString()
            }
        }
        consoleActionsRow.addView(runBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        consoleActionsRow.addView(clearBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Quick inspect preset chips
        val presetScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "List Stores" to "print(sorted(k for k in stores.keys() if not k.startswith('store._')))",
            "List Ints" to "print([(k,v) for k,v in sorted(store.__dict__.items()) if type(v) is int and not k.startswith('_')][:40])",
            "Enable Dev" to "config.developer = True; config.console = True; print('Dev+Console ON')",
            "Save Now" to "renpy.quick_save(); print('Quick saved')"
        ).forEach { (label, snippet) ->
            val chip = TextView(this).apply {
                text = label
                setTextColor(Color.parseColor("#7DD3FC"))
                textSize = 10.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setPadding(dp(9), dp(5), dp(9), dp(5))
                background = roundedChipBg("#13202E", "#25405A", 8f)
                setOnClickListener {
                    cmdInput.setText(snippet)
                    runConsoleCommand(snippet)
                }
            }
            presetRow.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(5) })
        }
        presetScroll.addView(presetRow)

        consoleSection.addView(consoleOutScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(190)
        ).apply { bottomMargin = dp(8) })
        consoleSection.addView(presetScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })
        consoleSection.addView(cmdInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
        consoleSection.addView(consoleActionsRow)

        container.addView(varsSection)
        container.addView(consoleSection)
        updateMainTabStyles()
        loadVars()
    }

    private fun toggleSoftKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        val target = mFrameLayout ?: window.decorView
        target.isFocusableInTouchMode = true
        target.requestFocus()
        @Suppress("DEPRECATION")
        imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0)
    }

    private fun snapshotPreLaunchRenpyLogs() {
        preLaunchRenpyLogFingerprints.clear()
        val candidates = mutableListOf(
            File(gameDir, "traceback.txt"),
            File(gameDir, "log.txt")
        )
        getExternalFilesDir(null)?.let { candidates += File(it, "log.txt") }
        candidates.forEach { file ->
            preLaunchRenpyLogFingerprints[file.absolutePath] = RenpyLogFreshness.snapshot(file)
        }
    }

    private fun checkAndReportStartupError() {
        val errFile = File(gameDir, "rpgforge_renpy_error.txt")
        val pubErr = File(getExternalFilesDir(null), "rpgforge_renpy_error.txt")
        if ((errFile.isFile && errFile.length() > 0L) ||
            (pubErr.isFile && pubErr.length() > 0L) ||
            !mLastStartupErrorSummary.isNullOrBlank()
        ) {
            showRenpyLogViewer(exitCode = -1, isFatalExit = false)
        }
    }

    private fun showRenpyLogViewer(exitCode: Int = 0, isFatalExit: Boolean = false) {
        if (showingErrorDialog && isFatalExit) return
        if (isFatalExit) {
            showingErrorDialog = true
            RenpySessionTracker.markDiagShownInEngine(this)
        }

        val pubDir = getExternalFilesDir(null)
        val candidates = listOf(
            File(pubDir, "rpgforge_renpy_error.txt"),
            File(gameDir, "rpgforge_renpy_error.txt"),
            File(pubDir, "rpgforge_renpy_boot.log"),
            File(pubDir, "rpgforge_renpy_session.log"),
            File(gameDir, "traceback.txt"),
            File(gameDir, "log.txt"),
            File(pubDir, "log.txt")
        )
        val sb = StringBuilder()
        sb.append("Module: $moduleVersionLabel (exitCode=$exitCode)\n")
        sb.append("Game Dir: $gameDir\n")
        sb.append("Module Dir: ${File(filesDir, "rf_modules/${getModuleSubdir()}").absolutePath}\n\n")

        if (!mLastStartupErrorSummary.isNullOrBlank()) {
            sb.append("=== Startup Error ===\n")
            sb.append(mLastStartupErrorSummary).append("\n")
            if (!mLastStartupErrorDetail.isNullOrBlank()) {
                sb.append(mLastStartupErrorDetail).append("\n")
            }
            sb.append("\n")
        }

        var foundAny = !mLastStartupErrorSummary.isNullOrBlank()
        val seenPaths = HashSet<String>()
        for (f in candidates) {
            if (!seenPaths.add(f.absolutePath)) continue
            val isSharedLegacyLog = f.name == "traceback.txt" ||
                (f.name == "log.txt" && (f.parentFile == File(gameDir) || f.parentFile == pubDir))
            if (isSharedLegacyLog && !RenpyLogFreshness.changedSinceSnapshot(f, preLaunchRenpyLogFingerprints)) {
                Log.i("RPGForgeRenPy", "Ignoring unchanged pre-launch log: ${f.absolutePath}")
                continue
            }
            if (f.isFile && f.length() > 0L) {
                foundAny = true
                sb.append("=== ${f.name} ===\n")
                val text = runCatching { f.readText() }.getOrDefault("(unreadable)")
                sb.append(if (text.length > 4000) text.takeLast(4000) else text)
                sb.append("\n\n")
            }
        }
        if (!foundAny) sb.append("No Ren'Py error or log files written yet.")

        val logReportText = sb.toString()
        val scroll = ScrollView(this)
        val tv = TextView(this).apply {
            text = logReportText
            setTextColor(Color.parseColor("#E0E4EC"))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextIsSelectable(true)
        }
        scroll.addView(tv)

        val thisIsRenpy7 = getModuleSubdir() == EngineModuleId.RENPY_7.dirName
        val altModule = if (thisIsRenpy7) EngineModuleId.RENPY_8 else EngineModuleId.RENPY_7
        val altInstalled = ModuleManager.isInstalled(this, altModule)
        val altLabel = if (thisIsRenpy7) "Try Ren'Py 8" else "Try Ren'Py 7"

        val builder = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (isFatalExit) "Ren'Py Launch Error" else "Ren'Py Runtime Diagnostics")
            .setView(scroll)
            .setCancelable(!isFatalExit)
            .setPositiveButton(if (isFatalExit) "Exit" else "Close") { _, _ ->
                if (isFatalExit) finish()
            }
            .setNegativeButton("Copy Log") { _, _ ->
                runCatching {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("RPGForge Ren'Py Log", logReportText))
                    Toast.makeText(this, "Log copied to clipboard", Toast.LENGTH_SHORT).show()
                }
                if (isFatalExit) finish()
            }

        if (altInstalled) {
            builder.setNeutralButton(altLabel) { _, _ ->
                skipProcessKillOnDestroy = true
                launchAlternateRenpyEngine(targetRenpy7 = !thisIsRenpy7)
            }
        } else if (!isFatalExit) {
            builder.setNeutralButton("Exit Game") { _, _ ->
                RenpySessionTracker.markUserExit(this)
                finish()
            }
        }

        builder.setOnDismissListener {
            if (isFatalExit && !isFinishing) finish() else applyImmersiveFullscreen()
        }
        builder.show()
    }

    companion object {
        const val EXTRA_GAME_DIR = "rpgforge_game_dir"
        const val EXTRA_GAME_TITLE = "rpgforge_game_title"
        const val EXTRA_COVER_PATH = "rpgforge_cover_path"
        const val EXTRA_RENDERER = "rpgforge_renderer"
        const val EXTRA_HW_VIDEO = "rpgforge_hw_video"
        const val EXTRA_DEV_CONSOLE = "rpgforge_dev_console"
        const val EXTRA_AUTOSAVE_PAUSE = "rpgforge_autosave_pause"
        const val EXTRA_ISOLATED_SAVES = "rpgforge_isolated_saves"
        const val EXTRA_FORCE_ENGINE_VERSION = "rpgforge_force_engine_version"

        internal fun patchBootstrapPySource(input: String): String {
            var src = input

            // 1. Self-heal any 2x..Nx double/triple-patched blocks caused by earlier non-idempotent string replace
            val brokenInsert =
                "    if os.path.abspath(basedir) == os.path.abspath(renpy_base):\n" +
                "        sys.path.insert(0, basedir)\n" +
                "    elif basedir not in sys.path:\n" +
                "        sys.path.append(basedir)\n"

            // Unwind arbitrary N-fold nesting inside 8-space indented `sys.path.insert(0, basedir)`
            val corrupt1 = "\n    " + brokenInsert
            while (src.contains(corrupt1)) {
                src = src.replace(corrupt1, "\n        sys.path.insert(0, basedir)\n")
            }
            // Unwind arbitrary N-fold nesting inside 24-space indented `sys.path.insert(0, basedir)`
            val corrupt2 = "\n                    " + brokenInsert
            while (src.contains(corrupt2)) {
                src = src.replace(corrupt2, "\n                        sys.path.insert(0, basedir)\n")
            }

            // 2. Guard os.mkdir(basedir + "/game") on Android
            val oldMkdir =
                "    # Make game/ on Android.\n" +
                "    if renpy.android:\n" +
                "        if not os.path.exists(basedir + \"/game\"):\n" +
                "            os.mkdir(basedir + \"/game\", 0o777)\n"
            val newMkdir =
                "    # Make game/ on Android.\n" +
                "    if renpy.android:\n" +
                "        if not os.path.exists(basedir + \"/game\"):\n" +
                "            try:\n" +
                "                os.mkdir(basedir + \"/game\", 0o777)\n" +
                "            except OSError:\n" +
                "                pass\n"
            if (src.contains(oldMkdir)) {
                src = src.replace(oldMkdir, newMkdir)
            }

            // 3. Idempotent line-anchored patch for first sys.path.insert(0, basedir)
            val oldIns1 = "\n    sys.path.insert(0, basedir)\n"
            val newIns1 = "\n" + brokenInsert
            if (src.contains(oldIns1)) {
                src = src.replace(oldIns1, newIns1)
            }

            // 4. Idempotent patch for reload loop sys.path.insert(0, basedir)
            val oldIns2 =
                "                sys.path = list(original_sys_path)\n" +
                "                if basedir not in sys.path:\n" +
                "                    sys.path.insert(0, basedir)\n"
            val newIns2 =
                "                sys.path = list(original_sys_path)\n" +
                "                if os.path.abspath(basedir) == os.path.abspath(renpy_base):\n" +
                "                    if basedir not in sys.path:\n" +
                "                        sys.path.insert(0, basedir)\n" +
                "                else:\n" +
                "                    if renpy_base not in sys.path:\n" +
                "                        sys.path.insert(0, renpy_base)\n" +
                "                    if basedir not in sys.path:\n" +
                "                        sys.path.append(basedir)\n"
            if (src.contains(oldIns2)) {
                src = src.replace(oldIns2, newIns2)
            }

            return src
        }

        internal fun patchLive2dPySource(input: String): String {
            if (input.contains("# RPGFORGE_LIVE2D_PATCH")) return input
            var src = input

            // Exact Ren'Py 8.5.3 block in renpy/gl2/live2d.py (missing `raise` in except block)
            val oldBlock8 =
                "    if dll != \"builtin\":\n" +
                "        fn = os.path.join(os.path.dirname(sys.executable), dll)\n" +
                "        if os.path.exists(fn):\n" +
                "            dll = fn\n" +
                "\n" +
                "    dll = dll.encode(\"utf-8\")\n" +
                "\n" +
                "    try:\n" +
                "        if not renpy.gl2.live2dmodel.load(dll):  # type: ignore\n" +
                "            raise Exception(\"Could not load Live2D. {} was not found.\".format(dll))\n" +
                "    except Exception as e:\n" +
                "        e.add_note(\"Live2D Cubism 5.3 or later is required.\")\n" +
                "\n" +
                "\n" +
                "    did_onetime_init = True"

            val newBlock =
                "    # RPGFORGE_LIVE2D_PATCH\n" +
                "    _candidates = []\n" +
                "    if dll != \"builtin\":\n" +
                "        _native_dir = os.environ.get(\"RPGFORGE_NATIVE_LIB_DIR\", \"\")\n" +
                "        if _native_dir:\n" +
                "            _nfn = os.path.join(_native_dir, dll)\n" +
                "            if os.path.exists(_nfn):\n" +
                "                _candidates.append(_nfn)\n" +
                "        _efn = os.path.join(os.path.dirname(sys.executable), dll)\n" +
                "        if os.path.exists(_efn) and _efn not in _candidates:\n" +
                "            _candidates.append(_efn)\n" +
                "    _candidates.append(dll)\n" +
                "\n" +
                "    _loaded = False\n" +
                "    _last_err = None\n" +
                "    for _cand in _candidates:\n" +
                "        try:\n" +
                "            if renpy.gl2.live2dmodel.load(_cand.encode(\"utf-8\")):  # type: ignore\n" +
                "                _loaded = True\n" +
                "                break\n" +
                "        except Exception as _e:\n" +
                "            _last_err = _e\n" +
                "\n" +
                "    if not _loaded:\n" +
                "        _err = _last_err or Exception(\"Could not load Live2D. {} was not found.\".format(dll))\n" +
                "        if hasattr(_err, \"add_note\"):\n" +
                "            _err.add_note(\"Live2D Cubism 5.3 or later is required.\")\n" +
                "        raise _err\n" +
                "\n" +
                "    did_onetime_init = True"

            if (src.contains(oldBlock8)) {
                src = src.replace(oldBlock8, newBlock)
            } else {
                // Also support Ren'Py 7.7.1 renpy/gl2/live2d.py layout
                val oldBlock7 =
                    "    if dll != \"builtin\":\n" +
                    "        fn = os.path.join(os.path.dirname(sys.executable), dll)\n" +
                    "        if os.path.exists(fn):\n" +
                    "            dll = fn\n" +
                    "\n" +
                    "    dll = dll.encode(\"utf-8\")\n" +
                    "\n" +
                    "    if not renpy.gl2.live2dmodel.load(dll):\n" +
                    "        raise Exception(\"Could not load Live2D. {} was not found.\".format(dll))\n" +
                    "\n" +
                    "    did_onetime_init = True"
                if (src.contains(oldBlock7)) {
                    src = src.replace(oldBlock7, newBlock)
                }
            }

            return src
        }

        internal fun patchGl2ShaderCachePySource(input: String): String {
            if (input.contains("# RPGFORGE_SHADER_COMPAT_PATCH")) return input
            var src = input

            val oldInit =
                "    def __init__(\n" +
                "        self, name, variables=\"\", vertex_functions=\"\", fragment_functions=\"\", private_uniforms=False, **kwargs\n" +
                "    ):\n" +
                "        if not re.match(r\"^[\\w\\.]+$\", name):\n" +
                "            raise Exception(\n" +
                "                \"The shader name {!r} contains an invalid character. Shader names are limited to ASCII alphanumeric characters, _, and .\".format(\n" +
                "                    name\n" +
                "                )\n" +
                "            )\n" +
                "\n" +
                "        self.name = name\n" +
                "        shader_part[name] = self\n" +
                "\n" +
                "        self.vertex_functions = vertex_functions\n" +
                "        self.fragment_functions = fragment_functions\n" +
                "\n" +
                "        # A list of priority, text pairs for each section of the vertex and fragment shaders.\n" +
                "        self.vertex_parts = []\n" +
                "        self.fragment_parts = []\n" +
                "\n" +
                "        # Sets of (storage, type, name) tuples, where storage is one of 'uniform', 'attribute', or 'varying',\n" +
                "        self.vertex_variables = set()\n" +
                "        self.fragment_variables = set()\n" +
                "\n" +
                "        # A map from variable name to type.\n" +
                "        self.variable_types = {}\n" +
                "\n" +
                "        # A sets of variable names used in the vertex and fragments shader.\n" +
                "        vertex_used = set()\n" +
                "        fragment_used = set()\n" +
                "\n" +
                "        self.uniforms = []\n" +
                "\n" +
                "        for k, v in kwargs.items():\n" +
                "            shader, _, priority = k.partition(\"_\")\n" +
                "\n" +
                "            v = self.substitute_name(v)\n" +
                "\n" +
                "            if not priority:\n" +
                "                # Trigger error handling.\n" +
                "                shader = None\n" +
                "\n" +
                "            try:\n" +
                "                priority = int(priority)\n" +
                "            except Exception:\n" +
                "                shader = None\n" +
                "\n" +
                "            if shader == \"vertex\":\n" +
                "                parts = self.vertex_parts\n" +
                "                used = vertex_used\n" +
                "            elif shader == \"fragment\":\n" +
                "                parts = self.fragment_parts\n" +
                "                used = fragment_used\n" +
                "            else:\n" +
                "                raise Exception(\"Keyword arguments to ShaderPart must be of the form {vertex,fragment}_{priority}.\")\n" +
                "\n" +
                "            parts.append((priority, name, v))\n" +
                "\n" +
                "            for m in re.finditer(r\"\\b\\w+\\b\", v):\n" +
                "                used.add(m.group(0))\n" +
                "\n" +
                "        variables = self.substitute_name(variables)\n" +
                "\n" +
                "        for l in variables.split(\"\\n\"):\n" +
                "            l = l.partition(\"//\")[0]\n" +
                "            l = l.strip()\n" +
                "            if not l:\n" +
                "                continue\n" +
                "\n" +
                "            v = renpy.gl2.gl2shader.Variable(self.name, l)"

            val newInit =
                "    # RPGFORGE_SHADER_COMPAT_PATCH\n" +
                "    @staticmethod\n" +
                "    def _rpgforge_to_gles100(text):\n" +
                "        if not isinstance(text, str) or not text:\n" +
                "            return text\n" +
                "        text = re.sub(r\"(?<![\\w.])fragment_color\\b\", \"gl_FragColor\", text)\n" +
                "        text = re.sub(r\"(?<![\\w.])textureProjLod\\s*\\(\", \"texture2DProjLod(\", text)\n" +
                "        text = re.sub(r\"(?<![\\w.])textureLod\\s*\\(\", \"texture2DLod(\", text)\n" +
                "        text = re.sub(r\"(?<![\\w.])textureProj\\s*\\(\", \"texture2DProj(\", text)\n" +
                "        text = re.sub(r\"(?<![\\w.])texture\\s*\\(\", \"texture2D(\", text)\n" +
                "        return text\n" +
                "\n" +
                "    def __init__(\n" +
                "        self, name, variables=\"\", vertex_functions=\"\", fragment_functions=\"\", private_uniforms=False, glsl=None, **kwargs\n" +
                "    ):\n" +
                "        if not re.match(r\"^[\\w\\.]+$\", name):\n" +
                "            raise Exception(\n" +
                "                \"The shader name {!r} contains an invalid character. Shader names are limited to ASCII alphanumeric characters, _, and .\".format(\n" +
                "                    name\n" +
                "                )\n" +
                "            )\n" +
                "\n" +
                "        self.name = name\n" +
                "        shader_part[name] = self\n" +
                "        self.declared_glsl = glsl\n" +
                "        self.uniform_defaults = {}\n" +
                "\n" +
                "        _modern = (glsl in (300, 330))\n" +
                "        if not _modern:\n" +
                "            _probe = [vertex_functions, fragment_functions] + [x for x in kwargs.values() if isinstance(x, str)]\n" +
                "            if any(re.search(r\"(?<![\\w.])fragment_color\\b\", s) for s in _probe if isinstance(s, str)):\n" +
                "                _modern = True\n" +
                "\n" +
                "        vertex_functions = self.substitute_name(vertex_functions) if isinstance(vertex_functions, str) else \"\"\n" +
                "        fragment_functions = self.substitute_name(fragment_functions) if isinstance(fragment_functions, str) else \"\"\n" +
                "        if _modern:\n" +
                "            vertex_functions = self._rpgforge_to_gles100(vertex_functions)\n" +
                "            fragment_functions = self._rpgforge_to_gles100(fragment_functions)\n" +
                "\n" +
                "        self.vertex_functions = vertex_functions\n" +
                "        self.fragment_functions = fragment_functions\n" +
                "\n" +
                "        # A list of priority, text pairs for each section of the vertex and fragment shaders.\n" +
                "        self.vertex_parts = []\n" +
                "        self.fragment_parts = []\n" +
                "\n" +
                "        # Sets of (storage, type, name) tuples, where storage is one of 'uniform', 'attribute', or 'varying',\n" +
                "        self.vertex_variables = set()\n" +
                "        self.fragment_variables = set()\n" +
                "\n" +
                "        # A map from variable name to type.\n" +
                "        self.variable_types = {}\n" +
                "\n" +
                "        # A sets of variable names used in the vertex and fragments shader.\n" +
                "        vertex_used = set()\n" +
                "        fragment_used = set()\n" +
                "\n" +
                "        for m in re.finditer(r\"\\b\\w+\\b\", self.vertex_functions):\n" +
                "            vertex_used.add(m.group(0))\n" +
                "        for m in re.finditer(r\"\\b\\w+\\b\", self.fragment_functions):\n" +
                "            fragment_used.add(m.group(0))\n" +
                "\n" +
                "        self.uniforms = []\n" +
                "\n" +
                "        for k, v in kwargs.items():\n" +
                "            if k.startswith(\"default_\"):\n" +
                "                self.uniform_defaults[self.expand_name(k[len(\"default_\"):])] = v\n" +
                "                continue\n" +
                "\n" +
                "            if not isinstance(v, str):\n" +
                "                # Gracefully ignore non-string metadata kwargs (e.g. Ren'Py 8.6 numeric options)\n" +
                "                continue\n" +
                "\n" +
                "            shader, _, priority = k.partition(\"_\")\n" +
                "\n" +
                "            v = self.substitute_name(v)\n" +
                "            if _modern:\n" +
                "                v = self._rpgforge_to_gles100(v)\n" +
                "\n" +
                "            if not priority:\n" +
                "                # Trigger error handling.\n" +
                "                shader = None\n" +
                "\n" +
                "            try:\n" +
                "                priority = int(priority)\n" +
                "            except Exception:\n" +
                "                shader = None\n" +
                "\n" +
                "            if shader == \"vertex\":\n" +
                "                parts = self.vertex_parts\n" +
                "                used = vertex_used\n" +
                "            elif shader == \"fragment\":\n" +
                "                parts = self.fragment_parts\n" +
                "                used = fragment_used\n" +
                "            else:\n" +
                "                raise Exception(\"Keyword arguments to ShaderPart must be of the form {vertex,fragment}_{priority}.\")\n" +
                "\n" +
                "            parts.append((priority, name, v))\n" +
                "\n" +
                "            for m in re.finditer(r\"\\b\\w+\\b\", v):\n" +
                "                used.add(m.group(0))\n" +
                "\n" +
                "        variables = self.substitute_name(variables) if isinstance(variables, str) else \"\"\n" +
                "\n" +
                "        for l in variables.split(\"\\n\"):\n" +
                "            l = l.partition(\"//\")[0]\n" +
                "            l = l.strip()\n" +
                "            if not l:\n" +
                "                continue\n" +
                "\n" +
                "            l = re.sub(r\"^(?:flat|smooth|centroid)\\s+\", \"\", l)\n" +
                "            if l.startswith(\"in \"):\n" +
                "                l = \"attribute \" + l[3:]\n" +
                "            elif l.startswith(\"out \"):\n" +
                "                l = \"varying \" + l[4:]\n" +
                "\n" +
                "            v = renpy.gl2.gl2shader.Variable(self.name, l)"

            if (src.contains(oldInit)) {
                src = src.replace(oldInit, newInit)
            }

            return src
        }

        internal fun patchAstPySource(input: String): String {
            if (input.contains("# RPGFORGE_AST_WITH_PATCH")) return input
            var src = input

            // Ren'Py 8.6.0 stores `with None` as With(expr=None) instead of With(expr="None").
            // Backport Ren'Py 8.6's exact None checks to With.diff_info, With.execute, and With.predict.
            val oldWith =
                "    def diff_info(self):\n" +
                "        return (With, self.expr)\n" +
                "\n" +
                "    def execute(self):\n" +
                "        next_node(self.next)\n" +
                "        statement_name(\"with\")\n" +
                "\n" +
                "        trans = renpy.python.py_eval(self.expr)\n" +
                "\n" +
                "        if self.paired is not None:\n" +
                "            paired = renpy.python.py_eval(self.paired)\n" +
                "        else:\n" +
                "            paired = None\n" +
                "\n" +
                "        renpy.exports.with_statement(trans, paired=paired)\n" +
                "\n" +
                "    def predict(self):\n" +
                "        try:\n" +
                "            trans = renpy.python.py_eval(self.expr)"

            val newWith =
                "    # RPGFORGE_AST_WITH_PATCH\n" +
                "    def diff_info(self):\n" +
                "        if self.expr is None:\n" +
                "            return (With, \"None\")\n" +
                "        return (With, self.expr)\n" +
                "\n" +
                "    def execute(self):\n" +
                "        next_node(self.next)\n" +
                "        statement_name(\"with\")\n" +
                "\n" +
                "        if self.expr is not None:\n" +
                "            trans = renpy.python.py_eval(self.expr)\n" +
                "        else:\n" +
                "            trans = None\n" +
                "\n" +
                "        if self.paired is not None:\n" +
                "            paired = renpy.python.py_eval(self.paired)\n" +
                "        else:\n" +
                "            paired = None\n" +
                "\n" +
                "        renpy.exports.with_statement(trans, paired=paired)\n" +
                "\n" +
                "    def predict(self):\n" +
                "        try:\n" +
                "            if self.expr is not None:\n" +
                "                trans = renpy.python.py_eval(self.expr)\n" +
                "            else:\n" +
                "                trans = None"

            if (src.contains(oldWith)) {
                src = src.replace(oldWith, newWith)
            }

            return src
        }

        /**
         * Native Android image decode fallback called from renpy/display/pgrender.py via pyjnius
         * when SDL2_image fails to decode extended/animated WebP, AVIF, or HEIF images.
         */
        @JvmStatic
        @Suppress("unused")
        fun decodeImageFileToPng(srcPath: String, dstPath: String): Boolean = runCatching {
            val srcFile = File(srcPath)
            if (!srcFile.isFile) return false

            var bmp: android.graphics.Bitmap? = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                bmp = runCatching {
                    val source = android.graphics.ImageDecoder.createSource(srcFile)
                    android.graphics.ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                }.getOrNull()
            }
            if (bmp == null) {
                val opts = android.graphics.BitmapFactory.Options().apply {
                    inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                bmp = android.graphics.BitmapFactory.decodeFile(srcPath, opts)
            }
            val finalBmp = bmp ?: return false
            try {
                File(dstPath).outputStream().buffered().use { out ->
                    finalBmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                }
            } finally {
                finalBmp.recycle()
            }
        }.onFailure {
            Log.w("RPGForgeRenPy", "decodeImageFileToPng failed for $srcPath: ${it.message}")
        }.getOrDefault(false)

        internal fun patchPgRenderPySource(input: String): String {
            if (input.contains("# RPGFORGE_WEBP_FALLBACK_PATCH_V2")) return input
            var src = input

            // Self-heal / upgrade from v109's # RPGFORGE_WEBP_FALLBACK_PATCH cleanly
            if (src.contains("# RPGFORGE_WEBP_FALLBACK_PATCH")) {
                val startIdx = src.indexOf("# RPGFORGE_WEBP_FALLBACK_PATCH")
                val defIdx = src.indexOf("def load_image(", startIdx)
                if (startIdx >= 0 && defIdx > startIdx) {
                    src = src.substring(0, startIdx) + src.substring(defIdx)
                }
                src = src.replace(
                    "        surf = _rpgforge_fallback_load_image(f, filename, size=size)\n" +
                    "        if surf is not None:\n" +
                    "            return copy_surface_unscaled(surf)\n\n",
                    ""
                )
            }

            val helperCode =
                "# RPGFORGE_WEBP_FALLBACK_PATCH_V2\n" +
                "_rpgforge_img_seq = 0\n" +
                "_rpgforge_img_lock = threading.Lock()\n" +
                "\n" +
                "\n" +
                "def _rpgforge_build_webp(chunks):\n" +
                "    import struct\n" +
                "    body = bytearray(b\"WEBP\")\n" +
                "    for fourcc, payload in chunks:\n" +
                "        body.extend(fourcc)\n" +
                "        body.extend(struct.pack(\"<I\", len(payload)))\n" +
                "        body.extend(payload)\n" +
                "        if len(payload) & 1:\n" +
                "            body.append(0)\n" +
                "    return b\"RIFF\" + struct.pack(\"<I\", len(body)) + bytes(body)\n" +
                "\n" +
                "\n" +
                "def _rpgforge_parse_riff_chunks(buf, start):\n" +
                "    import struct\n" +
                "    chunks = []\n" +
                "    pos = start\n" +
                "    n = len(buf)\n" +
                "    while pos + 8 <= n:\n" +
                "        fourcc = buf[pos:pos + 4]\n" +
                "        csize = struct.unpack(\"<I\", buf[pos + 4:pos + 8])[0]\n" +
                "        pos += 8\n" +
                "        payload = buf[pos:pos + csize]\n" +
                "        chunks.append((fourcc, payload))\n" +
                "        pos += csize + (csize & 1)\n" +
                "    return chunks\n" +
                "\n" +
                "\n" +
                "def _rpgforge_read_raw_bytes(f, filename):\n" +
                "    import os\n" +
                "    raw = None\n" +
                "    try:\n" +
                "        if f is not None and not getattr(f, \"closed\", False):\n" +
                "            if hasattr(f, \"seek\"):\n" +
                "                f.seek(0)\n" +
                "            raw = f.read()\n" +
                "    except Exception:\n" +
                "        raw = None\n" +
                "    if not raw and filename:\n" +
                "        for attempt in (0, 1, 2):\n" +
                "            try:\n" +
                "                if attempt == 0:\n" +
                "                    with renpy.loader.load(filename, directory=\"images\") as f2:\n" +
                "                        raw = f2.read()\n" +
                "                elif attempt == 1:\n" +
                "                    with renpy.loader.load(filename) as f2:\n" +
                "                        raw = f2.read()\n" +
                "                elif os.path.isfile(filename):\n" +
                "                    with open(filename, \"rb\") as f2:\n" +
                "                        raw = f2.read()\n" +
                "                if raw:\n" +
                "                    break\n" +
                "            except Exception:\n" +
                "                pass\n" +
                "    return raw\n" +
                "\n" +
                "\n" +
                "def _rpgforge_unwrap_webp_surface(raw):\n" +
                "    import io\n" +
                "    import struct\n" +
                "    if len(raw) < 12 or raw[:4] != b\"RIFF\" or raw[8:12] != b\"WEBP\":\n" +
                "        return None\n" +
                "    chunks = _rpgforge_parse_riff_chunks(raw, 12)\n" +
                "    cw, ch = 0, 0\n" +
                "    anmf_payload = None\n" +
                "    for fourcc, payload in chunks:\n" +
                "        if fourcc == b\"VP8X\" and len(payload) >= 10:\n" +
                "            cw = struct.unpack(\"<I\", payload[4:7] + b\"\\x00\")[0] + 1\n" +
                "            ch = struct.unpack(\"<I\", payload[7:10] + b\"\\x00\")[0] + 1\n" +
                "        elif fourcc == b\"ANMF\" and anmf_payload is None and len(payload) > 16:\n" +
                "            anmf_payload = payload\n" +
                "\n" +
                "    if anmf_payload is not None:\n" +
                "        fx = struct.unpack(\"<I\", anmf_payload[0:3] + b\"\\x00\")[0] * 2\n" +
                "        fy = struct.unpack(\"<I\", anmf_payload[3:6] + b\"\\x00\")[0] * 2\n" +
                "        fw = struct.unpack(\"<I\", anmf_payload[6:9] + b\"\\x00\")[0] + 1\n" +
                "        fh = struct.unpack(\"<I\", anmf_payload[9:12] + b\"\\x00\")[0] + 1\n" +
                "        sub = _rpgforge_parse_riff_chunks(anmf_payload, 16)\n" +
                "        img_chunks = [(c, p) for (c, p) in sub if c in (b\"ALPH\", b\"VP8 \", b\"VP8L\")]\n" +
                "        if img_chunks:\n" +
                "            has_alph = any(c == b\"ALPH\" for c, _ in img_chunks)\n" +
                "            out_chunks = []\n" +
                "            if has_alph:\n" +
                "                vp8x = b\"\\x10\\x00\\x00\\x00\" + struct.pack(\"<I\", fw - 1)[:3] + struct.pack(\"<I\", fh - 1)[:3]\n" +
                "                out_chunks.append((b\"VP8X\", vp8x))\n" +
                "            out_chunks.extend(img_chunks)\n" +
                "            clean = _rpgforge_build_webp(out_chunks)\n" +
                "            with image_load_lock:\n" +
                "                frame_surf = pygame.image.load(io.BytesIO(clean), \"WEBP\")\n" +
                "            if cw > 0 and ch > 0 and (fx != 0 or fy != 0 or frame_surf.get_size() != (cw, ch)):\n" +
                "                canvas = pygame.Surface((cw, ch), pygame.SRCALPHA, 32)\n" +
                "                canvas.fill((0, 0, 0, 0))\n" +
                "                canvas.blit(frame_surf, (fx, fy))\n" +
                "                return canvas\n" +
                "            return frame_surf\n" +
                "\n" +
                "    # Non-animated VP8X with metadata chunks (ICCP/EXIF/XMP) -> strip to clean WebP\n" +
                "    img_chunks = [(c, p) for (c, p) in chunks if c in (b\"ALPH\", b\"VP8 \", b\"VP8L\")]\n" +
                "    if img_chunks and len(img_chunks) < len(chunks):\n" +
                "        has_alph = any(c == b\"ALPH\" for c, _ in img_chunks)\n" +
                "        out_chunks = []\n" +
                "        if has_alph and cw > 0 and ch > 0:\n" +
                "            vp8x = b\"\\x10\\x00\\x00\\x00\" + struct.pack(\"<I\", cw - 1)[:3] + struct.pack(\"<I\", ch - 1)[:3]\n" +
                "            out_chunks.append((b\"VP8X\", vp8x))\n" +
                "        out_chunks.extend(img_chunks)\n" +
                "        clean = _rpgforge_build_webp(out_chunks)\n" +
                "        with image_load_lock:\n" +
                "            return pygame.image.load(io.BytesIO(clean), \"WEBP\")\n" +
                "    return None\n" +
                "\n" +
                "\n" +
                "def _rpgforge_android_decode_surface(raw):\n" +
                "    global _rpgforge_img_seq\n" +
                "    import io\n" +
                "    import os\n" +
                "    cls = getattr(sys, \"_rpgforge_activity_cls\", None)\n" +
                "    if cls is None:\n" +
                "        from jnius import autoclass\n" +
                "        cls = autoclass(\"com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity\")\n" +
                "        sys._rpgforge_activity_cls = cls\n" +
                "    base_dir = os.environ.get(\"ANDROID_PRIVATE\", \"\") or \"/tmp\"\n" +
                "    tmp_dir = os.path.join(base_dir, \"rf_img_tmp\")\n" +
                "    if not os.path.isdir(tmp_dir):\n" +
                "        try:\n" +
                "            os.makedirs(tmp_dir)\n" +
                "        except Exception:\n" +
                "            pass\n" +
                "    with _rpgforge_img_lock:\n" +
                "        _rpgforge_img_seq += 1\n" +
                "        seq = _rpgforge_img_seq\n" +
                "    tid = threading.get_ident()\n" +
                "    in_path = os.path.join(tmp_dir, \"in_{}_{}.bin\".format(tid, seq))\n" +
                "    out_path = os.path.join(tmp_dir, \"out_{}_{}.png\".format(tid, seq))\n" +
                "    try:\n" +
                "        with open(in_path, \"wb\") as wf:\n" +
                "            wf.write(raw)\n" +
                "        if cls.decodeImageFileToPng(in_path, out_path) and os.path.isfile(out_path):\n" +
                "            with open(out_path, \"rb\") as rf:\n" +
                "                png_bytes = rf.read()\n" +
                "            if png_bytes:\n" +
                "                with image_load_lock:\n" +
                "                    return pygame.image.load(io.BytesIO(png_bytes), \"PNG\")\n" +
                "    finally:\n" +
                "        for p in (in_path, out_path):\n" +
                "            try:\n" +
                "                if os.path.exists(p):\n" +
                "                    os.unlink(p)\n" +
                "            except Exception:\n" +
                "                pass\n" +
                "    return None\n" +
                "\n" +
                "\n" +
                "def _rpgforge_fallback_load_image(f, filename, size=None):\n" +
                "    errs = []\n" +
                "    raw = _rpgforge_read_raw_bytes(f, filename)\n" +
                "    if not raw:\n" +
                "        return None, \"no_raw\"\n" +
                "    # Tier 1: fast pure-Python WebP RIFF/VP8X/ANMF demuxer\n" +
                "    try:\n" +
                "        s = _rpgforge_unwrap_webp_surface(raw)\n" +
                "        if s is not None:\n" +
                "            return s, \"\"\n" +
                "    except Exception as e1:\n" +
                "        errs.append(\"t1:\" + str(e1))\n" +
                "    # Tier 2: Android ImageDecoder / BitmapFactory -> PNG fallback\n" +
                "    try:\n" +
                "        s = _rpgforge_android_decode_surface(raw)\n" +
                "        if s is not None:\n" +
                "            return s, \"\"\n" +
                "        errs.append(\"t2:none\")\n" +
                "    except Exception as e2:\n" +
                "        errs.append(\"t2:\" + str(e2))\n" +
                "    return None, \";\".join(errs)\n" +
                "\n" +
                "\n"

            val oldLoad8 =
                "def load_image(f, filename, size=None):\n" +
                "    \"\"\"\n" +
                "    `f`\n" +
                "        A file-like object that can be used to load the image.\n" +
                "    `filename`\n" +
                "        The name of the file that is being loaded. Used for hinting what\n" +
                "        kind of image it is.\n" +
                "    `size`\n" +
                "        If given, the image is scaled to this size. This only works for\n" +
                "        SVG images.\n" +
                "    \"\"\"\n" +
                "\n" +
                "    _basename, _dot, ext = filename.rpartition(\".\")\n" +
                "\n" +
                "    try:\n" +
                "        if ext.lower() in safe_formats:\n" +
                "            surf = pygame.image.load(f, renpy.exports.fsencode(filename), size=size)\n" +
                "        else:\n" +
                "            # Non-whitelisted formats may not be able to load in a reentrant\n" +
                "            # fashion.\n" +
                "            with image_load_lock:\n" +
                "                surf = pygame.image.load(f, renpy.exports.fsencode(filename), size=size)\n" +
                "\n" +
                "    except Exception as e:\n" +
                "        extra = \"\""

            val newLoad8 =
                helperCode +
                "def load_image(f, filename, size=None):\n" +
                "    \"\"\"\n" +
                "    `f`\n" +
                "        A file-like object that can be used to load the image.\n" +
                "    `filename`\n" +
                "        The name of the file that is being loaded. Used for hinting what\n" +
                "        kind of image it is.\n" +
                "    `size`\n" +
                "        If given, the image is scaled to this size. This only works for\n" +
                "        SVG images.\n" +
                "    \"\"\"\n" +
                "\n" +
                "    _basename, _dot, ext = filename.rpartition(\".\")\n" +
                "\n" +
                "    try:\n" +
                "        if ext.lower() in safe_formats:\n" +
                "            surf = pygame.image.load(f, renpy.exports.fsencode(filename), size=size)\n" +
                "        else:\n" +
                "            # Non-whitelisted formats may not be able to load in a reentrant\n" +
                "            # fashion.\n" +
                "            with image_load_lock:\n" +
                "                surf = pygame.image.load(f, renpy.exports.fsencode(filename), size=size)\n" +
                "\n" +
                "    except Exception as e:\n" +
                "        surf, _rf_err = _rpgforge_fallback_load_image(f, filename, size=size)\n" +
                "        if surf is not None:\n" +
                "            return copy_surface_unscaled(surf)\n" +
                "\n" +
                "        extra = \" [rf_fb: {}]\".format(_rf_err) if _rf_err else \"\""

            if (src.contains(oldLoad8)) {
                src = src.replace(oldLoad8, newLoad8)
            }

            return src
        }

        fun populateIntent(
            intent: Intent,
            title: String,
            rootPath: String,
            options: RenpyLaunchOptions,
            coverPath: String? = null
        ): Intent = intent.apply {
            putExtra(EXTRA_GAME_TITLE, title)
            putExtra(EXTRA_GAME_DIR, rootPath)
            if (!coverPath.isNullOrBlank()) putExtra(EXTRA_COVER_PATH, coverPath)
            putExtra(EXTRA_RENDERER, options.renderer)
            putExtra(EXTRA_HW_VIDEO, options.hardwareVideo)
            putExtra(EXTRA_DEV_CONSOLE, options.devConsoleCheats)
            putExtra(EXTRA_AUTOSAVE_PAUSE, options.autoSaveOnPause)
            putExtra(EXTRA_ISOLATED_SAVES, options.isolatedSaves)
        }
    }
}
