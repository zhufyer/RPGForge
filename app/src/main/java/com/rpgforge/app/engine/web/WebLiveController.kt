package com.rpgforge.app.engine.web

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.rpgforge.app.core.bridge.LiveEngineController
import com.rpgforge.app.core.model.AudioControlState
import com.rpgforge.app.core.model.LiveGameSnapshot
import com.rpgforge.app.core.model.ScriptEvalResult
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import org.json.JSONObject
import kotlin.coroutines.resume

class WebLiveController(
    private val webViewProvider: () -> WebView?,
    private val onRestart: () -> Unit,
    private val onExit: () -> Unit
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

    override fun restartGame() {
        mainHandler.post { onRestart() }
    }

    override fun exitGame() {
        mainHandler.post { onExit() }
    }
}
