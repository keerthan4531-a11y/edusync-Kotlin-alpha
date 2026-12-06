package com.edusync.core.designsystem.glass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import com.edusync.core.designsystem.DesignTokens.CeramicLight
import com.edusync.core.designsystem.DesignTokens.ObsidianDark
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveShadowPainter
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import java.util.Random
import kotlin.math.min

/**
 * Unified 2026 Material Surface View supporting all 3 EduSync flagship rendering engines:
 * 1. iOS 26 Liquid Glass: Live RenderNode backdrop blur (1.5x saturation) + AGSL edge refraction
 *    + 7-band chromatic dispersion + tilt-reactive dynamic specular highlight rim.
 * 2. Ceramic Light Neumorphism 2.0: Zero-allocation Gaussian dual-shadow porcelain surface
 *    with crisp 0.85dp top-left specular bevel.
 * 3. Obsidian Dark Neumorphism 2.0: Velvet matte #1B1E26 dual-shadow surface with subtle rim bevel.
 */
class GlassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val density = resources.displayMetrics.density
    private val cornerRadiusPx: Float
    private var tintColor: Int
    private var liquidEnabled: Boolean
    private var onGlass: Boolean
    private val fadeBottomPx: Int

    private val tintPaint = Paint()
    private val noisePaint = Paint()
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fadePaint = Paint()
    private val barSheenPaint = Paint()
    private val rimRect = RectF()
    private val rimStrokeRect = RectF()
    private val bevelRect = RectF()
    private val loc = IntArray(2)
    private val sourceLoc = IntArray(2)

    private val caps get() = AdaptiveUiEngine.capabilities(context)

    // Cached zero-allocation Neumorphism 2.0 paints (tier-calibrated)
    private val neuBlur = 9.5f * density
    private val neuOffset = 4.0f * density
    private val neuLightShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val neuDarkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val neuSurfacePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val neuBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.85f * density
    }
    private val neuShadowRect = RectF()

    private var recordedX = Int.MIN_VALUE
    private var recordedY = Int.MIN_VALUE
    private var effectW = 0
    private var effectH = 0
    private var blurDp = BLUR_DP
    private var backdropFraction = 1f
    private var specularAngleRad = Math.toRadians(HIGHLIGHT_ANGLE.toDouble()).toFloat()

    private var source: GlassSource? = null
    private var node: RenderNode? = null
    private var lensShader: Any? = null
    private var highlightShader: Any? = null

    private var sourceRedrawPending = false

    private val onSourceContentDrawn = Runnable {
        if (!sourceRedrawPending &&
            isAttachedToWindow &&
            visibility == VISIBLE &&
            ThemeManager.isLiquidGlass(context)
        ) {
            sourceRedrawPending = true
            postInvalidateOnAnimation()
        }
    }

    private val onSourceScroll = Runnable {
        if (isAttachedToWindow &&
            visibility == VISIBLE &&
            ThemeManager.isLiquidGlass(context)
        ) {
            invalidate()
        }
    }

    private val trackPosition = ViewTreeObserver.OnPreDrawListener {
        if (source != null && hasMoved()) {
            invalidate()
        }
        true
    }

    private val tiltListener = SpecularTiltController.Listener { angleRad ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            liquidEnabled &&
            ThemeManager.isLiquidGlass(context)
        ) {
            specularAngleRad = angleRad
            (highlightShader as? RuntimeShader)?.let { shader ->
                shader.setFloatUniform("angle", angleRad)
                invalidate()
            }
        }
    }

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.GlassView)
        cornerRadiusPx = a.getDimension(R.styleable.GlassView_glassCornerRadius, 24f * density)
        tintColor = a.getColor(R.styleable.GlassView_glassTint, 0x66121212)
        liquidEnabled = a.getBoolean(R.styleable.GlassView_glassLiquid, true)
        onGlass = a.getBoolean(R.styleable.GlassView_glassOnGlass, false)
        fadeBottomPx = a.getDimensionPixelSize(R.styleable.GlassView_glassFadeBottom, 0)
        a.recycle()

        fadePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)

        setWillNotDraw(false)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius(view.width, view.height))
            }
        }
        // Only clip to outline in Liquid Glass mode; Neumorphism needs dual shadows to bleed cleanly
        clipToOutline = ThemeManager.isLiquidGlass(context)

        val initialCaps = caps
        if (initialCaps.enableGlassNoise) {
            noisePaint.shader = BitmapShader(noise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            noisePaint.alpha = NOISE_ALPHA
        }

        rimPaint.style = Paint.Style.STROKE
        rimPaint.strokeWidth = density
        if (initialCaps.enableNeumorphicBlurShadow) {
            rimPaint.maskFilter = BlurMaskFilter(0.25f * density, BlurMaskFilter.Blur.NORMAL)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            rimPaint.blendMode = BlendMode.PLUS
        }
    }

    fun setSource(glassSource: GlassSource?) {
        if (source === glassSource) return
        source?.removeContentDrawListener(onSourceContentDrawn)
        source?.removeScrollSyncListener(onSourceScroll)
        source = glassSource
        if (glassSource != null && glassSource.node != null && node == null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && caps.enableLiveBackdropBlur
        ) {
            node = RenderNode("EduSync glass")
        }
        if (isAttachedToWindow && caps.enableLiveBackdropBlur) {
            glassSource?.addContentDrawListener(onSourceContentDrawn)
            glassSource?.addScrollSyncListener(onSourceScroll)
        }
        recordedX = Int.MIN_VALUE
        invalidate()
    }

    fun setTint(tint: Int) {
        if (tintColor != tint) {
            tintColor = tint
            invalidate()
        }
    }

    /**
     * Smoothly morphs live frosted backdrop intensity (`0f` matte/clear -> `1f` full liquid frost)
     * using GPU RenderNode alpha with zero shader rebuild cost.
     */
    fun setBackdropFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        if (kotlin.math.abs(backdropFraction - clamped) > 0.005f) {
            backdropFraction = clamped
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val currentCaps = caps
        if (currentCaps.enableLiveBackdropBlur) {
            viewTreeObserver.addOnPreDrawListener(trackPosition)
            source?.addContentDrawListener(onSourceContentDrawn)
            source?.addScrollSyncListener(onSourceScroll)
        }
        if (liquidEnabled && currentCaps.enableTiltSpecular && ThemeManager.isLiquidGlass(context)) {
            SpecularTiltController.register(context, tiltListener)
        }
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(trackPosition)
        source?.removeContentDrawListener(onSourceContentDrawn)
        source?.removeScrollSyncListener(onSourceScroll)
        sourceRedrawPending = false
        SpecularTiltController.unregister(tiltListener)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rimRect.set(0f, 0f, w.toFloat(), h.toFloat())
        val halfRim = rimPaint.strokeWidth * 0.5f
        rimStrokeRect.set(halfRim, halfRim, (w - halfRim).coerceAtLeast(halfRim), (h - halfRim).coerceAtLeast(halfRim))
        val halfBevel = neuBevelPaint.strokeWidth * 0.5f
        bevelRect.set(halfBevel, halfBevel, w - halfBevel, h - halfBevel)
        val r = radius(w, h)

        if (w > 0 && h > 0) {
            configureNeumorphicPaints(w.toFloat(), h.toFloat())
            barSheenPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(0x16FFFFFF, 0x05FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && w > 0 && h > 0) {
            val shader = (highlightShader as? RuntimeShader) ?: RuntimeShader(HIGHLIGHT_AGSL).also {
                it.setColorUniform("color", 0xA6FFFFFF.toInt())
                it.setFloatUniform("angle", specularAngleRad)
                it.setFloatUniform("falloff", 1.2f)
                highlightShader = it
            }
            shader.setFloatUniform("size", w.toFloat(), h.toFloat())
            shader.setFloatUniform("radius", r)
            rimPaint.shader = shader
        } else if (h > 0) {
            rimPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(0x88FFFFFF.toInt(), 0x1AFFFFFF, 0x0AFFFFFF, 0x3AFFFFFF),
                floatArrayOf(0f, 0.35f, 0.7f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        if (fadeBottomPx > 0 && h > fadeBottomPx) {
            fadePaint.shader = LinearGradient(
                0f, (h - fadeBottomPx).toFloat(), 0f, h.toFloat(),
                0xFF000000.toInt(), 0x00000000, Shader.TileMode.CLAMP
            )
        }
    }

    private fun configureNeumorphicPaints(w: Float, h: Float) {
        val currentCaps = caps
        AdaptiveShadowPainter.configureBlurPaint(neuLightShadowPaint, neuBlur, currentCaps)
        AdaptiveShadowPainter.configureBlurPaint(neuDarkShadowPaint, neuBlur, currentCaps)
        if (ThemeManager.isLightNeumorphism(context)) {
            neuLightShadowPaint.color = CeramicLight.SHADOW_LIGHT
            neuDarkShadowPaint.color = CeramicLight.SHADOW_DARK
            neuSurfacePaint.shader = LinearGradient(
                0f, 0f, w, h,
                CeramicLight.SURFACE_TOP, CeramicLight.SURFACE_BOTTOM,
                Shader.TileMode.CLAMP
            )
            neuBevelPaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(CeramicLight.BEVEL_TOP, 0x26FFFFFF, CeramicLight.BEVEL_BOTTOM),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        } else if (ThemeManager.isDarkNeumorphism(context)) {
            neuBevelPaint.strokeWidth = 1.0f * density
            neuLightShadowPaint.color = ObsidianDark.SHADOW_LIGHT
            neuDarkShadowPaint.color = ObsidianDark.SHADOW_DARK
            neuSurfacePaint.shader = LinearGradient(
                0f, 0f, w, h,
                ObsidianDark.SURFACE_TOP, ObsidianDark.SURFACE_BOTTOM,
                Shader.TileMode.CLAMP
            )
            neuBevelPaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(ObsidianDark.BEVEL_TOP, 0x08FFFFFF, ObsidianDark.BEVEL_BOTTOM),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        sourceRedrawPending = false
        val isLightNeu = ThemeManager.isLightNeumorphism(context)
        val isDarkNeu = ThemeManager.isDarkNeumorphism(context)
        if (isLightNeu || isDarkNeu) {
            drawNeumorphicSurface(canvas, isLightNeu)
            super.onDraw(canvas)
            return
        }

        val currentCaps = caps
        val hwNode = node
        val src = source
        val live = currentCaps.enableLiveBackdropBlur &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            hwNode != null && src != null && src.node != null &&
            canvas.isHardwareAccelerated && width > 0 && height > 0

        val useFadeLayer = fadeBottomPx > 0 && currentCaps.enableSaveLayerFade
        val faded = if (useFadeLayer) canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null) else -1
        if (live && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (backdropFraction > 0.01f) {
                drawBackdrop(canvas, hwNode!!, src!!)
            }
            tintPaint.color = tintColor
        } else if (onGlass) {
            tintPaint.color = tintColor
        } else if (fadeBottomPx > 0) {
            tintPaint.color = tintColor
        } else {
            tintPaint.color = (tintColor and 0x00FFFFFF) or (FALLBACK_ALPHA shl 24)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tintPaint)

        if (liquidEnabled) {
            if (currentCaps.enableGlassNoise && noisePaint.shader != null) {
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), noisePaint)
            }
            val r = min(radius(width, height), min(rimStrokeRect.width(), rimStrokeRect.height()) / 2f)
                .coerceAtLeast(0f)
            canvas.drawRoundRect(rimStrokeRect, r, r, rimPaint)
        } else if (fadeBottomPx > 0 && backdropFraction > 0.05f && barSheenPaint.shader != null) {
            barSheenPaint.alpha = (backdropFraction * 255f).toInt().coerceIn(0, 255)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), barSheenPaint)
        }
        if (faded >= 0) {
            canvas.drawRect(0f, (height - fadeBottomPx).toFloat(), width.toFloat(), height.toFloat(), fadePaint)
            canvas.restoreToCount(faded)
        }
        super.onDraw(canvas)
    }

    private fun drawNeumorphicSurface(canvas: Canvas, isLightNeu: Boolean) {
        if (clipToOutline) clipToOutline = false
        val currentCaps = caps
        val useFadeLayer = fadeBottomPx > 0 && currentCaps.enableSaveLayerFade
        val faded = if (useFadeLayer) canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null) else -1
        val r = if (liquidEnabled) radius(width, height) else 0f
        if (r > 0f) {
            (parent as? ViewGroup)?.let { p ->
                if (ThemeManager.canUnclipForShadowBleed(p)) {
                    p.clipChildren = false
                    p.clipToPadding = false
                }
            }
            AdaptiveShadowPainter.drawDualRaisedShadow(
                canvas = canvas,
                bounds = rimRect,
                scratchRect = neuShadowRect,
                radius = r,
                offsetPx = neuOffset,
                lightPaint = neuLightShadowPaint,
                darkPaint = neuDarkShadowPaint,
                caps = currentCaps
            )

            // Sculpted convex surface + crisp Neumorphism 2.0 bevel
            canvas.drawRoundRect(rimRect, r, r, neuSurfacePaint)
            canvas.drawRoundRect(bevelRect, r, r, neuBevelPaint)
        } else {
            tintPaint.color = if (isLightNeu) CeramicLight.CANVAS else ObsidianDark.CANVAS
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tintPaint)
        }
        if (faded >= 0) {
            canvas.drawRect(0f, (height - fadeBottomPx).toFloat(), width.toFloat(), height.toFloat(), fadePaint)
            canvas.restoreToCount(faded)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun drawBackdrop(canvas: Canvas, hwNode: RenderNode, src: GlassSource) {
        hasMoved()
        recordedX = loc[0] - sourceLoc[0]
        recordedY = loc[1] - sourceLoc[1]
        val w = width
        val h = height
        hwNode.setPosition(0, 0, w, h)
        hwNode.alpha = backdropFraction
        if (w != effectW || h != effectH) {
            effectW = w
            effectH = h
            hwNode.setRenderEffect(effect(w, h))
        }
        val recording = hwNode.beginRecording()
        recording.translate(-recordedX.toFloat(), -recordedY.toFloat())
        src.background?.draw(recording)
        src.node?.let { recording.drawRenderNode(it) }
        hwNode.endRecording()
        canvas.drawRenderNode(hwNode)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun effect(w: Int, h: Int): RenderEffect {
        val blur = blurDp * density
        val saturate = ColorMatrix().apply { setSaturation(SATURATION) }
        val frost = RenderEffect.createBlurEffect(
            blur, blur,
            RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(saturate)),
            Shader.TileMode.CLAMP
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !liquidEnabled || !caps.enableAgslRefraction) {
            return frost
        }
        val lens = (lensShader as? RuntimeShader) ?: RuntimeShader(REFRACTION_AGSL).also { lensShader = it }
        lens.setFloatUniform("size", w.toFloat(), h.toFloat())
        lens.setFloatUniform("radius", radius(w, h))
        lens.setFloatUniform("refractionHeight", REFRACTION_HEIGHT_DP * density)
        lens.setFloatUniform("refractionAmount", -REFRACTION_AMOUNT_DP * density)
        lens.setFloatUniform("depthEffect", 1f)
        lens.setFloatUniform("chromaticAberration", 1f)
        return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(lens, "content"), frost)
    }

    fun corner(): Float = radius(width, height)

    private fun radius(w: Int, h: Int): Float = min(cornerRadiusPx, min(w, h) / 2f)

    private fun hasMoved(): Boolean {
        val src = source ?: return false
        getLocationInWindow(loc)
        src.getLocationInWindow(sourceLoc)
        return loc[0] - sourceLoc[0] != recordedX || loc[1] - sourceLoc[1] != recordedY
    }

    companion object {
        private const val BLUR_DP = 12f
        private const val SATURATION = 1.65f
        private const val REFRACTION_HEIGHT_DP = 26f
        private const val REFRACTION_AMOUNT_DP = 24f
        private const val HIGHLIGHT_ANGLE = 45f
        private const val NOISE_ALPHA = 8
        private const val FALLBACK_ALPHA = 0xD4

        private var sNoise: Bitmap? = null

        private fun noise(): Bitmap {
            sNoise?.let { return it }
            val size = 96
            val px = IntArray(size * size)
            val random = Random(7)
            for (i in px.indices) {
                val v = random.nextInt(256)
                px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
            return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888).also { sNoise = it }
        }

        private const val ROUNDED_RECT_SDF =
            "float sdRoundedRect(float2 coord, float2 halfSize, float radius) {\n" +
                "    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));\n" +
                "    float outside = length(max(cornerCoord, 0.0)) - radius;\n" +
                "    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);\n" +
                "    return outside + inside;\n" +
                "}\n" +
                "float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {\n" +
                "    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));\n" +
                "    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {\n" +
                "        return sign(coord) * normalize(max(cornerCoord, 0.0));\n" +
                "    } else {\n" +
                "        float gradX = step(cornerCoord.y, cornerCoord.x);\n" +
                "        return sign(coord) * float2(gradX, 1.0 - gradX);\n" +
                "    }\n" +
                "}\n"

        fun rim(
            cornerPx: Float,
            density: Float,
            enableBlur: Boolean = AdaptiveUiEngine.capabilities().enableNeumorphicBlurShadow
        ): android.graphics.drawable.Drawable {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = density
                if (enableBlur) {
                    maskFilter = BlurMaskFilter(0.25f * density, BlurMaskFilter.Blur.NORMAL)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    blendMode = BlendMode.PLUS
                }
            }
            val rect = RectF()
            var drawRadius = 0f
            return object : android.graphics.drawable.Drawable() {
                override fun onBoundsChange(bounds: android.graphics.Rect) {
                    if (bounds.isEmpty) {
                        rect.setEmpty()
                        drawRadius = 0f
                        paint.shader = null
                        return
                    }
                    val half = paint.strokeWidth * 0.5f
                    rect.set(
                        bounds.left + half,
                        bounds.top + half,
                        bounds.right - half,
                        bounds.bottom - half
                    )
                    val w = bounds.width()
                    val h = bounds.height()
                    val r = min(cornerPx, min(rect.width(), rect.height()) / 2f).coerceAtLeast(0f)
                    drawRadius = r
                    paint.shader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        RuntimeShader(HIGHLIGHT_AGSL).apply {
                            setColorUniform("color", 0x9EFFFFFF.toInt())
                            setFloatUniform("angle", Math.toRadians(HIGHLIGHT_ANGLE.toDouble()).toFloat())
                            setFloatUniform("falloff", 1.25f)
                            setFloatUniform("size", w.toFloat(), h.toFloat())
                            setFloatUniform("radius", r)
                        }
                    } else {
                        LinearGradient(
                            0f, 0f, 0f, h.toFloat(),
                            intArrayOf(0x80FFFFFF.toInt(), 0x1AFFFFFF, 0x0AFFFFFF, 0x34FFFFFF),
                            floatArrayOf(0f, 0.32f, 0.72f, 1f),
                            Shader.TileMode.CLAMP
                        )
                    }
                }

                override fun draw(canvas: Canvas) {
                    if (paint.shader != null && !rect.isEmpty) {
                        canvas.drawRoundRect(rect, drawRadius, drawRadius, paint)
                    }
                }

                override fun setAlpha(alpha: Int) {
                    paint.alpha = alpha
                }

                override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
                    paint.colorFilter = colorFilter
                }

                @Suppress("OVERRIDE_DEPRECATION")
                override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
            }
        }

        const val REFRACTION_AGSL =
            "uniform shader content;\n" +
                "uniform float2 size;\n" +
                "uniform float radius;\n" +
                "uniform float refractionHeight;\n" +
                "uniform float refractionAmount;\n" +
                "uniform float depthEffect;\n" +
                "uniform float chromaticAberration;\n" +
                ROUNDED_RECT_SDF +
                "float circleMap(float x) {\n" +
                "    return 1.0 - sqrt(1.0 - x * x);\n" +
                "}\n" +
                "half4 main(float2 coord) {\n" +
                "    float2 halfSize = size * 0.5;\n" +
                "    float2 centeredCoord = coord - halfSize;\n" +
                "    float sd = sdRoundedRect(centeredCoord, halfSize, radius);\n" +
                "    if (-sd >= refractionHeight) {\n" +
                "        return content.eval(coord);\n" +
                "    }\n" +
                "    sd = min(sd, 0.0);\n" +
                "    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;\n" +
                "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n" +
                "    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));\n" +
                "    float2 refractedCoord = coord + d * grad;\n" +
                "    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));\n" +
                "    float2 dispersedCoord = d * grad * dispersionIntensity;\n" +
                "    half4 color = half4(0.0);\n" +
                "    half4 red = content.eval(refractedCoord + dispersedCoord);\n" +
                "    color.r += red.r / 3.5; color.a += red.a / 7.0;\n" +
                "    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));\n" +
                "    color.r += orange.r / 3.5; color.g += orange.g / 7.0; color.a += orange.a / 7.0;\n" +
                "    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));\n" +
                "    color.r += yellow.r / 3.5; color.g += yellow.g / 3.5; color.a += yellow.a / 7.0;\n" +
                "    half4 green = content.eval(refractedCoord);\n" +
                "    color.g += green.g / 3.5; color.a += green.a / 7.0;\n" +
                "    half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));\n" +
                "    color.g += cyan.g / 3.5; color.b += cyan.b / 3.0; color.a += cyan.a / 7.0;\n" +
                "    half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));\n" +
                "    color.b += blue.b / 3.0; color.a += blue.a / 7.0;\n" +
                "    half4 purple = content.eval(refractedCoord - dispersedCoord);\n" +
                "    color.r += purple.r / 7.0; color.b += purple.b / 3.0; color.a += purple.a / 7.0;\n" +
                "    return color;\n" +
                "}\n"

        private const val HIGHLIGHT_AGSL =
            "uniform float2 size;\n" +
                "uniform float radius;\n" +
                "layout(color) uniform half4 color;\n" +
                "uniform float angle;\n" +
                "uniform float falloff;\n" +
                ROUNDED_RECT_SDF +
                "half4 main(float2 coord) {\n" +
                "    float2 halfSize = size * 0.5;\n" +
                "    float2 centeredCoord = coord - halfSize;\n" +
                "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));\n" +
                "    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);\n" +
                "    float2 normal = float2(cos(angle), sin(angle));\n" +
                "    float d = dot(grad, normal);\n" +
                "    float intensity = pow(abs(d), falloff);\n" +
                "    return color * intensity;\n" +
                "}\n"
    }
}
