package com.rpgforge.app.core.bridge

import com.rpgforge.app.core.model.AudioControlState
import com.rpgforge.app.core.model.LiveGameSnapshot
import com.rpgforge.app.core.model.ScriptEvalResult
import com.rpgforge.app.engine.shared.FrameGenMode
import com.rpgforge.app.engine.shared.FrameGenStats
import com.rpgforge.app.engine.shared.NativeMemoryScanner
import com.rpgforge.app.engine.shared.ScannerEntry
import com.rpgforge.app.engine.shared.ScannerResponse

/**
 * Unified real-time bridge implemented by all engine runtimes:
 *  - WebLiveController (MV & MZ via WebView JS Bridge + Optical-Flow FrameGen + RPGForgeGG)
 *  - RgssLiveController (XP / VX / VX Ace via mkxp-z Ruby Local IPC + Native RAM Scanner)
 *  - EasyRpgLiveController (2000 & 2003 via EasyRPG C++ JNI + Native RAM Scanner)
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

    // ── Frame Generation Controls ──
    suspend fun setFrameGenMode(mode: FrameGenMode): FrameGenStats = FrameGenStats(mode = mode)
    suspend fun getFrameGenStats(): FrameGenStats = FrameGenStats()

    // ── GameGuardian-Style Scanner, Refine, Freeze, Memory Editor & Time Jump ──
    private fun mapConditionCode(condition: String): Int = when (condition.uppercase()) {
        "CHANGED" -> NativeMemoryScanner.COND_CHANGED
        "UNCHANGED" -> NativeMemoryScanner.COND_UNCHANGED
        "INCREASED" -> NativeMemoryScanner.COND_INCREASED
        "DECREASED" -> NativeMemoryScanner.COND_DECREASED
        "FUZZY" -> NativeMemoryScanner.COND_FUZZY
        "NOT_EQUAL" -> NativeMemoryScanner.COND_NOT_EQUAL
        "GREATER" -> NativeMemoryScanner.COND_GREATER
        "LESS" -> NativeMemoryScanner.COND_LESS
        "RANGE" -> NativeMemoryScanner.COND_RANGE
        "INC_BY" -> NativeMemoryScanner.COND_INC_BY
        "DEC_BY" -> NativeMemoryScanner.COND_DEC_BY
        else -> NativeMemoryScanner.COND_EXACT
    }

    suspend fun ggNewScan(query: String, typeFilter: String, condition: String): ScannerResponse {
        val code = NativeMemoryScanner.parseTypeCode(typeFilter)
        val condCode = mapConditionCode(condition)
        return NativeMemoryScanner.smartNewScan(query, code, condCode)
    }

    suspend fun ggRefineScan(query: String, condition: String): ScannerResponse {
        val condCode = mapConditionCode(condition)
        return NativeMemoryScanner.smartRefine(query, condCode)
    }

    suspend fun ggResetScan(): ScannerResponse {
        NativeMemoryScanner.reset()
        return ScannerResponse(0, emptyList(), "Scan reset")
    }

    suspend fun ggEditValue(id: String, newValue: String): Boolean {
        val addr = id.removePrefix("0x").removePrefix("0X").toLongOrNull(16) ?: return false
        val numVal = newValue.trim().toDoubleOrNull() ?: return false
        return NativeMemoryScanner.writeValue(addr, NativeMemoryScanner.TYPE_DWORD, numVal)
    }

    suspend fun ggEditAll(newValue: String, incrementStep: Double = 0.0): Int {
        val numVal = newValue.trim().toDoubleOrNull() ?: return 0
        return NativeMemoryScanner.writeAll(numVal, incrementStep)
    }

    suspend fun ggSetFreeze(entry: ScannerEntry, enabled: Boolean): List<ScannerEntry> {
        val addr = if (entry.rawAddr != 0L) entry.rawAddr else (entry.id.removePrefix("0x").removePrefix("0X").toLongOrNull(16) ?: 0L)
        val numVal = entry.value.trim().toDoubleOrNull() ?: 0.0
        if (addr != 0L) {
            NativeMemoryScanner.setFreeze(
                addr = addr,
                type = entry.nativeType,
                value = numVal,
                label = entry.label,
                enabled = enabled,
                freezeMode = entry.freezeMode,
                rangeMin = entry.rangeMin,
                rangeMax = entry.rangeMax
            )
        }
        return NativeMemoryScanner.getFrozenList()
    }

    suspend fun ggGetFrozen(): List<ScannerEntry> = NativeMemoryScanner.getFrozenList()

    suspend fun ggTimeJump(seconds: Double): String = "Time jump (+${seconds.toInt()}s)"

    suspend fun ggSetPaused(paused: Boolean): Boolean = paused

    fun restartGame()
    fun exitGame()
}
