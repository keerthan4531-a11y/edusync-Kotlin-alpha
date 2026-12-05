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

    /** Ceramic Light Neumorphism 2.0 calibrated Porsche / Braun Porcelain palette constants. */
    object CeramicLight {
        const val CANVAS = 0xFFE8ECF2.toInt()
        const val HERO_SURFACE_TOP = 0xFFF6F8FC.toInt()
        const val HERO_SURFACE_BOTTOM = 0xFFE2E7F0.toInt()
        const val SURFACE_TOP = 0xFFF3F6FA.toInt()
        const val SURFACE_BOTTOM = 0xFFE2E7F0.toInt()
        const val INSET_TOP = 0xFFD5DDE9.toInt()
        const val INSET_BOTTOM = 0xFFF0F4FA.toInt()
        const val SHADOW_LIGHT = 0xFFFFFFFF.toInt()
        const val SHADOW_DARK = 0xFFB8C4D6.toInt()
        const val INNER_SHADOW_DARK = 0xDCA9B7CC.toInt()
        const val INNER_SHADOW_LIGHT = 0xFCFFFFFF.toInt()
        const val BEVEL_TOP = 0xE6FFFFFF.toInt()
        const val HERO_BEVEL_TOP = 0xF2FFFFFF.toInt()
        const val BEVEL_BOTTOM = 0x268896AE.toInt()
    }

    /** Obsidian Dark Neumorphism 2.0 calibrated Bang & Olufsen Matte Titanium palette constants. */
    object ObsidianDark {
        const val CANVAS = 0xFF1B1E26.toInt()
        const val HERO_SURFACE_TOP = 0xFF2B3140.toInt()
        const val HERO_SURFACE_BOTTOM = 0xFF161921.toInt()
        const val SURFACE_TOP = 0xFF262B38.toInt()
        const val SURFACE_BOTTOM = 0xFF171A22.toInt()
        const val INSET_TOP = 0xFF11131A.toInt()
        const val INSET_BOTTOM = 0xFF202532.toInt()
        const val SHADOW_LIGHT = 0xFF323A4D.toInt()
        const val SHADOW_DARK = 0xFF07090D.toInt()
        const val INNER_SHADOW_DARK = 0xEA06080C.toInt()
        const val INNER_SHADOW_LIGHT = 0xB8384258.toInt()
        const val BEVEL_TOP = 0x26FFFFFF.toInt()
        const val HERO_BEVEL_TOP = 0x30FFFFFF.toInt()
        const val BEVEL_BOTTOM = 0x05FFFFFF.toInt()
    }

    fun accentColor(context: Context): Int = ContextCompat.getColor(context, R.color.edusync_accent)
    fun primaryInk(context: Context): Int = ContextCompat.getColor(context, R.color.mobile_color_on_surface)
    fun secondaryInk(context: Context): Int = ContextCompat.getColor(context, R.color.mobile_color_on_surface_secondary)
}
