package com.edusync.core.designsystem

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

/**
 * Smooth cubic Bezier sparkline chart with vertical gradient fill and active endpoint dot.
 * Theme-aware across Liquid Glass Dark, Dark Neumorphism, and Porcelain Light modes.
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

    private val linePath = Path()
    private val fillPath = Path()

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = ContextCompat.getColor(context, R.color.mobile_color_divider)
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
        color = withAlpha(lineColor, 56)
    }

    private val dotCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = lineColor
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * density
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary)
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
        lineColor = ContextCompat.getColor(context, accentColorRes)
        linePaint.color = lineColor
        dotCorePaint.color = lineColor
        dotHaloPaint.color = withAlpha(lineColor, 60)
        rebuildShader(height)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildShader(h)
    }

    private fun rebuildShader(h: Int) {
        if (h <= 0) return
        val topPad = 10f * density
        val bottomPad = if (labels.isNotEmpty()) 20f * density else 8f * density
        fillPaint.shader = LinearGradient(
            0f, topPad, 0f, (h - bottomPad).coerceAtLeast(topPad + 1f),
            withAlpha(lineColor, 72),
            withAlpha(lineColor, 0),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.size < 2 || width <= 0 || height <= 0) return

        val padH = 10f * density
        val padTop = 10f * density
        val padBottom = if (labels.isNotEmpty()) 20f * density else 8f * density
        val chartW = (width - padH * 2f).coerceAtLeast(1f)
        val chartH = (height - padTop - padBottom).coerceAtLeast(1f)

        // Subtle horizontal reference grid lines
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

        // Glowing endpoint dot
        val lastX = xs.last()
        val lastY = ys.last()
        canvas.drawCircle(lastX, lastY, 7.5f * density, dotHaloPaint)
        canvas.drawCircle(lastX, lastY, 3.6f * density, dotCorePaint)

        // X-axis labels
        if (labels.size == values.size) {
            val baseline = height - 3f * density
            for (i in labels.indices) {
                canvas.drawText(labels[i], xs[i], baseline, labelPaint)
            }
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
