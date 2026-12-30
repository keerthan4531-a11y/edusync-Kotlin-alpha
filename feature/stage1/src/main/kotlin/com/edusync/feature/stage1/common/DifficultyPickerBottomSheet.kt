package com.edusync.feature.stage1.common

import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.core.os.bundleOf
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.GlassBottomSheetStyler
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.databinding.BottomSheetDifficultyBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class DifficultyPickerBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetDifficultyBinding? = null
    private val binding get() = _binding!!

    var onSelect: ((Stage1Difficulty) -> Unit)? = null

    override fun onStart() {
        super.onStart()
        GlassBottomSheetStyler.applyWindowThemeAndIme(dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetDifficultyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        GlassBottomSheetStyler.styleSheetRoot(view) { _binding != null && isAdded }
        binding.tvPickerTitle.text = arguments?.getString(ARG_TITLE) ?: "Select Difficulty"

        styleDifficultyIcons(binding.ivDiffEasy, binding.ivDiffMedium, binding.ivDiffHard)

        if (arguments?.getBoolean(ARG_CLEAN_LABELS, false) == true) {
            binding.tvDiffEasyLabel.text = "Easy"
            binding.tvDiffEasySub.text = "Warmup • simple & clear"
            binding.tvDiffMediumLabel.text = "Normal"
            binding.tvDiffMediumSub.text = "Balanced • everyday pace"
            binding.tvDiffHardLabel.text = "Hard"
            binding.tvDiffHardSub.text = "Advanced • fast & detailed"
        }

        listOf(
            binding.btnDiffEasy to Stage1Difficulty.EASY,
            binding.btnDiffMedium to Stage1Difficulty.MEDIUM,
            binding.btnDiffHard to Stage1Difficulty.HARD
        ).forEach { (card, diff) ->
            PageMotionBlueprint.attachTactileScalePress(card)
            card.setOnClickListener {
                Haptics.nav(it, dragging = false)
                onSelect?.invoke(diff)
                dismiss()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_TITLE = "arg_title"
        private const val ARG_CLEAN_LABELS = "arg_clean_labels"

        fun newInstance(title: String, useCleanLevelLabels: Boolean = false) =
            DifficultyPickerBottomSheet().apply {
                arguments = bundleOf(
                    ARG_TITLE to title,
                    ARG_CLEAN_LABELS to useCleanLevelLabels
                )
            }

        /** Shared 3-theme rounded border styling for Easy / Normal / Hard 3D icons. */
        fun styleDifficultyIcons(vararg views: View) {
            val first = views.firstOrNull() ?: return
            val ctx = first.context
            val density = first.resources.displayMetrics.density
            val radius = 11f * density
            val strokeColor = if (ThemeManager.isLightNeumorphism(ctx)) 0x240B1220 else 0x26FFFFFF
            views.forEach { iv ->
                iv.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, outline: Outline) {
                        outline.setRoundRect(0, 0, v.width, v.height, radius)
                    }
                }
                iv.clipToOutline = true
                iv.foreground = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radius
                    setColor(0x00000000)
                    setStroke((0.85f * density).toInt().coerceAtLeast(1), strokeColor)
                }
            }
        }
    }
}
