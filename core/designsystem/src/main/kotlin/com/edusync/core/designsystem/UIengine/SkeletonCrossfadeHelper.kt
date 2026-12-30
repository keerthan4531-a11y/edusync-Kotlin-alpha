package com.edusync.core.designsystem.UIengine

import android.view.View

/**
 * Ultra-lightweight GPU-only (alpha) helper to toggle reusable skeleton loading views.
 *
 * - Strictly prevents overlapping Skeleton + Empty/Error states when [emptyView] or [errorView]
 *   are supplied (or driven via [ScreenStateRenderer]).
 * - Uses a per-view generation counter so cancelled fade-out callbacks can never hide a newly
 *   shown skeleton or leave a stale overlay stuck visible.
 * - On ULTRA_LITE / low-RAM tiers: snaps immediately with zero animator overhead.
 */
object SkeletonCrossfadeHelper {

    private const val TAG_GEN = -104912

    fun setLoading(
        skeletonView: View,
        loading: Boolean,
        contentView: View? = null,
        emptyView: View? = null,
        errorView: View? = null
    ) {
        val nextGen = ((skeletonView.getTag(TAG_GEN) as? Int) ?: 0) + 1
        skeletonView.setTag(TAG_GEN, nextGen)

        skeletonView.animate().cancel()
        contentView?.animate()?.cancel()

        val fastSnap = AdaptiveUiEngine.capabilities(skeletonView.context).tier == PerformanceTier.ULTRA_LITE
        if (loading) {
            // Structurally prevent Empty/Error views from overlapping the skeleton
            hideAuxView(emptyView)
            hideAuxView(errorView)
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
                skeletonView.alpha = 1f
                contentView?.let {
                    it.alpha = 1f
                    it.visibility = View.VISIBLE
                }
            } else {
                if (skeletonView.visibility == View.VISIBLE) {
                    skeletonView.animate()
                        .alpha(0f)
                        .setDuration(150L)
                        .withEndAction {
                            if ((skeletonView.getTag(TAG_GEN) as? Int) == nextGen) {
                                skeletonView.visibility = View.GONE
                                skeletonView.alpha = 1f
                            }
                        }
                        .start()
                } else {
                    skeletonView.visibility = View.GONE
                    skeletonView.alpha = 1f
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

    private fun hideAuxView(view: View?) {
        if (view == null) return
        view.animate().cancel()
        if (view is SmartEmptyStateView) {
            view.setEmptyVisible(false)
        } else {
            view.visibility = View.GONE
            view.alpha = 1f
        }
    }
}
