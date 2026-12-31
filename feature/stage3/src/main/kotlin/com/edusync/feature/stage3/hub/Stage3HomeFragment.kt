package com.edusync.feature.stage3.hub

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ProjectFileItem
import com.edusync.core.model.ProjectItem
import com.edusync.feature.stage3.ai.ProjectAiFragment
import com.edusync.feature.stage3.chat.TeamChatFragment
import com.edusync.feature.stage3.databinding.FragmentStage3HomeBinding
import com.edusync.feature.stage3.problems.ProblemStatementsFragment
import com.edusync.feature.stage3.projects.ProjectsFragment
import com.edusync.feature.stage3.repos.RepoExplorerFragment
import com.edusync.feature.stage3.review.AiCodeReviewFragment
import com.edusync.feature.stage3.teams.TeamsFragment
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Polished Stage 3 ("Real-World Projects") Hub.
 *
 * - Top bar shows `< | Stage 3`; body renders one bold heading (`Real-World Projects`), zero eyebrow/subtitle/dots.
 * - Hero card displays REAL backend/repository counts (NO hardcoded `2 REPOS`, NO dots, NO fake `84% ready`).
 * - Symmetric Logo + Heading-only 152dp tiles and 70dp grouped rows matching Stage 1 & Stage 2.
 * - All 7 icon slots use unified transparent frosted ice-blue & silver 3D PNGs (untinted).
 */
class Stage3HomeFragment : Fragment() {

    private var _binding: FragmentStage3HomeBinding? = null
    private val binding get() = _binding!!

    private var savedScrollY = 0
    private var isColdLoading = false
    private var hasColdError = false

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

        StageScreenPolishHelper.apply(
            this,
            binding.root,
            binding.btnBackFromStage3,
            minBottomDp = 148
        )

        binding.cardMyProjects.setOnClickListener { openModule(ProjectsFragment()) }
        binding.cardReposExplorer.setOnClickListener { openModule(RepoExplorerFragment()) }
        binding.cardProblemStatements.setOnClickListener { openModule(ProblemStatementsFragment()) }
        binding.cardTeams.setOnClickListener { openModule(TeamsFragment()) }
        binding.cardTeamChat.setOnClickListener { openModule(TeamChatFragment()) }
        binding.cardProjectAi.setOnClickListener { openModule(ProjectAiFragment()) }
        binding.cardAiCodeReview.setOnClickListener { openModule(AiCodeReviewFragment()) }
        binding.btnRetryStage3.setOnClickListener { syncProjects(showSkeleton = true) }
        binding.ptrStage3Home.setOnRefreshListener {
            syncProjects(showSkeleton = Stage3Repository.projects.value.isEmpty(), finishPtr = true)
        }

        val cachedProjects = Stage3Repository.projects.value
        val cachedFiles = Stage3Repository.files.value
        if (cachedProjects.isNotEmpty()) {
            bindMetrics(cachedProjects, cachedFiles)
            applyExclusiveState(loading = false, error = false)
            syncProjects(showSkeleton = false)
        } else {
            syncProjects(showSkeleton = true)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    Stage3Repository.projects,
                    Stage3Repository.files
                ) { projects, files -> projects to files }.collect { (projects, files) ->
                    if (_binding == null) return@collect
                    bindMetrics(projects, files)
                    if (!isColdLoading || projects.isNotEmpty()) {
                        applyExclusiveState(loading = false, error = false)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollStage3Home?.post { _binding?.scrollStage3Home?.scrollTo(0, restoreY) }
        }
    }

    private fun syncProjects(showSkeleton: Boolean, finishPtr: Boolean = false) {
        if (showSkeleton) {
            isColdLoading = true
            hasColdError = false
            applyExclusiveState(loading = true, error = false)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage3Repository.syncFromBackendResult()
            if (_binding == null || !isAdded) return@launch
            isColdLoading = false
            if (finishPtr) binding.ptrStage3Home.finishRefreshing()
            res.onSuccess { list ->
                hasColdError = false
                bindMetrics(list, Stage3Repository.files.value)
                applyExclusiveState(loading = false, error = false)
            }.onFailure {
                val empty = Stage3Repository.projects.value.isEmpty()
                hasColdError = empty
                applyExclusiveState(loading = false, error = empty)
            }
        }
    }

    private fun bindMetrics(projects: List<ProjectItem>, files: List<ProjectFileItem>) {
        val b = _binding ?: return
        val repoCount = projects.size
        b.tvStage3RepoCountPill.text = when (repoCount) {
            0 -> "NO REPOS YET"
            1 -> "1 REPO"
            else -> "$repoCount REPOS"
        }

        if (repoCount == 0) {
            b.tvStage3WorkspaceStatus.text = "Create your first project to track sprint milestones"
        } else {
            val fileCount = files.size
            val memberCount = projects.flatMap { it.members }.map { it.userId }.distinct().size
            val parts = mutableListOf<String>()
            parts += "$repoCount active project${if (repoCount == 1) "" else "s"}"
            if (fileCount > 0) parts += "$fileCount file${if (fileCount == 1) "" else "s"}"
            if (memberCount > 0) parts += "$memberCount member${if (memberCount == 1) "" else "s"}"
            b.tvStage3WorkspaceStatus.text = parts.joinToString("  |  ")
        }
    }

    private fun applyExclusiveState(loading: Boolean, error: Boolean) {
        val b = _binding ?: return
        b.stage3Skeleton.root.visibility = if (loading) View.VISIBLE else View.GONE
        b.stage3ErrorCard.visibility = if (!loading && error) View.VISIBLE else View.GONE
        b.stage3ContentContainer.visibility = if (!loading && !error) View.VISIBLE else View.GONE
    }

    private fun openModule(fragment: Fragment) {
        Haptics.nav(binding.root, dragging = false)
        savedScrollY = _binding?.scrollStage3Home?.scrollY ?: savedScrollY
        val containerId = (requireView().parent as ViewGroup).id
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace(containerId, fragment)
            .addToBackStack(fragment::class.java.simpleName)
            .commit()
    }

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollStage3Home?.scrollY ?: savedScrollY
        super.onDestroyView()
        _binding = null
    }
}
