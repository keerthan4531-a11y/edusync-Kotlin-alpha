package com.edusync.core.designsystem.glass

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import com.edusync.core.designsystem.UIengine.AdaptiveShadowPainter
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import kotlin.math.min

/**
 * Zero-allocation Bang & Olufsen Matte-Titanium Luminous Micro-Glow Drawable
 * for Obsidian Dark Neumorphism 2.0 active controls:
 * - [Style.PRIMARY_CTA]: High-contrast porcelain-cobalt pill with ambient cobalt LED underglow.
 * - [Style.STREAK_DOT]: Warm flame/amber LED orb with soft radial micro-glow.
 * - [Style.LIVE_DOT]: Precision emerald live indicator with subtle emerald halo.
 */
class LuminousGlowDrawable(
    private val style: Style,
    private val density: Float
) : Drawable() {

    enum class Style { PRIMARY_CTA, LIGHT_OBSIDIAN_CTA, STREAK_DOT, LIVE_DOT }

    private var pressedState = false

    private val glowBlurPx: Float = when (style) {
        Style.PRIMARY_CTA -> 9.5f * density
        Style.LIGHT_OBSIDIAN_CTA -> 8.0f * density
        Style.STREAK_DOT -> 6.5f * density
        Style.LIVE_DOT -> 4.5f * density
    }

    private val initialCaps = AdaptiveUiEngine.capabilities()
    private var cachedTier = initialCaps.tier

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
        color = when (this@LuminousGlowDrawable.style) {
            Style.PRIMARY_CTA -> 0x7A3B82F6
            Style.LIGHT_OBSIDIAN_CTA -> 0x580F172A
            Style.STREAK_DOT -> 0x88FB7185.toInt()
            Style.LIVE_DOT -> 0x8C34D399.toInt()
        }
        AdaptiveShadowPainter.configureGlowPaint(this, glowBlurPx, initialCaps)
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }

    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }

    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = 0.85f * density
        color = when (this@LuminousGlowDrawable.style) {
            Style.PRIMARY_CTA -> 0xA693C5FD.toInt()
            Style.LIGHT_OBSIDIAN_CTA -> 0x48FFFFFF
            Style.STREAK_DOT -> 0x66FDE68A
            Style.LIVE_DOT -> 0x77A7F3D0
        }
    }

    private val rectF = RectF()
    private val glowRect = RectF()
    private val rimRect = RectF()
    private var radius = 0f

    override fun isStateful(): Boolean =
        style == Style.PRIMARY_CTA || style == Style.LIGHT_OBSIDIAN_CTA

    override fun onStateChange(state: IntArray): Boolean {
        if (!isStateful) return false
        val pressed = state.contains(android.R.attr.state_pressed)
        if (pressed != pressedState) {
            pressedState = pressed
            invalidateSelf()
            return true
        }
        return false
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rectF.set(bounds)
        if (bounds.isEmpty) return

        radius = min(rectF.width(), rectF.height()) / 2f
        val half = rimPaint.strokeWidth * 0.5f
        rimRect.set(rectF.left + half, rectF.top + half, rectF.right - half, rectF.bottom - half)

        fillPaint.shader = when (style) {
            Style.PRIMARY_CTA -> LinearGradient(
                rectF.left, rectF.top, rectF.right, rectF.bottom,
                0xFFF8FBFF.toInt(), 0xFFDCEBFF.toInt(),
                Shader.TileMode.CLAMP
            )
            Style.LIGHT_OBSIDIAN_CTA -> LinearGradient(
                rectF.left, rectF.top, rectF.left, rectF.bottom,
                intArrayOf(0xFF283652.toInt(), 0xFF111A2E.toInt(), 0xFF070C17.toInt()),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            Style.STREAK_DOT -> LinearGradient(
                rectF.left, rectF.top, rectF.right, rectF.bottom,
                0xFFFB7185.toInt(), 0xFFF59E0B.toInt(),
                Shader.TileMode.CLAMP
            )
            Style.LIVE_DOT -> LinearGradient(
                rectF.left, rectF.top, rectF.right, rectF.bottom,
                0xFF6EE7B7.toInt(), 0xFF10B981.toInt(),
                Shader.TileMode.CLAMP
            )
        }

        if (style == Style.LIGHT_OBSIDIAN_CTA) {
            glossPaint.shader = LinearGradient(
                rectF.left, rectF.top, rectF.left, rectF.centerY() + rectF.height() * 0.1f,
                intArrayOf(0x36FFFFFF, 0x0AFFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return

        val liveCaps = AdaptiveUiEngine.capabilities()
        if (liveCaps.tier != cachedTier) {
            cachedTier = liveCaps.tier
            AdaptiveShadowPainter.configureGlowPaint(glowPaint, glowBlurPx, liveCaps)
        }

        val glowAlpha = if (pressedState) 145 else 255
        glowRect.set(rectF)
        when (style) {
            Style.PRIMARY_CTA -> glowRect.offset(0f, 1.8f * density)
            Style.LIGHT_OBSIDIAN_CTA -> {
                val dy = if (pressedState) 1.5f * density else 3.5f * density
                glowRect.offset(0f, dy)
            }
            else -> Unit
        }
        AdaptiveShadowPainter.drawSoftGlow(canvas, glowRect, radius, glowPaint, glowAlpha, density, liveCaps)
        canvas.drawRoundRect(rectF, radius, radius, fillPaint)
        if (style == Style.LIGHT_OBSIDIAN_CTA && glossPaint.shader != null) {
            canvas.drawRoundRect(rectF, radius, radius, glossPaint)
        }
        canvas.drawRoundRect(rimRect, radius, radius, rimPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        glowPaint.alpha = alpha
        rimPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
