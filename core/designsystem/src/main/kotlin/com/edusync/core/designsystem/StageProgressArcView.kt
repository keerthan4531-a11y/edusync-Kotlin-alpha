package com.edusync.core.designsystem

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2Tokens
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Architectural 240° Open Career Mastery Gauge for the Flagship Stages Roadmap Header.
 * Renders a ceramic/obsidian recessed track with a Cobalt -> Sky -> Emerald sweep arc
 * and luminous indicator tip dot.
 */
class StageProgressArcView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val strokePx = 7.5f * density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokePx
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokePx
    }
    private val tipGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tipCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val rect = RectF()

    private var sweepPercent = 0f
    private var animator: ValueAnimator? = null

    fun setProgressPercent(percent: Int, animate: Boolean = true) {
        val target = percent.coerceIn(0, 100).toFloat()
        animator?.cancel()
        if (animate) {
            animator = ValueAnimator.ofFloat(sweepPercent, target).apply {
                duration = 720L
                interpolator = DecelerateInterpolator(2.2f)
                addUpdateListener {
                    sweepPercent = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            sweepPercent = target
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        progressPaint.shader = if (ThemeManager.isNeumorphism2Dark(context)) {
            SweepGradient(
                w / 2f,
                h / 2f,
                Neumorph2Tokens.NEON_GAUGE_SWEEP_COLORS,
                Neumorph2Tokens.NEON_GAUGE_SWEEP_POSITIONS
            )
        } else {
            val c1 = ContextCompat.getColor(context, R.color.edusync_accent)
            val c2 = ContextCompat.getColor(context, R.color.stage_2_color)
            val c3 = ContextCompat.getColor(context, R.color.stage_3_color)
            SweepGradient(
                w / 2f,
                h / 2f,
                intArrayOf(c1, c2, c3, c1),
                floatArrayOf(0f, 0.35f, 0.72f, 1f)
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        val pad = strokePx / 2f + 4f * density
        val left = (width - size) / 2f + pad
        val top = (height - size) / 2f + pad
        rect.set(left, top, left + size - pad * 2f, top + size - pad * 2f)

        val isDark = ThemeManager.isDarkMode(context)
        val isLightNeu = ThemeManager.isLightNeumorphism(context)
        val isNeu2 = ThemeManager.isNeumorphism2Dark(context)
        trackPaint.color = when {
            isNeu2 -> Neumorph2Tokens.INSET_TOP
            isLightNeu -> Color.parseColor("#D5DCE6")
            isDark -> Color.argb(44, 255, 255, 255)
            else -> Color.argb(32, 15, 23, 42)
        }

        val startAngle = 150f
        val maxSweep = 240f
        canvas.drawArc(rect, startAngle, maxSweep, false, trackPaint)

        val currentSweep = (maxSweep * (sweepPercent / 100f)).coerceAtLeast(if (sweepPercent > 0f) 6f else 0f)
        if (currentSweep > 0f) {
            canvas.save()
            canvas.rotate(startAngle, width / 2f, height / 2f)
            canvas.drawArc(rect, 0f, currentSweep, false, progressPaint)
            canvas.restore()

            val endRad = Math.toRadians((startAngle + currentSweep).toDouble())
            val radius = rect.width() / 2f
            val tipX = rect.centerX() + (radius * cos(endRad)).toFloat()
            val tipY = rect.centerY() + (radius * sin(endRad)).toFloat()

            val accent = if (isNeu2) Neumorph2Tokens.NEON_MAGENTA else ContextCompat.getColor(context, R.color.edusync_accent)
            tipGlowPaint.color = Color.argb(if (isNeu2) 110 else 72, Color.red(accent), Color.green(accent), Color.blue(accent))
            canvas.drawCircle(tipX, tipY, strokePx * 0.85f, tipGlowPaint)
            canvas.drawCircle(tipX, tipY, strokePx * 0.38f, tipCorePaint)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
