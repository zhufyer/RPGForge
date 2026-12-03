package com.rpgforge.app.engine.shared

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class FrameGenMode(val code: Int, val label: String, val shortLabel: String) {
    OFF(0, "OFF", "OFF"),
    BALANCED_2X(1, "2× SMOOTH", "2×"),
    ULTRA_120HZ(2, "MAX 120HZ", "MAX");

    val title: String get() = label

    companion object {
        fun fromCode(code: Int): FrameGenMode = entries.firstOrNull { it.code == code } ?: OFF
    }
}

data class FrameGenTelemetry(
    val mode: FrameGenMode = FrameGenMode.OFF,
    val baseFps: Int = 0,
    val outputFps: Int = 0,
    val generatedFps: Int = 0,
    val frameTimeMs: Float = 0f,
    val motionPx: Float = 0f,
    val displayHz: Int = 60
)

typealias FrameGenStats = FrameGenTelemetry

/**
 * Real Android Frame Generation & High-Refresh-Rate Engine:
 * - Unlocks peak hardware display refresh mode (60/90/120/144Hz) via WindowManager Display.Mode & Surface.setFrameRate.
 * - Bridges to C++17 Optical-Flow Motion-Compensated Frame Interpolator in librpgforge_native.so.
 * - Provides a real PixelCopy + C++ intermediate-frame synthesizer for native SurfaceView games (Ren'Py / EasyRPG / RGSS).
 */
object FrameGenEngine {
    private const val TAG = "RPGForgeFrameGen"

    @Volatile
    private var nativeLoaded = false

    private fun ensureNativeLoaded(): Boolean {
        if (nativeLoaded) return true
        return runCatching {
            System.loadLibrary("rpgforge_native")
            nativeLoaded = true
            true
        }.getOrElse {
            Log.w(TAG, "librpgforge_native not loaded: ${it.message}")
            false
        }
    }

    external fun nativeInterpolateFrame(
        prevArgb: IntArray,
        currArgb: IntArray,
        outArgb: IntArray,
        width: Int,
        height: Int,
        alpha: Float
    ): Int

    fun interpolateFrameSafe(
        prevArgb: IntArray,
        currArgb: IntArray,
        outArgb: IntArray,
        width: Int,
        height: Int,
        alpha: Float
    ): Int {
        if (!ensureNativeLoaded()) return -1
        return nativeInterpolateFrame(prevArgb, currArgb, outArgb, width, height, alpha)
    }

    /**
     * Queries hardware display modes and unlocks the highest refresh rate supported by the phone
     * (e.g. 90Hz / 120Hz / 144Hz) when Frame Gen is active. Returns the active display refresh rate in Hz.
     */
    @Suppress("DEPRECATION")
    fun applyHighRefreshRate(activity: Activity, mode: FrameGenMode): Int =
        applyDisplayRefreshMode(activity, mode)

    @Suppress("DEPRECATION")
    fun applyDisplayRefreshMode(activity: Activity, mode: FrameGenMode): Int {
        return runCatching {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display
            } else {
                activity.windowManager.defaultDisplay
            } ?: return 60

            val currentMode = display.mode
            val modes = display.supportedModes ?: return currentMode.refreshRate.toInt()
            val sameRes = modes.filter {
                it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight
            }.ifEmpty { modes.toList() }

            val targetMode = when (mode) {
                FrameGenMode.OFF -> sameRes.minByOrNull { kotlin.math.abs(it.refreshRate - 60f) } ?: currentMode
                FrameGenMode.BALANCED_2X -> sameRes.filter { it.refreshRate <= 125f }.maxByOrNull { it.refreshRate }
                    ?: sameRes.maxByOrNull { it.refreshRate }
                    ?: currentMode
                FrameGenMode.ULTRA_120HZ -> sameRes.maxByOrNull { it.refreshRate } ?: currentMode
            }

            val lp: WindowManager.LayoutParams = activity.window.attributes
            if (lp.preferredDisplayModeId != targetMode.modeId) {
                lp.preferredDisplayModeId = targetMode.modeId
                activity.window.attributes = lp
            }
            targetMode.refreshRate.toInt().coerceAtLeast(60)
        }.getOrDefault(60)
    }

    fun applySurfaceFrameRate(surface: Surface?, targetHz: Float) {
        if (surface == null || !surface.isValid) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                surface.setFrameRate(
                    targetHz,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
                )
            }
        }
    }
}

