package com.edusync.core.designsystem.UIengine.neumorphism2

/**
 * Calibrated design token palette for **Velvety Soft Dark Neumorphism 2.0**.
 *
 * Strictly Pure Kotlin + Android XML Views (ZERO Jetpack Compose):
 * - Rich matte soft-slate canvas (`#262A32`) — gives generous luminance headroom both brighter
 *   and darker so wide Gaussian top-left highlights (`#3F4758`) and deep velvety bottom-right
 *   shadows (`#0A0C10`) melt organically into the surface just like Ceramic Light Mode!
 * - Whisper-soft translucent specular bevel (`0x34FFFFFF` -> `0x0AFFFFFF` -> `0x28000000`)
 *   instead of an opaque solid outline, preserving the true soft molded-clay neumorphism feel.
 * - Signature Dual Neon Accents:
 *   1) Electric Purple `#5B5CE6` -> Electric Violet `#8B52FF` -> Neon Pink `#E03E8C`
 *   2) Electric Cyan `#26D0CE` / `#00E5FF` for eyebrows, active tabs, toggles, badges & pressed rims.
 */
object Neumorph2Tokens {

    // --- Canvas & Velvety Matte Soft-Slate Surfaces (#262A32) ---
    const val CANVAS = 0xFF262A32.toInt()
    const val SHEET_SURFACE = 0xFF2B303A.toInt()

    const val HERO_SURFACE_TOP = 0xFF313743.toInt()
    const val HERO_SURFACE_BOTTOM = 0xFF1E2229.toInt()

    const val SURFACE_TOP = 0xFF2E333E.toInt()
    const val SURFACE_BOTTOM = 0xFF1F232A.toInt()

    const val PILL_TOP = 0xFF303641.toInt()
    const val PILL_BOTTOM = 0xFF20242C.toInt()

    // --- Carved Concave / Inset Recessed Well (#1A1D24 -> #272C35) ---
    const val INSET_TOP = 0xFF1A1D24.toInt()
    const val INSET_BOTTOM = 0xFF272C35.toInt()
    const val INSET_TRENCH = 0xFF111319.toInt()
    const val INSET_LIP = 0xFF3E4656.toInt()
    const val PRESSED_SURFACE = 0xFF1C1F26.toInt()

    const val DIAL_CENTER_TOP = 0xFF2F3540.toInt()
    const val DIAL_CENTER_BOTTOM = 0xFF1F232B.toInt()

    // --- Creamy Soft Gaussian Dual Shadows (Wide Velvety Relief) ---
    const val SHADOW_LIGHT_OUTER = 0xFF2E333E.toInt()
    const val SHADOW_LIGHT_MID = 0xFF373E4C.toInt()
    const val SHADOW_LIGHT = 0xFF424B5D.toInt()

    const val SHADOW_DARK_OUTER = 0xFF1A1D24.toInt()
    const val SHADOW_DARK_MID = 0xFF12151B.toInt()
    const val SHADOW_DARK = 0xFF0A0C10.toInt()

    const val INNER_SHADOW_DARK = 0xF00A0C10.toInt()
    const val INNER_SHADOW_LIGHT = 0xDC434C5F.toInt()

    // --- Whisper-Soft Translucent Specular Bevel (Never a harsh opaque box border) ---
    const val STROKE_BASE = 0x1EFFFFFF
    const val BEVEL_TOP = 0x34FFFFFF
    const val HERO_BEVEL_TOP = 0x42FFFFFF
    const val BEVEL_MID = 0x0AFFFFFF
    const val BEVEL_BOTTOM = 0x28000000
    const val INSET_BEVEL_TOP = 0x48000000
    const val INSET_BEVEL_BOTTOM = 0x2EFFFFFF

    // --- Signature Accent 1: Purple (#5B5CE6) -> Violet (#8B52FF) -> Pink (#E03E8C) ---
    const val NEON_MAGENTA = 0xFFE03E8C.toInt()
    const val NEON_VIOLET = 0xFF8B52FF.toInt()
    const val NEON_BLUE = 0xFF5B5CE6.toInt()
    const val NEON_GLOW = 0x8C8B52FF.toInt()
    const val NEON_RIM = 0x90F06BB8.toInt()
    const val NEON_ACTIVE_TINT = 0xFFE056FD.toInt()

    val NEON_GRADIENT_COLORS = intArrayOf(NEON_MAGENTA, NEON_VIOLET, NEON_BLUE)
    val NEON_GRADIENT_POSITIONS = floatArrayOf(0f, 0.48f, 1f)

    // Sweep order for circular gauges (Purple -> Violet -> Pink -> Purple)
    val NEON_GAUGE_SWEEP_COLORS = intArrayOf(NEON_BLUE, NEON_VIOLET, NEON_MAGENTA, NEON_BLUE)
    val NEON_GAUGE_SWEEP_POSITIONS = floatArrayOf(0f, 0.36f, 0.76f, 1f)

    // --- Signature Accent 2: Electric Cyan (#26D0CE / #00E5FF) ---
    const val CYAN_BRIGHT = 0xFF26D0CE.toInt()
    const val CYAN_ELECTRIC = 0xFF00E5FF.toInt()
    const val CYAN_DEEP = 0xFF0EA5C6.toInt()
    const val CYAN_GLOW = 0x8526D0CE.toInt()
    val CYAN_GRADIENT_COLORS = intArrayOf(CYAN_ELECTRIC, CYAN_BRIGHT)

    // --- Pearl Silver Toggle Knob (OFF state) ---
    const val PEARL_OUTER_TOP = 0xFFF4F6FA.toInt()
    const val PEARL_OUTER_BOTTOM = 0xFFB0B7C5.toInt()
    const val PEARL_INNER_TOP = 0xFFC5CCD9.toInt()
    const val PEARL_INNER_BOTTOM = 0xFFEBEFF5.toInt()

    // --- Typography & Dividers ---
    const val TEXT_PRIMARY = 0xFFFFFFFF.toInt()
    const val TEXT_SECONDARY = 0xFF9FA6B5.toInt()
    const val TEXT_MUTED = 0xFF767D8C.toInt()
    const val DIVIDER_DASH = 0x4C525866
    const val NAV_INACTIVE = 0xFF838A99.toInt()

    // --- Geometry (dp) — Matches Ceramic Light's smooth organic curvature ---
    const val RADIUS_HERO_DP = 26f
    const val RADIUS_CARD_DP = 22f
    const val RADIUS_INSET_DP = 18f
    const val RADIUS_BUTTON_DP = 16f
    const val RADIUS_PILL_DP = 999f
}
