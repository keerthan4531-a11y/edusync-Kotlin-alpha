package com.edusync.core.designsystem

import android.content.Context
import androidx.core.content.ContextCompat

/**
 * Centralized 2026 iOS-grade design tokens & concentric geometry helpers.
 * Enforces mathematical concentric corner radii (R_inner = R_outer - padding)
 * and semantic surface elevation across all 3 flagship visual modes.
 */
object DesignTokens {

    /** Outer card / container radius in dp. */
    const val RADIUS_HERO_DP = 28f
    const val RADIUS_CARD_DP = 24f
    const val RADIUS_INSET_DP = 16f
    const val RADIUS_PILL_DP = 999f
    const val RADIUS_NAV_CAPSULE_DP = 34f

    /** Standard editorial spacing rhythm in dp. */
    const val SPACE_XS_DP = 6f
    const val SPACE_SM_DP = 10f
    const val SPACE_MD_DP = 16f
    const val SPACE_LG_DP = 22f
    const val SPACE_XL_DP = 28f

    /**
     * Computes Apple iOS 26 concentric inner corner radius:
     * `R_inner = max(minRadiusDp, R_outer - insetDp)`
     */
    fun concentricRadiusDp(outerRadiusDp: Float, insetDp: Float, minRadiusDp: Float = 8f): Float {
        return (outerRadiusDp - insetDp).coerceAtLeast(minRadiusDp)
    }

    fun concentricRadiusPx(context: Context, outerRadiusDp: Float, insetDp: Float): Float {
        return concentricRadiusDp(outerRadiusDp, insetDp) * context.resources.displayMetrics.density
    }

    /** Ceramic Light Neumorphism 2.0 calibrated palette constants. */
    object CeramicLight {
        const val CANVAS = 0xFFE8ECF2.toInt()
        const val SURFACE_TOP = 0xFFF0F3F8.toInt()
        const val SURFACE_BOTTOM = 0xFFE1E6EE.toInt()
        const val INSET_TOP = 0xFFDDE3EC.toInt()
        const val INSET_BOTTOM = 0xFFECEFF5.toInt()
        const val SHADOW_LIGHT = 0xFAFFFFFF.toInt()
        const val SHADOW_DARK = 0xFFC0C9D7.toInt()
        const val INNER_SHADOW_DARK = 0xCCB7C1D0.toInt()
        const val INNER_SHADOW_LIGHT = 0xF2FFFFFF.toInt()
        const val BEVEL_TOP = 0xCCFFFFFF.toInt()
        const val BEVEL_BOTTOM = 0x1F8A96AA.toInt()
    }

    /** Obsidian Dark Neumorphism 2.0 calibrated palette constants. */
    object ObsidianDark {
        const val CANVAS = 0xFF1B1E26.toInt()
        const val SURFACE_TOP = 0xFF232732.toInt()
        const val SURFACE_BOTTOM = 0xFF181B22.toInt()
        const val INSET_TOP = 0xFF13161C.toInt()
        const val INSET_BOTTOM = 0xFF1E222B.toInt()
        const val SHADOW_LIGHT = 0xFF2B3140.toInt()
        const val SHADOW_DARK = 0xFF0A0C10.toInt()
        const val INNER_SHADOW_DARK = 0xD9080A0E.toInt()
        const val INNER_SHADOW_LIGHT = 0x99303747.toInt()
        const val BEVEL_TOP = 0x1EFFFFFF.toInt()
        const val BEVEL_BOTTOM = 0x05FFFFFF.toInt()
    }

    fun accentColor(context: Context): Int = ContextCompat.getColor(context, R.color.edusync_accent)
    fun primaryInk(context: Context): Int = ContextCompat.getColor(context, R.color.mobile_color_on_surface)
    fun secondaryInk(context: Context): Int = ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary)
}
