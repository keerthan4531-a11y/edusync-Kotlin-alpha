package com.edusync.feature.stage3.hub

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.feature.stage3.ai.ProjectAiFragment
import com.edusync.feature.stage3.chat.TeamChatFragment
import com.edusync.feature.stage3.databinding.FragmentStage3HomeBinding
import com.edusync.feature.stage3.problems.ProblemStatementsFragment
import com.edusync.feature.stage3.projects.ProjectsFragment
import com.edusync.feature.stage3.repos.RepoExplorerFragment
import com.edusync.feature.stage3.review.AiCodeReviewFragment
import com.edusync.feature.stage3.teams.TeamsFragment

class Stage3HomeFragment : Fragment() {

    private var _binding: FragmentStage3HomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStage3HomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        com.edusync.core.designsystem.UIengine.StageScreenPolishHelper.apply(this, binding.root, binding.btnBackFromStage3)
        binding.cardMyProjects.setOnClickListener { openModule(ProjectsFragment()) }
        binding.cardReposExplorer.setOnClickListener { openModule(RepoExplorerFragment()) }
        binding.cardTeams.setOnClickListener { openModule(TeamsFragment()) }
        binding.cardProjectAi.setOnClickListener { openModule(ProjectAiFragment()) }
        binding.cardTeamChat.setOnClickListener { openModule(TeamChatFragment()) }
        binding.cardProblemStatements.setOnClickListener { openModule(ProblemStatementsFragment()) }
        binding.cardAiCodeReview.setOnClickListener { openModule(AiCodeReviewFragment()) }
    }

    private fun openModule(fragment: Fragment) {
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, fragment)
            .addToBackStack(fragment::class.java.simpleName)
            .commit()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
