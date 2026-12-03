package com.rpgforge.app.engine.shared

import android.util.Log
import kotlinx.serialization.Serializable
import org.json.JSONArray
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

@Serializable
data class ScannerEntry(
    val id: String,
    val label: String,
    val type: String,
    val value: String,
    val frozen: Boolean = false,
    val rawAddr: Long = 0L,
    val nativeType: Int = 0,
    val freezeMode: Int = NativeMemoryScanner.FREEZE_NORMAL,
    val rangeMin: Double = 0.0,
    val rangeMax: Double = 999999.0
)

@Serializable
data class ScannerResponse(
    val totalMatches: Int = 0,
    val items: List<ScannerEntry> = emptyList(),
    val status: String = ""
)

data class MemoryCellRow(
    val addrHex: String,
    val rawAddr: Long,
    val hex: String,
    val dword: Int,
    val floatStr: String,
    val word: Int,
    val byteVal: Int
)

/**
 * Real Native C++17 GameGuardian-Style Process RAM Scanner (/proc/self/mem & /proc/self/maps).
 * Full authentic GG capabilities:
 * - Data Types: Auto, Dword, Qword, Float, Double, Word, Byte, XOR
 * - Memory Region Filtering: [A] Anon, [Ca] C++ Alloc, [Ch] C++ Heap, [Jh] Java Heap, [O] Other
 * - Searches: Known (=, ≠, >, <), Range (min~max), Group (v1;v2::size), Fuzzy (Unknown/Changed/Inc/Dec/+Δ/-Δ)
 * - 4 Authentic GG Freeze Modes: Normal (=), May Increase (↑), May Decrease (↓), In Range (a~b)
 * - Real Hex / Memory Editor Block Inspector + Batch Edit-All with Increment Step
 */
object NativeMemoryScanner {
    private const val TAG = "RPGForgeMemScan"

    const val TYPE_DWORD  = 0
    const val TYPE_QWORD  = 1
    const val TYPE_FLOAT  = 2
    const val TYPE_DOUBLE = 3
    const val TYPE_WORD   = 4
    const val TYPE_BYTE   = 5
    const val TYPE_XOR    = 6
    const val TYPE_AUTO   = 7

    const val COND_EXACT     = 0
    const val COND_CHANGED   = 1
    const val COND_UNCHANGED = 2
    const val COND_INCREASED = 3
    const val COND_DECREASED = 4
    const val COND_FUZZY     = 5
    const val COND_NOT_EQUAL = 6
    const val COND_GREATER   = 7
    const val COND_LESS      = 8
    const val COND_RANGE     = 9
    const val COND_INC_BY    = 10
    const val COND_DEC_BY    = 11

    const val FREEZE_NORMAL       = 0
    const val FREEZE_MAY_INCREASE = 1
    const val FREEZE_MAY_DECREASE = 2
    const val FREEZE_IN_RANGE     = 3

    const val REG_ANON      = 1 shl 0
    const val REG_C_ALLOC   = 1 shl 1
    const val REG_C_HEAP    = 1 shl 2
    const val REG_JAVA_HEAP = 1 shl 3
    const val REG_OTHER     = 1 shl 4
    const val REG_DEFAULT   = REG_ANON or REG_C_ALLOC or REG_C_HEAP or REG_JAVA_HEAP

    @Volatile private var loaded = false
    @Volatile private var freezeIntervalMs: Long = 120L
    private val freezeExecutor = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var freezeFuture: ScheduledFuture<*>? = null

    private fun ensureLoaded(): Boolean {
        if (loaded) return true
        return runCatching {
            System.loadLibrary("rpgforge_native")
            loaded = true
            startFreezeDaemon()
            true
        }.getOrElse {
            Log.w(TAG, "librpgforge_native not loaded: ${it.message}")
            false
        }
    }

    private fun startFreezeDaemon() {
        freezeFuture?.cancel(false)
        freezeFuture = freezeExecutor.scheduleAtFixedRate({
            runCatching { nativeTickFrozen() }
        }, freezeIntervalMs, freezeIntervalMs, TimeUnit.MILLISECONDS)
    }

    fun setFreezeIntervalMs(ms: Long) {
        freezeIntervalMs = ms.coerceIn(33L, 1000L)
        if (loaded) startFreezeDaemon()
    }

    fun getFreezeIntervalMs(): Long = freezeIntervalMs

