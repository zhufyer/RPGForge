package com.rpgforge.app.engine.renpy

import android.content.Context
import android.util.Log
import com.rpgforge.app.core.model.EngineType
import org.json.JSONObject
import java.io.File

data class RenpyCrashReport(
    val gameId: Long,
    val gameTitle: String,
    val gameDir: String,
    val engineType: EngineType,
    val moduleLabel: String,
    val likelyReason: String,
    val fullLog: String
)

/**
 * Cross-process session & crash tracker for Ren'Py 8 / Ren'Py 7 activities.
 * Persists a small JSON sentinel in app-private storage so that even if the
 * :renpy8 / :renpy7 process terminates abruptly (native SIGSEGV/SIGABRT, Python
 * sys.exit, or finishAndRemoveTask before first frame), MainActivity detects the
 * abnormal close on ON_RESUME and presents a complete diagnostic report to the user.
 */
object RenpySessionTracker {
    private const val SESSION_FILE = "rf_renpy_last_session.json"
    private const val TAG = "RPGForgeRenPy"

    private fun sessionFile(context: Context): File = File(context.filesDir, SESSION_FILE)

    fun startSession(
        context: Context,
        gameId: Long,
        gameTitle: String,
        gameDir: String,
        engineType: EngineType,
        moduleLabel: String
    ) {
        val now = System.currentTimeMillis()
        val obj = JSONObject().apply {
            put("gameId", gameId)
            put("gameTitle", gameTitle)
            put("gameDir", gameDir)
            put("engineType", engineType.name)
            put("moduleLabel", moduleLabel)
            put("startedAtMs", now)
            put("firstFrameShown", false)
            put("userConfirmedExit", false)
            put("diagShownInEngine", false)
            put("consumed", false)
            put("exitCode", JSONObject.NULL)
            put("errorSummary", "")
            put("errorDetail", "")
        }
        writeJson(context, obj)
    }

    fun updateActiveSession(
        context: Context,
        moduleLabel: String? = null,
        engineType: EngineType? = null,
        gameTitle: String? = null,
        gameDir: String? = null,
        firstFrameShown: Boolean? = null,
        userConfirmedExit: Boolean? = null,
        diagShownInEngine: Boolean? = null,
        exitCode: Int? = null,
        errorSummary: String? = null,
        errorDetail: String? = null
    ) {
        val obj = readJson(context) ?: JSONObject().apply {
            put("gameId", -1L)
            put("gameTitle", gameTitle ?: "Ren'Py Game")
            put("gameDir", gameDir ?: "")
            put("engineType", (engineType ?: EngineType.RENPY_8).name)
            put("moduleLabel", moduleLabel ?: "")
            put("startedAtMs", System.currentTimeMillis())
            put("firstFrameShown", false)
            put("userConfirmedExit", false)
            put("diagShownInEngine", false)
            put("consumed", false)
        }
        if (moduleLabel != null) obj.put("moduleLabel", moduleLabel)
        if (engineType != null) obj.put("engineType", engineType.name)
        if (gameTitle != null && gameTitle.isNotBlank()) obj.put("gameTitle", gameTitle)
        if (gameDir != null && gameDir.isNotBlank()) obj.put("gameDir", gameDir)
        if (firstFrameShown != null) obj.put("firstFrameShown", firstFrameShown)
        if (userConfirmedExit != null) obj.put("userConfirmedExit", userConfirmedExit)
        if (diagShownInEngine != null) obj.put("diagShownInEngine", diagShownInEngine)
        if (exitCode != null) obj.put("exitCode", exitCode)
        if (!errorSummary.isNullOrBlank()) obj.put("errorSummary", errorSummary)
        if (!errorDetail.isNullOrBlank()) obj.put("errorDetail", errorDetail)
        writeJson(context, obj)
    }

    fun markFirstFrameShown(context: Context) {
        updateActiveSession(context, firstFrameShown = true)
    }

    fun markUserExit(context: Context) {
        updateActiveSession(context, userConfirmedExit = true)
    }

    fun markDiagShownInEngine(context: Context) {
        val obj = readJson(context) ?: return
        obj.put("diagShownInEngine", true)
        obj.put("consumed", true)
        writeJson(context, obj)
    }

