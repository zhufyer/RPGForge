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

    // ── GameGuardian-Style Scanner, Refine & Freeze (defaults to native /proc/self/mem scanner) ──
    private fun mapConditionCode(condition: String): Int = when (condition.uppercase()) {
        "CHANGED" -> NativeMemoryScanner.COND_CHANGED
        "UNCHANGED" -> NativeMemoryScanner.COND_UNCHANGED
        "INCREASED" -> NativeMemoryScanner.COND_INCREASED
        "DECREASED" -> NativeMemoryScanner.COND_DECREASED
        "FUZZY" -> NativeMemoryScanner.COND_FUZZY
        else -> NativeMemoryScanner.COND_EXACT
    }

    suspend fun ggNewScan(query: String, typeFilter: String, condition: String): ScannerResponse {
        val code = when (typeFilter.uppercase()) {
            "FLOAT" -> NativeMemoryScanner.TYPE_FLOAT
            "DOUBLE" -> NativeMemoryScanner.TYPE_DOUBLE
            "QWORD" -> NativeMemoryScanner.TYPE_QWORD
            else -> NativeMemoryScanner.TYPE_DWORD
        }
        val condCode = mapConditionCode(condition)
        val numVal = query.trim().toDoubleOrNull() ?: 0.0
        return NativeMemoryScanner.newScan(code, condCode, numVal)
    }

    suspend fun ggRefineScan(query: String, condition: String): ScannerResponse {
        val condCode = mapConditionCode(condition)
        val numVal = query.trim().toDoubleOrNull() ?: 0.0
        return NativeMemoryScanner.refine(condCode, numVal)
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

    suspend fun ggEditAll(newValue: String): Int {
        val numVal = newValue.trim().toDoubleOrNull() ?: return 0
        return NativeMemoryScanner.writeAll(numVal)
    }

    suspend fun ggSetFreeze(entry: ScannerEntry, enabled: Boolean): List<ScannerEntry> {
        val addr = if (entry.rawAddr != 0L) entry.rawAddr else (entry.id.removePrefix("0x").removePrefix("0X").toLongOrNull(16) ?: 0L)
        val numVal = entry.value.trim().toDoubleOrNull() ?: 0.0
        if (addr != 0L) {
            NativeMemoryScanner.setFreeze(addr, entry.nativeType, numVal, entry.label, enabled)
        }
        return NativeMemoryScanner.getFrozenList()
    }

    suspend fun ggGetFrozen(): List<ScannerEntry> = NativeMemoryScanner.getFrozenList()

    fun restartGame()
    fun exitGame()
}
