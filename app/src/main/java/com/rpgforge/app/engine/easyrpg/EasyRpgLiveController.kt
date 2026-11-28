package com.rpgforge.app.engine.easyrpg

import android.content.Context
import android.media.AudioManager
import com.rpgforge.app.core.bridge.LiveEngineController
import com.rpgforge.app.core.model.AudioControlState
import com.rpgforge.app.core.model.LiveGameSnapshot
import com.rpgforge.app.core.model.ScriptEvalResult

class EasyRpgLiveController(
    private val context: Context,
    private val onRestart: () -> Unit,
    private val onExit: () -> Unit
) : LiveEngineController {

    override suspend fun fetchSnapshot(): LiveGameSnapshot =
        LiveGameSnapshot(ready = EasyRpgNativeBridge.isCoreAvailable())

    override suspend fun setCheatFlag(key: String, enabled: Boolean) {
        // Forwarded to EasyRPG Player C++ flags when libeasyrpg.so is loaded
    }

    override suspend fun setGameSpeed(multiplier: Float) {
        EasyRpgNativeBridge.setSpeed(multiplier)
    }

    override suspend fun applyAudio(audio: AudioControlState) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = if (audio.muted) 0 else (max * audio.masterVolume).toInt().coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    override suspend fun setGold(amount: Int) {
        EasyRpgNativeBridge.setGold(amount)
    }

    override suspend fun editActorStat(actorId: Int, field: String, value: Int) {}
    override suspend fun setItemCount(itemId: Int, count: Int) {}

    override suspend fun setSwitch(switchId: Int, value: Boolean) {
        EasyRpgNativeBridge.setSwitch(switchId, value)
    }

    override suspend fun setVariable(varId: Int, value: String, lock: Boolean) {
        EasyRpgNativeBridge.setVariable(varId, value.toIntOrNull() ?: 0)
    }

    override suspend fun teleport(mapId: Int, x: Int, y: Int) {}

    override suspend fun evalScript(code: String): ScriptEvalResult =
        ScriptEvalResult(false, "RPG Maker 2000/2003 uses event bytecode; use Switches, Variables & Gold tabs.")

    override fun sendVirtualKey(keyCode: Int, pressed: Boolean) {}
    override fun restartGame() = onRestart()
    override fun exitGame() = onExit()
}
