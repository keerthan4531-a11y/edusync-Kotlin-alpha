package com.edusync.core.designsystem.UIengine.neumorphism2

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import kotlin.math.min

/**
 * Pure Kotlin + Canvas **Dark Neumorphism 2.0 Circular Radial Gauge** (`14 Km`, `9.2 Good`, `78%`).
 *
 * Uses [Neumorph2SoftBlurEngine] pre-baked soft Gaussian shadows so BOTH the outer extruded
 * circular housing AND the raised inner `#22252A` center hub cast silky soft 3D shadows on
 * EVERY Android device (ULTRA, BALANCED, and 2GB RAM LITE) at locked 60fps!
 */
class Neumorph2RadialGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val caps get() = AdaptiveUiEngine.capabilities(context)

    private var progressFraction = 0.78f
    private var valueLabel = "78%"
    private var unitLabel = "Mastery"
    private var arcStrokePx = 11.0f * density
    private var useCyanAccent = false
    private var animator: ValueAnimator? = null

    private val fullRect = RectF()
    private val hubShadowRect = RectF()
    private val arcRect = RectF()
    private val sweepMatrix = Matrix()

    private var cx = 0f
    private var cy = 0f
    private var outerRadius = 0f
    private var innerDialRadius = 0f
    private var cachedOuterShadow: Bitmap? = null
    private var cachedHubShadow: Bitmap? = null

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val circleLightShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neumorph2Tokens.SHADOW_LIGHT
        com.edusync.core.designsystem.UIengine.AdaptiveShadowPainter.configureBlurPaint(this, 11.5f * density, caps)
    }
    private val circleDarkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neumorph2Tokens.SHADOW_DARK
        com.edusync.core.designsystem.UIengine.AdaptiveShadowPainter.configureBlurPaint(this, 13.0f * density, caps)
    }
    private val baseDiskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outerBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.9f * density
    }
    private val trenchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Neumorph2Tokens.INSET_TOP
    }
    private val trenchInnerShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.0f * density
        color = Neumorph2Tokens.SHADOW_DARK
    }
    private val trenchRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
        color = Neumorph2Tokens.INSET_LIP
    }
    private val innerDialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val innerDialBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
    }
    private val arcGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val valueTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.TEXT_PRIMARY
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val unitTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.TEXT_SECONDARY
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    init {
        if (attrs != null) {
            val a = context.obtainStyledAttributes(attrs, R.styleable.Neumorph2RadialGaugeView)
            progressFraction = a.getFloat(R.styleable.Neumorph2RadialGaugeView_neu2GaugeProgress, 0.78f)
                .coerceIn(0f, 1f)
            a.getString(R.styleable.Neumorph2RadialGaugeView_neu2GaugeValueText)?.let { valueLabel = it }
            a.getString(R.styleable.Neumorph2RadialGaugeView_neu2GaugeUnitText)?.let { unitLabel = it }
            arcStrokePx = a.getDimension(
                R.styleable.Neumorph2RadialGaugeView_neu2GaugeStrokeWidth,
                11.0f * density
            )
            a.recycle()
        }
        if (caps.enableXpRingGlow) {
            arcGlowPaint.maskFilter = BlurMaskFilter(7f * density, BlurMaskFilter.Blur.NORMAL)
        }
    }

    fun setCyanAccent(enabled: Boolean) {
        if (useCyanAccent == enabled) return
        useCyanAccent = enabled
        updateArcShader()
        invalidate()
    }

    fun setMetric(value: String, unit: String, progress: Float, animate: Boolean = true) {
        valueLabel = value
        unitLabel = unit
        setProgress(progress, animate)
    }

    fun setProgress(target: Float, animate: Boolean = true) {
        val clamped = target.coerceIn(0f, 1f)
        animator?.cancel()
        if (!animate) {
            progressFraction = clamped
            invalidate()
            return
        }
        val start = progressFraction
        val durationMs = (640L * caps.animationDurationScale).toLong().coerceAtLeast(180L)
        animator = ValueAnimator.ofFloat(start, clamped).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator(2.1f)
            addUpdateListener {
                progressFraction = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun updateArcShader() {
        if (outerRadius <= 0f) return
        val sweep = if (useCyanAccent) {
            SweepGradient(
                cx, cy,
                intArrayOf(Neumorph2Tokens.CYAN_DEEP, Neumorph2Tokens.CYAN_BRIGHT, Neumorph2Tokens.CYAN_ELECTRIC, Neumorph2Tokens.CYAN_DEEP),
                floatArrayOf(0f, 0.45f, 0.80f, 1f)
            )
        } else {
            SweepGradient(
                cx, cy,
                Neumorph2Tokens.NEON_GAUGE_SWEEP_COLORS,
                Neumorph2Tokens.NEON_GAUGE_SWEEP_POSITIONS
            )
        }
        sweepMatrix.setRotate(135f, cx, cy)
        sweep.setLocalMatrix(sweepMatrix)
        arcPaint.shader = sweep
        arcGlowPaint.shader = sweep
        arcGlowPaint.alpha = 160
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cachedOuterShadow = null
        cachedHubShadow = null
        if (w <= 0 || h <= 0) return

        val size = min(w, h).toFloat()
        val shadowMargin = 10.5f * density
        cx = w / 2f
        cy = h / 2f
        fullRect.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
        outerRadius = ((size / 2f) - shadowMargin).coerceAtLeast(16f * density)

        val stroke = min(arcStrokePx, outerRadius * 0.25f).coerceAtLeast(6.5f * density)
        arcPaint.strokeWidth = stroke
        arcGlowPaint.strokeWidth = stroke * 1.44f
        trenchPaint.strokeWidth = stroke * 1.32f

        val arcRadius = outerRadius - stroke * 0.72f
        arcRect.set(cx - arcRadius, cy - arcRadius, cx + arcRadius, cy + arcRadius)
        innerDialRadius = (arcRadius - stroke * 0.64f).coerceAtLeast(outerRadius * 0.48f)

        // Pre-bake silky soft Gaussian shadows for outer housing & inner hub
        val sqSize = size.toInt()
        cachedOuterShadow = Neumorph2SoftBlurEngine.getOrBakeExtrudedShadow(
            widthPx = sqSize,
            heightPx = sqSize,
            faceInsetPx = shadowMargin,
            cornerRadiusPx = outerRadius,
            offsetPx = 5.4f * density,
            blurRadiusPx = 9.0f * density,
            lightColor = Neumorph2Tokens.SHADOW_LIGHT,
            darkColor = Neumorph2Tokens.SHADOW_DARK
        )

        val hubBoxHalf = innerDialRadius + 6f * density
        hubShadowRect.set(cx - hubBoxHalf, cy - hubBoxHalf, cx + hubBoxHalf, cy + hubBoxHalf)
        val hubSize = (hubBoxHalf * 2f).toInt()
        cachedHubShadow = Neumorph2SoftBlurEngine.getOrBakeExtrudedShadow(
            widthPx = hubSize,
            heightPx = hubSize,
            faceInsetPx = 6f * density,
            cornerRadiusPx = innerDialRadius,
            offsetPx = 3.2f * density,
            blurRadiusPx = 5.4f * density,
            lightColor = Neumorph2Tokens.SHADOW_LIGHT_MID,
            darkColor = Neumorph2Tokens.SHADOW_DARK
        )

        baseDiskPaint.shader = LinearGradient(
            cx - outerRadius, cy - outerRadius, cx + outerRadius, cy + outerRadius,
            Neumorph2Tokens.SURFACE_TOP, Neumorph2Tokens.SURFACE_BOTTOM,
            Shader.TileMode.CLAMP
        )
        outerBevelPaint.shader = LinearGradient(
            cx - outerRadius, cy - outerRadius, cx + outerRadius, cy + outerRadius,
            intArrayOf(Neumorph2Tokens.BEVEL_TOP, Neumorph2Tokens.BEVEL_MID, Neumorph2Tokens.BEVEL_BOTTOM),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        innerDialPaint.shader = LinearGradient(
            cx - innerDialRadius, cy - innerDialRadius, cx + innerDialRadius, cy + innerDialRadius,
            Neumorph2Tokens.DIAL_CENTER_TOP, Neumorph2Tokens.DIAL_CENTER_BOTTOM,
            Shader.TileMode.CLAMP
        )
        innerDialBevelPaint.shader = LinearGradient(
            cx - innerDialRadius, cy - innerDialRadius, cx + innerDialRadius, cy + innerDialRadius,
            intArrayOf(Neumorph2Tokens.BEVEL_TOP, Neumorph2Tokens.BEVEL_MID, Neumorph2Tokens.BEVEL_BOTTOM),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )

        updateArcShader()

        val minValPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
        val maxValPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 28f, resources.displayMetrics)
        val minUnitPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9.5f, resources.displayMetrics)
        val maxUnitPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, resources.displayMetrics)
        valueTextPaint.textSize = (innerDialRadius * 0.62f).coerceIn(minValPx, maxValPx)
        unitTextPaint.textSize = (innerDialRadius * 0.27f).coerceIn(minUnitPx, maxUnitPx)
    }

    private var cachedBlurTier = caps.tier

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (outerRadius <= 0f) return
        val liveCaps = AdaptiveUiEngine.capabilities(context)
        if (liveCaps.tier != cachedBlurTier) {
            cachedBlurTier = liveCaps.tier
            com.edusync.core.designsystem.UIengine.AdaptiveShadowPainter.configureBlurPaint(circleLightShadowPaint, 11.5f * density, liveCaps)
            com.edusync.core.designsystem.UIengine.AdaptiveShadowPainter.configureBlurPaint(circleDarkShadowPaint, 13.0f * density, liveCaps)
            arcGlowPaint.maskFilter = if (liveCaps.enableXpRingGlow) {
                BlurMaskFilter(7f * density, BlurMaskFilter.Blur.NORMAL)
            } else null
        }

        // 1. Creamy unclipped circular outer dual shadows + pillowy #262A32 housing + whisper bevel
        if (liveCaps.enableNeumorphicBlurShadow) {
            val off = 5.4f * density
            canvas.drawCircle(cx - off, cy - off, outerRadius, circleLightShadowPaint)
            canvas.drawCircle(cx + off, cy + off, outerRadius, circleDarkShadowPaint)
        } else {
            val outerBmp = cachedOuterShadow?.takeIf { !it.isRecycled }
            if (outerBmp != null) {
                canvas.drawBitmap(outerBmp, null, fullRect, bitmapPaint)
            } else {
                drawFeatheredCircleShadow(canvas, cx, cy, outerRadius, 4.8f * density)
            }
        }
        canvas.drawCircle(cx, cy, outerRadius, baseDiskPaint)
        canvas.drawCircle(cx, cy, outerRadius - 0.5f * density, outerBevelPaint)

        // 2. Deep carved dark circular track trench + inner shadow rim
        val trackR = arcRect.width() / 2f
        canvas.drawCircle(cx, cy, trackR, trenchPaint)
        canvas.drawCircle(cx, cy, trackR + trenchPaint.strokeWidth * 0.44f, trenchRimPaint)
        canvas.drawCircle(cx - 1.2f * density, cy - 1.2f * density, trackR + trenchPaint.strokeWidth * 0.32f, trenchInnerShadowPaint)

        // 3. Raised sculpted center hub casting soft 3D shadow into the circular groove
        if (liveCaps.enableNeumorphicBlurShadow) {
            val hubOff = 3.2f * density
            canvas.drawCircle(cx - hubOff, cy - hubOff, innerDialRadius, circleLightShadowPaint)
            canvas.drawCircle(cx + hubOff, cy + hubOff, innerDialRadius, circleDarkShadowPaint)
        } else {
            val hubBmp = cachedHubShadow?.takeIf { !it.isRecycled }
            if (hubBmp != null) {
                canvas.drawBitmap(hubBmp, null, hubShadowRect, bitmapPaint)
            } else {
                drawFeatheredCircleShadow(canvas, cx, cy, innerDialRadius, 2.8f * density)
            }
        }
        canvas.drawCircle(cx, cy, innerDialRadius, innerDialPaint)
        canvas.drawCircle(cx, cy, innerDialRadius - 0.5f * density, innerDialBevelPaint)

        // 4. Glowing rounded-cap Purple->Pink or Cyan sweep arc
        val startAngle = 140f
        val maxSweep = 260f
        val sweep = (maxSweep * progressFraction).coerceAtLeast(if (progressFraction > 0f) 10f else 0f)
        if (sweep > 0f) {
            if (caps.enableXpRingGlow) {
                canvas.drawArc(arcRect, startAngle, sweep, false, arcGlowPaint)
            }
            canvas.drawArc(arcRect, startAngle, sweep, false, arcPaint)
        }

        // 5. Crisp centered metric & subtitle
        val valueY = cy + valueTextPaint.textSize * 0.14f
        canvas.drawText(valueLabel, cx, valueY, valueTextPaint)
        if (unitLabel.isNotBlank()) {
            canvas.drawText(unitLabel, cx, valueY + unitTextPaint.textSize * 1.45f, unitTextPaint)
        }
    }

    private fun drawFeatheredCircleShadow(canvas: Canvas, centerX: Float, centerY: Float, radius: Float, off: Float) {
        val far = off * 1.45f
        val mid = off * 0.92f
        val near = off * 0.46f

        circleLightShadowPaint.alpha = 38
        canvas.drawCircle(centerX - far, centerY - far, radius, circleLightShadowPaint)
        circleLightShadowPaint.alpha = 74
        canvas.drawCircle(centerX - mid, centerY - mid, radius, circleLightShadowPaint)
        circleLightShadowPaint.alpha = 132
        canvas.drawCircle(centerX - near, centerY - near, radius, circleLightShadowPaint)
        circleLightShadowPaint.alpha = 255

        circleDarkShadowPaint.alpha = 44
        canvas.drawCircle(centerX + far, centerY + far, radius, circleDarkShadowPaint)
        circleDarkShadowPaint.alpha = 88
        canvas.drawCircle(centerX + mid, centerY + mid, radius, circleDarkShadowPaint)
        circleDarkShadowPaint.alpha = 148
        canvas.drawCircle(centerX + near, centerY + near, radius, circleDarkShadowPaint)
        circleDarkShadowPaint.alpha = 255
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
