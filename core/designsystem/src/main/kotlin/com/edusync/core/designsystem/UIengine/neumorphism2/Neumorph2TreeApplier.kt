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
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.ThemeManager

/**
 * Whole-app Pure Dark Neumorphism 2.0 View-Tree Styler.
 *
 * Transforms standard EduSync XML surfaces (`bg_glass_card`, `bg_glass_pill`, `bg_neu_inset`,
 * `bg_primary_pill`, `bg_glass_sheet`, `ProgressBar`, `EditText`, status/streak dots) into
 * velvety `#27292F` sculpted Neumorphism 2.0 surfaces with electric Orchid->Violet->Azure
 * glowing accents — while guaranteeing crisp `#FFFFFF` legibility on neon CTA pills.
 */
object Neumorph2TreeApplier {

    data class DrawableStates(
        val cardCs: Drawable.ConstantState?,
        val pillCs: Drawable.ConstantState?,
        val insetCs: Drawable.ConstantState?,
        val primaryPillCs: Drawable.ConstantState?,
        val streakDotCs: Drawable.ConstantState?,
        val liveDotCs: Drawable.ConstantState?,
        val sheetCs: Drawable.ConstantState?,
        val avatarCs: Drawable.ConstantState?
    )

    fun captureStates(view: View): DrawableStates {
        val ctx = view.context
        return DrawableStates(
            cardCs = ctx.getDrawable(R.drawable.bg_glass_card)?.constantState,
            pillCs = ctx.getDrawable(R.drawable.bg_glass_pill)?.constantState,
            insetCs = ctx.getDrawable(R.drawable.bg_neu_inset)?.constantState,
            primaryPillCs = ctx.getDrawable(R.drawable.bg_primary_pill)?.constantState,
            streakDotCs = ctx.getDrawable(R.drawable.bg_streak_dot_active)?.constantState,
            liveDotCs = ctx.getDrawable(R.drawable.bg_status_dot_live)?.constantState,
            sheetCs = ctx.getDrawable(R.drawable.bg_glass_sheet)?.constantState,
            avatarCs = ctx.getDrawable(R.drawable.bg_avatar_circle)?.constantState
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
        val density = view.resources.displayMetrics.density
        val bgCs = view.background?.constantState
        val rawTag = view.tag as? String
        val isPressedTag = rawTag?.equals("neu_pressed", ignoreCase = true) == true
        val isNeonRingTag = rawTag?.equals("neu2_ring", ignoreCase = true) == true

        when {
            isNeonRingTag -> {
                allowShadowBleed(view)
                view.background = Neumorph2SurfaceDrawable(
                    Neumorph2SurfaceDrawable.Style.NEON_RING,
                    Neumorph2Tokens.RADIUS_PILL_DP * density,
                    density
                )
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            bgCs != null && bgCs == states.sheetCs -> {
                view.background = Neumorph2SurfaceDrawable(
                    Neumorph2SurfaceDrawable.Style.SHEET,
                    28f * density,
                    density
                )
                view.setTag(R.id.tag_neu2_dark_applied, true)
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
                view.background = Neumorph2SurfaceDrawable(style, radiusDp * density, density)
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            bgCs != null && bgCs == states.pillCs -> {
                allowShadowBleed(view)
                view.background = Neumorph2SurfaceDrawable(
                    Neumorph2SurfaceDrawable.Style.PILL,
                    22f * density,
                    density
                )
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            (bgCs != null && bgCs == states.insetCs) || isPressedTag -> {
                view.background = Neumorph2SurfaceDrawable(
                    Neumorph2SurfaceDrawable.Style.RECESSED,
                    Neumorph2Tokens.RADIUS_INSET_DP * density,
                    density
                )
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            bgCs != null && bgCs == states.primaryPillCs -> {
                allowShadowBleed(view)
                view.background = Neumorph2SurfaceDrawable(
                    Neumorph2SurfaceDrawable.Style.NEON_ORB,
                    Neumorph2Tokens.RADIUS_PILL_DP * density,
                    density
                )
                ensureCrispOnNeonContrast(view)
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
            bgCs != null && (bgCs == states.streakDotCs || bgCs == states.liveDotCs || bgCs == states.avatarCs) -> {
                allowShadowBleed(view)
                view.background = Neumorph2SurfaceDrawable(
                    Neumorph2SurfaceDrawable.Style.NEON_ORB,
                    Neumorph2Tokens.RADIUS_PILL_DP * density,
                    density
                )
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
                view.background = Neumorph2SurfaceDrawable(
                    Neumorph2SurfaceDrawable.Style.RECESSED,
                    Neumorph2Tokens.RADIUS_INSET_DP * density,
                    density
                )
                view.setTextColor(Neumorph2Tokens.TEXT_PRIMARY)
                view.setHintTextColor(Neumorph2Tokens.TEXT_SECONDARY)
                view.setTag(R.id.tag_neu2_dark_applied, true)
            }
        }
    }

    /**
     * In night mode, XML `mobile_color_on_inverse_surface` defaults to dark `#06070A`
     * (designed for bright white pills). On our electric Orchid->Violet->Azure neon orbs/buttons,
     * crisp pure `#FFFFFF` text and icons guarantee immediate WCAG AAA readability.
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
