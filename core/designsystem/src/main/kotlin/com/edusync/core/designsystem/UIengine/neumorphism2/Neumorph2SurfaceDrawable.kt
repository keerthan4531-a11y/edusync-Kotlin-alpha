package com.edusync.core.designsystem.UIengine.neumorphism2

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
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import kotlin.math.min

/**
 * Pure Kotlin + Android Canvas **Zero-Clip Dark Neumorphism 2.0 Surface Drawable**.
 *
 * Key architectural advantage over naive outer-bleeding shadows:
 * - Renders its entire multi-step soft top-left light highlight + deep bottom-right dark shadow
 *   stack **strictly INSIDE the drawable's own bounds** (using a calibrated internal shadow zone),
 *   so shadows NEVER clip inside `RecyclerView`, `ScrollView`, `NestedScrollView`, or `FrameLayout`.
 * - Uses graduated multi-step feathered shadow passes (zero BlurMaskFilter required for 60fps on
 *   2GB RAM Android 10/11 phones, enhanced with bounded Gaussian diffusion on ULTRA tier).
 * - Renders unmistakable Neumorphism 2.0 1dp directional bevel borders (`#4A505F` -> `#363B45`
 *   -> `#191B21`), deep carved concave cavities on ALL hardware tiers, and depressed glowing
 *   inset feedback on press (`state_pressed`).
 */
