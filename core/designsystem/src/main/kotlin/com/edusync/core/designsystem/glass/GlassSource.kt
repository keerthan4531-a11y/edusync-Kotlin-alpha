package com.edusync.core.designsystem.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.RenderNode
import android.os.Build
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * MEETUBE(glass): the page a [GlassView] frosts. On API 31+ its children are recorded into a
 * RenderNode that the glass re-draws through its effect chain on the RenderThread.
 */
class GlassSource @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    @JvmField
    val node: RenderNode? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        RenderNode("EduSync glass source")
    } else {
        null
    }

    var sampling: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    override fun dispatchDraw(canvas: Canvas) {
        val hwNode = node
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            hwNode != null &&
            sampling &&
            canvas.isHardwareAccelerated
        ) {
            hwNode.setPosition(0, 0, width, height)
            val recording = hwNode.beginRecording()
            super.dispatchDraw(recording)
            hwNode.endRecording()
            canvas.drawRenderNode(hwNode)
        } else {
            super.dispatchDraw(canvas)
        }
    }
}
