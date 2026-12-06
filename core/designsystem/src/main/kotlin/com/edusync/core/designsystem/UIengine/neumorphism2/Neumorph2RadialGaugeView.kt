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
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import kotlin.math.min

/**
 * Pure Kotlin + Canvas **Dark Neumorphism 2.0 Circular Radial Gauge** (`14 Km`, `9.2 Good`, `78%`).
 *
 * Recreates the exact multi-layered sculpted dial from the Dark Neumorphism 2.0 studio kits:
 * 1. Zero-clip multi-step soft extruded outer dark circular disc (top-left light + bottom-right shadow + 1dp rim).
 * 2. Deep carved circular trench groove (`#111317`) with directional catch-light rim.
 * 3. Raised sculpted inner dark center hub casting its own subtle 3D shadow into the groove.
 * 4. Thick glowing rounded-cap Electric Blue -> Violet -> Magenta (or Electric Cyan) sweep arc.
 * 5. Bold pure white metric value & muted subtitle centered on the raised hub.
 */
class Neumorph2RadialGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val caps get() = AdaptiveUiEngine.capabilities(context)

    private var progressFraction = 0.72f
    private var valueLabel = "14"
    private var unitLabel = "Km"
    private var arcStrokePx = 10.5f * density
    private var useCyanAccent = false
    private var animator: ValueAnimator? = null

    private val arcRect = RectF()
    private val sweepMatrix = Matrix()

    private var cx = 0f
    private var cy = 0f
    private var outerRadius = 0f
    private var innerDialRadius = 0f

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val baseDiskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outerBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
    }
    private val trenchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Neumorph2Tokens.INSET_TRENCH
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
            progressFraction = a.getFloat(R.styleable.Neumorph2RadialGaugeView_neu2GaugeProgress, 0.72f)
                .coerceIn(0f, 1f)
            a.getString(R.styleable.Neumorph2RadialGaugeView_neu2GaugeValueText)?.let { valueLabel = it }
            a.getString(R.styleable.Neumorph2RadialGaugeView_neu2GaugeUnitText)?.let { unitLabel = it }
            arcStrokePx = a.getDimension(
                R.styleable.Neumorph2RadialGaugeView_neu2GaugeStrokeWidth,
                10.5f * density
            )
            a.recycle()
        }
        applyTierPaints()
    }

    private fun applyTierPaints() {
        val currentCaps = caps
        if (currentCaps.enableXpRingGlow) {
            arcGlowPaint.maskFilter = BlurMaskFilter(7f * density, BlurMaskFilter.Blur.NORMAL)
        } else {
            arcGlowPaint.maskFilter = null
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
                intArrayOf(Neumorph2Tokens.CYAN_DEEP, Neumorph2Tokens.CYAN_BRIGHT, Neumorph2Tokens.NEON_BLUE, Neumorph2Tokens.CYAN_DEEP),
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
        arcGlowPaint.alpha = 155
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val size = min(w, h).toFloat()
        val shadowMargin = 7.5f * density
        cx = w / 2f
        cy = h / 2f
        outerRadius = ((size / 2f) - shadowMargin).coerceAtLeast(14f * density)

        val stroke = min(arcStrokePx, outerRadius * 0.24f).coerceAtLeast(6f * density)
        arcPaint.strokeWidth = stroke
        arcGlowPaint.strokeWidth = stroke * 1.42f
        trenchPaint.strokeWidth = stroke * 1.30f

        val arcRadius = outerRadius - stroke * 0.72f
        arcRect.set(cx - arcRadius, cy - arcRadius, cx + arcRadius, cy + arcRadius)
        innerDialRadius = (arcRadius - stroke * 0.66f).coerceAtLeast(outerRadius * 0.46f)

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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (outerRadius <= 0f) return

        val off = 5.5f * density

        // 1. Multi-step soft inward-bounded outer circular dual shadows (Zero-Clip, 60fps on ALL tiers)
        shadowPaint.color = Neumorph2Tokens.SHADOW_DARK_OUTER
        canvas.drawCircle(cx + off, cy + off, outerRadius, shadowPaint)
        shadowPaint.color = Neumorph2Tokens.SHADOW_DARK_MID
        canvas.drawCircle(cx + off * 0.74f, cy + off * 0.74f, outerRadius, shadowPaint)
        shadowPaint.color = Neumorph2Tokens.SHADOW_DARK
        canvas.drawCircle(cx + off * 0.48f, cy + off * 0.48f, outerRadius, shadowPaint)

        shadowPaint.color = Neumorph2Tokens.SHADOW_LIGHT_OUTER
        canvas.drawCircle(cx - off, cy - off, outerRadius, shadowPaint)
        shadowPaint.color = Neumorph2Tokens.SHADOW_LIGHT_MID
        canvas.drawCircle(cx - off * 0.70f, cy - off * 0.70f, outerRadius, shadowPaint)
        shadowPaint.color = Neumorph2Tokens.SHADOW_LIGHT
        canvas.drawCircle(cx - off * 0.44f, cy - off * 0.44f, outerRadius, shadowPaint)

        // Outer matte slate ring housing + 1dp bevel stroke
        canvas.drawCircle(cx, cy, outerRadius, baseDiskPaint)
        canvas.drawCircle(cx, cy, outerRadius - 0.55f * density, outerBevelPaint)

        // 2. Deep carved dark circular track trench + subtle outer catch-light rim
        val trackR = arcRect.width() / 2f
        canvas.drawCircle(cx, cy, trackR, trenchPaint)
        canvas.drawCircle(cx, cy, trackR + trenchPaint.strokeWidth * 0.44f, trenchRimPaint)

        // 3. Raised sculpted center hub with its OWN subtle cast shadow into the trench
        val hubOff = 2.6f * density
        shadowPaint.color = Neumorph2Tokens.SHADOW_DARK
        canvas.drawCircle(cx + hubOff, cy + hubOff, innerDialRadius, shadowPaint)
        shadowPaint.color = Neumorph2Tokens.SHADOW_LIGHT_MID
        canvas.drawCircle(cx - hubOff * 0.7f, cy - hubOff * 0.7f, innerDialRadius, shadowPaint)
        canvas.drawCircle(cx, cy, innerDialRadius, innerDialPaint)
        canvas.drawCircle(cx, cy, innerDialRadius - 0.55f * density, innerDialBevelPaint)

        // 4. Glowing rounded-cap progress sweep arc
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

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
