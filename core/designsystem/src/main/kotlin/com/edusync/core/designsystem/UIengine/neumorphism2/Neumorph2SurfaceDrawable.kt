package com.edusync.core.designsystem.UIengine.neumorphism2

import android.graphics.Bitmap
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
import com.edusync.core.designsystem.UIengine.PerformanceTier
import kotlin.math.ceil
import kotlin.math.min

/**
 * Pure Kotlin + Android Canvas **Velvety Soft Dark Neumorphism 2.0 Surface Drawable**.
 *
 * Matches the exact pillowy, seamless, molded-clay softness of Ceramic Light Mode
 * ([com.edusync.core.designsystem.glass.LightNeumorphicDrawable]):
 * - **Full-bounds face geometry**: Cards and pills fill 100% of their XML bounds (no shrunk boxes
 *   or awkward extra padding) while soft Gaussian shadows breathe organically *outside* the face
 *   across the unclipped matte `#262A32` canvas — zero rectangular shadow clipping!
 * - **Whisper-soft translucent specular bevel**: Delicate top-left light sheen (`0x34FFFFFF`)
 *   dissolving to `0x0AFFFFFF` along the sides so cards emerge smoothly out of the dark canvas
 *   instead of looking like flat outlined dark cards.
 * - **Tier-adaptive 60fps rendering**:
 *   - `ULTRA`: Full-resolution native GPU Gaussian `BlurMaskFilter` outer dual-shadows & crisp
 *     clipped inner concave shadows (instant on frame 1, zero downscaling).
 *   - `BALANCED`: Async pre-baked **unclipped outer-halo** Gaussian shadow bitmaps (expanded by
 *     full `bleedPx` so Gaussian tails fade cleanly to 0% alpha) drawn via single bilinear `drawBitmap`.
 *   - `LITE` / `ULTRA_LITE` (and frame-0 while baking): Silky 3-step alpha-feathered outer dual
 *     shadows via [AdaptiveShadowPainter] + soft carved recessed cavity (zero `BlurMaskFilter`,
 *     zero bitmap memory, locked 60fps).
 */
