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
import com.edusync.core.designsystem.DesignTokens.ObsidianDark
import com.edusync.core.designsystem.UIengine.AdaptiveShadowPainter
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import kotlin.math.min

/**
 * Obsidian Sculpted Dark Neumorphism 2.0 Drawable.
 * - [Style.HERO] / [Style.RAISED] / [Style.PILL]: Velvet matte #1B1E26 extruded 3D surface
 *   with top-left titanium highlight, deep ambient shadow, and subtle top-left specular bevel.
 * - [Style.PRESSED]: Concave carved-in cavity with clipped inner dark shadow & bottom-right bounce.
 * - Automatically morphs into a subtly depressed state while touched (state_pressed).
 */
class DarkNeumorphicDrawable(
    private val style: Style,
    private val cornerRadiusPx: Float,
    private val density: Float
) : Drawable() {

    enum class Style { RAISED, PILL, PRESSED, HERO }

    private var pressedState = false

    private val lightBlurPx = when (style) {
        Style.HERO -> 13.5f * density
        Style.RAISED -> 10f * density
        Style.PILL -> 7.5f * density
        Style.PRESSED -> 6.5f * density
    }
    private val darkBlurPx = when (style) {
        Style.HERO -> 14.5f * density
        Style.RAISED -> 10.5f * density
        Style.PILL -> 8f * density
        Style.PRESSED -> 6.5f * density
    }
    private val offsetPx = when (style) {
        Style.HERO -> 6.4f * density
        Style.RAISED -> 4.8f * density
        Style.PILL -> 3.4f * density
        Style.PRESSED -> 3.6f * density
    }

    private val initialCaps = AdaptiveUiEngine.capabilities()
    private var cachedBlurTier = initialCaps.tier

    private val lightShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ObsidianDark.SHADOW_LIGHT
        this.style = Paint.Style.FILL
        AdaptiveShadowPainter.configureBlurPaint(this, lightBlurPx, initialCaps)
    }

    private val darkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ObsidianDark.SHADOW_DARK
        this.style = Paint.Style.FILL
        AdaptiveShadowPainter.configureBlurPaint(this, darkBlurPx, initialCaps)
    }

    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }

    private val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = if (this@DarkNeumorphicDrawable.style == Style.HERO) 1.15f * density else 1.0f * density
    }

    private val innerDarkStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ObsidianDark.INNER_SHADOW_DARK
        this.style = Paint.Style.STROKE
        strokeWidth = 5.2f * density
        if (initialCaps.enableConcaveInnerBlur) {
            maskFilter = BlurMaskFilter(darkBlurPx, BlurMaskFilter.Blur.NORMAL)
        }
    }

    private val innerLightStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ObsidianDark.INNER_SHADOW_LIGHT
        this.style = Paint.Style.STROKE
        strokeWidth = 4.2f * density
        if (initialCaps.enableConcaveInnerBlur) {
            maskFilter = BlurMaskFilter(lightBlurPx, BlurMaskFilter.Blur.NORMAL)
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

        val topColor = if (style == Style.HERO) ObsidianDark.HERO_SURFACE_TOP else ObsidianDark.SURFACE_TOP
        val bottomColor = if (style == Style.HERO) ObsidianDark.HERO_SURFACE_BOTTOM else ObsidianDark.SURFACE_BOTTOM
        raisedShader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            topColor, bottomColor,
            Shader.TileMode.CLAMP
        )
        pressedShader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            ObsidianDark.INSET_TOP, ObsidianDark.INSET_BOTTOM,
            Shader.TileMode.CLAMP
        )
        val topBevel = when (style) {
            Style.HERO -> ObsidianDark.HERO_BEVEL_TOP
            Style.PRESSED -> 0x0CFFFFFF
            else -> ObsidianDark.BEVEL_TOP
        }
        val bottomBevel = if (style == Style.PRESSED) 0x1EFFFFFF else ObsidianDark.BEVEL_BOTTOM
        bevelPaint.shader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            intArrayOf(topBevel, 0x08FFFFFF, bottomBevel),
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
            AdaptiveShadowPainter.configureBlurPaint(lightShadowPaint, lightBlurPx, liveCaps)
            AdaptiveShadowPainter.configureBlurPaint(darkShadowPaint, darkBlurPx, liveCaps)
            innerDarkStrokePaint.maskFilter = if (liveCaps.enableConcaveInnerBlur) {
                BlurMaskFilter(darkBlurPx, BlurMaskFilter.Blur.NORMAL)
            } else null
            innerLightStrokePaint.maskFilter = if (liveCaps.enableConcaveInnerBlur) {
                BlurMaskFilter(lightBlurPx, BlurMaskFilter.Blur.NORMAL)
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
                shadowRect.set(
                    rectF.left - depth,
                    rectF.top - depth,
                    rectF.right + depth * 1.6f,
                    rectF.bottom + depth * 1.6f
                )
                canvas.drawRoundRect(shadowRect, resolvedRadius, resolvedRadius, innerDarkStrokePaint)

                shadowRect.set(
                    rectF.left - depth * 1.6f,
                    rectF.top - depth * 1.6f,
                    rectF.right + depth,
                    rectF.bottom + depth
                )
                canvas.drawRoundRect(shadowRect, resolvedRadius, resolvedRadius, innerLightStrokePaint)
                canvas.restore()
            } else {
                // Fast zero-clipPath recessed well for BALANCED/LITE devices
                canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)
            }

            canvas.drawRoundRect(bevelRect, resolvedRadius, resolvedRadius, bevelPaint)
            return
        }

        // 1 & 2. Dual Top-Left Titanium Highlight + Bottom-Right Deep Obsidian Ambient Shadow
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

        // 3. Seamless Velvet Matte Titanium Convex Surface
        surfacePaint.shader = raisedShader
        canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)

        // 4. Crisp 1dp Top-Left Specular Machined Rim Bevel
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
