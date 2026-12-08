package com.rpgforge.app.engine.shared

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/**
 * Live device/game telemetry for the in-game panel (the Game-Turbo style header).
 *
 * Everything here is measured — nothing is invented for show:
 *  - **FPS** comes from the caller (the engine's own frame counter / Choreographer).
 *  - **Process CPU %** from `/proc/self/stat` deltas (utime+stime) over wall time, divided by
 *    the number of online cores, so "100%" means one core at full load.
 *  - **Memory** from Debug.MemoryInfo (PSS) of *this* process plus the system's own free RAM.
 *  - **Battery temperature** from the ACTION_BATTERY_CHANGED sticky intent (millidegC).
 *  - **Thermal throttling** from PowerManager's current thermal status when available.
 *
 * Sampling every 1s on a background handler; the panel reads the last snapshot.
 */
class PerformanceMonitor(private val context: Context) {

    data class Snapshot(
        val fps: Int = 0,
        val cpuPercent: Int = -1,
        val memUsedMb: Int = 0,
        val memTotalMb: Int = 0,
        val batteryTempC: Float = Float.NaN,
        val thermalStatus: Int = -1,
        val threads: Int = 0,
        val uptimeSec: Long = 0
    ) {
        val tempAvailable: Boolean get() = !batteryTempC.isNaN()
        /** rough 0..1 load for the bar; -1 when unknown */
        val cpuFraction: Float get() = if (cpuPercent < 0) -1f else (cpuPercent / 100f).coerceIn(0f, 1f)
    }

    @Volatile
    var last: Snapshot = Snapshot()
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    private var lastCpuTicks = -1L
    private var lastCpuAt = 0L
    private var lastJiffies = 100L

    /** FPS provider installed by the engine activity (WebView rAF counter, Ren'Py, Godot). */
    @Volatile
    var fpsProvider: (() -> Int)? = null

    fun start() {
        if (running) return
        running = true
        lastJiffies = readJiffies()
        handler.post(sample)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(sample)
    }

    private val sample = object : Runnable {
        override fun run() {
            if (!running) return
            last = snapshot()
            handler.postDelayed(this, 1000L)
        }
    }

    private fun snapshot(): Snapshot {
        val cpu = readCpuPercent()
        val mem = readMemory()
        val battery = readBattery()
        return Snapshot(
            fps = runCatching { fpsProvider?.invoke() ?: 0 }.getOrDefault(0),
            cpuPercent = cpu,
            memUsedMb = mem.first,
            memTotalMb = mem.second,
            batteryTempC = battery.first,
            thermalStatus = battery.second,
            threads = runCatching { File("/proc/self/task").list()?.size ?: 0 }.getOrDefault(0),
            uptimeSec = SystemClock.elapsedRealtime() / 1000
        )
    }

    /** CPU % of this process over the last interval, normalised by online cores. */
    private fun readCpuPercent(): Int {
        val ticks = readCpuTicks() ?: return -1
        val now = SystemClock.elapsedRealtime()
        if (lastCpuTicks < 0 || lastCpuAt == 0L) {
            lastCpuTicks = ticks
            lastCpuAt = now
            return 0
        }
        val dt = (now - lastCpuAt).coerceAtLeast(1)
        val dTicks = (ticks - lastCpuTicks).coerceAtLeast(0)
        lastCpuTicks = ticks
        lastCpuAt = now
        // ticks are in USER_HZ (usually 100/s)
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val cpuMs = dTicks * (1000.0 / lastJiffies)
        return ((cpuMs / (dt.toDouble() * cores)) * 100.0).toInt().coerceIn(0, 100)
    }

    private fun readJiffies(): Long {
        // USER_HZ is not exposed by the SDK; 100 is the value on every Android kernel we target.
        return 100L
    }

    /** utime + stime (fields 14 and 15) of /proc/self/stat, in clock ticks. */
    private fun readCpuTicks(): Long? = runCatching {
        val stat = File("/proc/self/stat").readText()
        // comm may contain spaces/parens: cut everything up to the last ')'
        val rest = stat.substring(stat.lastIndexOf(')') + 2).split(" ")
        val utime = rest[11].toLong()
        val stime = rest[12].toLong()
        utime + stime
    }.getOrNull()

    private fun readMemory(): Pair<Int, Int> = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = Debug.MemoryInfo()
        Debug.getMemoryInfo(info)
        val usedMb = info.totalPss / 1024
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val totalMb = (mi.totalMem / (1024 * 1024)).toInt()
        usedMb to totalMb
    }.getOrDefault(0 to 0)

    private fun readBattery(): Pair<Float, Int> {
        val temp: Float = runCatching {
            val intent: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }
            val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            if (tenths <= 0) Float.NaN else tenths / 10f
        }.getOrDefault(Float.NaN)

        val thermal: Int = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val pm = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
                pm.currentThermalStatus
            } else -1
        }.getOrDefault(-1)

        return temp to thermal
    }

    /**
     * Frees what can be freed from *this* app only — trimming our caches and asking the
     * system to kill other processes is impossible without root, so we do the honest subset:
     * drop WebView caches, trim our own memory, report how much was actually released.
     * Returns a human sentence with real numbers (never "freed 1.4 GB").
     */
    fun trimOwnMemory(): String {
        val before = readMemory().first
        runCatching { context.cacheDir?.let { dir -> dir.listFiles()?.forEach { it.deleteRecursively() } } }
        runCatching {
            System.gc()
            Runtime.getRuntime().runFinalization()
        }
        val after = readMemory().first
        val freed = (before - after).coerceAtLeast(0)
        return if (freed >= 1) "Released ${freed} MB of this app's memory"
        else "Memory already tight (${after} MB in use)"
    }
}
