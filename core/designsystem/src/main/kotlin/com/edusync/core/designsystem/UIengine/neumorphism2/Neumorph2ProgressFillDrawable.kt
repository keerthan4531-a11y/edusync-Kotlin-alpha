package com.edusync.core.designsystem.UIengine.neumorphism2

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

/**
 * Pure Kotlin horizontal capsule progress fill drawable for **Dark Neumorphism 2.0**.
 * Renders the signature Neon Azure -> Electric Violet -> Orchid Magenta gradient fill
 * inside a recessed dark groove with zero per-frame allocations.
 */
class Neumorph2ProgressFillDrawable(
    private val density: Float
) : Drawable() {

    private val caps = AdaptiveUiEngine.capabilities()
    private val rectF = RectF()
    private val glowRect = RectF()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neumorph2Tokens.NEON_GLOW
        AdaptiveShadowPainter.configureGlowPaint(this, 4.5f * density, caps)
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rectF.set(bounds)
        if (bounds.isEmpty) return
        fillPaint.shader = LinearGradient(
            rectF.left, rectF.centerY(), rectF.right, rectF.centerY(),
            intArrayOf(
                Neumorph2Tokens.NEON_BLUE,
                Neumorph2Tokens.NEON_VIOLET,
                Neumorph2Tokens.NEON_MAGENTA
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return
        val levelFraction = (level / 10000f).coerceIn(0f, 1f)
        if (levelFraction <= 0.005f) return

        val fillW = (rectF.width() * levelFraction).coerceAtLeast(rectF.height())
        val right = (rectF.left + fillW).coerceAtMost(rectF.right)
        val radius = rectF.height() / 2f

        glowRect.set(rectF.left, rectF.top, right, rectF.bottom)
        if (caps.enableLuminousGlowBlur) {
            AdaptiveShadowPainter.drawSoftGlow(canvas, glowRect, radius, glowPaint, 165, density, caps)
        }
        canvas.drawRoundRect(glowRect, radius, radius, fillPaint)
    }

    override fun onLevelChange(level: Int): Boolean {
        invalidateSelf()
        return true
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        glowPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
