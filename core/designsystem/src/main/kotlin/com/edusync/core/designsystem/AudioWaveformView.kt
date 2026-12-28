package com.edusync.core.designsystem

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.os.SystemClock
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Studio-grade animated Audio Waveform Visualizer for Speaking Studio, Listening Lab,
 * and AI Mock Interview screens. Automatically adapts palette across Liquid Glass,
 * Obsidian Dark Neumorphism, and Ceramic Light Neumorphism.
 */
class AudioWaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class WaveMode { IDLE, LOADING, READY, PLAYING, PAUSED }

    private val density = resources.displayMetrics.density
    private val barCount get() = AdaptiveUiEngine.capabilities(context).waveformBarCount
    private var phase = 0f
    private var active = false
    private var mode: WaveMode = WaveMode.IDLE
    private var liveAmplitude = 0f
    private var hasLiveAmplitude = false
    private var lastFrameUptimeMs = 0L
    private var animator: ValueAnimator? = null

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val barRect = RectF()

    fun setWaveMode(newMode: WaveMode) {
        if (mode == newMode) return
        mode = newMode
        if (newMode != WaveMode.PLAYING) {
            hasLiveAmplitude = false
            liveAmplitude = 0f
        }
        val shouldAnimate = newMode == WaveMode.LOADING || newMode == WaveMode.PLAYING
        active = shouldAnimate
        if (shouldAnimate && isAttachedToWindow && windowVisibility == VISIBLE) {
            startAnimation()
        } else {
            stopAnimation()
        }
        invalidate()
    }

    /**
     * Feeds normalized live microphone level (rmsDb usually -2..10f) for real-time bar height.
     */
    fun setLiveAmplitude(rmsDb: Float) {
        val norm = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)
        liveAmplitude = liveAmplitude * 0.45f + norm * 0.55f
        hasLiveAmplitude = true
        if (mode == WaveMode.PLAYING) {
            invalidate()
        }
    }

    fun setActive(isActive: Boolean) {
        setWaveMode(if (isActive) WaveMode.PLAYING else WaveMode.IDLE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (active && windowVisibility == VISIBLE) {
            startAnimation()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE && active && isAttachedToWindow) {
            startAnimation()
        } else {
            stopAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    private fun stopAnimation() {
        animator?.cancel()
        animator = null
    }

    private fun startAnimation() {
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
            duration = 2200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                if (visibility != VISIBLE) return@addUpdateListener
                val now = SystemClock.uptimeMillis()
                val minInterval = AdaptiveUiEngine.capabilities(context).waveformFrameIntervalMs
                if (now - lastFrameUptimeMs < minInterval) return@addUpdateListener
                lastFrameUptimeMs = now
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val teal = ContextCompat.getColor(context, R.color.stage_1_color)
        val cobalt = ContextCompat.getColor(context, R.color.edusync_accent)
        val emerald = ContextCompat.getColor(context, R.color.stage_3_color)
        barPaint.shader = LinearGradient(
            0f, 0f, w.toFloat(), 0f,
            intArrayOf(teal, cobalt, emerald),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val count = barCount.coerceAtLeast(8)
        val slotW = w / count
        val barW = (slotW * 0.46f).coerceIn(2.2f * density, 4.5f * density)
        val radius = barW / 2f
        val midY = h / 2f
        val maxHalfH = (h * 0.44f).coerceAtLeast(4f * density)
        val minHalfH = 2.6f * density
        val speedMul = when (mode) {
            WaveMode.PLAYING -> 2.1f
            WaveMode.LOADING -> 1.45f
            WaveMode.PAUSED -> 1.0f
            WaveMode.READY -> 1.0f
            WaveMode.IDLE -> 1.0f
        }
        val ampScale = when (mode) {
            WaveMode.PLAYING -> 0.96f
            WaveMode.LOADING -> 0.72f
            WaveMode.PAUSED -> 0.56f
            WaveMode.READY -> 0.44f
            WaveMode.IDLE -> 0.34f
        }

        barPaint.alpha = when (mode) {
            WaveMode.PLAYING -> 245
            WaveMode.LOADING -> 225
            WaveMode.PAUSED -> 195
            WaveMode.READY -> 185
            WaveMode.IDLE -> 150
        }
        for (i in 0 until count) {
            val norm = i.toFloat() / (count - 1)
            val envelope = sin(norm * PI).toFloat()
            val wave1 = sin(phase * speedMul + i * 0.55f).toFloat()
            val wave2 = sin(phase * speedMul * 1.6f - i * 0.38f).toFloat()
            val energy = when {
                mode == WaveMode.READY -> 0.45f + 0.35f * abs(sin(i * 0.65f).toFloat())
                mode == WaveMode.PLAYING && hasLiveAmplitude -> {
                    val base = abs(wave1 * 0.62f + wave2 * 0.38f)
                    (0.20f + 0.80f * liveAmplitude) * (0.45f + 0.55f * base)
                }
                else -> abs(wave1 * 0.62f + wave2 * 0.38f)
            }
            val halfH = (minHalfH + (maxHalfH - minHalfH) * envelope * (0.28f + 0.72f * energy) * ampScale)
                .coerceAtLeast(minHalfH)

            val cx = slotW * i + slotW * 0.5f
            barRect.set(cx - barW / 2f, midY - halfH, cx + barW / 2f, midY + halfH)
            canvas.drawRoundRect(barRect, radius, radius, barPaint)
        }
    }
}
