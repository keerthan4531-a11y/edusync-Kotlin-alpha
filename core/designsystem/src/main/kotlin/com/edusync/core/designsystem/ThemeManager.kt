package com.edusync.core.designsystem

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.widget.NestedScrollView
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.glass.DarkNeumorphicDrawable
import com.edusync.core.designsystem.glass.LightNeumorphicDrawable
import com.edusync.core.designsystem.glass.TactileSpringHelper

object ThemeManager {
    private const val PREFS = "edusync_theme"
    private const val KEY_MODE = "night_mode"
    private const val KEY_UI_STYLE = "ui_style"
    private const val KEY_FONT_CHOICE = "font_choice"
    private const val KEY_FONT_SCALE = "font_scale"

    enum class UiStyle(val title: String, val subtitle: String) {
        LIQUID_GLASS("iOS 26 Liquid Glass", "Live AGSL refraction & spatial obsidian"),
        NEUMORPHISM_DARK("Obsidian Neumorphism 2.0", "Velvet #1B1E26 sculpted tactile depth"),
        NEUMORPHISM_LIGHT("Ceramic Neumorphism 2.0", "Soft #E8ECF2 porcelain extruded daylight UI")
    }

    enum class FontChoice(val label: String, val typeface: Typeface?) {
        SANS("EduSync Sans", null), // Preserves Plus Jakarta Sans / Inter from XML styles
        SERIF("Classic Serif", Typeface.SERIF),
        MONO("Tech Mono", Typeface.MONOSPACE)
    }

    enum class FontScale(val label: String, val factor: Float) {
        COMPACT("Compact", 0.92f),
        DEFAULT("Standard", 1.0f),
        LARGE("Large", 1.12f)
    }

