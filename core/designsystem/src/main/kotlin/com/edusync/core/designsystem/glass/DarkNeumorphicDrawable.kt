package com.edusync.core.designsystem.glass

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * True Gaussian BlurMaskFilter Dark Neumorphism Drawable (inspired by Soup Neumorphism).
 * - [Style.RAISED]: Extruded 3D surface matching the #21252E canvas with soft top-left light (#2F3542)
 *   and deep bottom-right shadow (#0F1116) — zero hard borders.
 * - [Style.PRESSED]: Concave carved-in cavity with clipped inner top-left dark shadow (#0C0E12)
 *   and bottom-right soft light (#2E3441).
 */
class DarkNeumorphicDrawable(
    private val style: Style,
    private val cornerRadiusPx: Float,
    private val density: Float
) : Drawable() {

    enum class Style { RAISED, PILL, PRESSED }

    private val blurPx = when (style) {
        Style.RAISED -> 11f * density
        Style.PILL -> 8f * density
        Style.PRESSED -> 7f * density
    }
    private val offsetPx = when (style) {
        Style.RAISED -> 5f * density
        Style.PILL -> 3.5f * density
        Style.PRESSED -> 3.5f * density
    }

    private val lightShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2F3543.toInt()
        this.style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
    }

    private val darkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0E1015.toInt()
        this.style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
    }

    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }

    private val innerDarkStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC0B0D11.toInt()
        this.style = Paint.Style.STROKE
        strokeWidth = 5f * density
        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
    }

    private val innerLightStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99313846.toInt()
        this.style = Paint.Style.STROKE
        strokeWidth = 4f * density
        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
    }

    private val rectF = RectF()
    private val shadowRect = RectF()
    private val clipPath = Path()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rectF.set(bounds)
        if (bounds.isEmpty) return

        surfacePaint.shader = if (style == Style.PRESSED) {
            LinearGradient(
                rectF.left, rectF.top, rectF.right, rectF.bottom,
                0xFF191C23.toInt(), 0xFF222630.toInt(),
                Shader.TileMode.CLAMP
            )
        } else {
            LinearGradient(
                rectF.left, rectF.top, rectF.right, rectF.bottom,
                0xFF252A34.toInt(), 0xFF1D2028.toInt(),
                Shader.TileMode.CLAMP
            )
        }

        clipPath.reset()
        clipPath.addRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return

        if (style == Style.PRESSED) {
            // Concave recessed cavity
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, surfacePaint)

            // Top-left inner shadow
            shadowRect.set(
                rectF.left - offsetPx,
                rectF.top - offsetPx,
                rectF.right + offsetPx * 1.6f,
                rectF.bottom + offsetPx * 1.6f
            )
            canvas.drawRoundRect(shadowRect, cornerRadiusPx, cornerRadiusPx, innerDarkStrokePaint)

            // Bottom-right inner highlight
            shadowRect.set(
                rectF.left - offsetPx * 1.6f,
                rectF.top - offsetPx * 1.6f,
                rectF.right + offsetPx,
                rectF.bottom + offsetPx
            )
            canvas.drawRoundRect(shadowRect, cornerRadiusPx, cornerRadiusPx, innerLightStrokePaint)
            canvas.restore()
            return
        }

        // Raised / Extruded 3D Neumorphism (draws soft Gaussian dual-shadows onto parent canvas)
        // 1. Top-Left Light Shadow
        shadowRect.set(rectF)
        shadowRect.offset(-offsetPx, -offsetPx)
        canvas.drawRoundRect(shadowRect, cornerRadiusPx, cornerRadiusPx, lightShadowPaint)

        // 2. Bottom-Right Deep Shadow
        shadowRect.set(rectF)
        shadowRect.offset(offsetPx, offsetPx)
        canvas.drawRoundRect(shadowRect, cornerRadiusPx, cornerRadiusPx, darkShadowPaint)

        // 3. Seamless Convex Surface
        canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, surfacePaint)
    }

    override fun setAlpha(alpha: Int) {
        surfacePaint.alpha = alpha
        lightShadowPaint.alpha = alpha
        darkShadowPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        surfacePaint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
