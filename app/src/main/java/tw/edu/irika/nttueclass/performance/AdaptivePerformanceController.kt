package tw.edu.irika.nttueclass.performance

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PerformanceHintManager
import android.os.Process
import android.view.FrameMetrics
import android.view.View
import android.view.Window
import java.io.File
import kotlin.math.abs

/**
 * Manages adaptive high refresh rate (requests up to 165Hz display mode during active
 * interaction and drops back to platform power-saving ARR when idle) and coordinated
 * ADPF hint sessions covering both the Main thread and RenderThread.
 */
class AdaptivePerformanceController(
    private val activity: Activity,
    private val maxTargetHz: Float = 165f,
    private val idleTimeoutMs: Long = 1_500L
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var metricsThread: HandlerThread? = null
    private var metricsHandler: Handler? = null

    @Volatile
    private var adpfSession: PerformanceHintManager.Session? = null

    @Volatile
    private var isResumed: Boolean = false

    @Volatile
    private var isBoosted: Boolean = false

    private var targetHighHz: Float = 60f
    private var highModeId: Int = 0
    private var isListenerRegistered: Boolean = false

    private val idleReleaseRunnable = Runnable {
        releaseToPowerSaving()
    }

    private val frameMetricsListener = Window.OnFrameMetricsAvailableListener { _, frameMetrics, _ ->
        val session = adpfSession
        if (!isResumed || session == null) return@OnFrameMetricsAvailableListener

        val cpuWorkNanos =
            frameMetrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION).coerceAtLeast(0L) +
                frameMetrics.getMetric(FrameMetrics.ANIMATION_DURATION).coerceAtLeast(0L) +
                frameMetrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION).coerceAtLeast(0L) +
                frameMetrics.getMetric(FrameMetrics.DRAW_DURATION).coerceAtLeast(0L) +
                frameMetrics.getMetric(FrameMetrics.SYNC_DURATION).coerceAtLeast(0L) +
                frameMetrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION).coerceAtLeast(0L)

        val actualDurationNanos = if (cpuWorkNanos > 0L) {
            cpuWorkNanos
        } else {
            frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
        }.coerceAtLeast(100_000L)

        if (!isBoosted && actualDurationNanos <= 2_000_000L) {
            return@OnFrameMetricsAvailableListener
        }

        runCatching {
            session.reportActualWorkDuration(actualDurationNanos)
        }
    }

    fun attachWindow() {
        val window = activity.window ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setFrameRateBoostOnTouchEnabled(true)
        }
        resolveDisplayMode()
    }

    fun onResume() {
        isResumed = true
        resolveDisplayMode()
        startAdpfAndMetrics()
        boostForInteraction()
    }

    fun onUserInteraction() {
        if (!isResumed) return
        boostForInteraction()
    }

    fun onPause() {
        isResumed = false
        mainHandler.removeCallbacks(idleReleaseRunnable)
        releaseToPowerSaving()
        stopAdpfAndMetrics()
    }

    fun onDestroy() {
        onPause()
        metricsThread?.quitSafely()
        metricsThread = null
        metricsHandler = null
    }

    private fun resolveDisplayMode() {
        val display = activity.display ?: run {
            targetHighHz = 60f
            highModeId = 0
            return
        }
        val currentMode = display.mode ?: run {
            targetHighHz = 60f
            highModeId = 0
            return
        }
        val supported = display.supportedModes ?: run {
            targetHighHz = currentMode.refreshRate.coerceIn(60f, maxTargetHz)
            highModeId = currentMode.modeId
            return
        }

        var bestHz = 0f
        var bestModeId = 0
        for (mode in supported) {
            if (mode.physicalWidth == currentMode.physicalWidth &&
                mode.physicalHeight == currentMode.physicalHeight &&
                mode.refreshRate <= maxTargetHz + 0.5f &&
                mode.refreshRate > bestHz
            ) {
                bestHz = mode.refreshRate
                bestModeId = mode.modeId
            }
        }
        if (bestHz <= 0f) {
            bestHz = currentMode.refreshRate
            bestModeId = currentMode.modeId
        }
        targetHighHz = bestHz.coerceIn(60f, maxTargetHz)
        highModeId = bestModeId
    }

    private fun boostForInteraction() {
        mainHandler.removeCallbacks(idleReleaseRunnable)
        mainHandler.postDelayed(idleReleaseRunnable, idleTimeoutMs)

        if (isBoosted) return
        val window = activity.window ?: return
        val lp = window.attributes
        var changed = false
        if (abs(lp.preferredRefreshRate - targetHighHz) > 0.1f) {
            lp.preferredRefreshRate = targetHighHz
            changed = true
        }
        if (highModeId != 0 && lp.preferredDisplayModeId != highModeId) {
            lp.preferredDisplayModeId = highModeId
            changed = true
        }
        if (changed) {
            window.attributes = lp
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setFrameRatePowerSavingsBalanced(false)
            val requested = if (targetHighHz <= 60.5f) {
                View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            } else {
                targetHighHz
            }
            window.decorView.setRequestedFrameRate(requested)
        }
        isBoosted = true
    }

    private fun releaseToPowerSaving() {
        if (!isBoosted) return
        val window = activity.window ?: return
        val lp = window.attributes
        var changed = false
        if (lp.preferredDisplayModeId != 0) {
            lp.preferredDisplayModeId = 0
            changed = true
        }
        if (lp.preferredRefreshRate != 0f) {
            lp.preferredRefreshRate = 0f
            changed = true
        }
        if (changed) {
            window.attributes = lp
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.decorView.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE)
            window.setFrameRatePowerSavingsBalanced(true)
        }
        isBoosted = false
    }

    private fun startAdpfAndMetrics() {
        if (metricsThread == null) {
            val thread = HandlerThread("FrameMetricsAdpf", Process.THREAD_PRIORITY_BACKGROUND)
            thread.start()
            metricsThread = thread
            metricsHandler = Handler(thread.looper)
        }

        val handler = metricsHandler ?: return
        val mainTid = Process.myTid()
        val targetWorkDurationNanos = 1_000_000_000L / targetHighHz.toLong().coerceIn(60L, 165L)

        val currentSession = adpfSession
        if (currentSession != null) {
            runCatching {
                currentSession.updateTargetWorkDuration(targetWorkDurationNanos)
            }
        } else {
            handler.post {
                if (!isResumed || adpfSession != null) return@post
                val renderTid = findRenderThreadTid()
                val tids = if (renderTid != null && renderTid != mainTid) {
                    intArrayOf(mainTid, renderTid)
                } else {
                    intArrayOf(mainTid)
                }
                val session = runCatching {
                    val hintManager = activity.getSystemService(PerformanceHintManager::class.java)
                    hintManager?.createHintSession(tids, targetWorkDurationNanos)
                }.getOrNull()
                if (isResumed) {
                    adpfSession = session
                } else {
                    runCatching { session?.close() }
                }
            }
        }

        val window = activity.window
        if (!isListenerRegistered && window != null) {
            runCatching {
                window.addOnFrameMetricsAvailableListener(frameMetricsListener, handler)
                isListenerRegistered = true
            }
        }
    }

    private fun stopAdpfAndMetrics() {
        if (isListenerRegistered) {
            runCatching {
                activity.window?.removeOnFrameMetricsAvailableListener(frameMetricsListener)
            }
            isListenerRegistered = false
        }
        val session = adpfSession
        adpfSession = null
        runCatching {
            session?.close()
        }
    }

    private fun findRenderThreadTid(): Int? {
        return runCatching {
            val taskDir = File("/proc/self/task")
            val children = taskDir.listFiles() ?: return null
            for (dir in children) {
                val comm = runCatching { File(dir, "comm").readText().trim() }.getOrNull()
                if (comm == "RenderThread") {
                    return dir.name.toIntOrNull()
                }
            }
            null
        }.getOrNull()
    }
}
