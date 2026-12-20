package com.edusync.mobile.ui

import android.content.Context
import android.os.SystemClock
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.PerformanceTier
import com.edusync.core.designsystem.glass.Motion
import com.edusync.mobile.databinding.ViewEdusyncIntroOverlayBinding

/**
 * Single static cold-start launch screen aligned with [Theme.EduSync.Splash].
 *
 * Shares the exact `#0A0A0C` dark obsidian canvas and pre-rendered lockup geometry of the OS
 * starting window (`bg_splash_starting_window`) so cold launch presents one seamless page with
 * the large high-resolution EduSync emblem, crisp wordmark, and "Learn  Build  Earn" labels.
 *
 * Layout mirrors a clean WhatsApp-style splash:
 *  - Subtle edge-to-edge canvas, no borders or shadows
 *  - Hero block optically centered (~20dp above geometric center)
 *  - Logo sized ~21% of screen width (clamped to 76dp–84dp)
 *  - "from [emblem] INIXA" footer anchored at bottom with `28dp + system bottom inset`
 *
 * On exit the entire overlay cross-fades out over the already-drawn destination page while the
 * hero gently lifts/scales and the footer settles, using only GPU-composited view properties.
 */
class EduSyncIntroOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    @Suppress("unused")
    private val binding: ViewEdusyncIntroOverlayBinding =
        ViewEdusyncIntroOverlayBinding.inflate(LayoutInflater.from(context), this)

    private val density: Float = resources.displayMetrics.density
    private var stageRestTranslationY: Float = 0f

    private var startedAtMs = 0L
    private var isStarted = false
    private var isAppReady = false
    private var isDismissing = false
    private var onIntroExitStart: (() -> Unit)? = null
    private var onIntroFinished: (() -> Unit)? = null

    private val dismissRunnable = Runnable { dismissOverlay() }

    init {
        setBackgroundColor(LAUNCH_BG_OBSIDIAN)
        isClickable = true
        isFocusable = true
        clipChildren = false
        clipToPadding = false

        stageRestTranslationY = binding.introStage.translationY
        configureLogoSize()
        // The launch canvas is always the dark obsidian brand surface.
        binding.introBrandFooter.setDarkMode(true)

        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout()
            )
            binding.introBrandFooter.applySafeBottomInset(bars.bottom)
            insets
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ViewCompat.requestApplyInsets(this)
    }

    /**
     * Sizes the hero emblem to ~21% of screen width on phones, clamped to the
     * 76dp–84dp optical range so 320dp small screens and tablets both stay balanced.
     */
    private fun configureLogoSize() {
        val dm = resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val logoTargetDp = (widthDp * LOGO_WIDTH_FRACTION).coerceIn(LOGO_MIN_DP, LOGO_MAX_DP)
        val logoPx = (logoTargetDp * dm.density + 0.5f).toInt()
        val lp = binding.introLogoImage.layoutParams
        lp.width = logoPx
        lp.height = logoPx
        binding.introLogoImage.layoutParams = lp
    }

    fun start(onFinished: () -> Unit, onExitStart: (() -> Unit)? = null) {
        onIntroFinished = null
        onIntroExitStart = null
        cancelActiveAnimations()
        removeCallbacks(dismissRunnable)
        resetVisualState()
        onIntroExitStart = onExitStart
        onIntroFinished = onFinished
        startedAtMs = SystemClock.elapsedRealtime()
        isStarted = true
        isDismissing = false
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
        onIntroFinished = null
        onIntroExitStart = null
        cancelActiveAnimations()
        completeDismiss(notify = false)
        isAppReady = true
        visibility = View.GONE
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(dismissRunnable)
        onIntroFinished = null
        onIntroExitStart = null
        cancelActiveAnimations()
        completeDismiss(notify = false)
        super.onDetachedFromWindow()
    }

    private fun scheduleDismissIfReady() {
        if (isDismissing) return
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
        if (isDismissing) return
        removeCallbacks(dismissRunnable)
        isStarted = false
        if (!isAttachedToWindow) {
            completeDismiss(notify = false)
            return
        }
        isDismissing = true

        val caps = AdaptiveUiEngine.capabilities(context)
        val baseDuration = when (caps.tier) {
            PerformanceTier.ULTRA, PerformanceTier.BALANCED -> 320L
            PerformanceTier.LITE -> 260L
            PerformanceTier.ULTRA_LITE -> 210L
        }
        val duration = (baseDuration * caps.animationDurationScale)
            .toLong()
            .coerceIn(150L, 350L)
        val heroLiftPx = 9f * density
        val footerDropPx = 10f * density

        cancelActiveAnimations()
        val exitStart = onIntroExitStart
        onIntroExitStart = null
        exitStart?.invoke()
        animate()
            .alpha(0f)
            .setDuration(duration)
            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
            .withEndAction { completeDismiss(notify = true) }
            .start()

        binding.introStage.animate()
            .scaleX(1.035f)
            .scaleY(1.035f)
            .translationY(stageRestTranslationY - heroLiftPx)
            .setDuration(duration)
            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
            .start()

        binding.introBrandFooter.animate()
            .translationY(footerDropPx)
            .setDuration(duration)
            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
            .start()
    }

    private fun cancelActiveAnimations() {
        animate().cancel()
        binding.introStage.animate().cancel()
        binding.introBrandFooter.animate().cancel()
    }

    private fun resetVisualState() {
        alpha = 1f
        binding.introStage.alpha = 1f
        binding.introStage.scaleX = 1f
        binding.introStage.scaleY = 1f
        binding.introStage.translationY = stageRestTranslationY
        binding.introBrandFooter.alpha = 1f
        binding.introBrandFooter.translationY = 0f
    }

    private fun completeDismiss(notify: Boolean) {
        val callback = if (notify) onIntroFinished else null
        onIntroFinished = null
        onIntroExitStart = null
        removeCallbacks(dismissRunnable)
        isStarted = false
        isDismissing = false
        visibility = View.GONE
        binding.introStage.animate().cancel()
        binding.introBrandFooter.animate().cancel()
        resetVisualState()
        callback?.invoke()
    }

    companion object {
        private const val LAUNCH_BG_OBSIDIAN = 0xFF0A0A0C.toInt()
        private const val STATIC_HOLD_MS = 1200L
        private const val LOGO_WIDTH_FRACTION = 0.21f
        private const val LOGO_MIN_DP = 76f
        private const val LOGO_MAX_DP = 84f
    }
}
