package com.edusync.core.designsystem.UIengine.neumorphism2

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.ThemeManager

/**
 * Whole-app Pure Dark Neumorphism 2.0 View-Tree Styler.
 *
 * Transforms EVERY EduSync XML surface across all 12 modules into authentic, studio-soft
 * **Pure Dark Neumorphism 2.0** (100% Pure Kotlin + XML Views, zero Jetpack Compose):
 * - Cards & Hero Pedestals -> Soft Gaussian-blurred 3D extruded `#22252A` surfaces + 1dp `#363B42` stroke
 * - Pills & Circular Icon Buttons -> Soft 3D extruded pills that depress with glowing `#00E5FF` cyan rim
 * - Search Bars, Inputs & Inset Wells -> Soft-blurred carved concave `#181A1E` cavities
 * - Primary CTAs, Avatars & Orbs -> Glowing Purple `#5B5CE6` -> Pink `#E03E8C` neon surfaces
 * - Cobalt Blue (`#60A5FA`) eyebrows, links & accent icons -> Vibrant Electric Cyan (`#26D0CE`)
 *   so EVERY page has a bold, unmistakable Dark Neumorphism 2.0 identity distinct from Obsidian!
 */
object Neumorph2TreeApplier {

    data class DrawableStates(
        val cardCs: Drawable.ConstantState?,
        val pillCs: Drawable.ConstantState?,
        val insetCs: Drawable.ConstantState?,
        val accentSoftPillCs: Drawable.ConstantState?,
        val primaryPillCs: Drawable.ConstantState?,
        val streakDotCs: Drawable.ConstantState?,
        val liveDotCs: Drawable.ConstantState?,
        val sheetCs: Drawable.ConstantState?,
        val avatarCs: Drawable.ConstantState?,
        val heroAuraCs: Drawable.ConstantState?,
        val cobaltAccentColor: Int,
        val cobaltDeepColor: Int
    )

    fun captureStates(view: View): DrawableStates {
        val ctx = view.context
        return DrawableStates(
            cardCs = ctx.getDrawable(R.drawable.bg_glass_card)?.constantState,
            pillCs = ctx.getDrawable(R.drawable.bg_glass_pill)?.constantState,
            insetCs = ctx.getDrawable(R.drawable.bg_neu_inset)?.constantState,
            accentSoftPillCs = ctx.getDrawable(R.drawable.bg_accent_soft_pill)?.constantState,
            primaryPillCs = ctx.getDrawable(R.drawable.bg_primary_pill)?.constantState,
            streakDotCs = ctx.getDrawable(R.drawable.bg_streak_dot_active)?.constantState,
            liveDotCs = ctx.getDrawable(R.drawable.bg_status_dot_live)?.constantState,
            sheetCs = ctx.getDrawable(R.drawable.bg_glass_sheet)?.constantState,
            avatarCs = ctx.getDrawable(R.drawable.bg_avatar_circle)?.constantState,
            heroAuraCs = ctx.getDrawable(R.drawable.bg_hero_aura_overlay)?.constantState,
            cobaltAccentColor = ContextCompat.getColor(ctx, R.color.edusync_accent),
            cobaltDeepColor = ContextCompat.getColor(ctx, R.color.edusync_accent_deep)
        )
    }

