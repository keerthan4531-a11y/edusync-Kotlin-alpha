package com.edusync.core.designsystem.UIengine

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.designsystem.glass.Motion
import kotlin.math.abs

/**
 * Pure Kotlin + XML View Pull-to-Refresh wrapper (0 KB external dependencies).
 *
 * Wraps any RecyclerView or ScrollView cleanly, uses GPU RenderThread `translationY` rubber-band
 * pull physics, fires tactile haptics when crossing the refresh threshold, and scales animation
 * duration via [AdaptiveUiEngine] for buttery 60fps even on 2GB RAM Android 10/11 phones.
 */
class PullToRefreshLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val triggerDistPx = 68f * density
    private val maxPullPx = 104f * density

    private val headerPill: LinearLayout
    private val spinner: ProgressBar
    private val label: TextView

    private var onRefreshListener: (() -> Unit)? = null
    private var isRefreshing = false
    private var dragging = false
    private var crossedThreshold = false
    private var downY = 0f
    private var downX = 0f
    private var currentPull = 0f

    init {
        // Clip strictly to bounds so scrolled/pulled content never paints over fixed headers.
        clipChildren = true
        clipToPadding = true

        headerPill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_glass_pill)
            val padH = (14 * density).toInt()
            val padV = (7 * density).toInt()
            setPadding(padH, padV, padH, padV)
            alpha = 0f
            translationY = -12f * density
            visibility = INVISIBLE
        }

        spinner = ProgressBar(context).apply {
            isIndeterminate = true
            indeterminateTintList = ContextCompat.getColorStateList(context, R.color.edusync_accent)
            val size = (16 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = (8 * density).toInt()
            }
            visibility = GONE
        }
        headerPill.addView(spinner)

        label = TextView(context).apply {
            text = "Pull to refresh"
            textSize = 11.5f
            typeface = ResourcesCompat.getFont(context, R.font.edusync_display)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface))
        }
        headerPill.addView(label)

        addView(
            headerPill,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = (8 * density).toInt()
            }
        )
    }

    fun setOnRefreshListener(listener: () -> Unit) {
        onRefreshListener = listener
    }

    fun finishRefreshing() {
        isRefreshing = false
        spinner.visibility = GONE
        label.text = "Updated ✓"
        postDelayed({
            if (!isAttachedToWindow || isRefreshing) return@postDelayed
            resetPullAnimated()
        }, 260L)
    }

    private fun contentView(): View? {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child !== headerPill) return child
        }
        return null
    }

    private fun headerBaseTopPx(): Float {
        val targetTop = contentView()?.paddingTop ?: 0
        val clearanceThreshold = (48f * density).toInt()
        return if (targetTop > clearanceThreshold) {
            (targetTop - (16f * density)).coerceAtLeast(0f)
        } else {
            0f
        }
    }

    private fun canContentScrollUp(view: View?): Boolean {
        if (view == null) return false
        if (view.canScrollVertically(-1)) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (canContentScrollUp(view.getChildAt(i))) return true
            }
        }
        return false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (isRefreshing || onRefreshListener == null) return false
        val target = contentView() ?: return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                dragging = false
                crossedThreshold = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.y - downY
                val dx = ev.x - downX
                if (dy > touchSlop && abs(dy) > abs(dx) * 1.25f && !canContentScrollUp(target)) {
                    dragging = true
                    headerPill.visibility = VISIBLE
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!dragging || isRefreshing) return super.onTouchEvent(ev)
        val target = contentView() ?: return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val signedDy = ev.y - downY
                if (signedDy < 0f) {
                    // User reversed upward to scroll content — release pull immediately so ScrollView scrolls smoothly
                    dragging = false
                    currentPull = 0f
                    crossedThreshold = false
                    target.translationY = 0f
                    headerPill.alpha = 0f
                    headerPill.visibility = INVISIBLE
                    label.text = "Pull to refresh"
                    val downEvent = MotionEvent.obtain(
                        ev.downTime, ev.eventTime, MotionEvent.ACTION_DOWN, ev.x, ev.y, ev.metaState
                    )
                    target.dispatchTouchEvent(downEvent)
                    downEvent.recycle()
                    target.dispatchTouchEvent(ev)
                    return true
                }
                val rawDy = signedDy.coerceAtLeast(0f)
                // Smooth rubber-band damping
                currentPull = (rawDy * 0.48f).coerceAtMost(maxPullPx)
                target.translationY = currentPull
                val frac = (currentPull / triggerDistPx).coerceIn(0f, 1f)
                headerPill.alpha = frac
                headerPill.translationY = headerBaseTopPx() + (currentPull * 0.45f) - (10f * density * (1f - frac))
                val ready = currentPull >= triggerDistPx
                if (ready != crossedThreshold) {
                    crossedThreshold = ready
                    Haptics.nav(this, dragging = true)
                    label.text = if (ready) "Release to refresh" else "Pull to refresh"
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                if (currentPull >= triggerDistPx && ev.actionMasked == MotionEvent.ACTION_UP) {
                    startRefresh(target)
                } else {
                    resetPullAnimated()
                }
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun startRefresh(target: View) {
        isRefreshing = true
        spinner.visibility = VISIBLE
        label.text = "Syncing..."
        Haptics.confirm(this)
        val holdY = 48f * density
        target.animate().cancel()
        target.animate()
            .translationY(holdY)
            .setDuration(180L)
            .setInterpolator(Motion.EMPHASIZED_DECELERATE)
            .start()
        headerPill.animate().cancel()
        headerPill.animate()
            .alpha(1f)
            .translationY(headerBaseTopPx() + 6f * density)
            .setDuration(180L)
            .start()
        onRefreshListener?.invoke()
    }

    private fun resetPullAnimated() {
        currentPull = 0f
        crossedThreshold = false
        val target = contentView()
        val caps = AdaptiveUiEngine.capabilities(context)
        val dur = (220L * caps.animationDurationScale).toLong().coerceAtLeast(120L)
        target?.animate()?.cancel()
        target?.animate()
            ?.translationY(0f)
            ?.setDuration(dur)
            ?.setInterpolator(Motion.EMPHASIZED_DECELERATE)
            ?.start()
        headerPill.animate().cancel()
        headerPill.animate()
            .alpha(0f)
            .translationY(headerBaseTopPx() - 12f * density)
            .setDuration(dur)
            .withEndAction {
                if (!isRefreshing) {
                    headerPill.visibility = INVISIBLE
                    label.text = "Pull to refresh"
                }
            }
            .start()
    }

    override fun onDetachedFromWindow() {
        contentView()?.animate()?.cancel()
        headerPill.animate().cancel()
        super.onDetachedFromWindow()
    }
}