    /**
     * Checks whether the last Ren'Py launch ended abnormally (crashed, exited before
     * first frame, non-zero exit code, or fresh traceback/error written).
     * Marks the session consumed so it is presented once.
     */
    fun consumeAbnormalExitReport(context: Context): RenpyCrashReport? {
        val obj = readJson(context) ?: return null
        if (obj.optBoolean("consumed", false)) return null
        if (obj.optBoolean("diagShownInEngine", false)) {
            markConsumed(context, obj)
            return null
        }

        val startedAtMs = obj.optLong("startedAtMs", 0L)
        val elapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
        val firstFrame = obj.optBoolean("firstFrameShown", false)
        val userExit = obj.optBoolean("userConfirmedExit", false)
        val exitCode = if (obj.isNull("exitCode")) null else obj.optInt("exitCode")
        val errSummary = obj.optString("errorSummary", "").trim()
        val errDetail = obj.optString("errorDetail", "").trim()
        val gameDir = obj.optString("gameDir", "")
        val gameTitle = obj.optString("gameTitle", "Ren'Py Game")
        val gameId = obj.optLong("gameId", -1L)
        val moduleLabel = obj.optString("moduleLabel", "renpy8-v1.0.0")
        val engineType = runCatching { EngineType.valueOf(obj.optString("engineType", EngineType.RENPY_8.name)) }
            .getOrDefault(EngineType.RENPY_8)

        // Always mark consumed on return to MainActivity
        markConsumed(context, obj)

        if (userExit) return null

        val pubDir = context.getExternalFilesDir(null)
        val freshCutoff = startedAtMs - 2_000L

        val pubErr = pubDir?.let { File(it, "rpgforge_renpy_error.txt") }?.takeIf { it.isFile && it.length() > 0L && it.lastModified() >= freshCutoff }
        val gameErr = gameDir.takeIf { it.isNotBlank() }?.let { File(it, "rpgforge_renpy_error.txt") }
            ?.takeIf { it.isFile && it.length() > 0L && it.lastModified() >= freshCutoff }
        val freshTraceback = listOfNotNull(
            pubDir?.let { File(it, "traceback.txt") },
            gameDir.takeIf { it.isNotBlank() }?.let { File(it, "traceback.txt") }
        ).firstOrNull { it.isFile && it.length() > 0L && it.lastModified() >= freshCutoff }

        val abnormal = !firstFrame ||
            (exitCode != null && exitCode != 0) ||
            errSummary.isNotBlank() ||
            pubErr != null ||
            gameErr != null ||
            freshTraceback != null

        if (!abnormal) return null

        val bootLog = pubDir?.let { File(it, "rpgforge_renpy_boot.log") }?.takeIf { it.isFile && it.length() > 0L }
        val sessionLog = pubDir?.let { File(it, "rpgforge_renpy_session.log") }?.takeIf { it.isFile && it.length() > 0L }
        val freshLogTxt = listOfNotNull(
            pubDir?.let { File(it, "log.txt") },
            gameDir.takeIf { it.isNotBlank() }?.let { File(it, "log.txt") }
        ).firstOrNull { it.isFile && it.length() > 0L && it.lastModified() >= freshCutoff }

        val logcatTail = captureRelevantLogcat()

        val combinedErrorText = buildString {
            if (errSummary.isNotBlank()) appendLine(errSummary)
            if (errDetail.isNotBlank()) appendLine(errDetail)
            pubErr?.let { appendLine(readTail(it, 3000)) }
            if (gameErr != null && gameErr.absolutePath != pubErr?.absolutePath) {
                appendLine(readTail(gameErr, 3000))
            }
            freshTraceback?.let { appendLine(readTail(it, 3000)) }
            sessionLog?.let { appendLine(readTail(it, 3000)) }
            if (logcatTail.isNotBlank()) appendLine(logcatTail)
        }

        val likelyReason = diagnoseReason(
            firstFrame = firstFrame,
            exitCode = exitCode,
            engineType = engineType,
            combinedError = combinedErrorText
        )

        val sb = StringBuilder()
        sb.appendLine("Game: $gameTitle")
        sb.appendLine("Engine: ${engineType.displayName} ($moduleLabel)")
        sb.appendLine("Game Dir: $gameDir")
        sb.appendLine("Session Duration: ${elapsedMs / 1000.0}s | First Frame: $firstFrame | Exit Code: ${exitCode ?: "terminated/crash"}")
        sb.appendLine("Diagnosis: $likelyReason")
        sb.appendLine()

        if (errSummary.isNotBlank()) {
            sb.appendLine("=== Startup Error ===")
            sb.appendLine(errSummary)
            if (errDetail.isNotBlank()) sb.appendLine(errDetail)
            sb.appendLine()
        }
        pubErr?.let {
            sb.appendLine("=== rpgforge_renpy_error.txt ===")
            sb.appendLine(readTail(it, 4000))
            sb.appendLine()
        }
        if (gameErr != null && gameErr.absolutePath != pubErr?.absolutePath) {
            sb.appendLine("=== game/rpgforge_renpy_error.txt ===")
            sb.appendLine(readTail(gameErr, 4000))
            sb.appendLine()
        }
        freshTraceback?.let {
            sb.appendLine("=== traceback.txt (this session) ===")
            sb.appendLine(readTail(it, 4000))
            sb.appendLine()
        }
        bootLog?.let {
            sb.appendLine("=== rpgforge_renpy_boot.log ===")
            sb.appendLine(readTail(it, 3000))
            sb.appendLine()
        }
        sessionLog?.let {
            sb.appendLine("=== rpgforge_renpy_session.log (stdout/stderr) ===")
            sb.appendLine(readTail(it, 4000))
            sb.appendLine()
        }
        freshLogTxt?.let {
            sb.appendLine("=== log.txt (this session) ===")
            sb.appendLine(readTail(it, 3000))
            sb.appendLine()
        }
        if (logcatTail.isNotBlank()) {
            sb.appendLine("=== Android Logcat (Ren'Py / Native) ===")
            sb.appendLine(logcatTail)
        }

        return RenpyCrashReport(
            gameId = gameId,
            gameTitle = gameTitle,
            gameDir = gameDir,
            engineType = engineType,
            moduleLabel = moduleLabel,
            likelyReason = likelyReason,
            fullLog = sb.toString().trim()
        )
    }

