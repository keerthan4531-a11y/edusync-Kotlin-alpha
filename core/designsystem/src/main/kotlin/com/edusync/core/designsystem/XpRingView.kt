package com.edusync.core.designsystem

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat

/**
 * Circular XP progress ring with rounded caps, smooth animated sweep, and theme-aware track/gradient.
 */
class XpRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private var strokeWidthPx = 7.5f * density
    private var progressFraction = 0.65f
    private var animator: ValueAnimator? = null

    private val arcRect = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokeWidthPx
        color = ContextCompat.getColor(context, R.color.mobile_color_track)
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokeWidthPx
        color = ContextCompat.getColor(context, R.color.edusync_accent)
    }

    fun setStrokeWidthDp(dp: Float) {
        strokeWidthPx = dp * density
        trackPaint.strokeWidth = strokeWidthPx
        progressPaint.strokeWidth = strokeWidthPx
        updateBounds(width, height)
        invalidate()
    }

    fun setProgressPercent(percent: Int, animate: Boolean = true) {
        val target = (percent.coerceIn(0, 100)) / 100f
        animator?.cancel()
        if (!animate) {
            progressFraction = target
            invalidate()
            return
        }
        val start = progressFraction
        animator = ValueAnimator.ofFloat(start, target).apply {
            duration = 650L
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener {
                progressFraction = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateBounds(w, h)
    }

    private fun updateBounds(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val inset = strokeWidthPx / 2f + 1.5f * density
        val size = minOf(w, h).toFloat()
        val left = (w - size) / 2f + inset
        val top = (h - size) / 2f + inset
        arcRect.set(left, top, left + size - inset * 2f, top + size - inset * 2f)

        val accent = ContextCompat.getColor(context, R.color.edusync_accent)
        val violet = ContextCompat.getColor(context, R.color.stage_1_color)
        val cyan = ContextCompat.getColor(context, R.color.stage_2_color)
        progressPaint.shader = SweepGradient(
            w / 2f,
            h / 2f,
            intArrayOf(accent, violet, cyan, accent),
            floatArrayOf(0f, 0.45f, 0.8f, 1f)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (arcRect.isEmpty) return

        // Base ring track
        canvas.drawArc(arcRect, 0f, 360f, false, trackPaint)

        // Rotated sweep arc starting at 12 o'clock (-90 deg)
        val sweep = (progressFraction * 360f).coerceAtLeast(if (progressFraction > 0f) 6f else 0f)
        if (sweep > 0f) {
            canvas.save()
            canvas.rotate(-90f, width / 2f, height / 2f)
            canvas.drawArc(arcRect, 0f, sweep, false, progressPaint)
            canvas.restore()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
