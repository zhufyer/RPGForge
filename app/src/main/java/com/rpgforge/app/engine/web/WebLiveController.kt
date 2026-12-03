package com.rpgforge.app.engine.web

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.rpgforge.app.core.bridge.LiveEngineController
import com.rpgforge.app.core.model.AudioControlState
import com.rpgforge.app.core.model.LiveGameSnapshot
import com.rpgforge.app.core.model.ScriptEvalResult
import com.rpgforge.app.engine.shared.FrameGenMode
import com.rpgforge.app.engine.shared.FrameGenStats
import com.rpgforge.app.engine.shared.ScannerEntry
import com.rpgforge.app.engine.shared.ScannerResponse
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

class WebLiveController(
    private val webViewProvider: () -> WebView?,
    private val onRestart: () -> Unit,
    private val onExit: () -> Unit,
    private val onFrameGenModeChanged: ((FrameGenMode) -> Unit)? = null
) : LiveEngineController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private suspend fun evalJs(script: String): String? = suspendCancellableCoroutine { cont ->
        mainHandler.post {
            val wv = webViewProvider()
            if (wv == null) {
                cont.resume(null)
                return@post
            }
            wv.evaluateJavascript(script) { raw ->
                cont.resume(unquoteJsString(raw))
            }
        }
    }

    private fun unquoteJsString(raw: String?): String? {
        if (raw == null || raw == "null" || raw == "undefined") return null
        return runCatching {
            JSONObject("{\"v\":$raw}").optString("v")
        }.getOrDefault(raw)
    }

    override suspend fun fetchSnapshot(): LiveGameSnapshot {
        val raw = evalJs("window.RPGForgeLive ? window.RPGForgeLive.getLiveSnapshot() : null")
            ?: return LiveGameSnapshot(ready = false)
        return runCatching { json.decodeFromString<LiveGameSnapshot>(raw) }
            .getOrDefault(LiveGameSnapshot(ready = false))
    }

    override suspend fun setCheatFlag(key: String, enabled: Boolean) {
        val safeKey = JSONObject.quote(key)
        evalJs("window.RPGForgeLive && window.RPGForgeLive.setCheatFlag($safeKey, $enabled)")
    }

    override suspend fun setGameSpeed(multiplier: Float) {
        evalJs("window.RPGForgeLive && window.RPGForgeLive.setGameSpeed($multiplier)")
    }

    override suspend fun applyAudio(audio: AudioControlState) {
        evalJs(
            "window.RPGForgeLive && window.RPGForgeLive.setAudio(${audio.masterVolume}, ${audio.muted}, ${audio.bgmMuted}, ${audio.seMuted})"
        )
    }

    override suspend fun setGold(amount: Int) {
        evalJs("window.RPGForgeLive && window.RPGForgeLive.setGold($amount)")
    }

    override suspend fun editActorStat(actorId: Int, field: String, value: Int) {
        val safeField = JSONObject.quote(field)
        evalJs("window.RPGForgeLive && window.RPGForgeLive.editActor($actorId, $safeField, $value)")
    }

    override suspend fun setItemCount(itemId: Int, count: Int) {
        setItemCountWithKind(itemId, count, "item")
    }

    override suspend fun setItemCountWithKind(itemId: Int, count: Int, kind: String) {
        val safeKind = JSONObject.quote(kind)
        evalJs("window.RPGForgeLive && window.RPGForgeLive.setItemCount($itemId, $count, $safeKind)")
    }

    override suspend fun setSwitch(switchId: Int, value: Boolean) {
        evalJs("window.RPGForgeLive && window.RPGForgeLive.setSwitch($switchId, $value)")
    }

    override suspend fun setVariable(varId: Int, value: String, lock: Boolean) {
        val safeVal = JSONObject.quote(value)
        evalJs("window.RPGForgeLive && window.RPGForgeLive.setVariable($varId, $safeVal, $lock)")
    }

    override suspend fun teleport(mapId: Int, x: Int, y: Int) {
        evalJs("window.RPGForgeLive && window.RPGForgeLive.teleport($mapId, $x, $y)")
    }

    override suspend fun evalScript(code: String): ScriptEvalResult {
        val safeCode = JSONObject.quote(code)
        val raw = evalJs("window.RPGForgeLive ? window.RPGForgeLive.evalScript($safeCode) : null")
            ?: return ScriptEvalResult(false, "Runtime bridge unavailable")
        return runCatching { json.decodeFromString<ScriptEvalResult>(raw) }
            .getOrDefault(ScriptEvalResult(false, raw))
    }

    override fun sendVirtualKey(keyCode: Int, pressed: Boolean) {
        val eventType = if (pressed) "keydown" else "keyup"
        val def = com.rpgforge.app.ui.ingame.VirtualKeyCatalog.findByKeyCode(keyCode)
        val jsKey = JSONObject.quote(def?.jsKey ?: "")
        val jsCode = JSONObject.quote(def?.jsCode ?: "")
        val js = """
            (function(){
              var ev = new KeyboardEvent('$eventType', {
                key: $jsKey,
                code: $jsCode,
                keyCode: $keyCode,
                which: $keyCode,
                bubbles: true,
                cancelable: true
              });
              try {
                Object.defineProperty(ev, 'keyCode', { get: function(){ return $keyCode; } });
                Object.defineProperty(ev, 'which', { get: function(){ return $keyCode; } });
              } catch (_) {}
              document.dispatchEvent(ev);
            })();
        """.trimIndent()
        mainHandler.post { webViewProvider()?.evaluateJavascript(js, null) }
    }

    override fun sendMouseMove(xNorm: Float, yNorm: Float) {
        val x = xNorm.coerceIn(0f, 1f)
        val y = yNorm.coerceIn(0f, 1f)
        mainHandler.post {
            webViewProvider()?.evaluateJavascript(
                "window.RPGForgeMouse && window.RPGForgeMouse.move($x, $y);",
                null
            )
        }
    }

    override fun sendMouseClick(xNorm: Float, yNorm: Float, button: Int) {
        val x = xNorm.coerceIn(0f, 1f)
        val y = yNorm.coerceIn(0f, 1f)
        mainHandler.post {
            webViewProvider()?.evaluateJavascript(
                "window.RPGForgeMouse && window.RPGForgeMouse.click($x, $y, $button);",
                null
            )
        }
    }

    override suspend fun setFrameGenMode(mode: FrameGenMode): FrameGenStats {
        mainHandler.post { onFrameGenModeChanged?.invoke(mode) }
        val raw = evalJs("window.RPGForgeFrameGen ? window.RPGForgeFrameGen.setMode(${mode.code}) : null")
        return parseFrameGenStats(raw, mode)
    }

    override suspend fun getFrameGenStats(): FrameGenStats {
        val raw = evalJs("window.RPGForgeFrameGen ? window.RPGForgeFrameGen.getStats() : null")
        return parseFrameGenStats(raw, null)
    }

    private fun parseFrameGenStats(raw: String?, fallbackMode: FrameGenMode?): FrameGenStats {
        if (raw.isNullOrBlank()) return FrameGenStats(mode = fallbackMode ?: FrameGenMode.OFF)
        return runCatching {
            val obj = JSONObject(raw)
            FrameGenStats(
                mode = fallbackMode ?: FrameGenMode.fromCode(obj.optInt("mode", 0)),
                baseFps = obj.optInt("baseFps", 0),
                outputFps = obj.optInt("outputFps", 0),
                generatedFps = obj.optInt("generatedFps", 0),
                frameTimeMs = obj.optDouble("frameTimeMs", 0.0).toFloat(),
                motionPx = obj.optDouble("motionPx", 0.0).toFloat()
            )
        }.getOrDefault(FrameGenStats(mode = fallbackMode ?: FrameGenMode.OFF))
    }

    override suspend fun ggNewScan(query: String, typeFilter: String, condition: String): ScannerResponse {
        val q = JSONObject.quote(query)
        val tf = JSONObject.quote(typeFilter)
        val cond = JSONObject.quote(condition)
        val raw = evalJs("window.RPGForgeGG ? window.RPGForgeGG.newScan($q, $tf, $cond) : null")
        return parseScannerResponse(raw)
    }

    override suspend fun ggRefineScan(query: String, condition: String): ScannerResponse {
        val q = JSONObject.quote(query)
        val cond = JSONObject.quote(condition)
        val raw = evalJs("window.RPGForgeGG ? window.RPGForgeGG.refineScan($q, $cond) : null")
        return parseScannerResponse(raw)
    }

    override suspend fun ggResetScan(): ScannerResponse {
        val raw = evalJs("window.RPGForgeGG ? window.RPGForgeGG.resetScan() : null")
        return parseScannerResponse(raw)
    }

    override suspend fun ggEditValue(id: String, newValue: String): Boolean {
        val sid = JSONObject.quote(id)
        val sv = JSONObject.quote(newValue)
        val raw = evalJs("window.RPGForgeGG ? window.RPGForgeGG.editValue($sid, $sv) : 'FAIL'")
        return raw == "OK"
    }

    override suspend fun ggEditAll(newValue: String, incrementStep: Double): Int {
        val sv = JSONObject.quote(newValue)
        val raw = evalJs("window.RPGForgeGG ? window.RPGForgeGG.editAll($sv, $incrementStep) : '0'")
        return raw?.toIntOrNull() ?: 0
    }

    override suspend fun ggSetFreeze(entry: ScannerEntry, enabled: Boolean): List<ScannerEntry> {
        val sid = JSONObject.quote(entry.id)
        val sl = JSONObject.quote(entry.label)
        val st = JSONObject.quote(entry.type)
        val sv = JSONObject.quote(entry.value)
        val raw = evalJs(
            "window.RPGForgeGG ? window.RPGForgeGG.setFreeze($sid, $sl, $st, $sv, $enabled, ${entry.freezeMode}, ${entry.rangeMin}, ${entry.rangeMax}) : '[]'"
        )
        return parseScannerEntries(raw)
    }

    override suspend fun ggTimeJump(seconds: Double): String {
        val raw = evalJs("window.RPGForgeGG ? window.RPGForgeGG.timeJump($seconds) : '0'")
        return "Clock jumped +${seconds.toInt()}s (total offset ${raw ?: "0"}s)"
    }

    override suspend fun ggSetPaused(paused: Boolean): Boolean {
        evalJs("window.RPGForgeGG && window.RPGForgeGG.setPaused($paused)")
        return paused
    }

    override suspend fun ggGetFrozen(): List<ScannerEntry> {
        val raw = evalJs("window.RPGForgeGG ? window.RPGForgeGG.getFrozen() : '[]'")
        return parseScannerEntries(raw)
    }

    private fun parseScannerResponse(raw: String?): ScannerResponse {
        if (raw.isNullOrBlank()) return ScannerResponse(0, emptyList(), "Engine not ready")
        return runCatching {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("items") ?: JSONArray()
            ScannerResponse(
                totalMatches = obj.optInt("totalMatches", arr.length()),
                items = parseScannerArray(arr),
                status = obj.optString("status", "")
            )
        }.getOrDefault(ScannerResponse(0, emptyList(), "Scan failed"))
    }

    private fun parseScannerEntries(raw: String?): List<ScannerEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { parseScannerArray(JSONArray(raw)) }.getOrDefault(emptyList())
    }

    private fun parseScannerArray(arr: JSONArray): List<ScannerEntry> {
        val out = ArrayList<ScannerEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                ScannerEntry(
                    id = o.optString("id"),
                    label = o.optString("label"),
                    type = o.optString("type", "DWORD"),
                    value = o.optString("value", "0"),
                    frozen = o.optBoolean("frozen", false),
                    freezeMode = o.optInt("freezeMode", 0),
                    rangeMin = o.optDouble("rangeMin", 0.0),
                    rangeMax = o.optDouble("rangeMax", 999999.0)
                )
            )
        }
        return out
    }

    override fun restartGame() {
        mainHandler.post { onRestart() }
    }

    override fun exitGame() {
        mainHandler.post { onExit() }
    }
}
