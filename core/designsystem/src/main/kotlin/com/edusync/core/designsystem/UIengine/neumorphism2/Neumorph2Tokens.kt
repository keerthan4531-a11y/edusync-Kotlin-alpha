package com.edusync.core.designsystem.UIengine.neumorphism2

/**
 * Calibrated design token palette for **Pure Dark Neumorphism 2.0**.
 *
 * Engineered strictly for Pure Kotlin + Android XML Views (ZERO Jetpack Compose):
 * - Matte charcoal-slate canvas (#23262C) — never pure #000000 so both top-left light highlights
 *   (#3E4451) and bottom-right deep shadows (#0C0E11) sculpt bold, unmistakable 3D depth.
 * - Neumorphism 2.0 crisp 1dp directional border (#464C59 -> #383D47 -> #1A1C21) for WCAG clarity.
 * - Carved concave wells (#1A1C21 -> #21242B) with deep top-left trench (#111317) & bottom-right lip (#393E4A).
 * - Signature dual neon accents matching the studio UI kits:
 *   1) Electric Blue (#3378FF) -> Electric Violet (#8B52FF) -> Orchid Magenta (#EC48C8)
 *   2) Electric Cyan (#22D3EE -> #0EA5C6) for active segmented toggles, cyan pills & gauges.
 */
object Neumorph2Tokens {

    // --- Canvas & Sculpted Matte Dark Slate Surfaces ---
    const val CANVAS = 0xFF23262C.toInt()
    const val SHEET_SURFACE = 0xFF23262C.toInt()

    const val HERO_SURFACE_TOP = 0xFF2D313A.toInt()
    const val HERO_SURFACE_BOTTOM = 0xFF202329.toInt()

    const val SURFACE_TOP = 0xFF2A2E36.toInt()
    const val SURFACE_BOTTOM = 0xFF21242A.toInt()

    const val PILL_TOP = 0xFF2B2F38.toInt()
    const val PILL_BOTTOM = 0xFF21242B.toInt()

    const val INSET_TOP = 0xFF1A1C21.toInt()
    const val INSET_BOTTOM = 0xFF21242B.toInt()
    const val INSET_TRENCH = 0xFF111317.toInt()
    const val INSET_LIP = 0xFF393E4A.toInt()
    const val PRESSED_SURFACE = 0xFF181A1F.toInt()

    const val DIAL_CENTER_TOP = 0xFF292D35.toInt()
    const val DIAL_CENTER_BOTTOM = 0xFF1F2228.toInt()

    // --- Multi-Step Dual Shadows (Soft Feathered Top-Left Light & Bottom-Right Deep Shadow) ---
    const val SHADOW_LIGHT_OUTER = 0xFF2D3139.toInt()
    const val SHADOW_LIGHT_MID = 0xFF353A44.toInt()
    const val SHADOW_LIGHT = 0xFF3E4451.toInt()

    const val SHADOW_DARK_OUTER = 0xFF1A1C21.toInt()
    const val SHADOW_DARK_MID = 0xFF131519.toInt()
    const val SHADOW_DARK = 0xFF0C0E11.toInt()

    const val INNER_SHADOW_DARK = 0xF20D0F13.toInt()
    const val INNER_SHADOW_LIGHT = 0xD83D4350.toInt()

    // --- Neumorphism 2.0 Signature 1dp Directional Bevel Stroke ---
    const val STROKE_BASE = 0xFF383D47.toInt()
    const val BEVEL_TOP = 0xFF4A505F.toInt()
    const val HERO_BEVEL_TOP = 0xFF52596A.toInt()
    const val BEVEL_MID = 0xFF363B45.toInt()
    const val BEVEL_BOTTOM = 0xFF191B21.toInt()
    const val INSET_BEVEL_TOP = 0xFF101216.toInt()
    const val INSET_BEVEL_BOTTOM = 0xFF3B414E.toInt()

    // --- Signature Accent 1: Electric Blue -> Electric Violet -> Orchid Magenta ---
    const val NEON_MAGENTA = 0xFFEC48C8.toInt()
    const val NEON_VIOLET = 0xFF8B52FF.toInt()
    const val NEON_BLUE = 0xFF3378FF.toInt()
    const val NEON_GLOW = 0x998B52FF.toInt()
    const val NEON_RIM = 0x99F07BE0.toInt()
    const val NEON_ACTIVE_TINT = 0xFFCC72FF.toInt()

    val NEON_GRADIENT_COLORS = intArrayOf(NEON_MAGENTA, NEON_VIOLET, NEON_BLUE)
    val NEON_GRADIENT_POSITIONS = floatArrayOf(0f, 0.48f, 1f)

    // Sweep order for circular gauges (Blue -> Violet -> Magenta -> Blue)
    val NEON_GAUGE_SWEEP_COLORS = intArrayOf(NEON_BLUE, NEON_VIOLET, NEON_MAGENTA, NEON_BLUE)
    val NEON_GAUGE_SWEEP_POSITIONS = floatArrayOf(0f, 0.38f, 0.78f, 1f)

    // --- Signature Accent 2: Electric Cyan (Segmented Toggles, Cyan CTAs & Meters) ---
    const val CYAN_BRIGHT = 0xFF22D3EE.toInt()
    const val CYAN_DEEP = 0xFF0EA5C6.toInt()
    const val CYAN_GLOW = 0x8822D3EE.toInt()
    val CYAN_GRADIENT_COLORS = intArrayOf(CYAN_BRIGHT, CYAN_DEEP)

    // --- Pearl Silver Toggle Knob (OFF state) ---
    const val PEARL_OUTER_TOP = 0xFFF4F6FA.toInt()
    const val PEARL_OUTER_BOTTOM = 0xFFB0B7C5.toInt()
    const val PEARL_INNER_TOP = 0xFFC5CCD9.toInt()
    const val PEARL_INNER_BOTTOM = 0xFFEBEFF5.toInt()

    // --- Typography & Dividers ---
    const val TEXT_PRIMARY = 0xFFFFFFFF.toInt()
    const val TEXT_SECONDARY = 0xFF9AA0AE.toInt()
    const val TEXT_MUTED = 0xFF6E7483.toInt()
    const val DIVIDER_DASH = 0x4C525866
    const val NAV_INACTIVE = 0xFF828898.toInt()

    // --- Geometry (dp) ---
    const val RADIUS_HERO_DP = 22f
    const val RADIUS_CARD_DP = 18f
    const val RADIUS_INSET_DP = 16f
    const val RADIUS_BUTTON_DP = 14f
    const val RADIUS_PILL_DP = 999f
}
