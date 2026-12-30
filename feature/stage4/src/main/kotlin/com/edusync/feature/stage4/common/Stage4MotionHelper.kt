package com.edusync.feature.stage4.common

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.edusync.core.designsystem.UIengine.MotionMicroPack
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.SkeletonCrossfadeHelper

/**
 * Modular GPU-only motion and skeleton coordination helper for Stage 4 screens
 * (Job Portal, Alumni Network, Hiring Leaderboard, Job Matcher, Portfolio, Resume, Interview).
 *
 * Strictly animates composited properties (`alpha`, `translationY`, `scaleX/Y`)
 * so scrolling and transitions remain 60fps on 2GB RAM Android devices.
 */
object Stage4MotionHelper {

    fun animateCardsStaggered(container: ViewGroup) {
        val count = container.childCount
        for (i in 0 until count) {
            val child = container.getChildAt(i) ?: continue
            MotionMicroPack.applyStaggeredItemEntrance(child, i)
            PageMotionBlueprint.attachTactileScalePress(child)
        }
    }

    fun setSkeletonLoading(skeletonRoot: View, loading: Boolean, contentView: View? = null) {
        SkeletonCrossfadeHelper.setLoading(
            skeletonView = skeletonRoot,
            loading = loading,
            contentView = contentView
        )
    }

    fun animateMetric(textView: TextView, target: Int, suffix: String = "") {
        MotionMicroPack.animateCountUp(textView, target, suffix = suffix)
    }

    fun cancelContainerAnimations(container: ViewGroup?) {
        container ?: return
        for (i in 0 until container.childCount) {
            container.getChildAt(i)?.animate()?.cancel()
        }
    }
}
