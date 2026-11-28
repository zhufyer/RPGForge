package com.rpgforge.app.core.bridge

import com.rpgforge.app.core.model.AudioControlState
import com.rpgforge.app.core.model.LiveGameSnapshot
import com.rpgforge.app.core.model.ScriptEvalResult

/**
 * Unified real-time bridge implemented by all 3 engine runtimes:
 *  - WebLiveController (MV & MZ via WebView JS Bridge)
 *  - RgssLiveController (XP / VX / VX Ace via mkxp-z Ruby Local IPC)
 *  - EasyRpgLiveController (2000 & 2003 via EasyRPG C++ JNI)
 */
interface LiveEngineController {
    suspend fun fetchSnapshot(): LiveGameSnapshot
    suspend fun setCheatFlag(key: String, enabled: Boolean)
    suspend fun setGameSpeed(multiplier: Float)
    suspend fun applyAudio(audio: AudioControlState)
    suspend fun setGold(amount: Int)
    suspend fun editActorStat(actorId: Int, field: String, value: Int)
    suspend fun setItemCount(itemId: Int, count: Int)
    suspend fun setItemCountWithKind(itemId: Int, count: Int, kind: String) {
        setItemCount(itemId, count)
    }
    suspend fun setSwitch(switchId: Int, value: Boolean)
    suspend fun setVariable(varId: Int, value: String, lock: Boolean)
    suspend fun teleport(mapId: Int, x: Int, y: Int)
    suspend fun evalScript(code: String): ScriptEvalResult
    fun sendVirtualKey(keyCode: Int, pressed: Boolean)
    fun sendMouseMove(xNorm: Float, yNorm: Float) {}
    fun sendMouseClick(xNorm: Float, yNorm: Float, button: Int = 0) {}
    fun restartGame()
    fun exitGame()
}
