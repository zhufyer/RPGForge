package com.rpgforge.app.engine.shared

import android.util.Log
import kotlinx.serialization.Serializable
import org.json.JSONArray
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

@Serializable
data class ScannerEntry(
    val id: String,          // Address or variable path (e.g. "0x7A4B10", "PARTY.GOLD", "VAR[12]")
    val label: String,       // Human-friendly label
    val type: String,        // "DWORD", "FLOAT", "INT", "STR", etc.
    val value: String,       // Current live value
    val frozen: Boolean = false,
    val rawAddr: Long = 0L,
    val nativeType: Int = 0
)

@Serializable
data class ScannerResponse(
    val totalMatches: Int = 0,
    val items: List<ScannerEntry> = emptyList(),
    val status: String = ""
)

/**
 * Real Native C++17 GameGuardian-style Process RAM Scanner (/proc/self/mem & /proc/self/maps).
 * Supports DWORD / QWORD / FLOAT / DOUBLE, New Scan, Refine (Exact, Changed, Unchanged, Inc, Dec, Fuzzy),
 * Direct Write, Batch Edit-All, and 100ms Continuous Freeze Lock.
 */
object NativeMemoryScanner {
    private const val TAG = "RPGForgeMemScan"

    const val TYPE_DWORD = 0
    const val TYPE_QWORD = 1
    const val TYPE_FLOAT = 2
    const val TYPE_DOUBLE = 3

    const val COND_EXACT = 0
    const val COND_CHANGED = 1
    const val COND_UNCHANGED = 2
    const val COND_INCREASED = 3
    const val COND_DECREASED = 4
    const val COND_FUZZY = 5

    @Volatile private var loaded = false
    private val freezeExecutor = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var freezeFuture: ScheduledFuture<*>? = null

    private fun ensureLoaded(): Boolean {
        if (loaded) return true
        return runCatching {
            System.loadLibrary("rpgforge_native")
            loaded = true
            startFreezeLoop()
            true
        }.getOrElse {
            Log.w(TAG, "librpgforge_native load failed: ${it.message}")
            false
        }
    }

    private fun startFreezeLoop() {
        if (freezeFuture != null) return
        freezeFuture = freezeExecutor.scheduleWithFixedDelay({
            runCatching { nativeTickFrozen() }
        }, 150L, 120L, TimeUnit.MILLISECONDS)
    }

    external fun nativeNewScan(type: Int, cond: Int, targetVal: Double): Int
    external fun nativeRefineScan(cond: Int, targetVal: Double): Int
    external fun nativeResetScan()
    external fun nativeGetResults(maxItems: Int): String
    external fun nativeWriteValue(addr: Long, type: Int, value: Double): Boolean
    external fun nativeWriteAllMatches(value: Double, maxCount: Int): Int
    external fun nativeSetFreeze(addr: Long, type: Int, value: Double, label: String, enabled: Boolean)
    external fun nativeTickFrozen(): Int
    external fun nativeGetFrozen(): String

    fun typeName(type: Int): String = when (type) {
        TYPE_DWORD -> "DWORD"
        TYPE_QWORD -> "QWORD"
        TYPE_FLOAT -> "FLOAT"
        TYPE_DOUBLE -> "DOUBLE"
        else -> "DWORD"
    }

    fun newScan(type: Int, cond: Int, targetVal: Double): ScannerResponse {
        if (!ensureLoaded()) return ScannerResponse(status = "Native scanner unavailable")
        val count = nativeNewScan(type, cond, targetVal)
        return if (count < 0) {
            ScannerResponse(status = "Cannot read /proc/self/mem on this device")
        } else {
            ScannerResponse(
                totalMatches = count,
                items = parseEntries(nativeGetResults(80)),
                status = "Found $count RAM matches (${typeName(type)})"
            )
        }
    }

    fun refine(cond: Int, targetVal: Double): ScannerResponse {
        if (!ensureLoaded()) return ScannerResponse(status = "Native scanner unavailable")
        val count = nativeRefineScan(cond, targetVal)
        return ScannerResponse(
            totalMatches = count.coerceAtLeast(0),
            items = parseEntries(nativeGetResults(80)),
            status = "Refined to ${count.coerceAtLeast(0)} matches"
        )
    }

    fun reset() {
        if (ensureLoaded()) nativeResetScan()
    }

    fun writeValue(addr: Long, type: Int, value: Double): Boolean {
        return ensureLoaded() && nativeWriteValue(addr, type, value)
    }

    fun writeAll(value: Double, maxCount: Int = 50): Int {
        return if (ensureLoaded()) nativeWriteAllMatches(value, maxCount) else 0
    }

    fun setFreeze(addr: Long, type: Int, value: Double, label: String, enabled: Boolean) {
        if (ensureLoaded()) nativeSetFreeze(addr, type, value, label, enabled)
    }

    fun getFrozenList(): List<ScannerEntry> {
        if (!ensureLoaded()) return emptyList()
        return parseEntries(nativeGetFrozen(), forceFrozen = true)
    }

    private fun parseEntries(jsonStr: String, forceFrozen: Boolean = false): List<ScannerEntry> {
        val out = mutableListOf<ScannerEntry>()
        runCatching {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val t = o.optInt("type", TYPE_DWORD)
                val addrHex = o.optString("addr")
                val lbl = o.optString("label").ifBlank { "RAM $addrHex" }
                out += ScannerEntry(
                    id = addrHex,
                    label = lbl,
                    type = typeName(t),
                    value = o.optString("val"),
                    frozen = forceFrozen,
                    rawAddr = o.optLong("rawAddr"),
                    nativeType = t
                )
            }
        }
        return out
    }
}
