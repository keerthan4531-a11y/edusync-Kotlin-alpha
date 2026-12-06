package com.edusync.core.designsystem.glass

import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import com.edusync.core.designsystem.DesignTokens
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard

/**
 * Automatically applies iOS 26 45° AGSL BlendMode.PLUS specular rim ([GlassView.rim])
 * exclusively to glass cards (`bg_glass_card`) and glass pills (`bg_glass_pill`) in Liquid Glass mode.
 */
object GlassRimHelper {

    private val TAG_RIM_APPLIED = R.id.tag_glass_rim_applied

    fun applyToTree(root: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val ctx = root.context
        if (!ThemeManager.isLiquidGlass(ctx)) return
        if (!LowRamRenderGuard.shouldAttachGlassRim(ctx)) return

        val cardCs = ctx.getDrawable(R.drawable.bg_glass_card)?.constantState
        val pillCs = ctx.getDrawable(R.drawable.bg_glass_pill)?.constantState
        if (cardCs == null && pillCs == null) return

        applyRecursive(root, cardCs, pillCs, LowRamRenderGuard.shouldUseRimBlur(ctx))
    }

    private fun applyRecursive(
        view: View,
        cardCs: Drawable.ConstantState?,
        pillCs: Drawable.ConstantState?,
        enableBlur: Boolean
    ) {
        if (view.getTag(TAG_RIM_APPLIED) != true) {
            val bgCs = view.background?.constantState
            val density = view.resources.displayMetrics.density
            val cornerPx = when {
                bgCs != null && bgCs == cardCs -> DesignTokens.RADIUS_CARD_DP * density
                bgCs != null && bgCs == pillCs -> 999f * density
                else -> -1f
            }
            if (cornerPx > 0f) {
                val rim = GlassView.rim(cornerPx, density, enableBlur)
                val existingFg = view.foreground
                view.foreground = if (existingFg != null) {
                    LayerDrawable(arrayOf(existingFg, rim))
                } else {
                    rim
                }
                view.setTag(TAG_RIM_APPLIED, true)
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyRecursive(view.getChildAt(i), cardCs, pillCs, enableBlur)
            }
        }
    }
}
