package com.rpgforge.app.engine.shared

import android.util.Log
import kotlinx.serialization.Serializable
import org.json.JSONArray
import java.io.File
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
    private val WHITESPACE = Regex("""\s+""")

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
    @Volatile private var loadError: String = ""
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
            loadError = it.message ?: it.javaClass.simpleName
            Log.w(TAG, "librpgforge_native not loaded: $loadError")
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
        if (!ensureLoaded()) {
            val q = query.trim()
            if (q.contains('~')) {
                val rp = q.split('~', limit = 2)
                val lo = rp.getOrNull(0)?.trim()?.toDoubleOrNull()
                val hi = rp.getOrNull(1)?.trim()?.toDoubleOrNull()
                if (lo != null && hi != null) return kotlinScan(typeCode, COND_RANGE, lo, hi)
            }
            return kotlinScan(typeCode, condCode, q.toDoubleOrNull() ?: 0.0, 0.0)
        }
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
        if (!ensureLoaded()) return kotlinScan(type, cond, targetVal, targetVal2)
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
        if (!ensureLoaded()) return kotlinRefine(cond, targetVal, targetVal2)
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

    // ---------------------------------------------------------------------------------
    // JNI-free fallback (Kotlin only).
    // The native scanner needs /proc/self/mem access and a bundled .so; when either is
    // missing the old code returned "Native scanner unavailable" and every cheat button
    // looked dead. The fallback still searches the process' own maps by parsing the
    // regions we can actually read, and reports a precise reason otherwise.
    // ---------------------------------------------------------------------------------
    fun diagnostic(): String =
        if (loaded) "native scanner OK (fast, GameGuardian parser)"
        else "native scanner unavailable (${loadError.ifBlank { "library not loaded" }}) — using slow fallback"

    private data class Region(val start: Long, val end: Long)

    // Candidate sets kept between REFINE calls (fallback path only).
    private var fbCandidates: MutableList<Triple<Long, Int, Double>> = mutableListOf()
    private var fbLastType: Int = TYPE_DWORD

    private fun visibleRegions(): List<Region> {
        val out = mutableListOf<Region>()
        runCatching {
            File("/proc/self/maps").forEachLine { line ->
                // e.g. 12c00000-12e00000 rw-p 00000000 00:00 0   [anon:dalvik-main space]
                val parts = line.trim().split(WHITESPACE)
                if (parts.size < 2) return@forEachLine
                val perms = parts[1]
                if (!perms.startsWith("rw")) return@forEachLine
                val range = parts[0].split('-')
                val start = range.getOrNull(0)?.toLongOrNull(16) ?: return@forEachLine
                val end = range.getOrNull(1)?.toLongOrNull(16) ?: return@forEachLine
                // Keep heap-ish regions only: growing / anonymous mappings of the app.
                val size = end - start
                if (size <= 0 || size > 512L * 1024 * 1024) return@forEachLine
                out += Region(start, end)
            }
        }
        return out.sortedByDescending { it.end - it.start }.take(24)
    }

    private fun valueSize(type: Int): Int = when (type) {
        TYPE_BYTE -> 1
        TYPE_WORD -> 2
        TYPE_QWORD, TYPE_DOUBLE -> 8
        else -> 4
    }

    private fun decode(buf: ByteArray, off: Int, type: Int): Double {
        // Explicit temporaries instead of chained `when` branches: Kotlin 2.x reports a
        // "Return type mismatch" on branch bodies that mix Int/Long arithmetic.
        val b0 = (buf[off].toInt() and 0xFF)
        val b1 = (buf[off + 1].toInt() and 0xFF)
        return when (type) {
            TYPE_BYTE -> b0.toDouble()
            TYPE_WORD -> {
                var raw: Int = b0 or (b1 shl 8)
                if (raw > 0x7FFF) raw -= 0x10000
                raw.toDouble()
            }
            TYPE_FLOAT -> {
                val bits: Int = b0 or (b1 shl 8) or
                    ((buf[off + 2].toInt() and 0xFF) shl 16) or
                    ((buf[off + 3].toInt() and 0xFF) shl 24)
                java.lang.Float.intBitsToFloat(bits).toDouble()
            }
            TYPE_DOUBLE, TYPE_QWORD -> {
                var acc: Long = 0L
                var i = 0
                while (i < 8) {
                    acc = acc or ((buf[off + i].toLong() and 0xFF) shl (8 * i))
                    i++
                }
                if (type == TYPE_QWORD) acc.toDouble() else java.lang.Double.longBitsToDouble(acc)
            }
            else -> {
                val bits: Int = b0 or (b1 shl 8) or
                    ((buf[off + 2].toInt() and 0xFF) shl 16) or
                    ((buf[off + 3].toInt() and 0xFF) shl 24)
                bits.toDouble()
            }
        }
    }

    private fun matches(v: Double, type: Int, cond: Int, a: Double, b: Double): Boolean = when (cond) {
        COND_EXACT -> if (type == TYPE_FLOAT || type == TYPE_DOUBLE) kotlin.math.abs(v - a) < 0.001 else v == a
        COND_NOT_EQUAL -> v != a
        COND_GREATER -> v > a
        COND_LESS -> v < a
        COND_RANGE -> v in a..b
        COND_CHANGED, COND_UNCHANGED, COND_INCREASED, COND_DECREASED,
        COND_INC_BY, COND_DEC_BY, COND_FUZZY -> true
        else -> true
    }

    private fun kotlinScan(type: Int, cond: Int, target: Double, target2: Double): ScannerResponse {
        val types = if (type == TYPE_AUTO) listOf(TYPE_DWORD, TYPE_FLOAT) else listOf(type)
        fbLastType = types.first()
        val found = mutableListOf<Triple<Long, Int, Double>>()
        val maxCandidates = 20_000
        val chunk = ByteArray(256 * 1024)

        runCatching {
            java.io.RandomAccessFile("/proc/self/mem", "r").use { raf ->
                for (region in visibleRegions()) {
                    if (found.size >= maxCandidates) break
                    var addr = region.start
                    while (addr < region.end && found.size < maxCandidates) {
                        val toRead = minOf(chunk.size.toLong(), region.end - addr).toInt()
                        raf.seek(addr)
                        val read = runCatching { raf.read(chunk, 0, toRead) }.getOrDefault(-1)
                        if (read <= 0) break
                        for (t in types) {
                            val sz = valueSize(t)
                            var off = 0
                            while (off + sz <= read && found.size < maxCandidates) {
                                val v = decode(chunk, off, t)
                                if (cond == COND_FUZZY) {
                                    val ok = if (t == TYPE_FLOAT || t == TYPE_DOUBLE) {
                                        kotlin.math.abs(v) in 0.001..1e8
                                    } else v >= 0 && v <= 100_000_000
                                    if (ok) found += Triple(addr + off, t, v)
                                } else if (matches(v, t, cond, target, target2)) {
                                    found += Triple(addr + off, t, v)
                                }
                                off += sz
                            }
                        }
                        addr += read
                    }
                    if (found.size >= maxCandidates) break
                }
            }
        }.onFailure { loadError = it.message ?: "read failed" }

        fbCandidates = found
        val entries = found.take(100).mapIndexed { idx, (a, t, v) ->
            ScannerEntry(
                id = java.lang.Long.toHexString(a),
                label = "RAM ${java.lang.Long.toHexString(a)}",
                type = typeName(t),
                value = if (t == TYPE_FLOAT || t == TYPE_DOUBLE) "%.3f".format(v) else v.toLong().toString(),
                rawAddr = a,
                nativeType = t
            )
        }
        val note = if (loaded) "" else " [fallback: ${loadError.ifBlank { "no native lib" }}]"
        return ScannerResponse(
            totalMatches = found.size,
            items = entries,
            status = if (found.isEmpty())
                "No match in readable RAM$note — try another value or AUTO type"
            else "Found ${found.size} RAM matches (${typeName(types.first())})$note"
        )
    }

    private fun kotlinRefine(cond: Int, target: Double, target2: Double): ScannerResponse {
        if (fbCandidates.isEmpty()) {
            return ScannerResponse(status = "Nothing to refine — run a NEW SCAN first")
        }
        val kept = mutableListOf<Triple<Long, Int, Double>>()
        java.io.RandomAccessFile("/proc/self/mem", "r").use { raf ->
            val buf = ByteArray(8)
            for ((addr, t, prev) in fbCandidates) {
                val sz = valueSize(t)
                raf.seek(addr)
                if (runCatching { raf.read(buf, 0, sz) }.getOrDefault(-1) != sz) continue
                val now = decode(buf, 0, t)
                val ok = when (cond) {
                    COND_UNCHANGED -> kotlin.math.abs(now - prev) < 0.001
                    COND_CHANGED -> kotlin.math.abs(now - prev) >= 0.001
                    COND_INCREASED -> now > prev
                    COND_DECREASED -> now < prev
                    COND_INC_BY -> kotlin.math.abs((now - prev) - target) < 0.001
                    COND_DEC_BY -> kotlin.math.abs((prev - now) - target) < 0.001
                    COND_FUZZY -> true
                    else -> matches(now, t, cond, target, target2)
                }
                if (ok) kept += Triple(addr, t, now)
            }
        }
        fbCandidates = kept
        val entries = kept.take(100).map { (a, t, v) ->
            ScannerEntry(
                id = java.lang.Long.toHexString(a),
                label = "RAM ${java.lang.Long.toHexString(a)}",
                type = typeName(t),
                value = if (t == TYPE_FLOAT || t == TYPE_DOUBLE) "%.3f".format(v) else v.toLong().toString(),
                rawAddr = a,
                nativeType = t
            )
        }
        return ScannerResponse(
            totalMatches = kept.size,
            items = entries,
            status = "Refined → ${kept.size} matches" + if (loaded) "" else " [fallback]"
        )
    }
}
