package com.edusync.core.designsystem.UIengine.neumorphism2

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
import com.edusync.core.designsystem.UIengine.AdaptiveShadowPainter
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import kotlin.math.min

/**
 * Pure Kotlin + Android Canvas **Dark Neumorphism 2.0** Surface Drawable.
 *
 * Implements tactile dual-shadow extrusion, carved concave inner-shadow wells,
 * neon Orchid->Violet->Azure glowing orbs/CTAs, and neon-ringed dark controls.
 *
 * 2GB RAM / 60fps Safety:
 * - Zero per-frame allocations (all Paints, RectFs, Paths, and Shaders cached in `onBoundsChange`).
 * - All Gaussian blur passes route through [AdaptiveShadowPainter] & [AdaptiveUiEngine.capabilities],
 *   automatically switching to zero-blur dual-feathered shadows on LITE / ULTRA_LITE phones.
 */
class Neumorph2SurfaceDrawable(
    private val style: Style,
    private val cornerRadiusPx: Float,
    private val density: Float
) : Drawable() {

    enum class Style {
        /** Sculpted raised dark graphite card with dual soft shadows + machined top-left highlight. */
        RAISED,
        /** Deeper hero card pedestal with wider shadow spread and richer specular sheen. */
        HERO,
        /** Tactile raised pill / button that depresses into a concave well when pressed. */
        PILL,
        /** Carved-in concave cavity (search bars, input fields, recessed tracks, recessed frames). */
        RECESSED,
        /** Luminous Orchid -> Electric Violet -> Neon Azure glowing CTA pill or circular orb. */
        NEON_ORB,
        /** Raised dark circular/pill control encircled by a vibrant Orchid -> Blue neon border ring. */
        NEON_RING,
        /** Velvet matte dark sheet background for bottom sheets and dialogs. */
        SHEET
    }

    private var pressedState = false
    private val caps = AdaptiveUiEngine.capabilities()

    private val lightBlurPx = when (style) {
        Style.HERO -> 14.5f * density
        Style.RAISED -> 11.0f * density
        Style.PILL, Style.NEON_RING -> 8.2f * density
        Style.RECESSED -> 7.0f * density
        Style.NEON_ORB -> 10.5f * density
        Style.SHEET -> 0f
    }

    private val darkBlurPx = when (style) {
        Style.HERO -> 16.0f * density
        Style.RAISED -> 12.0f * density
        Style.PILL, Style.NEON_RING -> 9.0f * density
        Style.RECESSED -> 7.5f * density
        Style.NEON_ORB -> 11.0f * density
        Style.SHEET -> 0f
    }

    private val offsetPx = when (style) {
        Style.HERO -> 6.8f * density
        Style.RAISED -> 5.2f * density
        Style.PILL, Style.NEON_RING -> 3.8f * density
        Style.RECESSED -> 4.0f * density
        Style.NEON_ORB -> 3.0f * density
        Style.SHEET -> 0f
    }

    private val lightShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.SHADOW_LIGHT
        this.style = Paint.Style.FILL
        if (lightBlurPx > 0f) {
            AdaptiveShadowPainter.configureBlurPaint(this, lightBlurPx, caps)
        }
    }

    private val darkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.SHADOW_DARK
        this.style = Paint.Style.FILL
        if (darkBlurPx > 0f) {
            AdaptiveShadowPainter.configureBlurPaint(this, darkBlurPx, caps)
        }
    }

    private val neonGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.NEON_GLOW
        this.style = Paint.Style.FILL
        AdaptiveShadowPainter.configureGlowPaint(this, 10.5f * density, caps)
    }

    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }

    private val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = when (this@Neumorph2SurfaceDrawable.style) {
            Style.NEON_RING -> 1.9f * density
            Style.HERO -> 1.2f * density
            else -> 1.0f * density
        }
    }

    private val innerDarkStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.INNER_SHADOW_DARK
        this.style = Paint.Style.STROKE
        strokeWidth = 5.6f * density
        if (caps.enableConcaveInnerBlur) {
            maskFilter = BlurMaskFilter(darkBlurPx.coerceAtLeast(2f), BlurMaskFilter.Blur.NORMAL)
        }
    }

    private val innerLightStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.INNER_SHADOW_LIGHT
        this.style = Paint.Style.STROKE
        strokeWidth = 4.4f * density
        if (caps.enableConcaveInnerBlur) {
            maskFilter = BlurMaskFilter(lightBlurPx.coerceAtLeast(2f), BlurMaskFilter.Blur.NORMAL)
        }
    }

    private val rectF = RectF()
    private val bevelRect = RectF()
    private val shadowRect = RectF()
    private val clipPath = Path()
    private var resolvedRadius = cornerRadiusPx

    private var raisedShader: LinearGradient? = null
    private var recessedShader: LinearGradient? = null
    private var neonShader: LinearGradient? = null

    override fun isStateful(): Boolean =
        style == Style.RAISED || style == Style.HERO || style == Style.PILL ||
            style == Style.NEON_ORB || style == Style.NEON_RING

    override fun onStateChange(state: IntArray): Boolean {
        if (!isStateful) return false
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

        val topColor = when (style) {
            Style.HERO -> Neumorph2Tokens.HERO_SURFACE_TOP
            Style.PILL, Style.NEON_RING -> Neumorph2Tokens.PILL_TOP
            Style.SHEET -> Neumorph2Tokens.SHEET_SURFACE
            else -> Neumorph2Tokens.SURFACE_TOP
        }
        val bottomColor = when (style) {
            Style.HERO -> Neumorph2Tokens.HERO_SURFACE_BOTTOM
            Style.PILL, Style.NEON_RING -> Neumorph2Tokens.PILL_BOTTOM
            Style.SHEET -> Neumorph2Tokens.CANVAS
            else -> Neumorph2Tokens.SURFACE_BOTTOM
        }

        raisedShader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            topColor, bottomColor,
            Shader.TileMode.CLAMP
        )
        recessedShader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            Neumorph2Tokens.INSET_TOP, Neumorph2Tokens.INSET_BOTTOM,
            Shader.TileMode.CLAMP
        )
        neonShader = LinearGradient(
            rectF.left, rectF.top, rectF.right, rectF.bottom,
            Neumorph2Tokens.NEON_GRADIENT_COLORS,
            Neumorph2Tokens.NEON_GRADIENT_POSITIONS,
            Shader.TileMode.CLAMP
        )

        bevelPaint.shader = when (style) {
            Style.NEON_RING -> neonShader
            Style.NEON_ORB -> LinearGradient(
                rectF.left, rectF.top, rectF.right, rectF.bottom,
                intArrayOf(0x88FFFFFF.toInt(), 0x22FFFFFF, Neumorph2Tokens.NEON_RIM),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            Style.RECESSED -> LinearGradient(
                rectF.left, rectF.top, rectF.right, rectF.bottom,
                intArrayOf(Neumorph2Tokens.INSET_BEVEL_TOP, 0x06FFFFFF, Neumorph2Tokens.INSET_BEVEL_BOTTOM),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            else -> {
                val topBevel = if (style == Style.HERO) Neumorph2Tokens.HERO_BEVEL_TOP else Neumorph2Tokens.BEVEL_TOP
                LinearGradient(
                    rectF.left, rectF.top, rectF.right, rectF.bottom,
                    intArrayOf(topBevel, Neumorph2Tokens.BEVEL_MID, Neumorph2Tokens.BEVEL_BOTTOM),
                    floatArrayOf(0f, 0.46f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        }

        clipPath.reset()
        clipPath.addRoundRect(rectF, resolvedRadius, resolvedRadius, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        if (rectF.isEmpty) return

        when (style) {
            Style.SHEET -> {
                surfacePaint.shader = raisedShader
                canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)
                canvas.drawRoundRect(bevelRect, resolvedRadius, resolvedRadius, bevelPaint)
                return
            }
            Style.NEON_ORB -> {
                drawNeonOrb(canvas)
                return
            }
            Style.RECESSED -> {
                drawConcaveWell(canvas, depthFactor = 1.0f)
                return
            }
            else -> Unit
        }

        if (pressedState) {
            drawConcaveWell(canvas, depthFactor = 0.72f)
            return
        }

        // 1. Sculpted Dual Outer Shadows (Top-Left Soft Graphite Light + Bottom-Right Deep Shadow)
        AdaptiveShadowPainter.drawDualRaisedShadow(
            canvas = canvas,
            bounds = rectF,
            scratchRect = shadowRect,
            radius = resolvedRadius,
            offsetPx = offsetPx,
            lightPaint = lightShadowPaint,
            darkPaint = darkShadowPaint,
            caps = caps
        )

        // 2. Smooth Matte Graphite Convex Fill
        surfacePaint.shader = raisedShader
        canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)

        // 3. Machined Top-Left Specular Bevel (or Luminous Neon Ring for NEON_RING)
        canvas.drawRoundRect(bevelRect, resolvedRadius, resolvedRadius, bevelPaint)
    }

    private fun drawNeonOrb(canvas: Canvas) {
        val glowAlpha = if (pressedState) 150 else 235
        shadowRect.set(rectF)
        shadowRect.offset(0f, if (pressedState) 1.2f * density else 2.6f * density)
        AdaptiveShadowPainter.drawSoftGlow(
            canvas = canvas,
            glowRect = shadowRect,
            radius = resolvedRadius,
            glowPaint = neonGlowPaint,
            alphaScale = glowAlpha,
            density = density,
            caps = caps
        )

        surfacePaint.shader = neonShader
        canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)
        canvas.drawRoundRect(bevelRect, resolvedRadius, resolvedRadius, bevelPaint)
    }

    private fun drawConcaveWell(canvas: Canvas, depthFactor: Float) {
        surfacePaint.shader = recessedShader
        if (caps.enableConcaveInnerBlur) {
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)

            val depth = offsetPx * depthFactor
            // Top-left deep inner trench shadow
            shadowRect.set(
                rectF.left - depth,
                rectF.top - depth,
                rectF.right + depth * 1.65f,
                rectF.bottom + depth * 1.65f
            )
            canvas.drawRoundRect(shadowRect, resolvedRadius, resolvedRadius, innerDarkStrokePaint)

            // Bottom-right soft ambient rim bounce
            shadowRect.set(
                rectF.left - depth * 1.65f,
                rectF.top - depth * 1.65f,
                rectF.right + depth,
                rectF.bottom + depth
            )
            canvas.drawRoundRect(shadowRect, resolvedRadius, resolvedRadius, innerLightStrokePaint)
            canvas.restore()
        } else {
            // Fast 60fps zero-clipPath recessed cavity for LITE / ULTRA_LITE 2GB RAM devices
            canvas.drawRoundRect(rectF, resolvedRadius, resolvedRadius, surfacePaint)
        }
        canvas.drawRoundRect(bevelRect, resolvedRadius, resolvedRadius, bevelPaint)
    }

    override fun setAlpha(alpha: Int) {
        surfacePaint.alpha = alpha
        lightShadowPaint.alpha = alpha
        darkShadowPaint.alpha = alpha
        neonGlowPaint.alpha = alpha
        bevelPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        surfacePaint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
