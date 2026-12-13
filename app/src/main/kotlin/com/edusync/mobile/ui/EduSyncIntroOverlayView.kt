package com.edusync.mobile.ui

import android.content.Context
import android.os.SystemClock
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import com.edusync.mobile.databinding.ViewEdusyncIntroOverlayBinding

/**
 * Single static cold-start launch screen aligned with [Theme.EduSync.Splash].
 *
 * Shares the exact `#0A0A0C` dark obsidian canvas of the OS splash window (which uses an empty
 * icon) so cold launch presents one seamless page with the large high-resolution EduSync emblem,
 * crisp wordmark, and "Learn  Build  Earn" labels before opening the login screen.
 */
class EduSyncIntroOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    @Suppress("unused")
    private val binding: ViewEdusyncIntroOverlayBinding =
        ViewEdusyncIntroOverlayBinding.inflate(LayoutInflater.from(context), this)

    private var startedAtMs = 0L
    private var isStarted = false
    private var isAppReady = false
    private var onIntroFinished: (() -> Unit)? = null

    private val dismissRunnable = Runnable { dismissOverlay() }

    init {
        setBackgroundColor(LAUNCH_BG_OBSIDIAN)
        isClickable = true
        isFocusable = true
        clipChildren = false
        clipToPadding = false
    }

    fun start(onFinished: () -> Unit) {
        removeCallbacks(dismissRunnable)
        onIntroFinished = onFinished
        startedAtMs = SystemClock.elapsedRealtime()
        isStarted = true
        alpha = 1f
        visibility = View.VISIBLE

        if (isAppReady) {
            scheduleDismissIfReady()
        }
    }

    fun markAppReady() {
        if (isAppReady) return
        isAppReady = true
        if (isStarted) {
            scheduleDismissIfReady()
        }
    }

    fun skipImmediately() {
        removeCallbacks(dismissRunnable)
        isStarted = false
        isAppReady = true
        visibility = View.GONE
        onIntroFinished = null
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(dismissRunnable)
        super.onDetachedFromWindow()
    }

    private fun scheduleDismissIfReady() {
        val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
        val remainingHoldMs = (STATIC_HOLD_MS - elapsedMs).coerceAtLeast(0L)
        removeCallbacks(dismissRunnable)
        if (remainingHoldMs > 0L) {
            postDelayed(dismissRunnable, remainingHoldMs)
        } else {
            dismissOverlay()
        }
    }

    private fun dismissOverlay() {
        removeCallbacks(dismissRunnable)
        isStarted = false
        visibility = View.GONE
        onIntroFinished?.invoke()
        onIntroFinished = null
    }

    companion object {
        private const val LAUNCH_BG_OBSIDIAN = 0xFF0A0A0C.toInt()
        private const val STATIC_HOLD_MS = 1200L
    }
}
