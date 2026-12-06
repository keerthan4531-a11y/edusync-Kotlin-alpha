package com.edusync.core.designsystem.UIengine

import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView

/**
 * Whole-app Scroll & Section Rhythm Unifier (Pure Kotlin + XML Views).
 *
 * Ensures every [ScrollView], [NestedScrollView], [HorizontalScrollView], and [RecyclerView]
 * across all 12 modules maintains `clipToPadding = false` and smooth overScroll behavior so
 * floating cards, shadows, and lists glide effortlessly beneath the floating top bar and dock.
 */
object SectionStyleUnifier {

    fun unifyScrollSurfaces(root: View) {
        unifyRecursive(root, depth = 0)
    }

    private fun unifyRecursive(view: View, depth: Int) {
        if (depth > 8) return
        when (view) {
            is ScrollView, is NestedScrollView, is HorizontalScrollView, is RecyclerView -> {
                (view as ViewGroup).clipToPadding = false
                view.isVerticalScrollBarEnabled = false
                view.isHorizontalScrollBarEnabled = false
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                unifyRecursive(view.getChildAt(i), depth + 1)
            }
        }
    }
}
