package com.edusync.core.designsystem

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2Tokens
import com.edusync.core.designsystem.glass.Haptics
import kotlin.math.roundToInt

/**
 * Interactive Cubic Bezier Sparkline Chart (2026 Edition):
 * - Hairline dashed reference grid
 * - Smooth Bezier curve + vertical luminance fade
 * - Interactive touch-to-scrub hairline + floating value pill with haptic snap feedback
 */
class SparklineChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private var values: List<Float> = listOf(72f, 76f, 74f, 81f, 85f, 88f, 91f)
    private var labels: List<String> = listOf("W1", "W2", "W3", "W4", "W5", "W6", "W7")
    private var lineColor: Int = ContextCompat.getColor(context, R.color.edusync_accent)
    private var scrubbedIndex: Int = -1

    private val linePath = Path()
    private val fillPath = Path()
    private val tooltipRect = RectF()

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.9f * density
        color = ContextCompat.getColor(context, R.color.mobile_color_divider)
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 5f * density), 0f)
    }

    private val scrubLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = withAlpha(lineColor, 110)
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.6f * density
        color = lineColor
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val dotHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = withAlpha(lineColor, 52)
    }

    private val dotCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = lineColor
    }

    private val dotInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * density
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary)
    }

    private val tooltipBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.mobile_color_inverse_surface)
    }

    private val tooltipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10.5f * density
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        color = ContextCompat.getColor(context, R.color.mobile_color_on_inverse_surface)
    }

    fun setData(
        points: List<Float>,
        xLabels: List<String> = emptyList(),
        accentColorRes: Int = R.color.edusync_accent
    ) {
        if (points.size >= 2) {
            values = points
        }
        labels = xLabels
        scrubbedIndex = -1
        lineColor = ContextCompat.getColor(context, accentColorRes)
        linePaint.color = lineColor
        dotCorePaint.color = lineColor
        dotHaloPaint.color = withAlpha(lineColor, 52)
        scrubLinePaint.color = withAlpha(lineColor, 110)
        rebuildShader(height)
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (values.size < 2 || width <= 0) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val padH = 12f * density
                val chartW = (width - padH * 2f).coerceAtLeast(1f)
                val frac = ((event.x - padH) / chartW).coerceIn(0f, 1f)
                val idx = (frac * (values.size - 1)).roundToInt().coerceIn(0, values.lastIndex)
                if (idx != scrubbedIndex) {
                    scrubbedIndex = idx
                    Haptics.nav(this, dragging = true)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                scrubbedIndex = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildShader(h)
    }

    private fun rebuildShader(h: Int) {
        if (h <= 0) return
        val topPad = 14f * density
        val bottomPad = if (labels.isNotEmpty()) 20f * density else 8f * density
        val isNeu2 = ThemeManager.isNeumorphism2Dark(context)
        if (isNeu2) {
            lineColor = Neumorph2Tokens.NEON_VIOLET
            dotCorePaint.color = Neumorph2Tokens.NEON_MAGENTA
            dotHaloPaint.color = withAlpha(Neumorph2Tokens.NEON_VIOLET, 88)
            scrubLinePaint.color = withAlpha(Neumorph2Tokens.NEON_MAGENTA, 130)
            linePaint.shader = LinearGradient(
                0f, topPad, width.toFloat().coerceAtLeast(1f), topPad,
                Neumorph2Tokens.NEON_GRADIENT_COLORS,
                Neumorph2Tokens.NEON_GRADIENT_POSITIONS,
                Shader.TileMode.CLAMP
            )
            fillPaint.shader = LinearGradient(
                0f, topPad, 0f, (h - bottomPad).coerceAtLeast(topPad + 1f),
                withAlpha(Neumorph2Tokens.NEON_VIOLET, 92),
                withAlpha(Neumorph2Tokens.NEON_BLUE, 0),
                Shader.TileMode.CLAMP
            )
        } else {
            linePaint.shader = null
            linePaint.color = lineColor
            fillPaint.shader = LinearGradient(
                0f, topPad, 0f, (h - bottomPad).coerceAtLeast(topPad + 1f),
                withAlpha(lineColor, 64),
                withAlpha(lineColor, 0),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.size < 2 || width <= 0 || height <= 0) return

        val padH = 12f * density
        val padTop = 14f * density
        val padBottom = if (labels.isNotEmpty()) 20f * density else 8f * density
        val chartW = (width - padH * 2f).coerceAtLeast(1f)
        val chartH = (height - padTop - padBottom).coerceAtLeast(1f)

        // Subtle dashed reference lines
        canvas.drawLine(padH, padTop, width - padH, padTop, gridPaint)
        canvas.drawLine(padH, padTop + chartH * 0.5f, width - padH, padTop + chartH * 0.5f, gridPaint)
        canvas.drawLine(padH, padTop + chartH, width - padH, padTop + chartH, gridPaint)

        val minVal = (values.minOrNull() ?: 0f) - 4f
        val maxVal = (values.maxOrNull() ?: 100f) + 4f
        val range = (maxVal - minVal).coerceAtLeast(1f)

        val stepX = chartW / (values.size - 1)
        val xs = FloatArray(values.size)
        val ys = FloatArray(values.size)
        for (i in values.indices) {
            xs[i] = padH + i * stepX
            val norm = (values[i] - minVal) / range
            ys[i] = padTop + chartH - (norm * chartH)
        }

        linePath.reset()
        fillPath.reset()
        linePath.moveTo(xs[0], ys[0])
        fillPath.moveTo(xs[0], padTop + chartH)
        fillPath.lineTo(xs[0], ys[0])

        for (i in 0 until values.lastIndex) {
            val midX = (xs[i] + xs[i + 1]) / 2f
            linePath.cubicTo(midX, ys[i], midX, ys[i + 1], xs[i + 1], ys[i + 1])
            fillPath.cubicTo(midX, ys[i], midX, ys[i + 1], xs[i + 1], ys[i + 1])
        }
        fillPath.lineTo(xs.last(), padTop + chartH)
        fillPath.close()

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(linePath, linePaint)

        val activeIdx = if (scrubbedIndex in values.indices) scrubbedIndex else values.lastIndex
        val activeX = xs[activeIdx]
        val activeY = ys[activeIdx]

        if (scrubbedIndex in values.indices) {
            // Vertical hairline scrub indicator + floating value pill
            canvas.drawLine(activeX, padTop, activeX, padTop + chartH, scrubLinePaint)

            val valueText = "${values[activeIdx].roundToInt()}%"
            val pillW = 42f * density
            val pillH = 20f * density
            val pillCx = activeX.coerceIn(padH + pillW / 2f, width - padH - pillW / 2f)
            val pillTop = (activeY - pillH - 10f * density).coerceAtLeast(2f * density)
            tooltipRect.set(pillCx - pillW / 2f, pillTop, pillCx + pillW / 2f, pillTop + pillH)
            canvas.drawRoundRect(tooltipRect, pillH / 2f, pillH / 2f, tooltipBgPaint)
            canvas.drawText(
                valueText,
                pillCx,
                tooltipRect.centerY() + 3.5f * density,
                tooltipTextPaint
            )
        }

        // Crisp concentric endpoint/active indicator
        canvas.drawCircle(activeX, activeY, 8f * density, dotHaloPaint)
        canvas.drawCircle(activeX, activeY, 4f * density, dotCorePaint)
        canvas.drawCircle(activeX, activeY, 1.8f * density, dotInnerPaint)

        // X-axis labels
        if (labels.size == values.size) {
            val baseline = height - 3f * density
            for (i in labels.indices) {
                labelPaint.color = ContextCompat.getColor(
                    context,
                    if (i == scrubbedIndex) R.color.mobile_color_on_surface else R.color.mobile_color_on_surface_secondary
                )
                canvas.drawText(labels[i], xs[i], baseline, labelPaint)
            }
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