class Neumorph2SurfaceDrawable(
    val style: Style,
    private val cornerRadiusPx: Float,
    private val density: Float
) : Drawable() {

    enum class Style {
        /** Pillowy raised dark slate card with wide unclipped soft Gaussian dual shadows. */
        RAISED,
        /** Deeper hero pedestal with lush studio shadow diffusion & smooth dome gradient. */
        HERO,
        /** Tactile raised pill / circular button that depresses into a soft carved cyan-rimmed cavity. */
        PILL,
        /** Deeply carved concave cavity with creamy soft inner shadows (search, wells, tracks). */
        RECESSED,
        /** Glowing Purple (#5B5CE6) -> Violet -> Pink (#E03E8C) CTA pill or circular orb. */
        NEON_ORB,
        /** Glowing Electric Cyan (#00E5FF -> #26D0CE) CTA pill. */
        CYAN_PILL,
        /** Raised dark circular/pill control encircled by a vibrant Purple -> Pink neon ring. */
        NEON_RING,
        /** Velvety dark slate bottom-sheet surface with whisper-soft top catch-light rim. */
        SHEET
    }

    private var pressedState = false

    /**
     * Kept at `0f` for full-bounds unclipped outer shadows (matches LightNeumorphicDrawable so
     * cards never shrink inside rectangular shadow boxes).
     */
    val shadowInsetPx: Float = 0f

    private val shadowOffsetPx: Float = when (style) {
        Style.HERO -> 6.0f * density
        Style.RAISED -> 4.6f * density
        Style.PILL, Style.NEON_RING -> 3.2f * density
        Style.RECESSED -> 3.6f * density
        Style.NEON_ORB, Style.CYAN_PILL -> 3.6f * density
        Style.SHEET -> 0f
    }

    private val lightBlurPx: Float = when (style) {
        Style.HERO -> 13.5f * density
        Style.RAISED -> 10.5f * density
        Style.PILL, Style.NEON_RING -> 7.5f * density
        Style.RECESSED -> 6.5f * density
        Style.NEON_ORB, Style.CYAN_PILL -> 9.0f * density
        Style.SHEET -> 0f
    }

    private val darkBlurPx: Float = when (style) {
        Style.HERO -> 15.0f * density
        Style.RAISED -> 11.5f * density
        Style.PILL, Style.NEON_RING -> 8.2f * density
        Style.RECESSED -> 7.2f * density
        Style.NEON_ORB, Style.CYAN_PILL -> 10.0f * density
        Style.SHEET -> 0f
    }

    /**
     * Generous outer bleed margin around [faceRect] used exclusively for BALANCED pre-baked
     * outer-halo bitmaps so `offset + 1.5 * blur` fits with room to spare and NEVER clips.
     */
    private val bleedPx: Float = when (style) {
        Style.HERO -> 24f * density
        Style.RAISED -> 19f * density
        Style.PILL, Style.NEON_RING, Style.NEON_ORB, Style.CYAN_PILL -> 14f * density
        Style.RECESSED, Style.SHEET -> 0f
    }

    private val initialCaps = AdaptiveUiEngine.capabilities()
    private var cachedTier: PerformanceTier = initialCaps.tier

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }

    private val lightShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
        color = Neumorph2Tokens.SHADOW_LIGHT
        AdaptiveShadowPainter.configureBlurPaint(this, lightBlurPx, initialCaps)
    }

    private val darkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
        color = Neumorph2Tokens.SHADOW_DARK
        AdaptiveShadowPainter.configureBlurPaint(this, darkBlurPx, initialCaps)
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
        color = if (this@Neumorph2SurfaceDrawable.style == Style.CYAN_PILL) {
            Neumorph2Tokens.CYAN_GLOW
        } else {
            Neumorph2Tokens.NEON_GLOW
        }
        AdaptiveShadowPainter.configureGlowPaint(this, lightBlurPx, initialCaps)
    }

    private val innerDarkStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.INNER_SHADOW_DARK
        this.style = Paint.Style.STROKE
        strokeWidth = 5.6f * density
        if (initialCaps.enableConcaveInnerBlur && darkBlurPx > 0f) {
            maskFilter = BlurMaskFilter(darkBlurPx, BlurMaskFilter.Blur.NORMAL)
        }
    }

    private val innerLightStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.INNER_SHADOW_LIGHT
        this.style = Paint.Style.STROKE
        strokeWidth = 4.6f * density
        if (initialCaps.enableConcaveInnerBlur && lightBlurPx > 0f) {
            maskFilter = BlurMaskFilter(lightBlurPx, BlurMaskFilter.Blur.NORMAL)
        }
    }

    private val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = when (this@Neumorph2SurfaceDrawable.style) {
            Style.NEON_RING -> 2.0f * density
            Style.HERO -> 1.0f * density
            else -> 0.85f * density
        }
    }

    private val recessedRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = 0.9f * density
    }

    private val pressedRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
        color = when (this@Neumorph2SurfaceDrawable.style) {
            Style.PILL -> 0xB800E5FF.toInt()
            else -> 0x8C26D0CE.toInt()
        }
    }

    private val outerRect = RectF()
    private val faceRect = RectF()
    private val shadowHaloRect = RectF()
    private val bevelRect = RectF()
    private val scratchRect = RectF()
    private val clipPath = Path()
    private var resolvedFaceRadius = cornerRadiusPx

    private var raisedShader: LinearGradient? = null
    private var recessedShader: LinearGradient? = null
    private var pressedShader: LinearGradient? = null
    private var neonShader: LinearGradient? = null
    private var cyanShader: LinearGradient? = null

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
        faceRect.set(bounds)
        boundsGeneration++
        pressedBakeRequested = false
        cachedShadowBitmap = null
        cachedConcaveBitmap = null
        cachedPressedBitmap = null
        if (bounds.isEmpty) return

        shadowHaloRect.set(
            faceRect.left - bleedPx,
            faceRect.top - bleedPx,
            faceRect.right + bleedPx,
            faceRect.bottom + bleedPx
        )

        val halfStroke = bevelPaint.strokeWidth * 0.5f
        bevelRect.set(
            faceRect.left + halfStroke,
            faceRect.top + halfStroke,
            faceRect.right - halfStroke,
            faceRect.bottom - halfStroke
        )
        resolvedFaceRadius = min(cornerRadiusPx, min(faceRect.width(), faceRect.height()) / 2f)

        clipPath.reset()
        clipPath.addRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, Path.Direction.CW)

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
        recessedShader = LinearGradient(
            faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
            Neumorph2Tokens.INSET_TOP, Neumorph2Tokens.INSET_BOTTOM,
            Shader.TileMode.CLAMP
        )
        pressedShader = LinearGradient(
            faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
            Neumorph2Tokens.PRESSED_SURFACE, Neumorph2Tokens.INSET_BOTTOM,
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

        recessedRimPaint.shader = LinearGradient(
            faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
            intArrayOf(Neumorph2Tokens.INSET_BEVEL_TOP, 0x00000000, Neumorph2Tokens.INSET_BEVEL_BOTTOM),
            floatArrayOf(0f, 0.48f, 1f),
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
                intArrayOf(Neumorph2Tokens.BEVEL_TOP, 0x00000000),
                floatArrayOf(0f, 0.14f),
                Shader.TileMode.CLAMP
            )
            else -> {
                val topBevel = if (style == Style.HERO) Neumorph2Tokens.HERO_BEVEL_TOP else Neumorph2Tokens.BEVEL_TOP
                LinearGradient(
                    faceRect.left, faceRect.top, faceRect.right, faceRect.bottom,
                    intArrayOf(topBevel, Neumorph2Tokens.BEVEL_MID, Neumorph2Tokens.BEVEL_BOTTOM),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        }

        // Only bake async outer-halo shadow bitmaps on BALANCED tier (ULTRA uses full-res native
        // GPU BlurMaskFilter just like Ceramic Light; LITE/ULTRA_LITE use 3-step zero-blur feather).
        if (AdaptiveUiEngine.capabilities().tier == PerformanceTier.BALANCED) {
            requestBalancedBitmaps(bounds.width(), bounds.height(), boundsGeneration)
        }
    }

    private fun requestBalancedBitmaps(w: Int, h: Int, gen: Int) {
        if (w <= 8 || h <= 8) return
        val haloW = ceil((w + bleedPx * 2f).toDouble()).toInt()
        val haloH = ceil((h + bleedPx * 2f).toDouble()).toInt()
        when (style) {
            Style.HERO, Style.RAISED, Style.PILL, Style.NEON_RING -> {
                cachedShadowBitmap = Neumorph2SoftBlurEngine.getOrBakeExtrudedShadowAsync(
                    widthPx = haloW,
                    heightPx = haloH,
                    faceInsetPx = bleedPx,
                    cornerRadiusPx = resolvedFaceRadius,
                    offsetPx = shadowOffsetPx,
                    blurRadiusPx = darkBlurPx * 0.92f,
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
                    cornerRadiusPx = resolvedFaceRadius,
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
                    widthPx = haloW,
                    heightPx = haloH,
                    faceInsetPx = bleedPx,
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
                    widthPx = haloW,
                    heightPx = haloH,
                    faceInsetPx = bleedPx,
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

    private fun syncLiveCapabilities() {
        val liveCaps = AdaptiveUiEngine.capabilities()
        if (liveCaps.tier == cachedTier) return
        cachedTier = liveCaps.tier
        AdaptiveShadowPainter.configureBlurPaint(lightShadowPaint, lightBlurPx, liveCaps)
        AdaptiveShadowPainter.configureBlurPaint(darkShadowPaint, darkBlurPx, liveCaps)
        AdaptiveShadowPainter.configureGlowPaint(glowPaint, lightBlurPx, liveCaps)
        innerDarkStrokePaint.maskFilter = if (liveCaps.enableConcaveInnerBlur && darkBlurPx > 0f) {
            BlurMaskFilter(darkBlurPx, BlurMaskFilter.Blur.NORMAL)
        } else null
        innerLightStrokePaint.maskFilter = if (liveCaps.enableConcaveInnerBlur && lightBlurPx > 0f) {
            BlurMaskFilter(lightBlurPx, BlurMaskFilter.Blur.NORMAL)
        } else null

        if (liveCaps.tier == PerformanceTier.BALANCED && !outerRect.isEmpty) {
            requestBalancedBitmaps(outerRect.width().toInt(), outerRect.height().toInt(), boundsGeneration)
        } else if (liveCaps.tier != PerformanceTier.BALANCED) {
            cachedShadowBitmap = null
            cachedConcaveBitmap = null
            cachedPressedBitmap = null
            pressedBakeRequested = false
        }
    }

    override fun draw(canvas: Canvas) {
        if (faceRect.isEmpty) return
        syncLiveCapabilities()
        val liveCaps = AdaptiveUiEngine.capabilities()

        when (style) {
            Style.SHEET -> {
                surfacePaint.shader = raisedShader
                canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)
                canvas.drawRoundRect(bevelRect, resolvedFaceRadius, resolvedFaceRadius, bevelPaint)
                return
            }
            Style.RECESSED -> {
                drawConcaveWell(canvas, isPressedVariant = false, liveCaps = liveCaps)
                return
            }
            Style.NEON_ORB -> {
                drawVibrantButton(canvas, neonShader, liveCaps)
                return
            }
            Style.CYAN_PILL -> {
                drawVibrantButton(canvas, cyanShader, liveCaps)
                return
            }
            else -> Unit
        }

        if (pressedState) {
            drawConcaveWell(canvas, isPressedVariant = true, liveCaps = liveCaps)
            return
        }

        // 1. Creamy Unclipped Soft Dual Shadows (bleeding organically outside faceRect!)
        val balancedBmp = if (liveCaps.tier == PerformanceTier.BALANCED) cachedShadowBitmap else null
        if (balancedBmp != null && !balancedBmp.isRecycled) {
            canvas.drawBitmap(balancedBmp, null, shadowHaloRect, bitmapPaint)
        } else {
            // ULTRA uses full-resolution GPU BlurMaskFilter (identical softness to Ceramic Light);
            // LITE / ULTRA_LITE (and frame-0 while BALANCED bakes) use silky 3-step feathered layers.
            AdaptiveShadowPainter.drawDualRaisedShadow(
                canvas = canvas,
                bounds = faceRect,
                scratchRect = scratchRect,
                radius = resolvedFaceRadius,
                offsetPx = shadowOffsetPx,
                lightPaint = lightShadowPaint,
                darkPaint = darkShadowPaint,
                caps = liveCaps
            )
        }

        // 2. Pillowy Molded Soft-Slate Convex Surface (#2E333E -> #262A32 -> #1F232A)
        surfacePaint.shader = raisedShader
        canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)

        // 3. Whisper-Soft Translucent Specular Rim Bevel (melts organically into the canvas)
        canvas.drawRoundRect(bevelRect, resolvedFaceRadius, resolvedFaceRadius, bevelPaint)
    }

    private fun drawVibrantButton(
        canvas: Canvas,
        shader: LinearGradient?,
        liveCaps: com.edusync.core.designsystem.UIengine.RenderCapabilities
    ) {
        if (!pressedState) {
            val balancedBmp = if (liveCaps.tier == PerformanceTier.BALANCED) cachedShadowBitmap else null
            if (balancedBmp != null && !balancedBmp.isRecycled) {
                canvas.drawBitmap(balancedBmp, null, shadowHaloRect, bitmapPaint)
            } else {
                scratchRect.set(faceRect)
                scratchRect.offset(shadowOffsetPx * 0.65f, shadowOffsetPx * 0.85f)
                canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, darkShadowPaint)
                scratchRect.set(faceRect)
                scratchRect.offset(0f, shadowOffsetPx * 0.35f)
                AdaptiveShadowPainter.drawSoftGlow(
                    canvas = canvas,
                    glowRect = scratchRect,
                    radius = resolvedFaceRadius,
                    glowPaint = glowPaint,
                    alphaScale = 190,
                    density = density,
                    caps = liveCaps
                )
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

    private fun drawConcaveWell(
        canvas: Canvas,
        isPressedVariant: Boolean,
        liveCaps: com.edusync.core.designsystem.UIengine.RenderCapabilities
    ) {
        if (liveCaps.enableConcaveInnerBlur) {
            // ULTRA: Native full-resolution clipped concave inner dual-shadow (identical to Ceramic Light!)
            surfacePaint.shader = if (isPressedVariant) pressedShader else recessedShader
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)

            val depth = if (isPressedVariant) shadowOffsetPx * 0.85f else shadowOffsetPx * 1.08f
            // Top-left deep carved velvet shadow
            scratchRect.set(
                faceRect.left - depth,
                faceRect.top - depth,
                faceRect.right + depth * 1.65f,
                faceRect.bottom + depth * 1.65f
            )
            canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, innerDarkStrokePaint)

            // Bottom-right soft cool-slate bounce light
            scratchRect.set(
                faceRect.left - depth * 1.65f,
                faceRect.top - depth * 1.65f,
                faceRect.right + depth,
                faceRect.bottom + depth
            )
            canvas.drawRoundRect(scratchRect, resolvedFaceRadius, resolvedFaceRadius, innerLightStrokePaint)
            canvas.restore()
        } else {
            // BALANCED uses pre-baked soft Gaussian concave bitmap; LITE/ULTRA_LITE use fast concave gradient
            var bmp = if (isPressedVariant) cachedPressedBitmap else cachedConcaveBitmap
            if (isPressedVariant && liveCaps.tier == PerformanceTier.BALANCED &&
                bmp == null && !pressedBakeRequested && faceRect.width() > 8f && faceRect.height() > 8f
            ) {
                pressedBakeRequested = true
                val gen = boundsGeneration
                bmp = Neumorph2SoftBlurEngine.getOrBakeConcaveWellAsync(
                    widthPx = faceRect.width().toInt(),
                    heightPx = faceRect.height().toInt(),
                    cornerRadiusPx = resolvedFaceRadius,
                    depthPx = 3.8f * density,
                    blurRadiusPx = 5.4f * density,
                    wellTopColor = Neumorph2Tokens.PRESSED_SURFACE,
                    wellBottomColor = Neumorph2Tokens.INSET_BOTTOM,
                    innerDarkColor = Neumorph2Tokens.INNER_SHADOW_DARK,
                    innerLightColor = Neumorph2Tokens.INNER_SHADOW_LIGHT
                ) { baked ->
                    if (boundsGeneration == gen) {
                        cachedPressedBitmap = baked
                        if (pressedState) invalidateSelf()
                    }
                }
                cachedPressedBitmap = bmp
            }

            if (bmp != null && !bmp.isRecycled) {
                canvas.drawBitmap(bmp, null, faceRect, bitmapPaint)
            } else {
                surfacePaint.shader = if (isPressedVariant) pressedShader else recessedShader
                canvas.drawRoundRect(faceRect, resolvedFaceRadius, resolvedFaceRadius, surfacePaint)
            }
        }

        canvas.drawRoundRect(
            bevelRect,
            resolvedFaceRadius,
            resolvedFaceRadius,
            if (isPressedVariant) pressedRimPaint else recessedRimPaint
        )
    }

    override fun setAlpha(alpha: Int) {
        bitmapPaint.alpha = alpha
        surfacePaint.alpha = alpha
        lightShadowPaint.alpha = alpha
        darkShadowPaint.alpha = alpha
        glowPaint.alpha = alpha
        bevelPaint.alpha = alpha
        recessedRimPaint.alpha = alpha
        pressedRimPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        surfacePaint.colorFilter = colorFilter
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