    fun applyToView(
        view: View,
        states: DrawableStates,
        isHeroSurface: Boolean,
        isIdeEditor: Boolean,
        allowShadowBleed: (View) -> Unit
    ) {
        val density = view.resources.displayMetrics.density
        val currentBg = view.background
        val rawTag = view.tag as? String

        // Always allow re-styling if a view's background was swapped back to a raw XML bg_* drawable
        val alreadyStyledBg = currentBg is Neumorph2SurfaceDrawable ||
            view.getTag(R.id.tag_neu2_dark_applied) == "locked"

        if (!alreadyStyledBg) {
            val bgCs = currentBg?.constantState
            val isPressedTag = rawTag?.equals("neu_pressed", ignoreCase = true) == true
            val isNeonRingTag = rawTag?.equals("neu2_ring", ignoreCase = true) == true
            val isCyanBtnTag = rawTag?.equals("neu2_cyan", ignoreCase = true) == true

            when {
                // Suppress translucent glass hero aura haze so matte #22252A 3D relief pops cleanly
                bgCs != null && bgCs == states.heroAuraCs -> {
                    view.alpha = 0f
                    view.setTag(R.id.tag_neu2_dark_applied, "locked")
                }
                isCyanBtnTag -> {
                    allowShadowBleed(view)
                    val d = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.CYAN_PILL,
                        Neumorph2Tokens.RADIUS_PILL_DP * density,
                        density
                    )
                    applyDrawablePreservingPadding(view, d, (4f * density).toInt(), (3f * density).toInt(), density)
                    // base padding preserved in tag_neu2_dark_applied by applyDrawablePreservingPadding
                }
                isNeonRingTag -> {
                    allowShadowBleed(view)
                    val d = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.NEON_RING,
                        Neumorph2Tokens.RADIUS_PILL_DP * density,
                        density
                    )
                    applyDrawablePreservingPadding(view, d, (4f * density).toInt(), (4f * density).toInt(), density)
                    // base padding preserved in tag_neu2_dark_applied by applyDrawablePreservingPadding
                }
                bgCs != null && bgCs == states.sheetCs -> {
                    val d = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.SHEET,
                        28f * density,
                        density
                    )
                    applyDrawablePreservingPadding(view, d, 0, 0, density)
                    // base padding preserved in tag_neu2_dark_applied by applyDrawablePreservingPadding
                }
                bgCs != null && bgCs == states.cardCs -> {
                    allowShadowBleed(view)
                    val style = if (isHeroSurface) {
                        Neumorph2SurfaceDrawable.Style.HERO
                    } else {
                        Neumorph2SurfaceDrawable.Style.RAISED
                    }
                    val radiusDp = if (isHeroSurface) {
                        Neumorph2Tokens.RADIUS_HERO_DP
                    } else {
                        Neumorph2Tokens.RADIUS_CARD_DP
                    }
                    val d = Neumorph2SurfaceDrawable(style, radiusDp * density, density)
                    val padPx = if (isHeroSurface) (8f * density).toInt() else (6.5f * density).toInt()
                    applyDrawablePreservingPadding(view, d, padPx, padPx, density)
                    // base padding preserved in tag_neu2_dark_applied by applyDrawablePreservingPadding
                }
                bgCs != null && bgCs == states.pillCs -> {
                    allowShadowBleed(view)
                    val d = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.PILL,
                        Neumorph2Tokens.RADIUS_PILL_DP * density,
                        density
                    )
                    applyDrawablePreservingPadding(view, d, (4.5f * density).toInt(), (3.5f * density).toInt(), density)
                    // base padding preserved in tag_neu2_dark_applied by applyDrawablePreservingPadding
                }
                bgCs != null && bgCs == states.accentSoftPillCs -> {
                    val d = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.RECESSED,
                        Neumorph2Tokens.RADIUS_PILL_DP * density,
                        density
                    )
                    applyDrawablePreservingPadding(view, d, (2f * density).toInt(), (1f * density).toInt(), density)
                    tintAccentBadgeText(view)
                    // base padding preserved in tag_neu2_dark_applied by applyDrawablePreservingPadding
                }
                (bgCs != null && bgCs == states.insetCs) || isPressedTag -> {
                    val d = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.RECESSED,
                        Neumorph2Tokens.RADIUS_INSET_DP * density,
                        density
                    )
                    applyDrawablePreservingPadding(view, d, (2f * density).toInt(), (2f * density).toInt(), density)
                    // base padding preserved in tag_neu2_dark_applied by applyDrawablePreservingPadding
                }
                bgCs != null && bgCs == states.primaryPillCs -> {
                    allowShadowBleed(view)
                    val d = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.NEON_ORB,
                        Neumorph2Tokens.RADIUS_PILL_DP * density,
                        density
                    )
                    applyDrawablePreservingPadding(view, d, (4.5f * density).toInt(), (3f * density).toInt(), density)
                    ensureCrispOnNeonContrast(view)
                    // base padding preserved in tag_neu2_dark_applied by applyDrawablePreservingPadding
                }
                bgCs != null && (bgCs == states.streakDotCs || bgCs == states.liveDotCs || bgCs == states.avatarCs) -> {
                    allowShadowBleed(view)
                    val d = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.NEON_ORB,
                        Neumorph2Tokens.RADIUS_PILL_DP * density,
                        density
                    )
                    applyDrawablePreservingPadding(view, d, 0, 0, density)
                    ensureCrispOnNeonContrast(view)
                    // base padding preserved in tag_neu2_dark_applied by applyDrawablePreservingPadding
                }
                view is ProgressBar && !view.isIndeterminate && view.getTag(R.id.tag_neu2_dark_applied) != true -> {
                    val layers = view.progressDrawable?.mutate() as? LayerDrawable
                    if (layers != null && layers.findDrawableByLayerId(android.R.id.background) != null) {
                        layers.setDrawableByLayerId(
                            android.R.id.background,
                            Neumorph2SurfaceDrawable(
                                Neumorph2SurfaceDrawable.Style.RECESSED,
                                Neumorph2Tokens.RADIUS_PILL_DP * density,
                                density
                            )
                        )
                        if (layers.findDrawableByLayerId(android.R.id.progress) != null) {
                            layers.setDrawableByLayerId(
                                android.R.id.progress,
                                Neumorph2ProgressFillDrawable(density)
                            )
                            view.progressTintList = null
                        }
                        view.progressDrawable = layers
                        view.setTag(R.id.tag_neu2_dark_applied, "locked")
                    }
                }
                view is EditText && currentBg != null && !isIdeEditor -> {
                    val d = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.RECESSED,
                        Neumorph2Tokens.RADIUS_INSET_DP * density,
                        density
                    )
                    applyDrawablePreservingPadding(view, d, (2f * density).toInt(), (1f * density).toInt(), density)
                    view.setTextColor(Neumorph2Tokens.TEXT_PRIMARY)
                    view.setHintTextColor(Neumorph2Tokens.TEXT_SECONDARY)
                    // base padding preserved in tag_neu2_dark_applied by applyDrawablePreservingPadding
                }
            }
        }

        // Whole-app accent upgrade: shift Obsidian Cobalt Blue (#60A5FA / #3B82F6) eyebrows,
        // links, and accent icons into signature Electric Cyan (#26D0CE) across EVERY page!
        if (view is TextView) {
            val curColor = view.currentTextColor
            if (curColor == states.cobaltAccentColor || curColor == states.cobaltDeepColor) {
                view.setTextColor(Neumorph2Tokens.CYAN_BRIGHT)
            }
        } else if (view is ImageView) {
            val tint = view.imageTintList?.defaultColor
            if (tint == states.cobaltAccentColor || tint == states.cobaltDeepColor) {
                view.imageTintList = ColorStateList.valueOf(Neumorph2Tokens.CYAN_BRIGHT)
            }
        }
    }

    /**
     * Safely reserves internal room for the soft Gaussian shadow zone ONCE per view without
     * ever double-padding on re-application or squishing compact fixed-height pills.
     */
    private fun applyDrawablePreservingPadding(
        view: View,
        drawable: Drawable?,
        extraHPadPx: Int,
        extraVPadPx: Int,
        density: Float
    ) {
        if (drawable == null) return
        val basePad = (view.getTag(R.id.tag_neu2_dark_applied) as? IntArray)
            ?: intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom).also {
                view.setTag(R.id.tag_neu2_dark_applied, it)
            }

        val lp = view.layoutParams
        val isCompactFixedHeight = lp != null && lp.height > 0 && lp.height < (42f * density).toInt()
        val isCompactFixedWidth = lp != null && lp.width > 0 && lp.width < (46f * density).toInt()
        val addH = if (isCompactFixedWidth) 0 else extraHPadPx
        val addV = if (isCompactFixedHeight) 0 else extraVPadPx

        view.background = drawable
        view.setPadding(
            basePad[0] + addH,
            basePad[1] + addV,
            basePad[2] + addH,
            basePad[3] + addV
        )
    }

    private fun tintAccentBadgeText(view: View) {
        when (view) {
            is TextView -> view.setTextColor(Neumorph2Tokens.CYAN_BRIGHT)
            is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i)
                    if (child is TextView) {
                        child.setTextColor(Neumorph2Tokens.CYAN_BRIGHT)
                    } else if (child is ImageView) {
                        child.imageTintList = ColorStateList.valueOf(Neumorph2Tokens.CYAN_BRIGHT)
                    }
                }
            }
        }
    }

    /**
     * Guarantees crisp pure `#FFFFFF` text & icons on vibrant Purple->Pink CTA pills & orbs.
     */
    fun ensureCrispOnNeonContrast(view: View) {
        when (view) {
            is TextView -> view.setTextColor(Color.WHITE)
            is ImageView -> {
                view.imageTintList = null
                view.setColorFilter(Color.WHITE)
            }
            is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i)
                    if (child is TextView) {
                        child.setTextColor(Color.WHITE)
                    } else if (child is ImageView) {
                        child.imageTintList = null
                        child.setColorFilter(Color.WHITE)
                    }
                }
            }
        }
    }

    fun isActive(view: View): Boolean = ThemeManager.isNeumorphism2Dark(view.context)
}
