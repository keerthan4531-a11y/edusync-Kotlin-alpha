package com.edusync.core.designsystem.glass

import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import com.edusync.core.designsystem.R

/**
 * Automatically applies MeeTube's 45° AGSL BlendMode.PLUS specular rim ([GlassView.rim])
 * to every glass card & pill inside a ViewGroup tree.
 */
object GlassRimHelper {

    private val TAG_RIM_APPLIED = R.id.tag_glass_rim_applied

    fun applyToTree(root: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (root.getTag(TAG_RIM_APPLIED) != true && com.edusync.core.designsystem.ThemeManager.isLiquidGlass(root.context)) {
            val bg = root.background
            if (bg is LayerDrawable) {
                val density = root.resources.displayMetrics.density
                val cornerPx = if (root.height > (56 * density)) 22f * density else 23f * density
                val rim = GlassView.rim(cornerPx, density)
                val existingFg = root.foreground
                root.foreground = if (existingFg != null) {
                    LayerDrawable(arrayOf(existingFg, rim))
                } else {
                    rim
                }
                root.setTag(TAG_RIM_APPLIED, true)
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyToTree(root.getChildAt(i))
            }
        }
    }
}