    internal fun diagnoseReason(
        firstFrame: Boolean,
        exitCode: Int?,
        engineType: EngineType,
        combinedError: String
    ): String {
        val low = combinedError.lowercase()
        val altName = if (engineType == EngineType.RENPY_8) "Ren'Py 7" else "Ren'Py 8"
        return when {
            "sigsegv" in low || "sigabrt" in low || "fatal signal" in low || "tombstone" in low ->
                "Native crash (SIGSEGV/SIGABRT) inside SDL2 or Python runtime. Check logcat lines below."
            "outofmemoryerror" in low || "memoryerror" in low || "lowmemorykiller" in low ->
                "Out of memory while loading game assets/textures."
            "permission denied" in low || "operation not permitted" in low || "eacces" in low ->
                "Storage permission denied while reading game files. Verify All Files Access in Settings."
            "syntaxerror" in low || "bad magic number" in low || "unsupported pickle protocol" in low ||
                "valueerror: unsupported pickle" in low || "missing parentheses in call to 'print'" in low ||
                "no module named 'future'" in low || "no module named 'urllib2'" in low ||
                "no module named 'cpickle'" in low ->
                "Python 2 / Python 3 incompatibility — this game likely targets $altName. Tap 'Try $altName' below."
            "modulenotfounderror" in low || "importerror" in low -> {
                val line = extractLastExceptionLine(combinedError)
                "Missing Python module or incompatible engine version ($line). Try $altName if this is an older/newer game."
            }
            "could not load live2d" in low || "liblive2dcubismcore" in low || "live2dmodel" in low ->
                "Live2D native library error (requires arm64-v8a Cubism 5.3+ Core). Check log below."
            "register_shader" in low || "gl2shadercache" in low || "shader" in low && "error" in low -> {
                val line = extractLastExceptionLine(combinedError)
                "Game shader / OpenGL ES 2 error: $line"
            }
            "traceback (most recent call last)" in low || "exception:" in low || "error:" in low -> {
                val line = extractLastExceptionLine(combinedError)
                if (line.isNotBlank()) "Python/Ren'Py error: $line"
                else "Ren'Py script error occurred during startup."
            }
            !firstFrame && exitCode == null ->
                "Game process closed abruptly before rendering the first frame (possible native crash or $altName mismatch)."
            !firstFrame ->
                "Game exited (code $exitCode) before rendering the first frame. Try $altName or inspect the log below."
            else ->
                "Game closed unexpectedly (exit code ${exitCode ?: "unknown"})."
        }
    }

    private fun extractLastExceptionLine(text: String): String {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val exc = lines.lastOrNull {
            it.matches(Regex("^[A-Za-z_][A-Za-z0-9_.]*(Error|Exception|Warning|Exit):.*"))
        }
        return exc?.take(160) ?: ""
    }

    private fun captureRelevantLogcat(): String = runCatching {
        val proc = ProcessBuilder("logcat", "-d", "-t", "120", "-v", "brief")
            .redirectErrorStream(true)
            .start()
        val raw = proc.inputStream.bufferedReader().use { it.readText() }
        proc.waitFor()
        val interesting = raw.lines().filter { line ->
            val l = line.lowercase()
            "rpgforgerenpy" in l || "python" in l || "sdl" in l || "renpy" in l ||
                "fatal" in l || "sigsegv" in l || "sigabrt" in l || "androidruntime" in l ||
                "libc" in l || "jnius" in l || "backtrace:" in l
        }
        interesting.takeLast(45).joinToString("\n")
    }.getOrDefault("")

    private fun readTail(file: File, maxChars: Int): String = runCatching {
        val txt = file.readText()
        if (txt.length > maxChars) txt.takeLast(maxChars) else txt
    }.getOrDefault("(unreadable)")

    private fun readJson(context: Context): JSONObject? = runCatching {
        val f = sessionFile(context)
        if (!f.isFile) return null
        JSONObject(f.readText())
    }.getOrNull()

    private fun writeJson(context: Context, obj: JSONObject) {
        runCatching {
            val f = sessionFile(context)
            val tmp = File(context.filesDir, "$SESSION_FILE.tmp")
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(f)) {
                f.writeText(obj.toString())
                tmp.delete()
            }
        }.onFailure {
            Log.w(TAG, "Failed to persist Ren'Py session state: ${it.message}")
        }
    }

    private fun markConsumed(context: Context, obj: JSONObject) {
        obj.put("consumed", true)
        writeJson(context, obj)
    }
}
