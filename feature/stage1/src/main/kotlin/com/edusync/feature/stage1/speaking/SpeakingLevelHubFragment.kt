package com.edusync.feature.stage1.speaking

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
import com.edusync.feature.stage1.databinding.FragmentSpeakingLevelHubBinding

/**
 * Step 2 of Stage 1 Speaking: clean Easy / Normal / Hard selector.
 * Maps UI "Normal" transparently to backend Stage1Difficulty.MEDIUM.
 */
class SpeakingLevelHubFragment : Fragment() {

    private var _binding: FragmentSpeakingLevelHubBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSpeakingLevelHubBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val mode = arguments?.getString(ARG_MODE) ?: SpeakingFragment.MODE_SPEAK_IT
        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackSpeakLevel)
        com.edusync.feature.stage1.common.DifficultyPickerBottomSheet.styleDifficultyIcons(
            binding.ivSpeakEasy,
            binding.ivSpeakNormal,
            binding.ivSpeakHard
        )

        val options = listOf(
            binding.cardSpeakEasy to Stage1Difficulty.EASY,
            binding.cardSpeakNormal to Stage1Difficulty.MEDIUM,
            binding.cardSpeakHard to Stage1Difficulty.HARD
        )
        options.forEach { (card, diff) ->
            PageMotionBlueprint.attachTactileScalePress(card)
            card.setOnClickListener {
                Haptics.nav(it, dragging = false)
                val containerId = (requireView().parent as ViewGroup).id
                UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                    .replace(containerId, SpeakingFragment.newInstance(mode, diff))
                    .addToBackStack("speaking_${mode}_${diff.name}")
                    .commit()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_MODE = "arg_speak_mode"
        fun newInstance(mode: String) = SpeakingLevelHubFragment().apply {
            arguments = bundleOf(ARG_MODE to mode)
        }
    }
}
