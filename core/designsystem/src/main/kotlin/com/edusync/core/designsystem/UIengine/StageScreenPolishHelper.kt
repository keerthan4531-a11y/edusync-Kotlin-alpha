package com.edusync.core.designsystem.UIengine

import android.view.View
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.glass.Haptics

/**
 * Uniform Fragment chrome + low-RAM scroll optimization + safe dock/cutout padding helper.
 * Automatically hides redundant in-fragment back pills when MainActivity's top bar already renders Back.
 */
object StageScreenPolishHelper {

    fun apply(
        fragment: Fragment,
        root: View,
        backButton: View? = null,
        minTopDp: Int = 106,
        minBottomDp: Int = 108
    ) {
        if (backButton != null) {
            if (fragment.parentFragmentManager.backStackEntryCount > 0) {
                backButton.visibility = View.GONE
            } else {
                backButton.setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    fragment.parentFragmentManager.popBackStack()
                }
            }
        }
        val density = root.resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            fragmentRoot = root,
            minTopPad = (minTopDp * density).toInt(),
            minBottomPad = (minBottomDp * density).toInt()
        )
    }
}
