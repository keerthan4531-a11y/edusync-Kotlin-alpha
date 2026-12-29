package com.edusync.core.designsystem.UIengine

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.TextView

/**
 * Lightweight, zero-dependency micro-animation pack tuned for 60fps on 2GB RAM Android devices.
 *
 * Strictly animates GPU-composited properties only (`alpha`, `translationY`, `scaleX`) —
 * zero layout passes, zero blur, zero offscreen allocations, automatic ULTRA_LITE bypass.
 */
object MotionMicroPack {

    private val easeOut = DecelerateInterpolator(1.6f)
    private const val TAG_COUNT_UP_ANIM = -104287

    /**
     * Subtle staggered card entrance (`translationY` + `alpha`) for RecyclerView / LinearLayout items.
     * Capped at index 6 so long lists stay instant and never queue delayed frames.
     */
    fun applyStaggeredItemEntrance(itemView: View, position: Int) {
        val caps = AdaptiveUiEngine.capabilities(itemView.context)
        if (caps.tier == PerformanceTier.ULTRA_LITE) {
            itemView.alpha = 1f
            itemView.translationY = 0f
            return
        }
        itemView.animate().cancel()
        val density = itemView.resources.displayMetrics.density
        val startOffsetPx = (14f * density)
        val delayMs = (position.coerceIn(0, 6) * 24L)
        itemView.alpha = 0f
        itemView.translationY = startOffsetPx
        itemView.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delayMs)
            .setDuration(220L)
            .setInterpolator(easeOut)
            .start()
    }

    /**
     * Smooth GPU-only progress bar fill (`scaleX` from 0f -> 1f anchored at left edge).
     * Never triggers measure/layout passes.
     */
    fun animateProgressFillScaleX(barView: View, durationMs: Long = 380L) {
        barView.animate().cancel()
        val caps = AdaptiveUiEngine.capabilities(barView.context)
        if (caps.tier == PerformanceTier.ULTRA_LITE) {
            barView.scaleX = 1f
            return
        }
        barView.pivotX = 0f
        barView.scaleX = 0f
        barView.animate()
            .scaleX(1f)
            .setDuration(durationMs)
            .setInterpolator(easeOut)
            .start()
    }

    /**
     * Crisp integer count-up animation for XP, Coins, Streak, and KPI counters.
     * Cancels any prior running animator stored on the TextView tag.
     */
    fun animateCountUp(
        textView: TextView,
        target: Int,
        prefix: String = "",
        suffix: String = "",
        durationMs: Long = 360L
    ) {
        (textView.getTag(TAG_COUNT_UP_ANIM) as? ValueAnimator)?.cancel()
        val caps = AdaptiveUiEngine.capabilities(textView.context)
        if (caps.tier == PerformanceTier.ULTRA_LITE || target <= 0) {
            textView.text = "$prefix$target$suffix"
            return
        }
        val anim = ValueAnimator.ofInt(0, target).apply {
            duration = durationMs
            interpolator = easeOut
            addUpdateListener { va ->
                val v = va.animatedValue as Int
                textView.text = "$prefix$v$suffix"
            }
        }
        textView.setTag(TAG_COUNT_UP_ANIM, anim)
        anim.start()
    }
}
