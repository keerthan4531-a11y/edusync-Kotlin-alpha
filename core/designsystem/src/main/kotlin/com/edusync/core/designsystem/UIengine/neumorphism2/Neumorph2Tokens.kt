package com.edusync.core.designsystem.UIengine.neumorphism2

/**
 * Calibrated design token palette for **Pure Dark Neumorphism 2.0**.
 *
 * Crafted strictly for Android XML Views + Pure Kotlin Canvas rendering:
 * - Velvety matte graphite charcoal canvas (#27292F) that lets both top-left soft
 *   highlights (#3F434F) and deep bottom-right drop shadows (#121317) sculpt true 3D depth.
 * - Carved concave wells (#1E2026 -> #282B33) with directional inner shadows.
 * - Signature electric neon gradient accent: Orchid Magenta (#E056FD) -> Electric Violet (#8E54F8)
 *   -> Neon Azure Blue (#2F7BFF) for gauges, equalizer bars, active toggles, orbs, and primary CTAs.
 */
object Neumorph2Tokens {

    // --- Canvas & Sculpted Dark Graphite Surfaces ---
    const val CANVAS = 0xFF27292F.toInt()
    const val SHEET_SURFACE = 0xFF25272D.toInt()

    const val HERO_SURFACE_TOP = 0xFF343741.toInt()
    const val HERO_SURFACE_BOTTOM = 0xFF23252C.toInt()

    const val SURFACE_TOP = 0xFF30333C.toInt()
    const val SURFACE_BOTTOM = 0xFF24262D.toInt()

    const val PILL_TOP = 0xFF32353F.toInt()
    const val PILL_BOTTOM = 0xFF25272E.toInt()

    const val INSET_TOP = 0xFF1D1F25.toInt()
    const val INSET_BOTTOM = 0xFF282B33.toInt()

    const val DIAL_CENTER_TOP = 0xFF2C2F38.toInt()
    const val DIAL_CENTER_BOTTOM = 0xFF212329.toInt()

    // --- Dual Tactile Shadows (Outer Extruded & Inner Recessed) ---
    const val SHADOW_LIGHT = 0xFF3F4350.toInt()
    const val SHADOW_DARK = 0xFF111216.toInt()

    const val INNER_SHADOW_DARK = 0xEC0E0F13.toInt()
    const val INNER_SHADOW_LIGHT = 0xC6454957.toInt()

    // --- Machined Edge Bevels ---
    const val BEVEL_TOP = 0x36FFFFFF
    const val HERO_BEVEL_TOP = 0x42FFFFFF
    const val BEVEL_MID = 0x0CFFFFFF
    const val BEVEL_BOTTOM = 0x05FFFFFF
    const val INSET_BEVEL_TOP = 0x0AFFFFFF
    const val INSET_BEVEL_BOTTOM = 0x26FFFFFF

    // --- Signature Orchid -> Electric Violet -> Neon Azure Gradient ---
    const val NEON_MAGENTA = 0xFFE056FD.toInt()
    const val NEON_VIOLET = 0xFF8E54F8.toInt()
    const val NEON_BLUE = 0xFF2F7BFF.toInt()
    const val NEON_GLOW = 0x8A8E54F8.toInt()
    const val NEON_RIM = 0x88E879F9.toInt()
    const val NEON_ACTIVE_TINT = 0xFFC56CFF.toInt()

    val NEON_GRADIENT_COLORS = intArrayOf(NEON_MAGENTA, NEON_VIOLET, NEON_BLUE)
    val NEON_GRADIENT_POSITIONS = floatArrayOf(0f, 0.48f, 1f)

    // Sweep order for circular gauges (Azure -> Violet -> Orchid -> Azure)
    val NEON_GAUGE_SWEEP_COLORS = intArrayOf(NEON_BLUE, NEON_VIOLET, NEON_MAGENTA, NEON_BLUE)
    val NEON_GAUGE_SWEEP_POSITIONS = floatArrayOf(0f, 0.36f, 0.78f, 1f)

    // --- Pearl Silver Toggle Knob (OFF state) ---
    const val PEARL_OUTER_TOP = 0xFFF4F6FA.toInt()
    const val PEARL_OUTER_BOTTOM = 0xFFB0B7C5.toInt()
    const val PEARL_INNER_TOP = 0xFFC8CEDB.toInt()
    const val PEARL_INNER_BOTTOM = 0xFFEBEFF5.toInt()

    // --- Typography & Dividers ---
    const val TEXT_PRIMARY = 0xFFFFFFFF.toInt()
    const val TEXT_SECONDARY = 0xFF9398A6.toInt()
    const val TEXT_MUTED = 0xFF6B707E.toInt()
    const val DIVIDER_DASH = 0x44505564
    const val NAV_INACTIVE = 0xFF7D8292.toInt()

    // --- Geometry (dp) ---
    const val RADIUS_HERO_DP = 24f
    const val RADIUS_CARD_DP = 20f
    const val RADIUS_INSET_DP = 16f
    const val RADIUS_BUTTON_DP = 14f
    const val RADIUS_PILL_DP = 999f
}
