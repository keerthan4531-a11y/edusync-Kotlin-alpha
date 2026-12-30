package com.edusync.feature.stage3.projects

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.model.ProjectItem
import com.edusync.feature.stage3.common.Stage3MotionHelper
import com.edusync.feature.stage3.databinding.FragmentProjectsBinding
import com.edusync.feature.stage3.workspace.ProjectWorkspaceFragment
import kotlinx.coroutines.launch

class ProjectsFragment : Fragment() {

    private var _binding: FragmentProjectsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProjectsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackProjects)
        binding.btnNewProject.setOnClickListener {
            NewProjectBottomSheet.newInstance().show(parentFragmentManager, "new_project")
        }
        binding.emptyProjectsState.configure(
            badge = "Stage 3 • Projects",
            title = "No projects yet",
            subtitle = "Start your first portfolio build or link a problem statement to launch a workspace."
        )
        binding.ptrProjects.setOnRefreshListener {
            viewLifecycleOwner.lifecycleScope.launch {
                val showSkeleton = Stage3Repository.projects.value.isEmpty()
                if (showSkeleton) {
                    Stage3MotionHelper.setSkeletonLoading(
                        binding.projectsSkeletonOverlay.root,
                        loading = true,
                        contentView = binding.projectsContainer
                    )
                }
                runCatching { Stage3Repository.syncFromBackend() }
                if (_binding != null && isAdded) {
                    Stage3MotionHelper.setSkeletonLoading(
                        binding.projectsSkeletonOverlay.root,
                        loading = false,
                        contentView = binding.projectsContainer
                    )
                    binding.ptrProjects.finishRefreshing()
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage3Repository.projects.collect { renderProjects(it) }
            }
        }
    }

    private fun renderProjects(list: List<ProjectItem>) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val onSurface = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface)
        val secondary = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.mobile_color_on_surface_secondary)
        val green = ContextCompat.getColor(ctx, com.edusync.core.designsystem.R.color.stage_3_color)

        binding.projectsContainer.removeAllViews()
        binding.emptyProjectsState.setEmptyVisible(list.isEmpty())
        binding.projectsContainer.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        list.forEach { proj ->
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(com.edusync.core.designsystem.R.drawable.bg_glass_card)
                setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (10 * density).toInt()
                }
                setOnClickListener {
                    UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                        .replace((requireView().parent as ViewGroup).id, ProjectWorkspaceFragment.newInstance(proj.id))
                        .addToBackStack("workspace")
                        .commit()
                }
            }
            val titleView = TextView(ctx).apply {
                text = "${proj.name} • ${proj.status}"
                textSize = 16f
                setTextColor(onSurface)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            if (proj.status == "SUBMITTED") {
                PageMotionBlueprint.animateStatusPillColor(titleView, onSurface, green)
            }
            card.addView(titleView)
            card.addView(TextView(ctx).apply {
                text = "${proj.description}\nTeam: ${proj.teamName} (${proj.members.size} members) • ${proj.updatedAt}"
                textSize = 13f
                setTextColor(secondary)
                setPadding(0, (4 * density).toInt(), 0, 0)
            })
            PageMotionBlueprint.attachTactileScalePress(card)
            binding.projectsContainer.addView(card)
        }
        Stage3MotionHelper.animateCardsStaggered(binding.projectsContainer)
    }

    override fun onDestroyView() {
        Stage3MotionHelper.cancelContainerAnimations(_binding?.projectsContainer)
        super.onDestroyView()
        _binding = null
    }
}
