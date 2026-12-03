package com.edusync.core.designsystem.glass

import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import com.edusync.core.designsystem.DesignTokens
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.ThemeManager

/**
 * Automatically applies iOS 26 45° AGSL BlendMode.PLUS specular rim ([GlassView.rim])
 * to glass cards & pills inside a ViewGroup tree exclusively in Liquid Glass mode.
 */
object GlassRimHelper {

    private val TAG_RIM_APPLIED = R.id.tag_glass_rim_applied

    fun applyToTree(root: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (!ThemeManager.isLiquidGlass(root.context)) return

        if (root.getTag(TAG_RIM_APPLIED) != true) {
            val bg = root.background
            if (bg is LayerDrawable && bg !is RippleDrawable) {
                val density = root.resources.displayMetrics.density
                val cornerPx = if (root is ViewGroup || root.height > (56 * density)) {
                    DesignTokens.RADIUS_CARD_DP * density
                } else {
                    22f * density
                }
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
