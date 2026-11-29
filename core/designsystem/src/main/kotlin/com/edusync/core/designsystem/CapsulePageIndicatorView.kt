package com.edusync.core.designsystem

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

/**
 * iOS 26 Capsule Page Indicator for horizontal carousels.
 * Morphs the active dot smoothly into an elongated capsule (18dp -> 6dp) as the user swipes.
 */
class CapsulePageIndicatorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val dotSizePx = 6f * density
    private val activeWidthPx = 20f * density
    private val gapPx = 6f * density

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rect = RectF()

    private var pageCount = 3
    private var currentPosition = 0f

    fun setCount(count: Int) {
        pageCount = count.coerceAtLeast(1)
        requestLayout()
        invalidate()
    }

    fun setProgress(position: Float) {
        currentPosition = position.coerceIn(0f, (pageCount - 1).coerceAtLeast(0).toFloat())
        invalidate()
    }

    fun attachToRecyclerView(recyclerView: RecyclerView, itemCount: Int) {
        setCount(itemCount)
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                val first = lm.findFirstVisibleItemPosition()
                if (first == RecyclerView.NO_POSITION) return
                val firstView = lm.findViewByPosition(first) ?: return
                val width = firstView.width.coerceAtLeast(1).toFloat()
                val offset = (-firstView.left / width).coerceIn(0f, 1f)
                setProgress(first + offset)
            }
        })
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val totalWidth = if (pageCount <= 0) 0 else {
            (activeWidthPx + (pageCount - 1) * dotSizePx + (pageCount - 1) * gapPx + 8f * density).toInt()
        }
        val totalHeight = (dotSizePx + 8f * density).toInt()
        setMeasuredDimension(
            resolveSize(totalWidth, widthMeasureSpec),
            resolveSize(totalHeight, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pageCount <= 1) return

        val activeColor = ContextCompat.getColor(context, R.color.edusync_accent)
        val idleColor = ContextCompat.getColor(context, R.color.mobile_color_divider)

        var totalW = 0f
        for (i in 0 until pageCount) {
            val weight = (1f - abs(currentPosition - i)).coerceIn(0f, 1f)
            totalW += dotSizePx + (activeWidthPx - dotSizePx) * weight
            if (i < pageCount - 1) totalW += gapPx
        }

        var x = (width - totalW) / 2f
        val cy = height / 2f
        val r = dotSizePx / 2f

        for (i in 0 until pageCount) {
            val weight = (1f - abs(currentPosition - i)).coerceIn(0f, 1f)
            val w = dotSizePx + (activeWidthPx - dotSizePx) * weight
            dotPaint.color = blendColors(idleColor, activeColor, weight)
            rect.set(x, cy - r, x + w, cy + r)
            canvas.drawRoundRect(rect, r, r, dotPaint)
            x += w + gapPx
        }
    }

    private fun blendColors(from: Int, to: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val a = ((from ushr 24) * inv + (to ushr 24) * ratio).toInt()
        val r = (((from shr 16) and 0xFF) * inv + ((to shr 16) and 0xFF) * ratio).toInt()
        val g = (((from shr 8) and 0xFF) * inv + ((to shr 8) and 0xFF) * ratio).toInt()
        val b = ((from and 0xFF) * inv + (to and 0xFF) * ratio).toInt()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}
