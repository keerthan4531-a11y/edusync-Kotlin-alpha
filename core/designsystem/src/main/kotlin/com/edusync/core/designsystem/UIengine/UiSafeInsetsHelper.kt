package com.edusync.core.designsystem.UIengine

import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView

/**
 * Centralized Edge-to-Edge, IME (Keyboard), and Floating-Dock Scroll Insets Guard.
 *
 * Fixes two systemic layout bugs across all Android 10–16 devices:
 * 1. IME Overlap: listens to [WindowInsetsCompat.Type.ime] so opening the keyboard in
 *    Coding Arena, Code Coach, Resume Scorer, or Chat screens smoothly hides the floating
 *    bottom dock and lifts content above the keyboard.
 * 2. Hard List Cutoff: applies safe top/bottom clearance directly to inner [RecyclerView]
 *    and [ScrollView] containers with `clipToPadding = false` (e.g. Mail, Notifications,
 *    HOD/Faculty lists) so cards glide behind the floating glass dock instead of clipping.
 */
object UiSafeInsetsHelper {

    data class InsetMetrics(
        val topSystemInset: Int,
        val bottomSystemInset: Int,
        val imeBottomInset: Int,
        val isKeyboardOpen: Boolean
    )

    fun installEdgeToEdgeWithIme(
        rootContainer: View,
        fragmentContainer: View,
        onInsetsUpdated: (InsetMetrics) -> Unit
    ) {
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > bars.bottom

            val targetContainerBottom = if (keyboardVisible) ime.bottom else 0
            if (fragmentContainer.paddingBottom != targetContainerBottom) {
                fragmentContainer.updatePadding(bottom = targetContainerBottom)
            }

            onInsetsUpdated(
                InsetMetrics(
                    topSystemInset = bars.top,
                    bottomSystemInset = bars.bottom,
                    imeBottomInset = ime.bottom,
                    isKeyboardOpen = keyboardVisible
                )
            )
            insets
        }
    }

    /**
     * Ensures both root scrollable surfaces AND nested [RecyclerView]/[ScrollView] list surfaces
     * (like Mail, Notifications, Faculty/HOD lists) maintain floating-bar safe padding with
     * `clipToPadding = false` so scrolled rows never cut off abruptly above the dock.
     */
    fun applySafeScrollPadding(
        fragmentRoot: View,
        minTopPad: Int,
        minBottomPad: Int
    ) {
        if (fragmentRoot.paddingTop in 1 until minTopPad) {
            fragmentRoot.updatePadding(top = minTopPad)
        }
        if (fragmentRoot is ScrollView || fragmentRoot is NestedScrollView || fragmentRoot is RecyclerView) {
            if (fragmentRoot.paddingBottom < minBottomPad) {
                fragmentRoot.updatePadding(bottom = minBottomPad)
            }
            if (fragmentRoot is ViewGroup) {
                fragmentRoot.clipToPadding = false
            }
            return
        }

        // For composite LinearLayout/FrameLayout roots (Mail, Notifications, HOD/Faculty lists),
        // locate the primary vertical list/scroll child and grant it smooth clipToPadding=false bottom room.
        val innerScroll = findPrimaryVerticalScrollChild(fragmentRoot, depth = 0)
        if (innerScroll != null) {
            if (innerScroll.paddingTop in 1 until minTopPad) {
                innerScroll.updatePadding(top = minTopPad)
            }
            if (innerScroll.paddingBottom < minBottomPad) {
                innerScroll.updatePadding(bottom = minBottomPad)
            }
            innerScroll.clipToPadding = false
        } else if (fragmentRoot.paddingBottom in 1 until minBottomPad) {
            fragmentRoot.updatePadding(bottom = minBottomPad)
        }
    }

    private fun findPrimaryVerticalScrollChild(view: View, depth: Int): ViewGroup? {
        if (depth > 3 || view !is ViewGroup) return null
        for (i in 0 until view.childCount) {
            val child = view.getChildAt(i)
            if (child is ScrollView || child is NestedScrollView || child is RecyclerView) {
                return child as ViewGroup
            }
        }
        for (i in 0 until view.childCount) {
            val nested = findPrimaryVerticalScrollChild(view.getChildAt(i), depth + 1)
            if (nested != null) return nested
        }
        return null
    }
}
