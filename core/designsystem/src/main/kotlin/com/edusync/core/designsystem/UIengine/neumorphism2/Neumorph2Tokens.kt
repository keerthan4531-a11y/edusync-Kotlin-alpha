package com.edusync.core.designsystem.UIengine.neumorphism2

/**
 * Calibrated design token palette for **Pure Dark Neumorphism 2.0**.
 *
 * Strictly Pure Kotlin + Android XML Views (ZERO Jetpack Compose):
 * - Matte charcoal-slate canvas (`#22252A`) — distinct from Obsidian `#1B1E26` and never pure
 *   `#000000`, so soft-blurred top-left highlights (`#3D4350`) and deep pitch-black bottom-right
 *   shadows (`#0B0D10`) pop with dramatic, unmistakable 3D relief.
 * - Neumorphism 2.0 subtle `1dp` border (`#363B42` with `#454C59` top-left sheen).
 * - Signature Dual Neon Accents directly matching the 3 reference screenshots:
 *   1) Electric Purple `#5B5CE6` -> Electric Violet `#8B52FF` -> Neon Pink `#E03E8C`
 *   2) Electric Cyan `#26D0CE` / `#00E5FF` for eyebrows, active tabs, toggles, badges & pressed rims.
 */
object Neumorph2Tokens {

    // --- Canvas & Matte Charcoal-Slate Surfaces (#22252A exact match to reference kit) ---
    const val CANVAS = 0xFF22252A.toInt()
    const val SHEET_SURFACE = 0xFF22252A.toInt()

    const val HERO_SURFACE_TOP = 0xFF2B2F37.toInt()
    const val HERO_SURFACE_BOTTOM = 0xFF1E2126.toInt()

    const val SURFACE_TOP = 0xFF282C33.toInt()
    const val SURFACE_BOTTOM = 0xFF1F2228.toInt()

    const val PILL_TOP = 0xFF2A2E36.toInt()
    const val PILL_BOTTOM = 0xFF202329.toInt()

    // --- Carved Concave / Inset Recessed Well (#181A1E -> #20232A) ---
    const val INSET_TOP = 0xFF181A1E.toInt()
    const val INSET_BOTTOM = 0xFF21242B.toInt()
    const val INSET_TRENCH = 0xFF101216.toInt()
    const val INSET_LIP = 0xFF393F4C.toInt()
    const val PRESSED_SURFACE = 0xFF191B1E.toInt()

    const val DIAL_CENTER_TOP = 0xFF272B32.toInt()
    const val DIAL_CENTER_BOTTOM = 0xFF1E2127.toInt()

    // --- Soft Gaussian Dual Shadows (Bold Studio Contrast for Real 3D Depth) ---
    const val SHADOW_LIGHT_OUTER = 0xFF2D3138.toInt()
    const val SHADOW_LIGHT_MID = 0xFF343943.toInt()
    const val SHADOW_LIGHT = 0xFF3F4654.toInt()

    const val SHADOW_DARK_OUTER = 0xFF16181B.toInt()
    const val SHADOW_DARK_MID = 0xFF111317.toInt()
    const val SHADOW_DARK = 0xFF0A0C0F.toInt()

    const val INNER_SHADOW_DARK = 0xF50A0C0F.toInt()
    const val INNER_SHADOW_LIGHT = 0xDC3C4250.toInt()

    // --- Neumorphism 2.0 Signature 1dp Directional Contrast Stroke ---
    const val STROKE_BASE = 0xFF363B42.toInt()
    const val BEVEL_TOP = 0xFF474E5C.toInt()
    const val HERO_BEVEL_TOP = 0xFF515969.toInt()
    const val BEVEL_MID = 0xFF363B42.toInt()
    const val BEVEL_BOTTOM = 0xFF17191E.toInt()
    const val INSET_BEVEL_TOP = 0xFF0E1014.toInt()
    const val INSET_BEVEL_BOTTOM = 0xFF3B414E.toInt()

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
    const val TEXT_SECONDARY = 0xFF9AA0AE.toInt()
    const val TEXT_MUTED = 0xFF727885.toInt()
    const val DIVIDER_DASH = 0x4C525866
    const val NAV_INACTIVE = 0xFF7E8492.toInt()

    // --- Geometry (dp) ---
    const val RADIUS_HERO_DP = 22f
    const val RADIUS_CARD_DP = 18f
    const val RADIUS_INSET_DP = 16f
    const val RADIUS_BUTTON_DP = 14f
    const val RADIUS_PILL_DP = 999f
}
