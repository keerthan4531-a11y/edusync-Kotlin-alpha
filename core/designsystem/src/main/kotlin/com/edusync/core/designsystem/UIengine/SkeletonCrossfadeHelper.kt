package com.edusync.core.designsystem.UIengine

import android.view.View

/**
 * Ultra-lightweight GPU-only (alpha) helper to toggle reusable skeleton loading views.
 *
 * - On ULTRA_LITE / low-RAM tiers: snaps immediately with zero animator overhead.
 * - On BALANCED / ULTRA tiers: uses a crisp 160ms alpha fade for zero visual pop.
 * - Never animates layout bounds, blur, or shadows.
 */
object SkeletonCrossfadeHelper {

    fun setLoading(skeletonView: View, loading: Boolean, contentView: View? = null) {
        skeletonView.animate().cancel()
        contentView?.animate()?.cancel()

        val fastSnap = AdaptiveUiEngine.capabilities(skeletonView.context).tier == PerformanceTier.ULTRA_LITE
        if (loading) {
            contentView?.visibility = View.INVISIBLE
            if (fastSnap) {
                skeletonView.alpha = 1f
                skeletonView.visibility = View.VISIBLE
            } else {
                if (skeletonView.visibility != View.VISIBLE) {
                    skeletonView.alpha = 0f
                    skeletonView.visibility = View.VISIBLE
                }
                skeletonView.animate()
                    .alpha(1f)
                    .setDuration(140L)
                    .start()
            }
        } else {
            if (fastSnap) {
                skeletonView.visibility = View.GONE
                contentView?.alpha = 1f
                contentView?.visibility = View.VISIBLE
            } else {
                if (skeletonView.visibility == View.VISIBLE) {
                    skeletonView.animate()
                        .alpha(0f)
                        .setDuration(160L)
                        .withEndAction {
                            skeletonView.visibility = View.GONE
                            skeletonView.alpha = 1f
                        }
                        .start()
                }
                contentView?.let { cv ->
                    if (cv.visibility != View.VISIBLE) {
                        cv.alpha = 0f
                        cv.visibility = View.VISIBLE
                    }
                    cv.animate()
                        .alpha(1f)
                        .setDuration(180L)
                        .start()
                }
            }
        }
    }
}
