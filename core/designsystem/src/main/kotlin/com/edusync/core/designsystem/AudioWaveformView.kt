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

    private val density = resources.displayMetrics.density
    private val barCount get() = AdaptiveUiEngine.capabilities(context).waveformBarCount
    private var phase = 0f
    private var active = false
    private var lastFrameUptimeMs = 0L
    private var animator: ValueAnimator? = null

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val barRect = RectF()

    fun setActive(isActive: Boolean) {
        if (active == isActive) return
        active = isActive
        if (isActive && isAttachedToWindow && windowVisibility == VISIBLE) {
            startAnimation()
        } else {
            stopAnimation()
            invalidate()
        }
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
        val speedMul = if (active) 2.0f else 1.0f
        val ampScale = if (active) 0.96f else 0.34f

        barPaint.alpha = if (active) 245 else 150
        for (i in 0 until count) {
            val norm = i.toFloat() / (count - 1)
            val envelope = sin(norm * PI).toFloat()
            val wave1 = sin(phase * speedMul + i * 0.55f).toFloat()
            val wave2 = sin(phase * speedMul * 1.6f - i * 0.38f).toFloat()
            val energy = abs(wave1 * 0.62f + wave2 * 0.38f)
            val halfH = (minHalfH + (maxHalfH - minHalfH) * envelope * (0.28f + 0.72f * energy) * ampScale)
                .coerceAtLeast(minHalfH)

            val cx = slotW * i + slotW * 0.5f
            barRect.set(cx - barW / 2f, midY - halfH, cx + barW / 2f, midY + halfH)
            canvas.drawRoundRect(barRect, radius, radius, barPaint)
        }
    }
}
