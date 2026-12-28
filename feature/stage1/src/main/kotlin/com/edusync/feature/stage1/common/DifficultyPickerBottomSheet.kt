package com.edusync.feature.stage1.common

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import com.edusync.core.designsystem.UIengine.GlassBottomSheetStyler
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
        if (arguments?.getBoolean(ARG_CLEAN_LABELS, false) == true) {
            binding.btnDiffEasy.text = "Easy"
            binding.btnDiffMedium.text = "Normal"
            binding.btnDiffHard.text = "Hard"
        }

        binding.btnDiffEasy.setOnClickListener {
            onSelect?.invoke(Stage1Difficulty.EASY)
            dismiss()
        }
        binding.btnDiffMedium.setOnClickListener {
            onSelect?.invoke(Stage1Difficulty.MEDIUM)
            dismiss()
        }
        binding.btnDiffHard.setOnClickListener {
            onSelect?.invoke(Stage1Difficulty.HARD)
            dismiss()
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
    }
}