class Neumorph2SurfaceDrawable(
    private val style: Style,
    private val cornerRadiusPx: Float,
    private val density: Float
) : Drawable() {

    enum class Style {
        /** Sculpted raised dark slate card with inward-padded dual shadows + 1dp contrast bevel. */
        RAISED,
        /** Deeper hero card pedestal with wide soft shadow diffusion + prominent 1dp bevel rim. */
        HERO,
        /** Tactile raised pill / icon button that depresses into a glowing cyan-rimmed cavity on press. */
        PILL,
        /** Carved-in concave cavity (search bars, input wells, recessed frames) — bold on ALL tiers. */
        RECESSED,
        /** Luminous Blue -> Electric Violet -> Orchid Magenta glowing CTA pill or circular orb. */
        NEON_ORB,
        /** Luminous Electric Cyan action pill (Screenshot #3 style) with drop shadow + top sheen. */
        CYAN_PILL,
        /** Raised dark circular/pill control encircled by a vibrant Blue -> Violet -> Magenta ring. */
        NEON_RING,
        /** Matte dark slate sheet background with top highlight rim for bottom sheets and dialogs. */
        SHEET
    }

    private var pressedState = false
    private val caps = AdaptiveUiEngine.capabilities()

    /** Internal shadow margin reserved INSIDE drawable bounds so shadows can never be clipped. */
    val shadowInsetPx: Float = when (style) {
        Style.HERO -> 6.0f * density
        Style.RAISED -> 4.6f * density
        Style.PILL, Style.NEON_RING -> 3.4f * density
        Style.NEON_ORB, Style.CYAN_PILL -> 3.2f * density
        Style.RECESSED, Style.SHEET -> 0f
    }

    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
    private val blurDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.SHADOW_DARK
        this.style = Paint.Style.FILL
        if (caps.enableNeumorphicBlurShadow) {
            maskFilter = BlurMaskFilter(4.5f * density * caps.neumorphicBlurScale.coerceAtLeast(0.45f), BlurMaskFilter.Blur.NORMAL)
        }
    }
    private val blurLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.SHADOW_LIGHT
        this.style = Paint.Style.FILL
        if (caps.enableNeumorphicBlurShadow) {
            maskFilter = BlurMaskFilter(4.0f * density * caps.neumorphicBlurScale.coerceAtLeast(0.45f), BlurMaskFilter.Blur.NORMAL)
        }
    }
    private val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = when (this@Neumorph2SurfaceDrawable.style) {
            Style.NEON_RING -> 1.8f * density
            Style.HERO -> 1.2f * density
            else -> 1.05f * density
        }
    }
    private val pressedRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        color = if (this@Neumorph2SurfaceDrawable.style == Style.PILL) {
            Neumorph2Tokens.CYAN_BRIGHT
        } else {
            Neumorph2Tokens.NEON_VIOLET
        }
    }
    private val rimOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }

    private val outerRect = RectF()
    private val faceRect = RectF()
    private val bevelRect = RectF()
    private val scratchRect = RectF()
    private var resolvedFaceRadius = cornerRadiusPx

    private var raisedShader: LinearGradient? = null
    private var recessedShader: LinearGradient? = null
    private var recessedRimShader: LinearGradient? = null
    private var neonShader: LinearGradient? = null
    private var cyanShader: LinearGradient? = null

    override fun isStateful(): Boolean =
        style == Style.RAISED || style == Style.HERO || style == Style.PILL ||
            style == Style.NEON_ORB || style == Style.CYAN_PILL || style == Style.NEON_RING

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
        outerRect.set(bounds)
        if (bounds.isEmpty) return

        // Clamp shadow inset so small views never collapse
        val maxSafeInset = min(outerRect.width(), outerRect.height()) * 0.22f
        val inset = min(shadowInsetPx, maxSafeInset)
        faceRect.set(
            outerRect.left + inset,
            outerRect.top + inset,
            outerRect.right - inset,
            outerRect.bottom - inset
        )

        val halfStroke = bevelPaint.strokeWidth * 0.5f
        bevelRect.set(
            faceRect.left + halfStroke,
            faceRect.top + halfStroke,
            faceRect.right - halfStroke,
            faceRect.bottom - halfStroke
        )
        resolvedFaceRadius = min(cornerRadiusPx, min(faceRect.width(), faceRect.height()) / 2f)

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
            faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
            intArrayOf(topColor, Neumorph2Tokens.CANVAS, bottomColor),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        recessedShader = LinearGradient(
            faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
            Neumorph2Tokens.INSET_TOP, Neumorph2Tokens.INSET_BOTTOM,
            Shader.TileMode.CLAMP
        )
        recessedRimShader = LinearGradient(
            outerRect.left, outerRect.top, outerRect.right, outerRect.bottom,
            intArrayOf(Neumorph2Tokens.SHADOW_DARK, Neumorph2Tokens.CANVAS, Neumorph2Tokens.INSET_LIP),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        neonShader = LinearGradient(
            faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
            Neumorph2Tokens.NEON_GRADIENT_COLORS,
            Neumorph2Tokens.NEON_GRADIENT_POSITIONS,
            Shader.TileMode.CLAMP
        )
        cyanShader = LinearGradient(
            faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
            Neumorph2Tokens.CYAN_GRADIENT_COLORS,
            null,
            Shader.TileMode.CLAMP
        )

        bevelPaint.shader = when (style) {
            Style.NEON_RING -> neonShader
            Style.NEON_ORB -> LinearGradient(
                faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
                intArrayOf(0x90FFFFFF.toInt(), 0x26FFFFFF, Neumorph2Tokens.NEON_RIM),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            Style.CYAN_PILL -> LinearGradient(
                faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
                intArrayOf(0xAAFFFFFF.toInt(), 0x33FFFFFF, 0x20000000),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            Style.SHEET -> LinearGradient(
                faceRect.left, faceRect.top, faceRect.left, faceRect.bottom,
                intArrayOf(Neumorph2Tokens.BEVEL_TOP, 0x00363B45),
                floatArrayOf(0f, 0.14f),
                Shader.TileMode.CLAMP
            )
            else -> {
                val topBevel = if (style == Style.HERO) Neumorph2Tokens.HERO_BEVEL_TOP else Neumorph2Tokens.BEVEL_TOP
                LinearGradient(
                    faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
                    intArrayOf(topBevel, Neumorph2Tokens.BEVEL_MID, Neumorph2Tokens.BEVEL_BOTTOM),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        }
    }

    override fun draw(canvas: Canvas) {
        if (outerRect.isEmpty) return

        when (style) {
            Style.SHEET -> {
                surfacePaint.shader = raisedShader
                canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)
                canvas.drawRoundRect(bevelRect, resolvedFaceRadius, resolvedFaceRadius, bevelPaint)
                return
            }
            Style.RECESSED -> {
                drawCarvedConcaveWell(canvas, outerRect, min(cornerRadiusPx, min(outerRect.width(), outerRect.height()) / 2f))
                return
            }
            Style.NEON_ORB -> {
                drawVibrantButton(canvas, neonShader)
                return
            }
            Style.CYAN_PILL -> {
                drawVibrantButton(canvas, cyanShader)
                return
            }
            else -> Unit
        }

        if (pressedState) {
            drawPressedDepressedWell(canvas)
            return
        }

        // 1. Multi-step soft inward-bounded dual shadows (Top-Left Light + Bottom-Right Deep Shadow)
        drawSoftBoundedDualShadows(canvas)

        // 2. Sculpted 315° matte dark slate convex body
        surfacePaint.shader = raisedShader
        canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)

        // 3. Signature Neumorphism 2.0 crisp 1dp directional bevel border
        canvas.drawRoundRect(bevelRect, resolvedFaceRadius, resolvedFaceRadius, bevelPaint)
    }

    private fun drawSoftBoundedDualShadows(canvas: Canvas) {
        val inset = faceRect.left - outerRect.left
        if (inset <= 0.5f) return

        // A. Bottom-Right Deep Shadow Stack (3 graduated layers creating creamy soft drop depth)
        drawShadowStep(canvas, +inset, +inset, 0f, Neumorph2Tokens.SHADOW_DARK_OUTER, resolvedFaceRadius + inset * 0.45f)
        drawShadowStep(canvas, +inset * 0.78f, +inset * 0.78f, 0f, Neumorph2Tokens.SHADOW_DARK_MID, resolvedFaceRadius + inset * 0.25f)
        drawShadowStep(canvas, +inset * 0.52f, +inset * 0.52f, 0f, Neumorph2Tokens.SHADOW_DARK, resolvedFaceRadius)

        // B. Top-Left Soft Highlight Stack (3 graduated layers creating tactile studio illumination)
        drawShadowStep(canvas, -inset, -inset, 0f, Neumorph2Tokens.SHADOW_LIGHT_OUTER, resolvedFaceRadius + inset * 0.45f)
        drawShadowStep(canvas, -inset * 0.74f, -inset * 0.74f, 0f, Neumorph2Tokens.SHADOW_LIGHT_MID, resolvedFaceRadius + inset * 0.25f)
        drawShadowStep(canvas, -inset * 0.48f, -inset * 0.48f, 0f, Neumorph2Tokens.SHADOW_LIGHT, resolvedFaceRadius)

        // C. Optional ULTRA-tier bounded soft diffusion enhancement
        if (caps.enableNeumorphicBlurShadow && inset >= 3.2f * density) {
            val blurShift = inset * 0.50f
            scratchRect.set(faceRect)
            scratchRect.offset(-blurShift, -blurShift)
            blurLightPaint.alpha = 135
            canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, blurLightPaint)

            scratchRect.set(faceRect)
            scratchRect.offset(+blurShift, +blurShift)
            blurDarkPaint.alpha = 185
            canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, blurDarkPaint)
        }
    }

    private fun drawShadowStep(
        canvas: Canvas,
        dx: Float,
        dy: Float,
        expand: Float,
        color: Int,
        radius: Float
    ) {
        scratchRect.set(
            (faceRect.left + dx - expand).coerceAtLeast(outerRect.left),
            (faceRect.top + dy - expand).coerceAtLeast(outerRect.top),
            (faceRect.right + dx + expand).coerceAtMost(outerRect.right),
            (faceRect.bottom + dy + expand).coerceAtMost(outerRect.bottom)
        )
        shadowPaint.color = color
        canvas.drawRoundRect(scratchRect, radius, radius, shadowPaint)
    }

    private fun drawVibrantButton(canvas: Canvas, shader: LinearGradient?) {
        val inset = faceRect.left - outerRect.left
        if (!pressedState && inset > 0.5f) {
            drawShadowStep(canvas, +inset * 0.92f, +inset, 0f, Neumorph2Tokens.SHADOW_DARK_MID, resolvedFaceRadius + inset * 0.2f)
            drawShadowStep(canvas, +inset * 0.55f, +inset * 0.68f, 0f, Neumorph2Tokens.SHADOW_DARK, resolvedFaceRadius)
            drawShadowStep(canvas, -inset * 0.55f, -inset * 0.55f, 0f, Neumorph2Tokens.SHADOW_LIGHT_MID, resolvedFaceRadius)
        }
        surfacePaint.shader = shader
        if (pressedState) {
            scratchRect.set(faceRect)
            scratchRect.offset(0f, 1.0f * density)
            canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)
            canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, bevelPaint)
        } else {
            canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)
            canvas.drawRoundRect(bevelRect, resolvedFaceRadius, resolvedFaceRadius, bevelPaint)
        }
    }

    /**
     * Multi-step carved concave cavity that looks unmistakably recessed on EVERY Android device
     * (ULTRA, BALANCED, AND 2GB RAM LITE) without expensive clipPath/BlurMaskFilter overhead.
     */
    private fun drawCarvedConcaveWell(canvas: Canvas, bounds: RectF, radius: Float) {
        // 1. Outer 315° carved bevel rim (Deep dark top-left -> bright soft bottom-right catch-light)
        rimOuterPaint.shader = recessedRimShader
        canvas.drawRoundRect(bounds, radius, radius, rimOuterPaint)

        // 2. Deep top-left inner trench shadow
        val lip = 1.4f * density
        scratchRect.set(
            bounds.left + lip,
            bounds.top + lip,
            bounds.right - lip,
            bounds.bottom - lip
        )
        val trenchRadius = (radius - lip).coerceAtLeast(2f)
        shadowPaint.color = Neumorph2Tokens.INSET_TRENCH
        canvas.drawRoundRect(scratchRect, trenchRadius, trenchRadius, shadowPaint)

        // 3. Soft transition inner shadow step
        val midInset = 2.6f * density
        scratchRect.set(
            bounds.left + midInset,
            bounds.top + midInset,
            bounds.right - lip * 1.15f,
            bounds.bottom - lip * 1.15f
        )
        val midRadius = (radius - midInset).coerceAtLeast(2f)
        shadowPaint.color = Neumorph2Tokens.SHADOW_DARK_OUTER
        canvas.drawRoundRect(scratchRect, midRadius, midRadius, shadowPaint)

        // 4. Recessed inner cavity floor (shifted slightly down-right to reveal deep top-left trench)
        val deepInset = 3.8f * density
        val lightRim = 1.8f * density
        scratchRect.set(
            (bounds.left + deepInset).coerceAtMost(bounds.centerX()),
            (bounds.top + deepInset).coerceAtMost(bounds.centerY()),
            (bounds.right - lightRim).coerceAtLeast(bounds.centerX()),
            (bounds.bottom - lightRim).coerceAtLeast(bounds.centerY())
        )
        val floorRadius = (radius - deepInset * 0.75f).coerceAtLeast(2f)
        surfacePaint.shader = recessedShader
        canvas.drawRoundRect(scratchRect, floorRadius, floorRadius, surfacePaint)
    }

    private fun drawPressedDepressedWell(canvas: Canvas) {
        // Depress strictly inside faceRect with dark recessed cavity + glowing Cyan/Violet stroke
        shadowPaint.color = Neumorph2Tokens.INSET_TRENCH
        canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, shadowPaint)

        val inner = 1.6f * density
        scratchRect.set(
            faceRect.left + inner,
            faceRect.top + inner,
            faceRect.right - inner * 0.6f,
            faceRect.bottom - inner * 0.6f
        )
        shadowPaint.color = Neumorph2Tokens.PRESSED_SURFACE
        canvas.drawRoundRect(scratchRect, (resolvedFaceRadius - inner).coerceAtLeast(2f), (resolvedFaceRadius - inner).coerceAtLeast(2f), shadowPaint)

        canvas.drawRoundRect(bevelRect, resolvedFaceRadius, resolvedFaceRadius, pressedRimPaint)
    }

    override fun setAlpha(alpha: Int) {
        surfacePaint.alpha = alpha
        shadowPaint.alpha = alpha
        blurLightPaint.alpha = alpha
        blurDarkPaint.alpha = alpha
        bevelPaint.alpha = alpha
        pressedRimPaint.alpha = alpha
        rimOuterPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        surfacePaint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
