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
import com.edusync.core.designsystem.UIengine.AdaptiveShadowPainter
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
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
        Style.HERO -> 12.5f * density
        Style.RAISED -> 9.5f * density
        Style.PILL -> 7.0f * density
        Style.PRESSED -> 6.5f * density
    }

    private val offsetPx = when (style) {
        Style.HERO -> 5.2f * density
        Style.RAISED -> 4.0f * density
        Style.PILL -> 3.0f * density
        Style.PRESSED -> 3.5f * density
    }

    private val caps = AdaptiveUiEngine.capabilities()

    private var cachedBlurTier = caps.tier

    private val lightShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CeramicLight.SHADOW_LIGHT
        this.style = Paint.Style.FILL
        AdaptiveShadowPainter.configureBlurPaint(this, blurPx, caps)
    }

    private val darkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CeramicLight.SHADOW_DARK
        this.style = Paint.Style.FILL
        AdaptiveShadowPainter.configureBlurPaint(this, blurPx, caps)
    }

    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }

    private val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = if (this@LightNeumorphicDrawable.style == Style.HERO) 1.0f * density else 0.9f * density
    }

    private val innerDarkStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CeramicLight.INNER_SHADOW_DARK
        this.style = Paint.Style.STROKE
        strokeWidth = 5.2f * density
        if (caps.enableConcaveInnerBlur) {
            maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
        }
    }

    private val innerLightStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CeramicLight.INNER_SHADOW_LIGHT
        this.style = Paint.Style.STROKE
        strokeWidth = 4.4f * density
        if (caps.enableConcaveInnerBlur) {
            maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
        }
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

        val topColor = if (style == Style.HERO) CeramicLight.HERO_SURFACE_TOP else CeramicLight.SURFACE_TOP
        val bottomColor = if (style == Style.HERO) CeramicLight.HERO_SURFACE_BOTTOM else CeramicLight.SURFACE_BOTTOM
        raisedShader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            topColor, bottomColor,
            Shader.TileMode.CLAMP
        )
        pressedShader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            CeramicLight.INSET_TOP, CeramicLight.INSET_BOTTOM,
            Shader.TileMode.CLAMP
        )
        val topBevel = when (style) {
            Style.HERO -> CeramicLight.HERO_BEVEL_TOP
            Style.PRESSED -> 0x3393A3BC
            else -> CeramicLight.BEVEL_TOP
        }
        val bottomBevel = if (style == Style.PRESSED) 0xE6FFFFFF.toInt() else CeramicLight.BEVEL_BOTTOM
        bevelPaint.shader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            intArrayOf(topBevel, 0x38FFFFFF, bottomBevel),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )

        clipPath.reset()
        clipPath.addRoundRect(rectF, resolvedRadius, resolvedRadius, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return

        val liveCaps = AdaptiveUiEngine.capabilities()
        if (liveCaps.tier != cachedBlurTier) {
            cachedBlurTier = liveCaps.tier
            AdaptiveShadowPainter.configureBlurPaint(lightShadowPaint, blurPx, liveCaps)
            AdaptiveShadowPainter.configureBlurPaint(darkShadowPaint, blurPx, liveCaps)
            innerDarkStrokePaint.maskFilter = if (liveCaps.enableConcaveInnerBlur) {
                BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            } else null
            innerLightStrokePaint.maskFilter = if (liveCaps.enableConcaveInnerBlur) {
                BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            } else null
        }

        val drawConcave = style == Style.PRESSED || pressedState
        if (drawConcave) {
            surfacePaint.shader = pressedShader
            if (liveCaps.enableConcaveInnerBlur) {
                canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)

                val depth = if (style == Style.PRESSED) offsetPx else offsetPx * 0.72f
                // Top-left carved-in cool blue-slate shadow
                shadowRect.set(
                    rectF.left - depth,
                    rectF.top - depth,
                    rectF.right + depth * 1.55f,
                    rectF.bottom + depth * 1.55f
                )
                canvas.drawRoundRect(shadowRect, resolvedRadius, resolvedRadius, innerDarkStrokePaint)

                // Bottom-right crisp pure porcelain bounce light
                shadowRect.set(
                    rectF.left - depth * 1.55f,
                    rectF.top - depth * 1.55f,
                    rectF.right + depth,
                    rectF.bottom + depth
                )
                canvas.drawRoundRect(shadowRect, resolvedRadius, resolvedRadius, innerLightStrokePaint)
                canvas.restore()
            } else {
                // Fast zero-clipPath carved-in cavity for BALANCED/LITE devices
                canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)
            }

            // Crisp recessed hairline rim
            canvas.drawRoundRect(bevelRect, resolvedRadius, resolvedRadius, bevelPaint)
            return
        }

        // 1 & 2. Top-Left Specular White Light + Bottom-Right Cool Slate Ambient Shadow
        AdaptiveShadowPainter.drawDualRaisedShadow(
            canvas = canvas,
            bounds = rectF,
            scratchRect = shadowRect,
            radius = resolvedRadius,
            offsetPx = offsetPx,
            lightPaint = lightShadowPaint,
            darkPaint = darkShadowPaint,
            caps = liveCaps
        )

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
