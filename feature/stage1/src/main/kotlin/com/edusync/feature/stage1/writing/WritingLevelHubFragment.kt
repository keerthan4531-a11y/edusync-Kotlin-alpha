package com.edusync.feature.stage1.writing

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.databinding.FragmentWritingLevelHubBinding

/**
 * Step 2 of Stage 1 Writing: clean Easy / Normal / Hard selector.
 * Maps UI "Normal" transparently to backend Stage1Difficulty.MEDIUM.
 */
class WritingLevelHubFragment : Fragment() {

    private var _binding: FragmentWritingLevelHubBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWritingLevelHubBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val mode = arguments?.getString(ARG_MODE) ?: WritingFragment.MODE_IN
        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackWriteLevel)
        com.edusync.feature.stage1.common.DifficultyPickerBottomSheet.styleDifficultyIcons(
            binding.ivWriteEasy,
            binding.ivWriteNormal,
            binding.ivWriteHard
        )

        val options = listOf(
            binding.cardWriteEasy to Stage1Difficulty.EASY,
            binding.cardWriteNormal to Stage1Difficulty.MEDIUM,
            binding.cardWriteHard to Stage1Difficulty.HARD
        )
        options.forEach { (card, diff) ->
            PageMotionBlueprint.attachTactileScalePress(card)
            card.setOnClickListener {
                Haptics.nav(it, dragging = false)
                val containerId = (requireView().parent as ViewGroup).id
                UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                    .replace(containerId, WritingFragment.newInstance(mode, diff))
                    .addToBackStack("writing_${mode}_${diff.name}")
                    .commit()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_MODE = "arg_write_mode"
        fun newInstance(mode: String) = WritingLevelHubFragment().apply {
            arguments = bundleOf(ARG_MODE to mode)
        }
    }
}
