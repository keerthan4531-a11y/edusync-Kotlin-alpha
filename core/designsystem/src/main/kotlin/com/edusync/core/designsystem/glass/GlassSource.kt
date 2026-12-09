package com.edusync.core.designsystem.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.RenderNode
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.PerformanceTier

/**
 * MEETUBE(glass): the page a [GlassView] frosts. On API 31+ its children are recorded into a
 * RenderNode that the glass re-draws through its effect chain on the RenderThread.
 *
 * Hooks window scroll events in Liquid Glass mode with tier-aware frame pacing (60Hz on ULTRA,
 * 30Hz on BALANCED) plus a trailing settle pass so attached [GlassView] overlays stay silky-smooth
 * without triggering double-frame redraw storms during fast scrolling.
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
    private var lastScrollRecordMs = 0L

    private val settleScrollRunnable = Runnable {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            sampling &&
            isAttachedToWindow &&
            visibility == VISIBLE &&
            !scrollInvalidationPending &&
            (contentDrawListeners.isNotEmpty() || scrollSyncListeners.isNotEmpty()) &&
            ThemeManager.isLiquidGlass(context) &&
            AdaptiveUiEngine.capabilities(context).enableLiveBackdropBlur
        ) {
            scrollInvalidationPending = true
            lastScrollRecordMs = SystemClock.uptimeMillis()
            invalidate()
        }
    }

    private val onScrollChanged = ViewTreeObserver.OnScrollChangedListener {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !sampling ||
            !isAttachedToWindow ||
            visibility != VISIBLE ||
            (contentDrawListeners.isEmpty() && scrollSyncListeners.isEmpty()) ||
            !ThemeManager.isLiquidGlass(context)
        ) {
            return@OnScrollChangedListener
        }
        val currentCaps = AdaptiveUiEngine.capabilities(context)
        if (!currentCaps.enableLiveBackdropBlur) return@OnScrollChangedListener

        SpecularTiltController.notifyScrollActive()

        val now = SystemClock.uptimeMillis()
        val minIntervalMs = if (currentCaps.tier == PerformanceTier.ULTRA) {
            ULTRA_SCROLL_INTERVAL_MS
        } else {
            BALANCED_SCROLL_INTERVAL_MS
        }

        // Always schedule a trailing settle capture so resting state matches exact final scroll pixel
        removeCallbacks(settleScrollRunnable)
        postDelayed(settleScrollRunnable, SETTLE_DELAY_MS)

        if (!scrollInvalidationPending && now - lastScrollRecordMs >= minIntervalMs) {
            scrollInvalidationPending = true
            lastScrollRecordMs = now
            invalidate()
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
        removeCallbacks(settleScrollRunnable)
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
            ThemeManager.isLiquidGlass(context) &&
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
            for (i in 0 until scrollSyncListeners.size) {
                scrollSyncListeners[i].run()
            }
        } else {
            super.dispatchDraw(canvas)
        }
    }

    companion object {
        private const val ULTRA_SCROLL_INTERVAL_MS = 16L
        private const val BALANCED_SCROLL_INTERVAL_MS = 33L
        private const val SETTLE_DELAY_MS = 64L
    }
}