    external fun nativeSetRegionMask(mask: Int)
    external fun nativeNewScan(type: Int, cond: Int, targetVal: Double, targetVal2: Double): Int
    external fun nativeGroupScan(type: Int, values: DoubleArray, groupRange: Int): Int
    external fun nativeRefineScan(cond: Int, targetVal: Double, targetVal2: Double): Int
    external fun nativeResetScan()
    external fun nativeGetResults(maxItems: Int): String
    external fun nativeWriteValue(addr: Long, type: Int, value: Double): Boolean
    external fun nativeWriteAllMatches(value: Double, incrementStep: Double, maxCount: Int): Int
    external fun nativeSetFreeze(
        addr: Long, type: Int, value: Double,
        freezeMode: Int, rangeMin: Double, rangeMax: Double,
        label: String, enabled: Boolean
    )
    external fun nativeTickFrozen(): Int
    external fun nativeGetFrozen(): String
    external fun nativeReadMemoryBlock(baseAddr: Long, rowCount: Int): String

    fun typeName(type: Int): String = when (type) {
        TYPE_DWORD -> "DWORD"
        TYPE_QWORD -> "QWORD"
        TYPE_FLOAT -> "FLOAT"
        TYPE_DOUBLE -> "DOUBLE"
        TYPE_WORD -> "WORD"
        TYPE_BYTE -> "BYTE"
        TYPE_XOR -> "XOR"
        TYPE_AUTO -> "AUTO"
        else -> "DWORD"
    }

    fun typeShortTag(typeName: String): String = when (typeName.uppercase()) {
        "DWORD" -> "D"
        "QWORD" -> "Q"
        "FLOAT" -> "F"
        "DOUBLE" -> "E"
        "WORD" -> "W"
        "BYTE" -> "B"
        "XOR" -> "X"
        "AUTO" -> "A"
        else -> typeName.take(2).uppercase()
    }

    fun parseTypeCode(name: String): Int = when (name.uppercase()) {
        "DWORD", "D" -> TYPE_DWORD
        "QWORD", "Q" -> TYPE_QWORD
        "FLOAT", "F" -> TYPE_FLOAT
        "DOUBLE", "E" -> TYPE_DOUBLE
        "WORD", "W" -> TYPE_WORD
        "BYTE", "B" -> TYPE_BYTE
        "XOR", "X" -> TYPE_XOR
        "AUTO", "A" -> TYPE_AUTO
        else -> TYPE_DWORD
    }

    fun freezeModeLabel(mode: Int): String = when (mode) {
        FREEZE_NORMAL -> "= Lock"
        FREEZE_MAY_INCREASE -> "↑ May Inc"
        FREEZE_MAY_DECREASE -> "↓ May Dec"
        FREEZE_IN_RANGE -> "↔ Range"
        else -> "= Lock"
    }

    fun setRegionMask(mask: Int) {
        if (ensureLoaded()) nativeSetRegionMask(mask)
    }

    /**
     * Parses authentic GameGuardian query syntax automatically:
     * - Group search: "100;50;20::64" or "100;50"
     * - Range search: "100~200"
     * - Single known value: "500"
     */
    fun smartNewScan(query: String, typeCode: Int, condCode: Int): ScannerResponse {
        if (!ensureLoaded()) return ScannerResponse(status = "Native scanner unavailable")
        val q = query.trim()

        // 1. Authentic GG Group Search syntax: v1;v2;...[::range]
        if (q.contains(';')) {
            val parts = q.split("::", limit = 2)
            val range = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 512
            val vals = parts[0].split(';').mapNotNull { it.trim().toDoubleOrNull() }
            if (vals.size >= 2) {
                val count = nativeGroupScan(typeCode, vals.toDoubleArray(), range)
                return ScannerResponse(
                    totalMatches = count.coerceAtLeast(0),
                    items = parseEntries(nativeGetResults(100)),
                    status = "Group(${vals.size}): ${count.coerceAtLeast(0)} RAM matches"
                )
            }
        }

        // 2. Authentic GG Range syntax: min~max
        if (q.contains('~') && condCode != COND_FUZZY) {
            val rp = q.split('~', limit = 2)
            val lo = rp.getOrNull(0)?.trim()?.toDoubleOrNull()
            val hi = rp.getOrNull(1)?.trim()?.toDoubleOrNull()
            if (lo != null && hi != null) {
                val count = nativeNewScan(typeCode, COND_RANGE, lo, hi)
                return ScannerResponse(
                    totalMatches = count.coerceAtLeast(0),
                    items = parseEntries(nativeGetResults(100)),
                    status = "Range($lo~$hi): ${count.coerceAtLeast(0)} matches"
                )
            }
        }

        // 3. Standard Known / Fuzzy scan
        val num = q.toDoubleOrNull() ?: 0.0
        val count = nativeNewScan(typeCode, condCode, num, 0.0)
        return if (count < 0) {
            ScannerResponse(status = "Cannot read /proc/self/mem")
        } else {
            ScannerResponse(
                totalMatches = count,
                items = parseEntries(nativeGetResults(100)),
                status = "Found $count RAM matches (${typeName(typeCode)})"
            )
        }
    }

