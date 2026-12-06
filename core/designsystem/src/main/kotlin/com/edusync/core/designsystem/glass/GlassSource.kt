package com.edusync.core.designsystem.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.RenderNode
import android.os.Build
import android.util.AttributeSet
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine

/**
 * MEETUBE(glass): the page a [GlassView] frosts. On API 31+ its children are recorded into a
 * RenderNode that the glass re-draws through its effect chain on the RenderThread.
 *
 * Hooks window scroll events in Liquid Glass mode so HWUI re-records the backdrop RenderNode
 * and invalidates attached [GlassView] overlays (top bar, bottom dock, AI orb) on the exact
 * same frame as scrolling content.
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

    private val contentDrawListeners = ArrayList<Runnable>(4)
    private val scrollSyncListeners = ArrayList<Runnable>(4)
    private var scrollInvalidationPending = false

    private val onScrollChanged = ViewTreeObserver.OnScrollChangedListener {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            sampling &&
            isAttachedToWindow &&
            visibility == VISIBLE &&
            (contentDrawListeners.isNotEmpty() || scrollSyncListeners.isNotEmpty()) &&
            ThemeManager.isLiquidGlass(context) &&
            AdaptiveUiEngine.capabilities(context).enableLiveBackdropBlur
        ) {
            if (!scrollInvalidationPending) {
                scrollInvalidationPending = true
                invalidate()
            }
            for (i in 0 until scrollSyncListeners.size) {
                scrollSyncListeners[i].run()
            }
        }
    }

    fun addContentDrawListener(listener: Runnable) {
        if (!contentDrawListeners.contains(listener)) {
            contentDrawListeners.add(listener)
        }
    }

    fun removeContentDrawListener(listener: Runnable) {
        contentDrawListeners.remove(listener)
    }

    fun addScrollSyncListener(listener: Runnable) {
        if (!scrollSyncListeners.contains(listener)) {
            scrollSyncListeners.add(listener)
        }
    }

    fun removeScrollSyncListener(listener: Runnable) {
        scrollSyncListeners.remove(listener)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnScrollChangedListener(onScrollChanged)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnScrollChangedListener(onScrollChanged)
        scrollInvalidationPending = false
        super.onDetachedFromWindow()
    }

    var sampling: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    override fun dispatchDraw(canvas: Canvas) {
        scrollInvalidationPending = false
        val hwNode = node
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            hwNode != null &&
            sampling &&
            canvas.isHardwareAccelerated &&
            AdaptiveUiEngine.capabilities(context).enableLiveBackdropBlur
        ) {
            hwNode.setPosition(0, 0, width, height)
            val recording = hwNode.beginRecording()
            super.dispatchDraw(recording)
            hwNode.endRecording()
            canvas.drawRenderNode(hwNode)
            for (i in 0 until contentDrawListeners.size) {
                contentDrawListeners[i].run()
            }
        } else {
            super.dispatchDraw(canvas)
        }
    }
}
