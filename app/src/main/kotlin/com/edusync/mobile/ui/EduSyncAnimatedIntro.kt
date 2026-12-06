package com.edusync.mobile.ui

import android.content.Context
import android.graphics.Color
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.edusync.mobile.R
import com.google.android.material.progressindicator.CircularProgressIndicator
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin + Android View cold-start intro overlay matching the exact visual choreography,
 * 288dp splash-icon continuity, 2.5dp white Material progress spinner, 1400ms minimum hold,
 * and 300ms FastOutSlowIn fade-out with zero Compose runtime overhead.
 */
class EduSyncIntroOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val logoView: ImageView
    private val spinnerView: CircularProgressIndicator

    private var navBottomInsetPx = 0
    private var startedAtMs = 0L
    private var isStarted = false
    private var isAppReady = false
    private var isFadingOut = false
    private var onIntroFinished: (() -> Unit)? = null

    private val fadeOutRunnable = Runnable { performFadeOut() }

    init {
        setBackgroundColor(INTRO_BG_COLOR)
        isClickable = true
        isFocusable = true

        val logoSizePx = (288f * density).roundToInt()
        logoView = ImageView(context).apply {
            setImageResource(R.drawable.ic_splash_logo)
            contentDescription = "EduSync"
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LayoutParams(logoSizePx, logoSizePx, Gravity.CENTER)
        }
        addView(logoView)

        val defaultSpinnerPx = (28f * density).roundToInt()
        spinnerView = CircularProgressIndicator(context).apply {
            isIndeterminate = true
            setIndicatorColor(Color.WHITE)
            trackColor = TRACK_COLOR_WHITE_22
            trackThickness = (2.5f * density).roundToInt().coerceAtLeast(2)
            indicatorSize = defaultSpinnerPx
            layoutParams = LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = (64f * density).roundToInt()
            }
        }
        addView(spinnerView)

        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            navBottomInsetPx = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            updateResponsiveSpinnerMetrics(width, height)
            insets
        }
    }

    fun start(onFinished: () -> Unit) {
        removeCallbacks(fadeOutRunnable)
        animate().cancel()
        onIntroFinished = onFinished
        startedAtMs = SystemClock.elapsedRealtime()
        isStarted = true
        isFadingOut = false
        alpha = 1f
        visibility = View.VISIBLE
        if (isAppReady) {
            scheduleFadeOutIfReady()
        }
    }

    fun markAppReady() {
        if (isAppReady) return
        isAppReady = true
        if (isStarted && !isFadingOut) {
            scheduleFadeOutIfReady()
        }
    }

    fun skipImmediately() {
        removeCallbacks(fadeOutRunnable)
        animate().cancel()
        isStarted = false
        isAppReady = true
        isFadingOut = false
        visibility = View.GONE
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateResponsiveSpinnerMetrics(w, h)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(fadeOutRunnable)
        animate().cancel()
        super.onDetachedFromWindow()
    }

    private fun updateResponsiveSpinnerMetrics(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val minDimPx = min(w, h).toFloat()
        val spinnerPx = (minDimPx * 0.072f)
            .coerceIn(24f * density, 32f * density)
            .roundToInt()
        val bottomPadPx = (h * 0.085f)
            .coerceIn(48f * density, 88f * density)
            .roundToInt()

        if (spinnerView.indicatorSize != spinnerPx) {
            spinnerView.indicatorSize = spinnerPx
        }
        val lp = spinnerView.layoutParams as? LayoutParams ?: return
        val targetBottom = navBottomInsetPx + bottomPadPx
        if (lp.bottomMargin != targetBottom) {
            lp.bottomMargin = targetBottom
            spinnerView.layoutParams = lp
        }
    }

    private fun scheduleFadeOutIfReady() {
        if (isFadingOut) return
        val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
        val remainingHoldMs = (MIN_INTRO_DISPLAY_MS - elapsedMs).coerceAtLeast(0L)
        removeCallbacks(fadeOutRunnable)
        if (remainingHoldMs > 0L) {
            postDelayed(fadeOutRunnable, remainingHoldMs)
        } else {
            performFadeOut()
        }
    }

    private fun performFadeOut() {
        if (isFadingOut) return
        isFadingOut = true
        animate()
            .alpha(0f)
            .setDuration(FADE_OUT_MS)
            .setInterpolator(FastOutSlowInInterpolator())
            .withLayer()
            .withEndAction {
                visibility = View.GONE
                onIntroFinished?.invoke()
                onIntroFinished = null
            }
            .start()
    }

    companion object {
        private const val INTRO_BG_COLOR = 0xFF0A0A0C.toInt()
        private const val TRACK_COLOR_WHITE_22 = 0x38FFFFFF
        private const val MIN_INTRO_DISPLAY_MS = 1400L
        private const val FADE_OUT_MS = 300L
    }
}
