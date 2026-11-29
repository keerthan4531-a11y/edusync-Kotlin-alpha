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
import com.edusync.core.designsystem.DesignTokens.CeramicLight
import kotlin.math.min

/**
 * High-End Ceramic Light Neumorphism 2.0 Drawable.
 *
 * Unlike flat white-on-gray cards, true Light Neumorphism 2.0 shares the calibrated
 * soft porcelain-alabaster canvas (#E8ECF2) and sculpts depth using:
 *  1. Soft top-left specular white Gaussian highlight (#FFFFFF).
 *  2. Cool slate-tinted bottom-right Gaussian ambient shadow (#C0C9D7 — never muddy black).
 *  3. Subtle directional convex/concave surface micro-gradient.
 *  4. Crisp 0.85dp inner specular rim bevel (Neumorphism 2.0 accessibility & tactile clarity).
 *  5. Interactive state_pressed morphing from extruded raised -> softly recessed cavity.
 */
class LightNeumorphicDrawable(
    private val style: Style,
    private val cornerRadiusPx: Float,
    private val density: Float
) : Drawable() {

    enum class Style { RAISED, PILL, PRESSED, HERO }

    private var pressedState = false

    private val blurPx = when (style) {
        Style.HERO -> 14f * density
        Style.RAISED -> 11f * density
        Style.PILL -> 8f * density
        Style.PRESSED -> 6.5f * density
    }

    private val offsetPx = when (style) {
        Style.HERO -> 6f * density
        Style.RAISED -> 4.8f * density
        Style.PILL -> 3.4f * density
        Style.PRESSED -> 3.2f * density
    }

    private val lightShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CeramicLight.SHADOW_LIGHT
        this.style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
    }

    private val darkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CeramicLight.SHADOW_DARK
        this.style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(blurPx * 1.12f, BlurMaskFilter.Blur.NORMAL)
    }

    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }

    private val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = 0.85f * density
    }

    private val innerDarkStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CeramicLight.INNER_SHADOW_DARK
        this.style = Paint.Style.STROKE
        strokeWidth = 4.5f * density
        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
    }

    private val innerLightStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CeramicLight.INNER_SHADOW_LIGHT
        this.style = Paint.Style.STROKE
        strokeWidth = 4.2f * density
        maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
    }

    private val rectF = RectF()
    private val bevelRect = RectF()
    private val shadowRect = RectF()
    private val clipPath = Path()
    private var resolvedRadius = cornerRadiusPx

    private var raisedShader: LinearGradient? = null
    private var pressedShader: LinearGradient? = null

    override fun isStateful(): Boolean = style != Style.PRESSED

    override fun onStateChange(state: IntArray): Boolean {
        if (style == Style.PRESSED) return false
        val isNowPressed = state.contains(android.R.attr.state_pressed)
        if (isNowPressed != pressedState) {
            pressedState = isNowPressed
            invalidateSelf()
            return true
        }
        return false
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rectF.set(bounds)
        if (bounds.isEmpty) return

        val halfStroke = bevelPaint.strokeWidth * 0.5f
        bevelRect.set(
            rectF.left + halfStroke,
            rectF.top + halfStroke,
            rectF.right - halfStroke,
            rectF.bottom - halfStroke
        )

        resolvedRadius = min(cornerRadiusPx, min(rectF.width(), rectF.height()) / 2f)

        raisedShader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            CeramicLight.SURFACE_TOP, CeramicLight.SURFACE_BOTTOM,
            Shader.TileMode.CLAMP
        )
        pressedShader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            CeramicLight.INSET_TOP, CeramicLight.INSET_BOTTOM,
            Shader.TileMode.CLAMP
        )
        bevelPaint.shader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            intArrayOf(CeramicLight.BEVEL_TOP, 0x33FFFFFF, CeramicLight.BEVEL_BOTTOM),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )

        clipPath.reset()
        clipPath.addRoundRect(rectF, resolvedRadius, resolvedRadius, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return

        val drawConcave = style == Style.PRESSED || pressedState
        if (drawConcave) {
            surfacePaint.shader = pressedShader
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)

            val depth = if (style == Style.PRESSED) offsetPx else offsetPx * 0.7f
            // Top-left carved-in cool shadow
            shadowRect.set(
                rectF.left - depth,
                rectF.top - depth,
                rectF.right + depth * 1.5f,
                rectF.bottom + depth * 1.5f
            )
            canvas.drawRoundRect(shadowRect, resolvedRadius, resolvedRadius, innerDarkStrokePaint)

            // Bottom-right reflected ceramic bounce light
            shadowRect.set(
                rectF.left - depth * 1.5f,
                rectF.top - depth * 1.5f,
                rectF.right + depth,
                rectF.bottom + depth
            )
            canvas.drawRoundRect(shadowRect, resolvedRadius, resolvedRadius, innerLightStrokePaint)
            canvas.restore()

            // Crisp recessed hairline rim
            canvas.drawRoundRect(bevelRect, resolvedRadius, resolvedRadius, bevelPaint)
            return
        }

        // 1. Top-Left Specular White Light Shadow
        shadowRect.set(rectF)
        shadowRect.offset(-offsetPx, -offsetPx)
        canvas.drawRoundRect(shadowRect, resolvedRadius, resolvedRadius, lightShadowPaint)

        // 2. Bottom-Right Soft Tinted Cool Slate Shadow
        shadowRect.set(rectF)
        shadowRect.offset(offsetPx, offsetPx)
        canvas.drawRoundRect(shadowRect, resolvedRadius, resolvedRadius, darkShadowPaint)

        // 3. Tactile Ceramic Convex Surface
        surfacePaint.shader = raisedShader
        canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)

        // 4. Neumorphism 2.0 Crisp Specular Top-Left Rim Bevel
        canvas.drawRoundRect(bevelRect, resolvedRadius, resolvedRadius, bevelPaint)
    }

    override fun setAlpha(alpha: Int) {
        surfacePaint.alpha = alpha
        lightShadowPaint.alpha = alpha
        darkShadowPaint.alpha = alpha
        bevelPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        surfacePaint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
