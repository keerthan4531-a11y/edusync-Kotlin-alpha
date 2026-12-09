package com.edusync.core.designsystem.UIengine.neumorphism2

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine

/**
 * Pure Kotlin + Canvas **Dark Neumorphism 2.0 Equalizer / Vertical Activity Meter**.
 *
 * Recreates the deeply carved recessed dark well housing vertical sculpted slots filled with
 * glowing Electric Blue -> Violet -> Magenta OR Electric Cyan (`#22D3EE`) rounded capsule bars.
 */
class Neumorph2EqualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val caps get() = AdaptiveUiEngine.capabilities(context)

    private var barFractions: FloatArray = floatArrayOf(0.42f, 0.72f, 0.56f, 0.40f, 0.94f, 0.80f, 0.44f)
    private var revealProgress = 1f
    private var useCyanAccent = false
    private var animator: ValueAnimator? = null

    private val wellDrawable = Neumorph2SurfaceDrawable(
        Neumorph2SurfaceDrawable.Style.RECESSED,
        18f * density,
        density
    )

    private val slotTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neumorph2Tokens.INSET_TRENCH
    }
    private val slotRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.85f * density
        color = Neumorph2Tokens.INSET_LIP
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val barGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neumorph2Tokens.NEON_GLOW
    }
    private val barRect = RectF()
    private val slotRect = RectF()
    private var gradientTop = 0f
    private var gradientBottom = 0f
    private var cachedBlurTier = caps.tier

    init {
        wellDrawable.callback = this
        if (caps.enableLuminousGlowBlur) {
            barGlowPaint.maskFilter = BlurMaskFilter(5f * density, BlurMaskFilter.Blur.NORMAL)
        }
    }

    override fun verifyDrawable(who: android.graphics.drawable.Drawable): Boolean {
        return super.verifyDrawable(who) || who === wellDrawable
    }

    fun setCyanAccent(enabled: Boolean) {
        if (useCyanAccent == enabled) return
        useCyanAccent = enabled
        updateBarShader()
        invalidate()
    }

    fun setBars(values: FloatArray, animate: Boolean = true) {
        if (values.isEmpty()) return
        barFractions = FloatArray(values.size) { values[it].coerceIn(0.16f, 1f) }
        animator?.cancel()
        if (!animate) {
            revealProgress = 1f
            invalidate()
            return
        }
        val durationMs = (500L * caps.animationDurationScale).toLong().coerceAtLeast(160L)
        animator = ValueAnimator.ofFloat(0.18f, 1f).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator(2.0f)
            addUpdateListener {
                revealProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun updateBarShader() {
        if (gradientBottom <= gradientTop) return
        if (useCyanAccent) {
            barPaint.shader = LinearGradient(
                0f, gradientTop, 0f, gradientBottom,
                Neumorph2Tokens.CYAN_GRADIENT_COLORS,
                null,
                Shader.TileMode.CLAMP
            )
            barGlowPaint.color = Neumorph2Tokens.CYAN_GLOW
        } else {
            barPaint.shader = LinearGradient(
                0f, gradientTop, 0f, gradientBottom,
                Neumorph2Tokens.NEON_GRADIENT_COLORS,
                Neumorph2Tokens.NEON_GRADIENT_POSITIONS,
                Shader.TileMode.CLAMP
            )
            barGlowPaint.color = Neumorph2Tokens.NEON_GLOW
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        wellDrawable.setBounds(0, 0, w, h)
        gradientTop = 14f * density
        gradientBottom = (h - 14f * density).coerceAtLeast(gradientTop + 1f)
        updateBarShader()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val liveCaps = com.edusync.core.designsystem.UIengine.AdaptiveUiEngine.capabilities(context)
        if (liveCaps.tier != cachedBlurTier) {
            cachedBlurTier = liveCaps.tier
            barGlowPaint.maskFilter = if (liveCaps.enableLuminousGlowBlur) {
                BlurMaskFilter(5f * density, BlurMaskFilter.Blur.NORMAL)
            } else null
        }
        if (width <= 0 || height <= 0) return

        wellDrawable.draw(canvas)

        val count = barFractions.size
        if (count == 0) return

        val padH = 16f * density
        val padV = 14f * density
        val availW = (width - padH * 2f).coerceAtLeast(1f)
        val availH = (height - padV * 2f).coerceAtLeast(1f)
        val slotW = availW / count
        val barW = (slotW * 0.46f).coerceIn(6f * density, 10.5f * density)
        val radius = barW / 2f
        val bottomY = height - padV
        val drawGlow = caps.enableLuminousGlowBlur

        for (i in 0 until count) {
            val cx = padH + slotW * i + slotW / 2f
            val left = cx - barW / 2f

            // Carved vertical track groove behind each bar (matches Screenshot #3 sliders)
            slotRect.set(left, padV, left + barW, bottomY)
            canvas.drawRoundRect(slotRect, radius, radius, slotTrackPaint)
            canvas.drawRoundRect(slotRect, radius, radius, slotRimPaint)

            val barH = (availH * barFractions[i] * revealProgress).coerceAtLeast(barW * 1.4f)
            val top = (bottomY - barH).coerceAtLeast(padV)
            barRect.set(left, top, left + barW, bottomY)

            if (drawGlow) {
                barGlowPaint.alpha = 115
                canvas.drawRoundRect(barRect, radius, radius, barGlowPaint)
            }
            canvas.drawRoundRect(barRect, radius, radius, barPaint)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