    fun applySavedTheme(context: Context) {
        val style = getUiStyle(context)
        val mode = if (style == UiStyle.NEUMORPHISM_LIGHT) {
            AppCompatDelegate.MODE_NIGHT_NO
        } else {
            AppCompatDelegate.MODE_NIGHT_YES
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun getUiStyle(context: Context): UiStyle {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_UI_STYLE, null)
        if (saved != null) {
            return runCatching { UiStyle.valueOf(saved) }.getOrDefault(UiStyle.LIQUID_GLASS)
        }
        val legacyNight = prefs.getInt(KEY_MODE, AppCompatDelegate.MODE_NIGHT_YES)
        return if (legacyNight == AppCompatDelegate.MODE_NIGHT_NO) {
            UiStyle.NEUMORPHISM_LIGHT
        } else {
            UiStyle.LIQUID_GLASS
        }
    }

    fun setUiStyle(context: Context, style: UiStyle) {
        val nightMode = if (style == UiStyle.NEUMORPHISM_LIGHT) {
            AppCompatDelegate.MODE_NIGHT_NO
        } else {
            AppCompatDelegate.MODE_NIGHT_YES
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_UI_STYLE, style.name)
            .putInt(KEY_MODE, nightMode)
            .apply()
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }

    fun toggleTheme(context: Context) {
        val next = when (getUiStyle(context)) {
            UiStyle.LIQUID_GLASS -> UiStyle.NEUMORPHISM_DARK
            UiStyle.NEUMORPHISM_DARK -> UiStyle.NEUMORPHISM_LIGHT
            UiStyle.NEUMORPHISM_LIGHT -> UiStyle.LIQUID_GLASS
        }
        setUiStyle(context, next)
    }

    fun isDarkMode(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return uiMode == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    fun isLiquidGlass(context: Context): Boolean = getUiStyle(context) == UiStyle.LIQUID_GLASS

    fun isDarkNeumorphism(context: Context): Boolean = getUiStyle(context) == UiStyle.NEUMORPHISM_DARK

    fun isLightNeumorphism(context: Context): Boolean = getUiStyle(context) == UiStyle.NEUMORPHISM_LIGHT

    fun getFontChoice(context: Context): FontChoice {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FONT_CHOICE, FontChoice.SANS.name)
        return runCatching { FontChoice.valueOf(name ?: FontChoice.SANS.name) }
            .getOrDefault(FontChoice.SANS)
    }

    fun setFontChoice(context: Context, choice: FontChoice) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FONT_CHOICE, choice.name)
            .apply()
    }

    fun getFontScale(context: Context): FontScale {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FONT_SCALE, FontScale.DEFAULT.name)
        return runCatching { FontScale.valueOf(name ?: FontScale.DEFAULT.name) }
            .getOrDefault(FontScale.DEFAULT)
    }

    fun setFontScale(context: Context, scale: FontScale) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FONT_SCALE, scale.name)
            .apply()
    }

    fun applyAppearanceToTree(root: View) {
        val ctx = root.context
        val darkNeu = isDarkNeumorphism(ctx)
        val lightNeu = isLightNeumorphism(ctx)
        val isNeu = darkNeu || lightNeu
        val fontChoice = getFontChoice(ctx)
        val fontScale = getFontScale(ctx)

        val cardCs = if (isNeu) ctx.getDrawable(R.drawable.bg_glass_card)?.constantState else null
        val pillCs = if (isNeu) ctx.getDrawable(R.drawable.bg_glass_pill)?.constantState else null
        val insetCs = if (isNeu) ctx.getDrawable(R.drawable.bg_neu_inset)?.constantState else null

        applyRecursive(root, darkNeu, lightNeu, cardCs, pillCs, insetCs, fontChoice, fontScale)
        TactileSpringHelper.applyToTree(root)
    }

    private fun applyRecursive(
        view: View,
        darkNeu: Boolean,
        lightNeu: Boolean,
        cardCs: Drawable.ConstantState?,
        pillCs: Drawable.ConstantState?,
        insetCs: Drawable.ConstantState?,
        fontChoice: FontChoice,
        fontScale: FontScale
    ) {
        if (darkNeu && view.getTag(R.id.tag_neu_dark_applied) != true) {
            val bgCs = view.background?.constantState
            val density = view.resources.displayMetrics.density
            when {
                bgCs != null && bgCs == cardCs -> {
                    allowShadowBleed(view)
                    view.background = DarkNeumorphicDrawable(
                        DarkNeumorphicDrawable.Style.RAISED,
                        DesignTokens.RADIUS_CARD_DP * density,
                        density
                    )
                    view.setTag(R.id.tag_neu_dark_applied, true)
                }
                bgCs != null && bgCs == pillCs -> {
                    allowShadowBleed(view)
                    view.background = DarkNeumorphicDrawable(
                        DarkNeumorphicDrawable.Style.PILL,
                        22f * density,
                        density
                    )
                    view.setTag(R.id.tag_neu_dark_applied, true)
                }
                bgCs != null && bgCs == insetCs -> {
                    view.background = DarkNeumorphicDrawable(
                        DarkNeumorphicDrawable.Style.PRESSED,
                        DesignTokens.RADIUS_INSET_DP * density,
                        density
                    )
                    view.setTag(R.id.tag_neu_dark_applied, true)
                }
            }
        } else if (lightNeu && view.getTag(R.id.tag_neu_light_applied) != true) {
            val bgCs = view.background?.constantState
            val density = view.resources.displayMetrics.density
            when {
                bgCs != null && bgCs == cardCs -> {
                    allowShadowBleed(view)
                    view.background = LightNeumorphicDrawable(
                        LightNeumorphicDrawable.Style.RAISED,
                        DesignTokens.RADIUS_CARD_DP * density,
                        density
                    )
                    view.setTag(R.id.tag_neu_light_applied, true)
                }
                bgCs != null && bgCs == pillCs -> {
                    allowShadowBleed(view)
                    view.background = LightNeumorphicDrawable(
                        LightNeumorphicDrawable.Style.PILL,
                        22f * density,
                        density
                    )
                    view.setTag(R.id.tag_neu_light_applied, true)
                }
                bgCs != null && bgCs == insetCs -> {
                    view.background = LightNeumorphicDrawable(
                        LightNeumorphicDrawable.Style.PRESSED,
                        DesignTokens.RADIUS_INSET_DP * density,
                        density
                    )
                    view.setTag(R.id.tag_neu_light_applied, true)
                }
            }
        }

        if (view is TextView) {
            val isAutoSized = TextViewCompat.getAutoSizeTextType(view) != TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE
            if (!isAutoSized && (fontScale != FontScale.DEFAULT || view.getTag(R.id.tag_base_text_size) != null)) {
                val basePx = (view.getTag(R.id.tag_base_text_size) as? Float) ?: view.textSize.also {
                    view.setTag(R.id.tag_base_text_size, it)
                }
                val targetPx = basePx * fontScale.factor
                if (kotlin.math.abs(view.textSize - targetPx) > 0.5f) {
                    view.setTextSize(TypedValue.COMPLEX_UNIT_PX, targetPx)
                }
            }
            val customTf = fontChoice.typeface
            if (customTf != null) {
                val appliedFont = view.getTag(R.id.tag_font_applied) as? String
                if (appliedFont != fontChoice.name) {
                    val style = view.typeface?.style ?: Typeface.NORMAL
                    view.setTypeface(Typeface.create(customTf, style))
                    view.setTag(R.id.tag_font_applied, fontChoice.name)
                }
            }
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyRecursive(
                    view.getChildAt(i),
                    darkNeu,
                    lightNeu,
                    cardCs,
                    pillCs,
                    insetCs,
                    fontChoice,
                    fontScale
                )
            }
        }
    }

    private fun allowShadowBleed(view: View) {
        val parent = view.parent as? ViewGroup ?: return
        if (canUnclipForShadowBleed(parent)) {
            parent.clipChildren = false
            parent.clipToPadding = false
        }
        // Also allow grandparent non-scroll container to let outer Gaussian shadows breathe
        val grandParent = parent.parent as? ViewGroup ?: return
        if (canUnclipForShadowBleed(grandParent)) {
            grandParent.clipChildren = false
            grandParent.clipToPadding = false
        }
    }

    /**
     * Returns true only when disabling clipping on [group] for outer shadow bleed will not leak
     * scrolled child content outside its viewport over fixed headers, toolbars, or input bars.
     */
    fun canUnclipForShadowBleed(group: ViewGroup): Boolean {
        if (group is ScrollView ||
            group is NestedScrollView ||
            group is HorizontalScrollView ||
            group is RecyclerView
        ) {
            return false
        }
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is ScrollView ||
                child is NestedScrollView ||
                child is RecyclerView
            ) {
                return false
            }
        }
        return true
    }
}