/**
 * Real Native SurfaceView Frame Interpolation Synthesizer:
 * Captures real base frames from a native SurfaceView (e.g. Ren'Py SDL2 GL surface) via PixelCopy,
 * synthesizes motion-compensated intermediate frames in C++17 (librpgforge_native.so),
 * and composites the generated intermediate frame on alternating Choreographer vsync ticks!
 */
class NativeFrameGenController(
    private val activity: Activity,
    private val targetSurfaceViewProvider: () -> SurfaceView?,
    private val overlayContainer: ViewGroup,
    private val onTelemetry: (FrameGenTelemetry) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var interpView: InterpCanvasView? = null

    @Volatile private var mode: FrameGenMode = FrameGenMode.OFF
    @Volatile private var running = false
    @Volatile private var displayHz = 60

    private val captureW = 320
    private val captureH = 180
    private var bmpA: Bitmap? = null
    private var bmpB: Bitmap? = null
    private var bmpOut: Bitmap? = null
    private var bufPrev: IntArray? = null
    private var bufCurr: IntArray? = null
    private var bufOut: IntArray? = null
    private val hasTwoFrames = AtomicBoolean(false)
    private val copyInFlight = AtomicBoolean(false)
    private val showSynthOnNextVsync = AtomicBoolean(false)

    private val baseFrameCounter = AtomicInteger(0)
    private val genFrameCounter = AtomicInteger(0)
    private val vsyncCounter = AtomicInteger(0)
    @Volatile private var lastMotionPx = 0f
    private var lastStatsMs = 0L

    private val choreographerCb = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val tick = vsyncCounter.incrementAndGet()
            val curMode = mode

            if (curMode != FrameGenMode.OFF) {
                val shouldCapture = (tick % 2 == 0)
                if (shouldCapture) {
                    interpView?.setFrame(null) // Show fresh native base frame cleanly
                    triggerBaseFrameCapture()
                } else if (hasTwoFrames.get() && showSynthOnNextVsync.get()) {
                    // Display our freshly synthesized C++ optical-flow intermediate frame on this vsync!
                    bmpOut?.let { synthesized ->
                        interpView?.setFrame(synthesized)
                        genFrameCounter.incrementAndGet()
                    }
                }
            }

            val nowMs = System.currentTimeMillis()
            if (lastStatsMs == 0L) lastStatsMs = nowMs
            val elapsed = nowMs - lastStatsMs
            if (elapsed >= 1000L) {
                val baseFps = ((baseFrameCounter.getAndSet(0) * 1000L) / elapsed).toInt()
                val genFps = ((genFrameCounter.getAndSet(0) * 1000L) / elapsed).toInt()
                val outFps = (baseFps + genFps).coerceAtLeast(baseFps)
                val ft = if (outFps > 0) 1000f / outFps else 0f
                onTelemetry(
                    FrameGenTelemetry(
                        mode = curMode,
                        baseFps = baseFps,
                        outputFps = outFps,
                        generatedFps = genFps,
                        frameTimeMs = ft,
                        motionPx = lastMotionPx,
                        displayHz = displayHz
                    )
                )
                lastStatsMs = nowMs
            }

            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun setMode(newMode: FrameGenMode) {
        mode = newMode
        displayHz = FrameGenEngine.applyDisplayRefreshMode(activity, newMode)
        if (newMode == FrameGenMode.OFF) {
            stop()
            onTelemetry(FrameGenTelemetry(mode = FrameGenMode.OFF, displayHz = displayHz))
        } else {
            start()
        }
    }

    private fun start() {
        if (running) return
        running = true
        hasTwoFrames.set(false)
        showSynthOnNextVsync.set(false)
        lastStatsMs = System.currentTimeMillis()

        if (bmpA == null) {
            bmpA = Bitmap.createBitmap(captureW, captureH, Bitmap.Config.ARGB_8888)
            bmpB = Bitmap.createBitmap(captureW, captureH, Bitmap.Config.ARGB_8888)
            bmpOut = Bitmap.createBitmap(captureW, captureH, Bitmap.Config.ARGB_8888)
            bufPrev = IntArray(captureW * captureH)
            bufCurr = IntArray(captureW * captureH)
            bufOut = IntArray(captureW * captureH)
        }

        if (workerThread == null) {
            workerThread = HandlerThread("RPGForge-FrameGen").apply { start() }
            workerHandler = Handler(workerThread!!.looper)
        }

        mainHandler.post {
            if (interpView == null) {
                val view = InterpCanvasView(activity)
                interpView = view
                overlayContainer.addView(
                    view,
                    0,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
            Choreographer.getInstance().postFrameCallback(choreographerCb)
        }
    }

    fun stop() {
        running = false
        mainHandler.post {
            Choreographer.getInstance().removeFrameCallback(choreographerCb)
            interpView?.setFrame(null)
            interpView?.let { v ->
                (v.parent as? ViewGroup)?.removeView(v)
            }
            interpView = null
        }
        workerThread?.quitSafely()
        workerThread = null
        workerHandler = null
    }

    private fun triggerBaseFrameCapture() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!copyInFlight.compareAndSet(false, true)) return
        val sv = targetSurfaceViewProvider() ?: run { copyInFlight.set(false); return }
        val surface = sv.holder?.surface
        if (surface == null || !surface.isValid) {
            copyInFlight.set(false)
            return
        }
        val destBmp = bmpB ?: run { copyInFlight.set(false); return }
        val wh = workerHandler ?: run { copyInFlight.set(false); return }

        runCatching {
            PixelCopy.request(surface, destBmp, { result ->
                if (result == PixelCopy.SUCCESS && running) {
                    baseFrameCounter.incrementAndGet()
                    val pPrev = bufPrev
                    val pCurr = bufCurr
                    val pOut = bufOut
                    val outB = bmpOut
                    if (pPrev != null && pCurr != null && pOut != null && outB != null) {
                        // Shift previous curr -> prev, copy fresh destBmp -> curr
                        System.arraycopy(pCurr, 0, pPrev, 0, pCurr.size)
                        destBmp.getPixels(pCurr, 0, captureW, 0, 0, captureW, captureH)
                        if (hasTwoFrames.get()) {
                            val motionX10 = FrameGenEngine.interpolateFrameSafe(
                                pPrev, pCurr, pOut, captureW, captureH, 0.5f
                            )
                            if (motionX10 >= 0) {
                                outB.setPixels(pOut, 0, captureW, 0, 0, captureW, captureH)
                                lastMotionPx = motionX10 / 10f
                                showSynthOnNextVsync.set(true)
                            } else {
                                showSynthOnNextVsync.set(false)
                            }
                        } else {
                            hasTwoFrames.set(true)
                        }
                    }
                }
                copyInFlight.set(false)
            }, wh)
        }.onFailure {
            copyInFlight.set(false)
        }
    }

    private class InterpCanvasView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val dstRect = Rect()
        @Volatile private var frame: Bitmap? = null

        init {
            isClickable = false
            isFocusable = false
        }

        fun setFrame(bmp: Bitmap?) {
            frame = bmp
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val bmp = frame ?: return
            if (bmp.isRecycled) return
            dstRect.set(0, 0, width, height)
            canvas.drawBitmap(bmp, null, dstRect, paint)
        }
    }
}
