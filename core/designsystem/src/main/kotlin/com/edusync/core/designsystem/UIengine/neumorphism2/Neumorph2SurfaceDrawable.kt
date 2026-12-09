package com.edusync.core.designsystem.UIengine.neumorphism2

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import kotlin.math.min

/**
 * Pure Kotlin + Android Canvas **Studio-Soft Dark Neumorphism 2.0 Surface Drawable**.
 *
 * Uses [Neumorph2SoftBlurEngine] to pre-bake creamy, true Gaussian-blurred dual shadows AND
 * carved concave inner shadows into tiny cached bitmaps (drawn via single bilinear `drawBitmap`
 * at 60fps across ULTRA, BALANCED, and 2GB RAM LITE devices — zero per-frame BlurMaskFilter lag!).
 *
 * Because the entire soft shadow halo sits strictly inside the drawable's reserved internal margin:
 * - Shadows **NEVER** clip inside `ScrollView`, `NestedScrollView`, `RecyclerView`, or `FrameLayout`.
 * - Every card, pill, hero pedestal, and button exhibits unmistakable 3D extruded relief +
 *   Neumorphism 2.0 `1dp` directional border (`#474E5C` -> `#363B42` -> `#17191E`).
 * - Tapping any interactive card/pill depresses it into a soft carved `#191B1E` cavity with a
 *   glowing Electric Cyan (`#00E5FF`) / Violet (`#8B52FF`) border!
 */