    fun newScan(type: Int, cond: Int, targetVal: Double, targetVal2: Double = 0.0): ScannerResponse {
        if (!ensureLoaded()) return ScannerResponse(status = "Native scanner unavailable")
        val count = nativeNewScan(type, cond, targetVal, targetVal2)
        return if (count < 0) {
            ScannerResponse(status = "Cannot read /proc/self/mem on this device")
        } else {
            ScannerResponse(
                totalMatches = count,
                items = parseEntries(nativeGetResults(100)),
                status = "Found $count RAM matches (${typeName(type)})"
            )
        }
    }

    fun refine(cond: Int, targetVal: Double, targetVal2: Double = 0.0): ScannerResponse {
        if (!ensureLoaded()) return ScannerResponse(status = "Native scanner unavailable")
        val count = nativeRefineScan(cond, targetVal, targetVal2)
        return ScannerResponse(
            totalMatches = count.coerceAtLeast(0),
            items = parseEntries(nativeGetResults(100)),
            status = "Refined → ${count.coerceAtLeast(0)} matches"
        )
    }

    fun smartRefine(query: String, condCode: Int): ScannerResponse {
        val q = query.trim()
        if (q.contains('~')) {
            val rp = q.split('~', limit = 2)
            val lo = rp.getOrNull(0)?.trim()?.toDoubleOrNull()
            val hi = rp.getOrNull(1)?.trim()?.toDoubleOrNull()
            if (lo != null && hi != null) return refine(COND_RANGE, lo, hi)
        }
        return refine(condCode, q.toDoubleOrNull() ?: 0.0)
    }

    fun reset() {
        if (ensureLoaded()) nativeResetScan()
    }

    fun writeValue(addr: Long, type: Int, value: Double): Boolean {
        return ensureLoaded() && nativeWriteValue(addr, type, value)
    }

    fun writeAll(value: Double, incrementStep: Double = 0.0, maxCount: Int = 80): Int {
        return if (ensureLoaded()) nativeWriteAllMatches(value, incrementStep, maxCount) else 0
    }

    fun setFreeze(
        addr: Long,
        type: Int,
        value: Double,
        label: String,
        enabled: Boolean,
        freezeMode: Int = FREEZE_NORMAL,
        rangeMin: Double = 0.0,
        rangeMax: Double = 999999.0
    ) {
        if (ensureLoaded()) {
            nativeSetFreeze(addr, type, value, freezeMode, rangeMin, rangeMax, label, enabled)
        }
    }

    fun getFrozenList(): List<ScannerEntry> {
        if (!ensureLoaded()) return emptyList()
        return parseEntries(nativeGetFrozen(), forceFrozen = true)
    }

    fun readMemoryBlock(baseAddr: Long, rows: Int = 24): List<MemoryCellRow> {
        if (!ensureLoaded() || baseAddr == 0L) return emptyList()
        val raw = nativeReadMemoryBlock(baseAddr, rows)
        val out = mutableListOf<MemoryCellRow>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out += MemoryCellRow(
                    addrHex = o.optString("addr"),
                    rawAddr = o.optLong("rawAddr"),
                    hex = o.optString("hex"),
                    dword = o.optInt("dword"),
                    floatStr = o.optString("float"),
                    word = o.optInt("word"),
                    byteVal = o.optInt("byte")
                )
            }
        }
        return out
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
                    nativeType = t,
                    freezeMode = o.optInt("freezeMode", FREEZE_NORMAL),
                    rangeMin = o.optDouble("rangeMin", 0.0),
                    rangeMax = o.optDouble("rangeMax", 999999.0)
                )
            }
        }
        return out
    }
}
