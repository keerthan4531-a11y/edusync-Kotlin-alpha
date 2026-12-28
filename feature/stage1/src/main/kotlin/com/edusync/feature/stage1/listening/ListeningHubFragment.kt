package com.edusync.feature.stage1.listening

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.stage1.common.DifficultyPickerBottomSheet
import com.edusync.feature.stage1.databinding.FragmentListeningHubBinding

/**
 * Clean 2x2 Listening mode picker hub opened when the user taps "Listening" in Stage 1.
 * Strictly waits for user selection + difficulty level before creating any exercise or voice audio.
 */
class ListeningHubFragment : Fragment() {

    private var _binding: FragmentListeningHubBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentListeningHubBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackListeningHub)

        val modes = listOf(
            Triple(binding.cardListenModeMcq, ListeningFragment.MODE_MCQ, "MCQ"),
            Triple(binding.cardListenModeFill, ListeningFragment.MODE_FILL_BLANKS, "Fill Blanks"),
            Triple(binding.cardListenModeDirections, ListeningFragment.MODE_DIRECTIONS, "Directions"),
            Triple(binding.cardListenModeTone, ListeningFragment.MODE_TONE_ANALYSIS, "Tone Analysis")
        )

        modes.forEach { (card, mode, title) ->
            PageMotionBlueprint.attachTactileScalePress(card)
            card.setOnClickListener {
                Haptics.nav(it, dragging = false)
                val picker = DifficultyPickerBottomSheet.newInstance(title, useCleanLevelLabels = true)
                picker.onSelect = { selectedDifficulty ->
                    if (isAdded && _binding != null) {
                        val containerId = (requireView().parent as ViewGroup).id
                        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                            .replace(containerId, ListeningFragment.newInstance(mode, selectedDifficulty))
                            .addToBackStack("listening_$mode")
                            .commit()
                    }
                }
                picker.show(parentFragmentManager, "diff_listen_$mode")
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
