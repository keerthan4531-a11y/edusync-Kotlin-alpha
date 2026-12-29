package com.edusync.core.designsystem.UIengine

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView

/**
 * Lightweight pure-View ScrollView that grows naturally as WRAP_CONTENT up to [maxHeightPx]
 * (default 160dp) and scrolls smoothly thereafter — ideal for expandable live speech transcripts.
 */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ScrollView(context, attrs, defStyleAttr) {

    var maxHeightPx: Int = (160f * context.resources.displayMetrics.density).toInt()
        set(value) {
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cappedHeightSpec = if (maxHeightPx > 0) {
            val mode = MeasureSpec.getMode(heightMeasureSpec)
            val size = MeasureSpec.getSize(heightMeasureSpec)
            val capped = if (mode == MeasureSpec.UNSPECIFIED) maxHeightPx else minOf(size, maxHeightPx)
            MeasureSpec.makeMeasureSpec(capped, MeasureSpec.AT_MOST)
        } else {
            heightMeasureSpec
        }
        super.onMeasure(widthMeasureSpec, cappedHeightSpec)
    }

    fun scrollToBottom() {
        post { fullScroll(FOCUS_DOWN) }
    }
}
