package com.rpgforge.app.engine.rgss

import android.content.Context
import android.media.AudioManager
import com.rpgforge.app.core.bridge.LiveEngineController
import com.rpgforge.app.core.model.AudioControlState
import com.rpgforge.app.core.model.LiveGameSnapshot
import com.rpgforge.app.core.model.ScriptEvalResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Talks over local loopback TCP IPC to `rgss_preload.rb` running inside mkxp-z.
 */
class RgssLiveController(
    private val context: Context,
    private val ipcPort: Int,
    private val onRestart: () -> Unit,
    private val onExit: () -> Unit
) : LiveEngineController {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private suspend fun sendIpc(payload: JSONObject): String? = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", ipcPort), 500)
                s.soTimeout = 1000
                val writer = PrintWriter(s.getOutputStream(), true)
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                writer.println(payload.toString())
                reader.readLine()
            }
        }.getOrNull()
    }

    override suspend fun fetchSnapshot(): LiveGameSnapshot {
        val raw = sendIpc(JSONObject().put("cmd", "snapshot")) ?: return LiveGameSnapshot(ready = false)
        return runCatching { json.decodeFromString<LiveGameSnapshot>(raw) }
            .getOrDefault(LiveGameSnapshot(ready = false))
    }

    override suspend fun setCheatFlag(key: String, enabled: Boolean) {
        sendIpc(JSONObject().put("cmd", "setFlag").put("key", key).put("value", enabled))
    }

    override suspend fun setGameSpeed(multiplier: Float) {
        sendIpc(JSONObject().put("cmd", "setSpeed").put("value", multiplier))
    }

    override suspend fun applyAudio(audio: AudioControlState) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = if (audio.muted) 0 else (max * audio.masterVolume).toInt().coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    override suspend fun setGold(amount: Int) {
        sendIpc(JSONObject().put("cmd", "setGold").put("amount", amount))
    }

    override suspend fun editActorStat(actorId: Int, field: String, value: Int) {
        evalScript(
            "a = \$game_actors[$actorId]; if a; a.$field = $value rescue nil; end"
        )
    }

    override suspend fun setItemCount(itemId: Int, count: Int) {
        evalScript(
            "it = \$data_items[$itemId]; if it; \$game_party.gain_item(it, $count - \$game_party.item_number(it)); end"
        )
    }

    override suspend fun setSwitch(switchId: Int, value: Boolean) {
        sendIpc(JSONObject().put("cmd", "setSwitch").put("id", switchId).put("value", value))
    }

    override suspend fun setVariable(varId: Int, value: String, lock: Boolean) {
        sendIpc(
            JSONObject()
                .put("cmd", "setVariable")
                .put("id", varId)
                .put("value", value.toIntOrNull() ?: 0)
                .put("lock", lock)
        )
    }

    override suspend fun teleport(mapId: Int, x: Int, y: Int) {
        sendIpc(JSONObject().put("cmd", "teleport").put("mapId", mapId).put("x", x).put("y", y))
    }

    override suspend fun evalScript(code: String): ScriptEvalResult {
        val raw = sendIpc(JSONObject().put("cmd", "eval").put("code", code))
            ?: return ScriptEvalResult(false, "mkxp-z Ruby IPC not connected")
        return runCatching { json.decodeFromString<ScriptEvalResult>(raw) }
            .getOrDefault(ScriptEvalResult(false, raw))
    }

    override fun sendVirtualKey(keyCode: Int, pressed: Boolean) {
        // SDL2 key injection when libmkxpz.so surface is active
    }

    override fun restartGame() = onRestart()
    override fun exitGame() = onExit()
}
