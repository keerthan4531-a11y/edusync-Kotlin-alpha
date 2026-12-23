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
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.AppCacheCleaner
import com.edusync.core.designsystem.UIengine.PerformanceTier
import com.edusync.core.designsystem.UIengine.neumorphism2.Neumorph2TreeApplier
import com.edusync.core.designsystem.glass.DarkNeumorphicDrawable
import com.edusync.core.designsystem.glass.LightNeumorphicDrawable
import com.edusync.core.designsystem.glass.TactileSpringHelper

object ThemeManager {
    private const val PREFS = "edusync_theme"
    private const val KEY_MODE = "night_mode"
    private const val KEY_UI_STYLE = "ui_style"
    private const val KEY_FONT_CHOICE = "font_choice"
    private const val KEY_FONT_SCALE = "font_scale"

    @Volatile
    private var cachedUiStyle: UiStyle? = null

    @Volatile
    private var cachedFontChoice: FontChoice? = null

    @Volatile
    private var cachedFontScale: FontScale? = null

    private class DrawableStateCache(
        val nightMask: Int,
        val cardCs: Drawable.ConstantState?,
        val pillCs: Drawable.ConstantState?,
        val insetCs: Drawable.ConstantState?,
        val primaryPillCs: Drawable.ConstantState?,
        val streakDotCs: Drawable.ConstantState?,
        val liveDotCs: Drawable.ConstantState?
    )

    @Volatile
    private var drawableStateCache: DrawableStateCache? = null

    fun clearDrawableStateCache() {
        drawableStateCache = null
    }

    private fun getCachedStates(context: Context): DrawableStateCache {
        val nightMask = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        drawableStateCache?.let { if (it.nightMask == nightMask) return it }
        return DrawableStateCache(
            nightMask = nightMask,
            cardCs = context.getDrawable(R.drawable.bg_glass_card)?.constantState,
            pillCs = context.getDrawable(R.drawable.bg_glass_pill)?.constantState,
            insetCs = context.getDrawable(R.drawable.bg_neu_inset)?.constantState,
            primaryPillCs = context.getDrawable(R.drawable.bg_primary_pill)?.constantState,
            streakDotCs = context.getDrawable(R.drawable.bg_streak_dot_active)?.constantState,
            liveDotCs = context.getDrawable(R.drawable.bg_status_dot_live)?.constantState
        ).also { drawableStateCache = it }
    }

