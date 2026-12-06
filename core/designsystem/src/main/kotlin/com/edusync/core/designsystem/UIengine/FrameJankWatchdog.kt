package com.edusync.core.designsystem.UIengine

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import java.lang.ref.WeakReference

/**
 * Zero-dependency runtime jank watchdog backed by Android's native [Window.OnFrameMetricsAvailableListener]
 * (available since API 24). Runs off the UI thread on a single background [HandlerThread] and
 * automatically signals [AdaptiveUiEngine] to step down one tier if sustained scroll/render
 * jank occurs (e.g. thermal throttling or heavy background load).
 */
internal class FrameJankWatchdog(
    private val onSustainedJank: () -> Unit
) {
    private var handlerThread: HandlerThread? = null
    private var bgHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var attachedWindowRef: WeakReference<Window>? = null
    private var activeListener: Window.OnFrameMetricsAvailableListener? = null

    private var windowSampleCount = 0
    private var jankySampleCount = 0
    private var lastDowngradeTimeMs = 0L

    fun attach(window: Window, refreshRateHz: Float) {
        if (attachedWindowRef?.get() === window && activeListener != null) return
        detach()

        val budgetNs = ((1_000_000_000.0 / refreshRateHz.coerceIn(60f, 120f)) * JANK_MULTIPLIER).toLong()
            .coerceAtLeast(MIN_JANK_THRESHOLD_NS)

        val thread = HandlerThread("EduSync-FrameWatchdog").apply { start() }
        val handler = Handler(thread.looper)
        handlerThread = thread
        bgHandler = handler

        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, dropCountSinceLast ->
            if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            val totalNs = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            // Ignore idle pauses or extreme background resume spikes (>250ms)
            if (totalNs <= 0L || totalNs > MAX_VALID_FRAME_NS) return@OnFrameMetricsAvailableListener

            windowSampleCount++
            if (totalNs > budgetNs || dropCountSinceLast >= 2) {
                jankySampleCount++
            }

            if (windowSampleCount >= SAMPLE_WINDOW_SIZE) {
                val ratio = jankySampleCount.toFloat() / windowSampleCount.toFloat()
                windowSampleCount = 0
                jankySampleCount = 0

                val now = System.currentTimeMillis()
                if (ratio >= JANK_RATIO_TRIGGER && now - lastDowngradeTimeMs >= DOWNGRADE_COOLDOWN_MS) {
                    lastDowngradeTimeMs = now
                    mainHandler.post { onSustainedJank() }
                }
            }
        }

        attachedWindowRef = WeakReference(window)
        activeListener = listener
        runCatching { window.addOnFrameMetricsAvailableListener(listener, handler) }
    }

    fun detach() {
        val w = attachedWindowRef?.get()
        val l = activeListener
        if (w != null && l != null) {
            runCatching { w.removeOnFrameMetricsAvailableListener(l) }
        }
        attachedWindowRef = null
        activeListener = null
        windowSampleCount = 0
        jankySampleCount = 0
        handlerThread?.quitSafely()
        handlerThread = null
        bgHandler = null
    }

    companion object {
        private const val JANK_MULTIPLIER = 1.55
        private const val MIN_JANK_THRESHOLD_NS = 22_000_000L // 22ms
        private const val MAX_VALID_FRAME_NS = 250_000_000L   // 250ms
        private const val SAMPLE_WINDOW_SIZE = 32
        private const val JANK_RATIO_TRIGGER = 0.42f        // >= 42% slow frames in a window
        private const val DOWNGRADE_COOLDOWN_MS = 12_000L
    }
}
