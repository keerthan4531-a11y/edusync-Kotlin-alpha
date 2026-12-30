package com.edusync.feature.stage2.quest

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.edusync.core.data.Stage2Repository
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.stage2.databinding.FragmentCodeQuestBriefingBinding

/**
 * Clean Mission Briefing screen opened from the Code Quest Hub.
 *
 * Displays Story, Task, Expected Output, XP reward, and a collapsed-by-default Hint toggle.
 * Intentionally contains NO code editor and NO output area.
 */
class CodeQuestBriefingFragment : Fragment() {

    private var _binding: FragmentCodeQuestBriefingBinding? = null
    private val binding get() = _binding!!
    private var hintExpanded = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCodeQuestBriefingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackBriefing,
            minBottomDp = 144
        )

        val missionId = arguments?.getString(ARG_MISSION_ID).orEmpty()
        val mission = Stage2Repository.findQuestMission(missionId) ?: run {
            parentFragmentManager.popBackStack()
            return
        }

        binding.tvBriefingMissionBadge.text = "MISSION ${mission.levelNumber}"
        binding.tvBriefingXpPill.text = "+${mission.xpReward} XP"
        binding.tvBriefingTitle.text = mission.title
        binding.tvBriefingStory.text = mission.story
        binding.tvBriefingTask.text = mission.task
        binding.tvBriefingExpected.text = mission.expectedOutput

        if (mission.hints.isEmpty()) {
            binding.btnToggleBriefingHint.visibility = View.GONE
            binding.tvBriefingHintBody.visibility = View.GONE
        } else {
            binding.tvBriefingHintBody.text = mission.hints.joinToString("\n\n") { "• $it" }
            binding.btnToggleBriefingHint.setOnClickListener {
                Haptics.nav(it, dragging = false)
                hintExpanded = !hintExpanded
                binding.tvBriefingHintBody.visibility = if (hintExpanded) View.VISIBLE else View.GONE
                binding.tvBriefingHintToggleLabel.text = if (hintExpanded) "Hide Hint" else "Show Hint"
                binding.tvBriefingHintChevron.text = if (hintExpanded) "▴" else "▾"
            }
        }

        binding.btnStartMission.setOnClickListener {
            Haptics.nav(it, dragging = false)
            val containerId = (requireView().parent as ViewGroup).id
            UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                .replace(
                    containerId,
                    CodeQuestWorkspaceFragment.newInstance(mission.missionId, mission.worldName)
                )
                .addToBackStack("code_quest_workspace_${mission.missionId}")
                .commit()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_MISSION_ID = "arg_mission_id"
        const val ARG_TOP_TITLE = "arg_top_title"

        fun newInstance(missionId: String, levelNumber: Int, worldName: String) =
            CodeQuestBriefingFragment().apply {
                arguments = bundleOf(
                    ARG_MISSION_ID to missionId,
                    ARG_TOP_TITLE to "Lv $levelNumber • $worldName"
                )
            }
    }
}
