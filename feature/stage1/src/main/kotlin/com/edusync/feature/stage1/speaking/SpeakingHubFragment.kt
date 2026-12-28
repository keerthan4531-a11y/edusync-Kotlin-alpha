package com.edusync.feature.stage1.speaking

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.stage1.databinding.FragmentSpeakingHubBinding

/**
 * Step 1 of Stage 1 Speaking: clean 3-mode hub in exact order:
 * Speak It -> Listen & Speak -> Practice.
 * Zero API generation and zero microphone access on this screen.
 */
class SpeakingHubFragment : Fragment() {

    private var _binding: FragmentSpeakingHubBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSpeakingHubBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackSpeakingHub)

        val modes = listOf(
            binding.cardSpeakModeIt to SpeakingFragment.MODE_SPEAK_IT,
            binding.cardSpeakModeShadowing to SpeakingFragment.MODE_SHADOWING,
            binding.cardSpeakModePractice to SpeakingFragment.MODE_PRACTICE
        )
        modes.forEach { (card, mode) ->
            PageMotionBlueprint.attachTactileScalePress(card)
            card.setOnClickListener {
                Haptics.nav(it, dragging = false)
                val containerId = (requireView().parent as ViewGroup).id
                UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                    .replace(containerId, SpeakingLevelHubFragment.newInstance(mode))
                    .addToBackStack("speaking_level_$mode")
                    .commit()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
