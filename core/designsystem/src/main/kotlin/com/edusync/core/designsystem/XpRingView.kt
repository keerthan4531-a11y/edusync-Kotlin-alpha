package com.edusync.core.designsystem

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2Tokens
import kotlin.math.cos
import kotlin.math.sin

/**
 * Flagship Circular XP Progress Ring (2026 Edition):
 * - Ceramic recessed grooved track in Light Neumorphism 2.0 (dual inner highlight + shadow).
 * - Sculpted obsidian groove in Dark Neumorphism 2.0.
 * - Curated Cobalt -> Cyan -> Emerald luminous sweep with specular tip halo in Liquid Glass.
 */
class XpRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private var strokeWidthPx = 8f * density
    private var progressFraction = 0.65f
    private var showTipDot = true
    private var accentColorOverride: Int? = null
    private var animator: ValueAnimator? = null

    private val arcRect = RectF()
    private val grooveShadowRect = RectF()
    private val grooveLightRect = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokeWidthPx
        color = ContextCompat.getColor(context, R.color.mobile_color_track)
    }

    private val caps get() = AdaptiveUiEngine.capabilities(context)

    private val grooveDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx * 0.92f
        if (caps.enableXpRingGrooveBlur) {
            maskFilter = BlurMaskFilter(2.5f * density, BlurMaskFilter.Blur.NORMAL)
        }
    }

    private val grooveLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx * 0.92f
        if (caps.enableXpRingGrooveBlur) {
            maskFilter = BlurMaskFilter(2.5f * density, BlurMaskFilter.Blur.NORMAL)
        }
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokeWidthPx
        color = ContextCompat.getColor(context, R.color.edusync_accent)
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokeWidthPx * 1.45f
        if (caps.enableXpRingGlow) {
            maskFilter = BlurMaskFilter(6f * density, BlurMaskFilter.Blur.NORMAL)
        }
    }

    private val tipDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private val innerDialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val innerDialShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neumorph2Tokens.SHADOW_DARK
    }
    private val innerDialRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.0f * density
        color = Neumorph2Tokens.STROKE_BASE
    }

    fun setStrokeWidthDp(dp: Float) {
        strokeWidthPx = dp * density
        trackPaint.strokeWidth = strokeWidthPx
        progressPaint.strokeWidth = strokeWidthPx
        glowPaint.strokeWidth = strokeWidthPx * 1.45f
        grooveDarkPaint.strokeWidth = strokeWidthPx * 0.92f
        grooveLightPaint.strokeWidth = strokeWidthPx * 0.92f
        updateBounds(width, height)
        invalidate()
    }

    fun setShowTipDot(show: Boolean) {
        if (showTipDot == show) return
        showTipDot = show
        invalidate()
    }

    fun setAccentColorOverride(color: Int?) {
        if (accentColorOverride == color) return
        accentColorOverride = color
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
        val durationMs = (720L * caps.animationDurationScale).toLong().coerceAtLeast(180L)
        animator = ValueAnimator.ofFloat(start, target).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator(2.0f)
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
        val inset = strokeWidthPx / 2f + 4f * density
        val size = minOf(w, h).toFloat()
        val left = (w - size) / 2f + inset
        val top = (h - size) / 2f + inset
        arcRect.set(left, top, left + size - inset * 2f, top + size - inset * 2f)

        val grooveOff = 1.25f * density
        grooveShadowRect.set(arcRect)
        grooveShadowRect.offset(-grooveOff, -grooveOff)
        grooveLightRect.set(arcRect)
        grooveLightRect.offset(grooveOff, grooveOff)

        val override = accentColorOverride
        val isNeu2 = ThemeManager.isNeumorphism2Dark(context)
        if (override != null) {
            progressPaint.shader = null
            progressPaint.color = override
            glowPaint.shader = null
            glowPaint.color = override
        } else {
            val sweepGradient = if (isNeu2) {
                SweepGradient(
                    w / 2f,
                    h / 2f,
                    Neumorph2Tokens.NEON_GAUGE_SWEEP_COLORS,
                    Neumorph2Tokens.NEON_GAUGE_SWEEP_POSITIONS
                )
            } else {
                val cobalt = ContextCompat.getColor(context, R.color.edusync_accent)
                val sky = ContextCompat.getColor(context, R.color.stage_2_color)
                val teal = ContextCompat.getColor(context, R.color.stage_3_color)
                SweepGradient(
                    w / 2f,
                    h / 2f,
                    intArrayOf(cobalt, sky, teal, cobalt),
                    floatArrayOf(0f, 0.45f, 0.82f, 1f)
                )
            }
            progressPaint.shader = sweepGradient
            glowPaint.shader = sweepGradient
        }
        glowPaint.alpha = when {
            isNeu2 -> 165
            ThemeManager.isDarkNeumorphism(context) -> 135
            else -> 92
        }

        if (isNeu2) {
            trackPaint.color = Neumorph2Tokens.INSET_TRENCH
            grooveDarkPaint.color = Neumorph2Tokens.SHADOW_DARK
            grooveLightPaint.color = Neumorph2Tokens.INSET_LIP
            innerDialPaint.shader = android.graphics.LinearGradient(
                arcRect.left, arcRect.top, arcRect.right, arcRect.bottom,
                Neumorph2Tokens.DIAL_CENTER_TOP, Neumorph2Tokens.DIAL_CENTER_BOTTOM,
                android.graphics.Shader.TileMode.CLAMP
            )
        } else if (ThemeManager.isLightNeumorphism(context)) {
            trackPaint.color = DesignTokens.CeramicLight.INSET_TOP
            grooveDarkPaint.color = 0xB89BA9BF.toInt()
            grooveLightPaint.color = 0xFAFFFFFF.toInt()
        } else if (ThemeManager.isDarkNeumorphism(context)) {
            trackPaint.color = DesignTokens.ObsidianDark.INSET_TOP
            grooveDarkPaint.color = 0xD907090D.toInt()
            grooveLightPaint.color = 0x7A323A4D.toInt()
        } else {
            trackPaint.color = ContextCompat.getColor(context, R.color.mobile_color_track)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (arcRect.isEmpty) return

        val currentCaps = caps
        val isNeu2 = ThemeManager.isNeumorphism2Dark(context)
        val isNeu = ThemeManager.isAnyNeumorphism(context)
        if (isNeu && currentCaps.enableXpRingGrooveBlur) {
            // Sculpted recessed track groove
            canvas.drawArc(grooveShadowRect, 0f, 360f, false, grooveDarkPaint)
            canvas.drawArc(grooveLightRect, 0f, 360f, false, grooveLightPaint)
        }
        canvas.drawArc(arcRect, 0f, 360f, false, trackPaint)

        if (isNeu2) {
            val dialR = (arcRect.width() / 2f - strokeWidthPx * 0.62f).coerceAtLeast(0f)
            if (dialR > 0f) {
                val cx = arcRect.centerX()
                val cy = arcRect.centerY()
                canvas.drawCircle(cx + 2.2f * density, cy + 2.2f * density, dialR, innerDialShadowPaint)
                canvas.drawCircle(cx, cy, dialR, innerDialPaint)
                canvas.drawCircle(cx, cy, dialR - 0.5f * density, innerDialRimPaint)
            }
        }

        val sweep = (progressFraction * 360f).coerceAtLeast(if (progressFraction > 0f) 6f else 0f)
        if (sweep > 0f) {
            canvas.save()
            canvas.rotate(-90f, width / 2f, height / 2f)
            if (currentCaps.enableXpRingGlow &&
                (ThemeManager.isLiquidGlass(context) || ThemeManager.isDarkNeumorphism(context) || isNeu2)
            ) {
                canvas.drawArc(arcRect, 0f, sweep, false, glowPaint)
            }
            canvas.drawArc(arcRect, 0f, sweep, false, progressPaint)
            canvas.restore()

            if (showTipDot) {
                // Subtle specular pinpoint highlight on active arc cap
                val rad = Math.toRadians((sweep - 90f).toDouble())
                val rx = arcRect.width() / 2f
                val ry = arcRect.height() / 2f
                val tipX = arcRect.centerX() + (rx * cos(rad)).toFloat()
                val tipY = arcRect.centerY() + (ry * sin(rad)).toFloat()
                tipDotPaint.alpha = 230
                canvas.drawCircle(tipX, tipY, strokeWidthPx * 0.24f, tipDotPaint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
