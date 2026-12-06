package com.edusync.core.designsystem.UIengine.neumorphism2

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
 * Transforms every EduSync XML surface (`bg_glass_card`, `bg_glass_pill`, `bg_neu_inset`,
 * `bg_accent_soft_pill`, `bg_primary_pill`, `bg_glass_sheet`, `bg_hero_aura_overlay`,
 * `ProgressBar`, `EditText`, status/streak dots) into authentic **Pure Dark Neumorphism 2.0**:
 * - Zero-clip Pure XML `<layer-list>` + `<selector>` drawables with top-left light highlight,
 *   bottom-right deep shadow, matte `#23262C` surface, and crisp 1dp `#383D47` border.
 * - Depresses physically into `#181A1F` with glowing Cyan/Violet stroke on touch.
 * - Preserves every View's original XML padding cleanly so nothing collapses or overlaps.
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
        val heroAuraCs: Drawable.ConstantState?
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
            heroAuraCs = ctx.getDrawable(R.drawable.bg_hero_aura_overlay)?.constantState
        )
    }

    fun applyToView(
        view: View,
        states: DrawableStates,
        isHeroSurface: Boolean,
        isIdeEditor: Boolean,
        allowShadowBleed: (View) -> Unit
    ) {
        if (view.getTag(R.id.tag_neu2_dark_applied) == true) return
        val ctx = view.context
        val density = view.resources.displayMetrics.density
        val bgCs = view.background?.constantState
        val rawTag = view.tag as? String
        val isPressedTag = rawTag?.equals("neu_pressed", ignoreCase = true) == true
        val isNeonRingTag = rawTag?.equals("neu2_ring", ignoreCase = true) == true
        val isCyanBtnTag = rawTag?.equals("neu2_cyan", ignoreCase = true) == true

        when {
            // Suppress translucent glass hero aura haze so matte dark 3D relief stays crystal-clear
            bgCs != null && bgCs == states.heroAuraCs -> {
                view.alpha = 0f
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            isCyanBtnTag -> {
                allowShadowBleed(view)
                applyDrawablePreservingPadding(
                    view = view,
                    drawable = ContextCompat.getDrawable(ctx, R.drawable.bg_neu2_cyan_btn),
                    extraHPadPx = (3f * density).toInt(),
                    extraVPadPx = (2f * density).toInt(),
                    density = density
                )
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            isNeonRingTag -> {
                allowShadowBleed(view)
                val d = Neumorph2SurfaceDrawable(
                    Neumorph2SurfaceDrawable.Style.NEON_RING,
                    Neumorph2Tokens.RADIUS_PILL_DP * density,
                    density
                )
                applyDrawablePreservingPadding(view, d, (3f * density).toInt(), (3f * density).toInt(), density)
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            bgCs != null && bgCs == states.sheetCs -> {
                applyDrawablePreservingPadding(
                    view = view,
                    drawable = ContextCompat.getDrawable(ctx, R.drawable.bg_neu2_sheet),
                    extraHPadPx = 0,
                    extraVPadPx = 0,
                    density = density
                )
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            bgCs != null && bgCs == states.cardCs -> {
                allowShadowBleed(view)
                if (isHeroSurface) {
                    val heroDrawable = Neumorph2SurfaceDrawable(
                        Neumorph2SurfaceDrawable.Style.HERO,
                        Neumorph2Tokens.RADIUS_HERO_DP * density,
                        density
                    )
                    applyDrawablePreservingPadding(
                        view = view,
                        drawable = heroDrawable,
                        extraHPadPx = (5f * density).toInt(),
                        extraVPadPx = (5f * density).toInt(),
                        density = density
                    )
                } else {
                    // Pure XML 6-layer feathered Neumorphism 2.0 card with depressed pressed state
                    val cardSelector = ContextCompat.getDrawable(ctx, R.drawable.bg_neu2_card_selector)
                    applyDrawablePreservingPadding(
                        view = view,
                        drawable = cardSelector,
                        extraHPadPx = (4f * density).toInt(),
                        extraVPadPx = (4f * density).toInt(),
                        density = density
                    )
                }
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            bgCs != null && bgCs == states.pillCs -> {
                allowShadowBleed(view)
                val pillSelector = ContextCompat.getDrawable(ctx, R.drawable.bg_neu2_pill_selector)
                applyDrawablePreservingPadding(
                    view = view,
                    drawable = pillSelector,
                    extraHPadPx = (3f * density).toInt(),
                    extraVPadPx = (2f * density).toInt(),
                    density = density
                )
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            bgCs != null && bgCs == states.accentSoftPillCs -> {
                val insetDrawable = ContextCompat.getDrawable(ctx, R.drawable.bg_neu2_inset)
                applyDrawablePreservingPadding(
                    view = view,
                    drawable = insetDrawable,
                    extraHPadPx = (2f * density).toInt(),
                    extraVPadPx = (1f * density).toInt(),
                    density = density
                )
                tintAccentBadgeText(view)
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            (bgCs != null && bgCs == states.insetCs) || isPressedTag -> {
                val insetDrawable = ContextCompat.getDrawable(ctx, R.drawable.bg_neu2_inset)
                applyDrawablePreservingPadding(
                    view = view,
                    drawable = insetDrawable,
                    extraHPadPx = (2f * density).toInt(),
                    extraVPadPx = (2f * density).toInt(),
                    density = density
                )
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            bgCs != null && bgCs == states.primaryPillCs -> {
                allowShadowBleed(view)
                val ctaSelector = ContextCompat.getDrawable(ctx, R.drawable.bg_neu2_gradient_btn_selector)
                applyDrawablePreservingPadding(
                    view = view,
                    drawable = ctaSelector,
                    extraHPadPx = (3f * density).toInt(),
                    extraVPadPx = (2f * density).toInt(),
                    density = density
                )
                ensureCrispOnNeonContrast(view)
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            bgCs != null && (bgCs == states.streakDotCs || bgCs == states.liveDotCs || bgCs == states.avatarCs) -> {
                allowShadowBleed(view)
                val orb = Neumorph2SurfaceDrawable(
                    Neumorph2SurfaceDrawable.Style.NEON_ORB,
                    Neumorph2Tokens.RADIUS_PILL_DP * density,
                    density
                )
                applyDrawablePreservingPadding(view, orb, 0, 0, density)
                ensureCrispOnNeonContrast(view)
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            view is ProgressBar && !view.isIndeterminate -> {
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
                    view.setTag(R.id.tag_neu2_dark_applied, true)
                }
            }
            view is EditText && view.background != null && !isIdeEditor -> {
                val insetDrawable = ContextCompat.getDrawable(ctx, R.drawable.bg_neu2_inset)
                applyDrawablePreservingPadding(
                    view = view,
                    drawable = insetDrawable,
                    extraHPadPx = (3f * density).toInt(),
                    extraVPadPx = (2f * density).toInt(),
                    density = density
                )
                view.setTextColor(Neumorph2Tokens.TEXT_PRIMARY)
                view.setHintTextColor(Neumorph2Tokens.TEXT_SECONDARY)
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
        }
    }

    /**
     * Android's `View.setBackground()` overwrites padding whenever a `<layer-list>` reports
     * intrinsic padding. This helper preserves the View's XML padding and safely reserves room
     * for the inward Neumorphism 2.0 shadow zone without squishing fixed-height compact pills.
     */
    private fun applyDrawablePreservingPadding(
        view: View,
        drawable: Drawable?,
        extraHPadPx: Int,
        extraVPadPx: Int,
        density: Float
    ) {
        if (drawable == null) return
        val origL = view.paddingLeft
        val origT = view.paddingTop
        val origR = view.paddingRight
        val origB = view.paddingBottom

        view.background = drawable

        val lp = view.layoutParams
        val isCompactFixedHeight = lp != null && lp.height > 0 && lp.height < (38f * density).toInt()
        val isCompactFixedWidth = lp != null && lp.width > 0 && lp.width < (44f * density).toInt()
        val addH = if (isCompactFixedWidth) 0 else extraHPadPx
        val addV = if (isCompactFixedHeight) 0 else extraVPadPx

        view.setPadding(
            origL + addH,
            origT + addV,
            origR + addH,
            origB + addV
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
                    }
                }
            }
        }
    }

    /**
     * Guarantees crisp pure `#FFFFFF` text & icons on vibrant Blue->Violet->Magenta CTA pills.
     */
    fun ensureCrispOnNeonContrast(view: View) {
        when (view) {
            is TextView -> view.setTextColor(Color.WHITE)
            is ImageView -> view.setColorFilter(Color.WHITE)
            is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i)
                    if (child is TextView) {
                        child.setTextColor(Color.WHITE)
                    } else if (child is ImageView) {
                        child.setColorFilter(Color.WHITE)
                    }
                }
            }
        }
    }

    fun isActive(view: View): Boolean = ThemeManager.isNeumorphism2Dark(view.context)
}
