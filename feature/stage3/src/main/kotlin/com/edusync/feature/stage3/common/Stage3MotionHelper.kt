package com.edusync.feature.stage3.common

import android.view.View
import android.view.ViewGroup
import com.edusync.core.designsystem.UIengine.MotionMicroPack
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.SkeletonCrossfadeHelper

/**
 * Modular GPU-only motion and skeleton coordination helper for Stage 3 screens
 * (Projects IDE, Teams, Problem Statements, Repos, and Team Chat).
 *
 * Strictly animates composited properties (`alpha`, `translationY`, `scaleX/Y`)
 * so scrolling and transitions remain 60fps on 2GB RAM Android devices.
 */
object Stage3MotionHelper {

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

    fun cancelContainerAnimations(container: ViewGroup?) {
        container ?: return
        for (i in 0 until container.childCount) {
            container.getChildAt(i)?.animate()?.cancel()
        }
    }
}
