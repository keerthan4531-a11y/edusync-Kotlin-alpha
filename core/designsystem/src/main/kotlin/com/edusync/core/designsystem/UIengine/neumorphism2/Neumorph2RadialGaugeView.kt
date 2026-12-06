package com.edusync.core.designsystem.UIengine.neumorphism2

import android.animation.ValueAnimator
import android.content.Context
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
import com.edusync.core.designsystem.UIengine.AdaptiveShadowPainter
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import kotlin.math.min

/**
 * Pure Kotlin + Canvas **Dark Neumorphism 2.0 Circular Radial Gauge**.
 *
 * Recreates the signature dual-ring sculpted dark dial:
 * 1. Outer matte graphite extruded base circle with soft dual shadows.
 * 2. Deep carved circular trench groove.
 * 3. Thick rounded-cap Neon Azure -> Electric Violet -> Orchid Magenta glowing arc.
 * 4. Raised inner dark dial disc displaying bold crisp white metric & subtitle.
 *
 * Fully 2GB RAM / 60fps safe via [AdaptiveUiEngine] + [AdaptiveShadowPainter].
 */
class Neumorph2RadialGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val caps get() = AdaptiveUiEngine.capabilities(context)

    private var progressFraction = 0.72f
    private var valueLabel = "9.2"
    private var unitLabel = "Good"
    private var arcStrokePx = 9.5f * density
    private var animator: ValueAnimator? = null

    private val arcRect = RectF()
    private val outerShadowRect = RectF()
    private val scratchRect = RectF()
    private val sweepMatrix = Matrix()

    private var cx = 0f
    private var cy = 0f
    private var outerRadius = 0f
    private var innerDialRadius = 0f

    private val outerLightShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.SHADOW_LIGHT
        style = Paint.Style.FILL
    }
    private val outerDarkShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Neumorph2Tokens.SHADOW_DARK
        style = Paint.Style.FILL
    }
    private val baseDiskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val trenchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Neumorph2Tokens.INSET_TOP
    }
    private val trenchRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
        color = Neumorph2Tokens.INSET_BEVEL_BOTTOM
    }
    private val innerDialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val innerDialBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.0f * density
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
            progressFraction = a.getFloat(R.styleable.Neumorph2RadialGaugeView_neu2GaugeProgress, 0.72f)
                .coerceIn(0f, 1f)
            a.getString(R.styleable.Neumorph2RadialGaugeView_neu2GaugeValueText)?.let { valueLabel = it }
            a.getString(R.styleable.Neumorph2RadialGaugeView_neu2GaugeUnitText)?.let { unitLabel = it }
            arcStrokePx = a.getDimension(
                R.styleable.Neumorph2RadialGaugeView_neu2GaugeStrokeWidth,
                9.5f * density
            )
            a.recycle()
        }
        applyTierPaints()
    }

    private fun applyTierPaints() {
        val currentCaps = caps
        AdaptiveShadowPainter.configureBlurPaint(outerLightShadowPaint, 8.5f * density, currentCaps)
        AdaptiveShadowPainter.configureBlurPaint(outerDarkShadowPaint, 9.5f * density, currentCaps)
        if (currentCaps.enableXpRingGlow) {
            arcGlowPaint.maskFilter = BlurMaskFilter(7.5f * density, BlurMaskFilter.Blur.NORMAL)
        } else {
            arcGlowPaint.maskFilter = null
        }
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
        val durationMs = (680L * caps.animationDurationScale).toLong().coerceAtLeast(180L)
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

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val size = min(w, h).toFloat()
        val shadowMargin = 8f * density
        cx = w / 2f
        cy = h / 2f
        outerRadius = ((size / 2f) - shadowMargin).coerceAtLeast(12f * density)

        // Scale arc thickness proportionally for compact vs large gauges
        val stroke = min(arcStrokePx, outerRadius * 0.22f).coerceAtLeast(5f * density)
        arcPaint.strokeWidth = stroke
        arcGlowPaint.strokeWidth = stroke * 1.48f
        trenchPaint.strokeWidth = stroke * 1.24f

        val arcRadius = outerRadius - stroke * 0.72f
        arcRect.set(cx - arcRadius, cy - arcRadius, cx + arcRadius, cy + arcRadius)
        outerShadowRect.set(cx - outerRadius, cy - outerRadius, cx + outerRadius, cy + outerRadius)
        innerDialRadius = (arcRadius - stroke * 0.76f).coerceAtLeast(outerRadius * 0.48f)

        baseDiskPaint.shader = LinearGradient(
            cx - outerRadius, cy - outerRadius, cx + outerRadius, cy + outerRadius,
            Neumorph2Tokens.SURFACE_TOP, Neumorph2Tokens.SURFACE_BOTTOM,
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

        val sweep = SweepGradient(
            cx, cy,
            Neumorph2Tokens.NEON_GAUGE_SWEEP_COLORS,
            Neumorph2Tokens.NEON_GAUGE_SWEEP_POSITIONS
        )
        sweepMatrix.setRotate(135f, cx, cy)
        sweep.setLocalMatrix(sweepMatrix)
        arcPaint.shader = sweep
        arcGlowPaint.shader = sweep
        arcGlowPaint.alpha = 148

        // Crisp proportional typography inside center dial
        val minValPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
        val maxValPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 30f, resources.displayMetrics)
        val minUnitPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9.5f, resources.displayMetrics)
        val maxUnitPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13.5f, resources.displayMetrics)
        valueTextPaint.textSize = (innerDialRadius * 0.62f).coerceIn(minValPx, maxValPx)
        unitTextPaint.textSize = (innerDialRadius * 0.26f).coerceIn(minUnitPx, maxUnitPx)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (outerRadius <= 0f) return

        val currentCaps = caps
        // 1. Sculpted outer dual shadow + matte graphite disk
        AdaptiveShadowPainter.drawDualRaisedShadow(
            canvas = canvas,
            bounds = outerShadowRect,
            scratchRect = scratchRect,
            radius = outerRadius,
            offsetPx = 4.2f * density,
            lightPaint = outerLightShadowPaint,
            darkPaint = outerDarkShadowPaint,
            caps = currentCaps
        )
        canvas.drawCircle(cx, cy, outerRadius, baseDiskPaint)

        // 2. Carved dark recessed circular track trench
        canvas.drawCircle(cx, cy, arcRect.width() / 2f, trenchPaint)
        canvas.drawCircle(cx, cy, arcRect.width() / 2f + trenchPaint.strokeWidth * 0.45f, trenchRimPaint)

        // 3. Raised dark center dial
        canvas.drawCircle(cx, cy, innerDialRadius, innerDialPaint)
        canvas.drawCircle(cx, cy, innerDialRadius - 0.5f * density, innerDialBevelPaint)

        // 4. Glowing rounded-cap Neon Azure -> Electric Violet -> Orchid sweep arc
        val startAngle = 145f
        val maxSweep = 250f
        val sweep = (maxSweep * progressFraction).coerceAtLeast(if (progressFraction > 0f) 8f else 0f)
        if (sweep > 0f) {
            if (currentCaps.enableXpRingGlow) {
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

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
