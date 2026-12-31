package com.edusync.feature.student.stages

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * Draws ONE continuous 2dp vertical timeline connector behind the Stages circle nodes
 * from Node 1 center strictly down to Node 4 center (zero breaks, zero trailing stub).
 */
class StagesTimelineConnectorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    data class Segment(val startY: Float, val endY: Float, val solidUnlocked: Boolean)

    private val density = context.resources.displayMetrics.density
    private var centerX = 18f * density
    private var segments: List<Segment> = emptyList()

    private val solidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#A638BDF8") // #38BDF8 at ~65% alpha
        strokeWidth = 2f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5994A3B8") // #94A3B8 at ~35% alpha
        strokeWidth = 2f * density
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(5f * density, 5f * density), 0f)
    }

    fun setSegments(x: Float, items: List<Segment>) {
        centerX = x
        segments = items
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (seg in segments) {
            if (seg.endY <= seg.startY) continue
            canvas.drawLine(
                centerX,
                seg.startY,
                centerX,
                seg.endY,
                if (seg.solidUnlocked) solidPaint else dashedPaint
            )
        }
    }
}
