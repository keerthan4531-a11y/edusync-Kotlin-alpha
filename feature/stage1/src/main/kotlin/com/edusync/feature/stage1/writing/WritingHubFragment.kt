package com.edusync.feature.stage1.writing

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.stage1.databinding.FragmentWritingHubBinding

/**
 * Step 1 of Stage 1 Writing: clean 3-mode hub in exact order:
 * Write In -> Write Out -> Write About.
 * Zero API generation occurs on this screen.
 */
class WritingHubFragment : Fragment() {

    private var _binding: FragmentWritingHubBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWritingHubBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackWritingHub)
        com.edusync.feature.stage1.common.DifficultyPickerBottomSheet.styleDifficultyIcons(
            binding.ivWriteModeIn,
            binding.ivWriteModeOut,
            binding.ivWriteModeAbout
        )

        val modes = listOf(
            binding.cardWriteModeIn to WritingFragment.MODE_IN,
            binding.cardWriteModeOut to WritingFragment.MODE_OUT,
            binding.cardWriteModeAbout to WritingFragment.MODE_ABOUT
        )
        modes.forEach { (card, mode) ->
            PageMotionBlueprint.attachTactileScalePress(card)
            card.setOnClickListener {
                Haptics.nav(it, dragging = false)
                val containerId = (requireView().parent as ViewGroup).id
                UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                    .replace(containerId, WritingLevelHubFragment.newInstance(mode))
                    .addToBackStack("writing_level_$mode")
                    .commit()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