class Neumorph2SurfaceDrawable(
    val style: Style,
    private val cornerRadiusPx: Float,
    private val density: Float
) : Drawable() {

    enum class Style {
        /** Sculpted raised dark slate card with wide soft Gaussian dual shadows + 1dp border. */
        RAISED,
        /** Deeper hero card pedestal with generous studio shadow diffusion + prominent 1dp rim. */
        HERO,
        /** Tactile raised pill / circular button that depresses into a cyan-rimmed cavity on press. */
        PILL,
        /** Deeply carved concave cavity with genuine soft-blurred inner shadows (search, wells, tracks). */
        RECESSED,
        /** Glowing Purple (#5B5CE6) -> Violet -> Pink (#E03E8C) CTA pill or circular orb. */
        NEON_ORB,
        /** Glowing Electric Cyan (#00E5FF -> #26D0CE) CTA pill (Screenshot #3 style). */
        CYAN_PILL,
        /** Raised dark circular/pill control encircled by a vibrant Purple -> Pink neon ring. */
        NEON_RING,
        /** Matte dark slate bottom-sheet surface with subtle top catch-light rim. */
        SHEET
    }

    private var pressedState = false

    /** Generous internal shadow zone so creamy 10-14dp soft Gaussian shadows NEVER clip! */
    val shadowInsetPx: Float = when (style) {
        Style.HERO -> 10.5f * density
        Style.RAISED -> 8.5f * density
        Style.PILL, Style.NEON_RING -> 5.5f * density
        Style.NEON_ORB, Style.CYAN_PILL -> 5.5f * density
        Style.RECESSED, Style.SHEET -> 0f
    }

    private val shadowOffsetPx: Float = when (style) {
        Style.HERO -> 5.8f * density
        Style.RAISED -> 4.6f * density
        Style.PILL, Style.NEON_RING -> 3.0f * density
        else -> 3.2f * density
    }

    private val shadowBlurPx: Float = when (style) {
        Style.HERO -> 10.0f * density
        Style.RAISED -> 8.2f * density
        Style.PILL, Style.NEON_RING -> 5.4f * density
        Style.RECESSED -> 6.8f * density
        else -> 6.0f * density
    }

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
    private val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = when (this@Neumorph2SurfaceDrawable.style) {
            Style.NEON_RING -> 2.0f * density
            Style.HERO -> 1.2f * density
            else -> 1.05f * density
        }
    }
    private val pressedRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = when (this@Neumorph2SurfaceDrawable.style) {
            Style.PILL -> Neumorph2Tokens.CYAN_ELECTRIC
            else -> Neumorph2Tokens.CYAN_BRIGHT
        }
    }

    private val outerRect = RectF()
    private val faceRect = RectF()
    private val bevelRect = RectF()
    private val scratchRect = RectF()
    private var resolvedFaceRadius = cornerRadiusPx

    private var raisedShader: LinearGradient? = null
    private var neonShader: LinearGradient? = null
    private var cyanShader: LinearGradient? = null

    private val fallbackLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
        color = Neumorph2Tokens.SHADOW_LIGHT
        alpha = 110
    }
    private val fallbackDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
        color = Neumorph2Tokens.SHADOW_DARK
        alpha = 165
    }

    private var cachedShadowBitmap: Bitmap? = null
    private var cachedConcaveBitmap: Bitmap? = null
    private var cachedPressedBitmap: Bitmap? = null
    private var boundsGeneration = 0
    private var pressedBakeRequested = false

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
        boundsGeneration++
        pressedBakeRequested = false
        cachedShadowBitmap = null
        cachedConcaveBitmap = null
        cachedPressedBitmap = null
        if (bounds.isEmpty) return

        val maxSafeInset = min(outerRect.width(), outerRect.height()) * 0.24f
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
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP
        )
        neonShader = LinearGradient(
            faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
            intArrayOf(Neumorph2Tokens.NEON_BLUE, Neumorph2Tokens.NEON_VIOLET, Neumorph2Tokens.NEON_MAGENTA),
            floatArrayOf(0f, 0.48f, 1f),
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
                intArrayOf(0x98FFFFFF.toInt(), 0x26FFFFFF, Neumorph2Tokens.NEON_RIM),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            Style.CYAN_PILL -> LinearGradient(
                faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
                intArrayOf(0xAAFFFFFF.toInt(), 0x30FFFFFF, 0x24000000),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            Style.SHEET -> LinearGradient(
                faceRect.left, faceRect.top, faceRect.left, faceRect.bottom,
                intArrayOf(Neumorph2Tokens.BEVEL_TOP, 0x00363B42),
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

        // Non-blocking async soft Gaussian shadow / concave lookup (zero UI-thread freeze!)
        val w = bounds.width()
        val h = bounds.height()
        val gen = boundsGeneration
        when (style) {
            Style.HERO, Style.RAISED, Style.PILL, Style.NEON_RING -> {
                cachedShadowBitmap = Neumorph2SoftBlurEngine.getOrBakeExtrudedShadowAsync(
                    widthPx = w,
                    heightPx = h,
                    faceInsetPx = inset,
                    cornerRadiusPx = resolvedFaceRadius,
                    offsetPx = min(shadowOffsetPx, inset * 0.62f),
                    blurRadiusPx = min(shadowBlurPx, inset * 0.92f),
                    lightColor = Neumorph2Tokens.SHADOW_LIGHT,
                    darkColor = Neumorph2Tokens.SHADOW_DARK
                ) { bmp ->
                    if (boundsGeneration == gen) {
                        cachedShadowBitmap = bmp
                        invalidateSelf()
                    }
                }
            }
            Style.RECESSED -> {
                cachedConcaveBitmap = Neumorph2SoftBlurEngine.getOrBakeConcaveWellAsync(
                    widthPx = w,
                    heightPx = h,
                    cornerRadiusPx = min(cornerRadiusPx, min(w, h) * 0.5f),
                    depthPx = 4.6f * density,
                    blurRadiusPx = 6.2f * density,
                    wellTopColor = Neumorph2Tokens.INSET_TOP,
                    wellBottomColor = Neumorph2Tokens.INSET_BOTTOM,
                    innerDarkColor = Neumorph2Tokens.INNER_SHADOW_DARK,
                    innerLightColor = Neumorph2Tokens.INNER_SHADOW_LIGHT
                ) { bmp ->
                    if (boundsGeneration == gen) {
                        cachedConcaveBitmap = bmp
                        invalidateSelf()
                    }
                }
            }
            Style.NEON_ORB -> {
                cachedShadowBitmap = Neumorph2SoftBlurEngine.getOrBakeNeonGlowAsync(
                    widthPx = w,
                    heightPx = h,
                    faceInsetPx = inset,
                    cornerRadiusPx = resolvedFaceRadius,
                    glowColor = Neumorph2Tokens.NEON_GLOW,
                    darkShadowColor = Neumorph2Tokens.SHADOW_DARK
                ) { bmp ->
                    if (boundsGeneration == gen) {
                        cachedShadowBitmap = bmp
                        invalidateSelf()
                    }
                }
            }
            Style.CYAN_PILL -> {
                cachedShadowBitmap = Neumorph2SoftBlurEngine.getOrBakeNeonGlowAsync(
                    widthPx = w,
                    heightPx = h,
                    faceInsetPx = inset,
                    cornerRadiusPx = resolvedFaceRadius,
                    glowColor = Neumorph2Tokens.CYAN_GLOW,
                    darkShadowColor = Neumorph2Tokens.SHADOW_DARK
                ) { bmp ->
                    if (boundsGeneration == gen) {
                        cachedShadowBitmap = bmp
                        invalidateSelf()
                    }
                }
            }
            Style.SHEET -> Unit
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
                val bmp = cachedConcaveBitmap
                if (bmp != null && !bmp.isRecycled) {
                    canvas.drawBitmap(bmp, null, outerRect, bitmapPaint)
                } else {
                    surfacePaint.shader = null
                    surfacePaint.color = Neumorph2Tokens.INSET_TOP
                    canvas.drawRoundRect(outerRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)
                }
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
            drawPressedConcave(canvas)
            return
        }

        // 1. Creamy soft Gaussian dual shadow (or instant zero-blur fallback while baking / on LITE)
        val shadowBmp = cachedShadowBitmap
        if (shadowBmp != null && !shadowBmp.isRecycled) {
            canvas.drawBitmap(shadowBmp, null, outerRect, bitmapPaint)
        } else {
            val d = min(shadowOffsetPx * 0.65f, shadowInsetPx * 0.55f)
            scratchRect.set(faceRect)
            scratchRect.offset(-d * 0.85f, -d * 0.85f)
            canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, fallbackLightPaint)
            scratchRect.set(faceRect)
            scratchRect.offset(d, d)
            canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, fallbackDarkPaint)
        }

        // 2. Smooth Matte Charcoal-Slate #22252A Convex Surface
        surfacePaint.shader = raisedShader
        canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)

        // 3. Signature Neumorphism 2.0 Crisp 1dp Directional Border Stroke
        canvas.drawRoundRect(bevelRect, resolvedFaceRadius, resolvedFaceRadius, bevelPaint)
    }

    private fun drawVibrantButton(canvas: Canvas, shader: LinearGradient?) {
        if (!pressedState) {
            val glowBmp = cachedShadowBitmap
            if (glowBmp != null && !glowBmp.isRecycled) {
                canvas.drawBitmap(glowBmp, null, outerRect, bitmapPaint)
            }
        }
        surfacePaint.shader = shader
        if (pressedState) {
            scratchRect.set(faceRect)
            scratchRect.offset(0f, 1.2f * density)
            canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)
            canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, bevelPaint)
        } else {
            canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)
            canvas.drawRoundRect(bevelRect, resolvedFaceRadius, resolvedFaceRadius, bevelPaint)
        }
    }

    private fun drawPressedConcave(canvas: Canvas) {
        val fw = faceRect.width().toInt()
        val fh = faceRect.height().toInt()
        if (cachedPressedBitmap == null && !pressedBakeRequested && fw > 8 && fh > 8) {
            pressedBakeRequested = true
            val gen = boundsGeneration
            cachedPressedBitmap = Neumorph2SoftBlurEngine.getOrBakeConcaveWellAsync(
                widthPx = fw,
                heightPx = fh,
                cornerRadiusPx = resolvedFaceRadius,
                depthPx = 3.8f * density,
                blurRadiusPx = 5.2f * density,
                wellTopColor = Neumorph2Tokens.PRESSED_SURFACE,
                wellBottomColor = Neumorph2Tokens.INSET_BOTTOM,
                innerDarkColor = Neumorph2Tokens.INNER_SHADOW_DARK,
                innerLightColor = Neumorph2Tokens.INNER_SHADOW_LIGHT
            ) { bmp ->
                if (boundsGeneration == gen) {
                    cachedPressedBitmap = bmp
                    if (pressedState) invalidateSelf()
                }
            }
        }
        val bmp = cachedPressedBitmap
        if (bmp != null && !bmp.isRecycled) {
            canvas.drawBitmap(bmp, null, faceRect, bitmapPaint)
        } else {
            surfacePaint.shader = null
            surfacePaint.color = Neumorph2Tokens.PRESSED_SURFACE
            canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)
        }
        // Crisp glowing Cyan 1.5dp Neumorphism 2.0 pressed feedback border
        canvas.drawRoundRect(bevelRect, resolvedFaceRadius, resolvedFaceRadius, pressedRimPaint)
    }

    override fun setAlpha(alpha: Int) {
        bitmapPaint.alpha = alpha
        surfacePaint.alpha = alpha
        bevelPaint.alpha = alpha
        pressedRimPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        surfacePaint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