    enum class UiStyle(val title: String, val subtitle: String) {
        LIQUID_GLASS("iOS 26 Liquid Glass", "Live AGSL refraction & luminous aurora"),
        LIQUID_GLASS_BLACK("Liquid Glass · Pure Black", "True #000000 OLED canvas & crystal glass"),
        NEUMORPHISM_2_DARK("Dark Neumorphism 2.0", "Velvety #262A32 soft 3D depth & neon accents"),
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
        cachedUiStyle?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_UI_STYLE, null)
        val resolved = if (saved != null) {
            runCatching { UiStyle.valueOf(saved) }.getOrDefault(UiStyle.LIQUID_GLASS)
        } else {
            val legacyNight = prefs.getInt(KEY_MODE, AppCompatDelegate.MODE_NIGHT_YES)
            if (legacyNight == AppCompatDelegate.MODE_NIGHT_NO) {
                UiStyle.NEUMORPHISM_LIGHT
            } else {
                UiStyle.LIQUID_GLASS
            }
        }
        cachedUiStyle = resolved
        return resolved
    }

    fun setUiStyle(context: Context, style: UiStyle) {
        cachedUiStyle = style
        val nightMode = if (style == UiStyle.NEUMORPHISM_LIGHT) {
            AppCompatDelegate.MODE_NIGHT_NO
        } else {
            AppCompatDelegate.MODE_NIGHT_YES
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_UI_STYLE, style.name)
            .putInt(KEY_MODE, nightMode)
            .apply()
        AppCacheCleaner.onThemeChanged(context)
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }

    fun toggleTheme(context: Context) {
        val next = when (getUiStyle(context)) {
            UiStyle.LIQUID_GLASS -> UiStyle.LIQUID_GLASS_BLACK
            UiStyle.LIQUID_GLASS_BLACK -> UiStyle.NEUMORPHISM_2_DARK
            UiStyle.NEUMORPHISM_2_DARK -> UiStyle.NEUMORPHISM_DARK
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

    fun isLiquidGlass(context: Context): Boolean {
        val style = getUiStyle(context)
        return style == UiStyle.LIQUID_GLASS || style == UiStyle.LIQUID_GLASS_BLACK
    }

    fun isPureBlackLiquidGlass(context: Context): Boolean =
        getUiStyle(context) == UiStyle.LIQUID_GLASS_BLACK

    fun isNeumorphism2Dark(context: Context): Boolean = getUiStyle(context) == UiStyle.NEUMORPHISM_2_DARK

    fun isDarkNeumorphism(context: Context): Boolean = getUiStyle(context) == UiStyle.NEUMORPHISM_DARK

    fun isLightNeumorphism(context: Context): Boolean = getUiStyle(context) == UiStyle.NEUMORPHISM_LIGHT

    fun isAnyNeumorphism(context: Context): Boolean {
        val style = getUiStyle(context)
        return style == UiStyle.NEUMORPHISM_2_DARK ||
            style == UiStyle.NEUMORPHISM_DARK ||
            style == UiStyle.NEUMORPHISM_LIGHT
    }

    fun getFontChoice(context: Context): FontChoice {
        cachedFontChoice?.let { return it }
        val name = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FONT_CHOICE, FontChoice.SANS.name)
        val resolved = runCatching { FontChoice.valueOf(name ?: FontChoice.SANS.name) }
            .getOrDefault(FontChoice.SANS)
        cachedFontChoice = resolved
        return resolved
    }

    fun setFontChoice(context: Context, choice: FontChoice) {
        cachedFontChoice = choice
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FONT_CHOICE, choice.name)
            .apply()
    }

    fun getFontScale(context: Context): FontScale {
        cachedFontScale?.let { return it }
        val name = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_FONT_SCALE, FontScale.DEFAULT.name)
        val resolved = runCatching { FontScale.valueOf(name ?: FontScale.DEFAULT.name) }
            .getOrDefault(FontScale.DEFAULT)
        cachedFontScale = resolved
        return resolved
    }

    fun setFontScale(context: Context, scale: FontScale) {
        cachedFontScale = scale
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FONT_SCALE, scale.name)
            .apply()
    }

    fun markAsHeroSurface(view: View) {
        view.setTag(R.id.tag_neu_hero, true)
    }

    private fun isHeroSurface(view: View): Boolean {
        if (view.getTag(R.id.tag_neu_hero) == true) return true
        val rawTag = view.tag as? String
        if (rawTag != null && rawTag.equals("neu_hero", ignoreCase = true)) return true
        if (view.id != View.NO_ID) {
            val entryName = runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull()
            if (entryName != null && entryName.contains("hero", ignoreCase = true)) return true
        }
        return false
    }

    private fun isIdeEditor(view: View): Boolean {
        val rawTag = view.tag as? String
        return rawTag != null && rawTag.equals("ide_editor", ignoreCase = true)
    }

    fun applyAppearanceToTree(root: View) {
        val ctx = root.context
        val neu2Dark = isNeumorphism2Dark(ctx)
        val darkNeu = isDarkNeumorphism(ctx)
        val lightNeu = isLightNeumorphism(ctx)
        val pureBlackGlass = isPureBlackLiquidGlass(ctx)
        val isNeu = neu2Dark || darkNeu || lightNeu
        val fontChoice = getFontChoice(ctx)
        val fontScale = getFontScale(ctx)

        val skipSprings = AdaptiveUiEngine.getActiveTier(ctx) == PerformanceTier.ULTRA_LITE
        if (!isNeu && !pureBlackGlass && fontChoice == FontChoice.SANS && fontScale == FontScale.DEFAULT) {
            if (!skipSprings) {
                TactileSpringHelper.applyToTree(root)
            }
            return
        }

        if (isNeu) {
            ensureShadowSafeRootPadding(root)
        }

        val neu2States = if (neu2Dark) Neumorph2TreeApplier.captureStates(root) else null
        val states = if (darkNeu || lightNeu || pureBlackGlass) getCachedStates(ctx) else null
        val cardCs = states?.cardCs
        val pillCs = if (darkNeu || lightNeu) states?.pillCs else null
        val insetCs = if (darkNeu || lightNeu) states?.insetCs else null
        val primaryPillCs = if (darkNeu || lightNeu) states?.primaryPillCs else null
        val streakDotCs = if (darkNeu) states?.streakDotCs else null
        val liveDotCs = if (darkNeu) states?.liveDotCs else null

        applyRecursive(
            view = root,
            neu2Dark = neu2Dark,
            neu2States = neu2States,
            darkNeu = darkNeu,
            lightNeu = lightNeu,
            pureBlackGlass = pureBlackGlass,
            cardCs = cardCs,
            pillCs = pillCs,
            insetCs = insetCs,
            primaryPillCs = primaryPillCs,
            streakDotCs = streakDotCs,
            liveDotCs = liveDotCs,
            fontChoice = fontChoice,
            fontScale = fontScale
        )
        if (!skipSprings) {
            TactileSpringHelper.applyToTree(root)
        }
    }

    /**
     * Clears cached Neumorphism surface tags on [root] (and optionally its children) before
     * re-applying the active theme engine. Use whenever a view's background resource changes
     * dynamically at runtime (e.g. tab switches or rebuilt dynamic rows).
     */
    fun reapplyAppearance(root: View, recursive: Boolean = true) {
        clearAppliedTags(root, recursive)
        applyAppearanceToTree(root)
        com.edusync.core.designsystem.glass.GlassRimHelper.applyToTree(root)
    }

    private fun clearAppliedTags(view: View, recursive: Boolean) {
        view.setTag(R.id.tag_neu_dark_applied, null)
        view.setTag(R.id.tag_neu_light_applied, null)
        view.setTag(R.id.tag_neu2_dark_applied, null)
        if (recursive && view is ViewGroup) {
            for (i in 0 until view.childCount) {
                clearAppliedTags(view.getChildAt(i), true)
            }
        }
    }

    /**
     * Styles a selectable pill/tab across all 5 visual themes (Liquid Glass, Pure Black,
     * Dark Neumorphism 2.0, Obsidian Dark, and Ceramic Light) without losing 3D surfaces
     * or text contrast.
     */
    fun applySelectableTab(
        tab: TextView,
        selected: Boolean,
        unselectedBgRes: Int = R.drawable.bg_glass_pill,
        unselectedTextColorRes: Int = R.color.mobile_color_on_surface
    ) {
        val ctx = tab.context
        clearAppliedTags(tab, recursive = false)
        tab.setBackgroundResource(if (selected) R.drawable.bg_primary_pill else unselectedBgRes)
        val textColor = if (selected) {
            if (isNeumorphism2Dark(ctx)) {
                android.graphics.Color.WHITE
            } else {
                androidx.core.content.ContextCompat.getColor(ctx, R.color.mobile_color_on_inverse_surface)
            }
        } else {
            androidx.core.content.ContextCompat.getColor(ctx, unselectedTextColorRes)
        }
        tab.setTextColor(textColor)
        applyAppearanceToTree(tab)
        if (selected || unselectedBgRes != android.R.color.transparent) {
            com.edusync.core.designsystem.glass.GlassRimHelper.applyToTree(tab)
        }
    }

    /**
     * Guarantees outer Neumorphism dual-shadows have at least 20dp horizontal breathing room
     * on top-level scrollable pages so extruded cards never clip against viewport edges.
     */
    private fun ensureShadowSafeRootPadding(root: View) {
        if (root is ScrollView || root is NestedScrollView) {
            val minPadPx = (20f * root.resources.displayMetrics.density).toInt()
            if (root.paddingLeft in 1 until minPadPx || root.paddingRight in 1 until minPadPx) {
                root.setPadding(
                    maxOf(root.paddingLeft, minPadPx),
                    root.paddingTop,
                    maxOf(root.paddingRight, minPadPx),
                    root.paddingBottom
                )
            }
            root.clipToPadding = false
            (root.getChildAt(0) as? ViewGroup)?.let { inner ->
                inner.clipChildren = false
                inner.clipToPadding = false
            }
        }
    }

    private fun applyRecursive(
        view: View,
        neu2Dark: Boolean,
        neu2States: Neumorph2TreeApplier.DrawableStates?,
        darkNeu: Boolean,
        lightNeu: Boolean,
        pureBlackGlass: Boolean,
        cardCs: Drawable.ConstantState?,
        pillCs: Drawable.ConstantState?,
        insetCs: Drawable.ConstantState?,
        primaryPillCs: Drawable.ConstantState?,
        streakDotCs: Drawable.ConstantState?,
        liveDotCs: Drawable.ConstantState?,
        fontChoice: FontChoice,
        fontScale: FontScale
    ) {
        val density = view.resources.displayMetrics.density
        if (neu2Dark && neu2States != null) {
            Neumorph2TreeApplier.applyToView(
                view = view,
                states = neu2States,
                isHeroSurface = isHeroSurface(view),
                isIdeEditor = isIdeEditor(view),
                allowShadowBleed = ::allowShadowBleed
            )
        } else if (darkNeu && view.getTag(R.id.tag_neu_dark_applied) != true) {
            val bgCs = view.background?.constantState
            val isPressedTag = (view.tag as? String)?.equals("neu_pressed", ignoreCase = true) == true
            when {
                bgCs != null && bgCs == cardCs -> {
                    allowShadowBleed(view)
                    val isHero = isHeroSurface(view)
                    view.background = DarkNeumorphicDrawable(
                        if (isHero) DarkNeumorphicDrawable.Style.HERO else DarkNeumorphicDrawable.Style.RAISED,
                        (if (isHero) DesignTokens.RADIUS_HERO_DP else DesignTokens.RADIUS_CARD_DP) * density,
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
                (bgCs != null && bgCs == insetCs) || isPressedTag -> {
                    view.background = DarkNeumorphicDrawable(
                        DarkNeumorphicDrawable.Style.PRESSED,
                        DesignTokens.RADIUS_INSET_DP * density,
                        density
                    )
                    view.setTag(R.id.tag_neu_dark_applied, true)
                }
                bgCs != null && bgCs == primaryPillCs -> {
                    allowShadowBleed(view)
                    view.background = com.edusync.core.designsystem.glass.LuminousGlowDrawable(
                        com.edusync.core.designsystem.glass.LuminousGlowDrawable.Style.PRIMARY_CTA,
                        density
                    )
                    view.setTag(R.id.tag_neu_dark_applied, true)
                }
                bgCs != null && bgCs == streakDotCs -> {
                    allowShadowBleed(view)
                    view.background = com.edusync.core.designsystem.glass.LuminousGlowDrawable(
                        com.edusync.core.designsystem.glass.LuminousGlowDrawable.Style.STREAK_DOT,
                        density
                    )
                    view.setTag(R.id.tag_neu_dark_applied, true)
                }
                bgCs != null && bgCs == liveDotCs -> {
                    allowShadowBleed(view)
                    view.background = com.edusync.core.designsystem.glass.LuminousGlowDrawable(
                        com.edusync.core.designsystem.glass.LuminousGlowDrawable.Style.LIVE_DOT,
                        density
                    )
                    view.setTag(R.id.tag_neu_dark_applied, true)
                }
                view is android.widget.ProgressBar && !view.isIndeterminate -> {
                    val layers = (view.progressDrawable?.mutate() as? android.graphics.drawable.LayerDrawable)
                    if (layers != null && layers.findDrawableByLayerId(android.R.id.background) != null) {
                        layers.setDrawableByLayerId(
                            android.R.id.background,
                            DarkNeumorphicDrawable(
                                DarkNeumorphicDrawable.Style.PRESSED,
                                DesignTokens.RADIUS_PILL_DP * density,
                                density
                            )
                        )
                        view.progressDrawable = layers
                        view.setTag(R.id.tag_neu_dark_applied, true)
                    }
                }
                view is android.widget.EditText && view.background != null && !isIdeEditor(view) -> {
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
            val isPressedTag = (view.tag as? String)?.equals("neu_pressed", ignoreCase = true) == true
            when {
                bgCs != null && bgCs == cardCs -> {
                    allowShadowBleed(view)
                    val isHero = isHeroSurface(view)
                    view.background = LightNeumorphicDrawable(
                        if (isHero) LightNeumorphicDrawable.Style.HERO else LightNeumorphicDrawable.Style.RAISED,
                        (if (isHero) DesignTokens.RADIUS_HERO_DP else DesignTokens.RADIUS_CARD_DP) * density,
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
                (bgCs != null && bgCs == insetCs) || isPressedTag -> {
                    view.background = LightNeumorphicDrawable(
                        LightNeumorphicDrawable.Style.PRESSED,
                        DesignTokens.RADIUS_INSET_DP * density,
                        density
                    )
                    view.setTag(R.id.tag_neu_light_applied, true)
                }
                bgCs != null && bgCs == primaryPillCs -> {
                    allowShadowBleed(view)
                    view.background = com.edusync.core.designsystem.glass.LuminousGlowDrawable(
                        com.edusync.core.designsystem.glass.LuminousGlowDrawable.Style.LIGHT_OBSIDIAN_CTA,
                        density
                    )
                    view.setTag(R.id.tag_neu_light_applied, true)
                }
                view is android.widget.ProgressBar && !view.isIndeterminate -> {
                    val layers = (view.progressDrawable?.mutate() as? android.graphics.drawable.LayerDrawable)
                    if (layers != null && layers.findDrawableByLayerId(android.R.id.background) != null) {
                        layers.setDrawableByLayerId(
                            android.R.id.background,
                            LightNeumorphicDrawable(
                                LightNeumorphicDrawable.Style.PRESSED,
                                DesignTokens.RADIUS_PILL_DP * density,
                                density
                            )
                        )
                        view.progressDrawable = layers
                        view.setTag(R.id.tag_neu_light_applied, true)
                    }
                }
                view is android.widget.EditText && view.background != null && !isIdeEditor(view) -> {
                    view.background = LightNeumorphicDrawable(
                        LightNeumorphicDrawable.Style.PRESSED,
                        DesignTokens.RADIUS_INSET_DP * density,
                        density
                    )
                    view.setTag(R.id.tag_neu_light_applied, true)
                }
            }
        } else if (pureBlackGlass && view.getTag(R.id.tag_neu_dark_applied) != true) {
            val bgCs = view.background?.constantState
            if (bgCs != null && bgCs == cardCs) {
                view.setBackgroundResource(R.drawable.bg_glass_card_black)
                view.setTag(R.id.tag_neu_dark_applied, true)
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
                if (appliedFont != "BRAND_LOCK" && appliedFont != fontChoice.name) {
                    val style = view.typeface?.style ?: Typeface.NORMAL
                    view.setTypeface(Typeface.create(customTf, style))
                    view.setTag(R.id.tag_font_applied, fontChoice.name)
                }
            }
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyRecursive(
                    view = view.getChildAt(i),
                    neu2Dark = neu2Dark,
                    neu2States = neu2States,
                    darkNeu = darkNeu,
                    lightNeu = lightNeu,
                    pureBlackGlass = pureBlackGlass,
                    cardCs = cardCs,
                    pillCs = pillCs,
                    insetCs = insetCs,
                    primaryPillCs = primaryPillCs,
                    streakDotCs = streakDotCs,
                    liveDotCs = liveDotCs,
                    fontChoice = fontChoice,
                    fontScale = fontScale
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
