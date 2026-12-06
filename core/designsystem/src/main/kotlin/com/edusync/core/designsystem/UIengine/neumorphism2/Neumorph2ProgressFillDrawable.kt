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

/**
 * Pure Kotlin horizontal progress fill drawable for Dark Neumorphism 2.0 `ProgressBar`s.
 * Renders a smooth Electric Blue -> Electric Violet -> Orchid Magenta capsule with top gloss.
 */
class Neumorph2ProgressFillDrawable(
    private val density: Float
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.85f * density
        color = 0x58FFFFFF
    }
    private val fullRect = RectF()
    private val clipRect = RectF()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        fullRect.set(bounds)
        if (!bounds.isEmpty) {
            fillPaint.shader = LinearGradient(
                fullRect.left, fullRect.centerY(), fullRect.right, fullRect.centerY(),
                intArrayOf(
                    Neumorph2Tokens.NEON_BLUE,
                    Neumorph2Tokens.NEON_VIOLET,
                    Neumorph2Tokens.NEON_MAGENTA
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onLevelChange(level: Int): Boolean {
        invalidateSelf()
        return true
    }

    override fun draw(canvas: Canvas) {
        if (fullRect.isEmpty || level <= 0) return
        val fraction = (level / 10000f).coerceIn(0f, 1f)
        val inset = 1.6f * density
        val availW = (fullRect.width() - inset * 2f).coerceAtLeast(0f)
        val fillW = (availW * fraction).coerceAtLeast(fullRect.height() - inset * 2f)
        clipRect.set(
            fullRect.left + inset,
            fullRect.top + inset,
            (fullRect.left + inset + fillW).coerceAtMost(fullRect.right - inset),
            fullRect.bottom - inset
        )
        val r = clipRect.height() / 2f
        canvas.drawRoundRect(clipRect, r, r, fillPaint)
        canvas.drawRoundRect(clipRect, r, r, glossPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        glossPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
