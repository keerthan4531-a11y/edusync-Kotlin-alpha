package com.edusync.feature.student.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.EnginePreference
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.student.databinding.FragmentUiAppearanceBinding

class UiAppearanceFragment : Fragment() {

    private var _binding: FragmentUiAppearanceBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentUiAppearanceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBackUi.visibility = View.GONE
        } else {
            binding.btnBackUi.setOnClickListener { parentFragmentManager.popBackStack() }
        }
        val density = resources.displayMetrics.density
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = (106 * density).toInt(),
            minBottomPad = (108 * density).toInt()
        )

        binding.cardStyleLiquidGlass.setOnClickListener { selectStyle(ThemeManager.UiStyle.LIQUID_GLASS) }
        binding.cardStyleLiquidGlassBlack.setOnClickListener { selectStyle(ThemeManager.UiStyle.LIQUID_GLASS_BLACK) }
        binding.cardStyleNeu2Dark.setOnClickListener { selectStyle(ThemeManager.UiStyle.NEUMORPHISM_2_DARK) }
        binding.cardStyleDarkNeu.setOnClickListener { selectStyle(ThemeManager.UiStyle.NEUMORPHISM_DARK) }
        binding.cardStyleLightNeu.setOnClickListener { selectStyle(ThemeManager.UiStyle.NEUMORPHISM_LIGHT) }

        binding.btnPerfAuto.setOnClickListener { selectPerformance(EnginePreference.AUTO) }
        binding.btnPerfUltra.setOnClickListener { selectPerformance(EnginePreference.ULTRA) }
        binding.btnPerfBalanced.setOnClickListener { selectPerformance(EnginePreference.BALANCED) }
        binding.btnPerfLite.setOnClickListener { selectPerformance(EnginePreference.LITE) }

        binding.btnFontSans.setOnClickListener { selectFont(ThemeManager.FontChoice.SANS) }
        binding.btnFontSerif.setOnClickListener { selectFont(ThemeManager.FontChoice.SERIF) }
        binding.btnFontMono.setOnClickListener { selectFont(ThemeManager.FontChoice.MONO) }

        binding.btnScaleCompact.setOnClickListener { selectScale(ThemeManager.FontScale.COMPACT) }
        binding.btnScaleDefault.setOnClickListener { selectScale(ThemeManager.FontScale.DEFAULT) }
        binding.btnScaleLarge.setOnClickListener { selectScale(ThemeManager.FontScale.LARGE) }

        listOf(
            binding.cardStyleLiquidGlass,
            binding.cardStyleLiquidGlassBlack,
            binding.cardStyleNeu2Dark,
            binding.cardStyleDarkNeu,
            binding.cardStyleLightNeu,
            binding.btnPerfAuto,
            binding.btnPerfUltra,
            binding.btnPerfBalanced,
            binding.btnPerfLite,
            binding.btnFontSans,
            binding.btnFontSerif,
            binding.btnFontMono,
            binding.btnScaleCompact,
            binding.btnScaleDefault,
            binding.btnScaleLarge
        ).forEach { PageMotionBlueprint.attachTactileScalePress(it) }

        refreshSelection()
    }

    private fun selectPerformance(pref: EnginePreference) {
        val ctx = requireContext()
        if (AdaptiveUiEngine.getPreference(ctx) == pref) return
        AdaptiveUiEngine.setPreference(ctx, pref)
        val tierTitle = AdaptiveUiEngine.getActiveTier(ctx).title
        GlassToast.show(ctx, "Performance Engine: ${pref.label} ($tierTitle)")
        PageMotionBlueprint.animateThemeCrossfade(binding.root) {
            if (isAdded) requireActivity().recreate()
        }
    }

    private fun selectStyle(style: ThemeManager.UiStyle) {
        val ctx = requireContext()
        if (ThemeManager.getUiStyle(ctx) == style) return
        val wasDark = ThemeManager.isDarkMode(ctx)
        val willBeDark = style != ThemeManager.UiStyle.NEUMORPHISM_LIGHT
        PageMotionBlueprint.animateThemeCrossfade(binding.root) {
            if (!isAdded) return@animateThemeCrossfade
            ThemeManager.setUiStyle(ctx, style)
            GlassToast.show(ctx, "Switched to ${style.title}")
            if (wasDark == willBeDark) {
                requireActivity().recreate()
            }
        }
    }

    private fun selectFont(choice: ThemeManager.FontChoice) {
        val ctx = requireContext()
        if (ThemeManager.getFontChoice(ctx) == choice) return
        ThemeManager.setFontChoice(ctx, choice)
        GlassToast.show(ctx, "Font: ${choice.label}")
        PageMotionBlueprint.animateThemeCrossfade(binding.root) {
            if (isAdded) requireActivity().recreate()
        }
    }

    private fun selectScale(scale: ThemeManager.FontScale) {
        val ctx = requireContext()
        if (ThemeManager.getFontScale(ctx) == scale) return
        ThemeManager.setFontScale(ctx, scale)
        GlassToast.show(ctx, "Text Size: ${scale.label}")
        PageMotionBlueprint.animateThemeCrossfade(binding.root) {
            if (isAdded) requireActivity().recreate()
        }
    }

    private fun refreshSelection() {
        val ctx = requireContext()
        val style = ThemeManager.getUiStyle(ctx)
        val font = ThemeManager.getFontChoice(ctx)
        val scale = ThemeManager.getFontScale(ctx)

        val onSurface = ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface)
        val onInverse = if (style == ThemeManager.UiStyle.NEUMORPHISM_2_DARK) {
            android.graphics.Color.WHITE
        } else {
            ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface)
        }

        fun styleBadge(tv: TextView, active: Boolean) {
            tv.text = if (active) "Active" else "Select"
            tv.setBackgroundResource(if (active) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill)
            tv.setTextColor(if (active) onInverse else onSurface)
        }

        styleBadge(binding.badgeLiquidGlass, style == ThemeManager.UiStyle.LIQUID_GLASS)
        styleBadge(binding.badgeLiquidGlassBlack, style == ThemeManager.UiStyle.LIQUID_GLASS_BLACK)
        styleBadge(binding.badgeNeu2Dark, style == ThemeManager.UiStyle.NEUMORPHISM_2_DARK)
        styleBadge(binding.badgeDarkNeu, style == ThemeManager.UiStyle.NEUMORPHISM_DARK)
        styleBadge(binding.badgeLightNeu, style == ThemeManager.UiStyle.NEUMORPHISM_LIGHT)

        fun styleChip(tv: TextView, active: Boolean) {
            tv.setBackgroundResource(if (active) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill)
            tv.setTextColor(if (active) onInverse else onSurface)
        }

        val enginePref = AdaptiveUiEngine.getPreference(ctx)
        val activeTier = AdaptiveUiEngine.getActiveTier(ctx)
        binding.tvPerfEngineStatus.text = AdaptiveUiEngine.getStatusSummary(ctx)
        binding.tvPerfEngineDesc.text = activeTier.summary

        styleChip(binding.btnPerfAuto, enginePref == EnginePreference.AUTO)
        styleChip(binding.btnPerfUltra, enginePref == EnginePreference.ULTRA)
        styleChip(binding.btnPerfBalanced, enginePref == EnginePreference.BALANCED)
        styleChip(binding.btnPerfLite, enginePref == EnginePreference.LITE)

        styleChip(binding.btnFontSans, font == ThemeManager.FontChoice.SANS)
        styleChip(binding.btnFontSerif, font == ThemeManager.FontChoice.SERIF)
        styleChip(binding.btnFontMono, font == ThemeManager.FontChoice.MONO)

        styleChip(binding.btnScaleCompact, scale == ThemeManager.FontScale.COMPACT)
        styleChip(binding.btnScaleDefault, scale == ThemeManager.FontScale.DEFAULT)
        styleChip(binding.btnScaleLarge, scale == ThemeManager.FontScale.LARGE)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
