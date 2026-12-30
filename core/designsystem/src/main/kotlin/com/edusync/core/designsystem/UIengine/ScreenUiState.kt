package com.edusync.core.designsystem.UIengine

import android.view.View

/**
 * Mutually exclusive UI state contract for async-loading screens.
 *
 * Guarantees that Skeleton Loading, Empty State, Error Card, and Success Content
 * can never paint on top of one another.
 */
sealed interface ScreenUiState<out T> {
    data object Loading : ScreenUiState<Nothing>
    data object Empty : ScreenUiState<Nothing>
    data class Error(val message: String) : ScreenUiState<Nothing>
    data class Success<T>(val data: T, val isRefreshing: Boolean = false) : ScreenUiState<T>
}

object ScreenStateRenderer {

    /**
     * Strictly applies mutually exclusive visibility across [loadingView], [emptyView],
     * [errorView], and [contentView]. Cancels stale view animations whenever a view is hidden
     * so overlapping states cannot occur during rapid transitions or back navigation.
     */
    fun apply(
        state: ScreenUiState<*>,
        loadingView: View? = null,
        emptyView: View? = null,
        errorView: View? = null,
        contentView: View? = null,
        useCrossfade: Boolean = true
    ) {
        when (state) {
            ScreenUiState.Loading -> {
                hideImmediately(emptyView)
                hideImmediately(errorView)
                if (useCrossfade && loadingView != null) {
                    SkeletonCrossfadeHelper.setLoading(
                        skeletonView = loadingView,
                        loading = true,
                        contentView = contentView,
                        emptyView = emptyView,
                        errorView = errorView
                    )
                } else {
                    showImmediately(loadingView)
                    hideImmediately(contentView, invisible = true)
                }
            }

            ScreenUiState.Empty -> {
                hideImmediately(errorView)
                hideImmediately(contentView, invisible = true)
                if (useCrossfade && loadingView != null) {
                    SkeletonCrossfadeHelper.setLoading(
                        skeletonView = loadingView,
                        loading = false,
                        contentView = null
                    )
                } else {
                    hideImmediately(loadingView)
                }
                showEmptyView(emptyView)
            }

            is ScreenUiState.Error -> {
                hideImmediately(emptyView)
                hideImmediately(contentView, invisible = true)
                if (useCrossfade && loadingView != null) {
                    SkeletonCrossfadeHelper.setLoading(
                        skeletonView = loadingView,
                        loading = false,
                        contentView = null
                    )
                } else {
                    hideImmediately(loadingView)
                }
                showImmediately(errorView)
            }

            is ScreenUiState.Success<*> -> {
                hideImmediately(emptyView)
                hideImmediately(errorView)
                if (useCrossfade && loadingView != null) {
                    SkeletonCrossfadeHelper.setLoading(
                        skeletonView = loadingView,
                        loading = false,
                        contentView = contentView
                    )
                } else {
                    hideImmediately(loadingView)
                    showImmediately(contentView)
                }
            }
        }
    }

    private fun hideImmediately(view: View?, invisible: Boolean = false) {
        if (view == null) return
        view.animate().cancel()
        if (view is SmartEmptyStateView) {
            view.setEmptyVisible(false)
        } else {
            view.visibility = if (invisible) View.INVISIBLE else View.GONE
            view.alpha = 1f
        }
    }

    private fun showImmediately(view: View?) {
        if (view == null) return
        view.animate().cancel()
        view.alpha = 1f
        view.visibility = View.VISIBLE
    }

    private fun showEmptyView(view: View?) {
        if (view == null) return
        if (view is SmartEmptyStateView) {
            view.setEmptyVisible(true)
        } else {
            showImmediately(view)
        }
    }
}
