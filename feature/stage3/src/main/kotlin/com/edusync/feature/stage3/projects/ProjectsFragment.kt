package com.edusync.feature.stage3.projects

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.Stage3Repository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.UIengine.StageScreenPolishHelper
import com.edusync.core.designsystem.UIengine.UiMotionKit
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ProjectItem
import com.edusync.feature.stage3.common.Stage3MotionHelper
import com.edusync.feature.stage3.databinding.FragmentProjectsBinding
import com.edusync.feature.stage3.problems.ProblemStatementsFragment
import com.edusync.feature.stage3.teams.TeamsFragment
import com.edusync.feature.stage3.workspace.ProjectWorkspaceFragment
import kotlinx.coroutines.launch

/**
 * Polished Stage 3 -> Projects screen matching Stage 1 & Stage 2 design tokens.
 *
 * - Single clean top bar (`< | Projects | + New`). Top-bar `+ New` is subtle dark-glass
 *   when empty so the empty-state white `+ New Project` button stays primary (never two
 *   competing bright white buttons at once).
 * - Filter chips match real `ProjectItem.status` values: `All | Active | Submitted`.
 * - Strictly mutually exclusive `Loading | Empty (All) | Empty (Filtered) | Error | Success`.
 * - Zero unwanted dots (`●`, `•`, `·`) or trailing periods (`.`).
 */
class ProjectsFragment : Fragment() {

    private var _binding: FragmentProjectsBinding? = null
    private val binding get() = _binding!!

    private var activeFilter = "ALL" // "ALL" | "ACTIVE" | "SUBMITTED"
    private var isColdLoading = false
    private var hasColdError = false
    private var savedScrollY = 0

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

        StageScreenPolishHelper.apply(this, binding.root, binding.btnBackProjects, minBottomDp = 144)

        val openCreateSheet = View.OnClickListener {
            Haptics.nav(it, dragging = false)
            NewProjectBottomSheet.newInstance().show(parentFragmentManager, "new_project")
        }
        binding.btnNewProject.setOnClickListener(openCreateSheet)
        binding.btnEmptyNewProject.setOnClickListener(openCreateSheet)

        binding.chipProjAll.setOnClickListener { selectFilter("ALL") }
        binding.chipProjActive.setOnClickListener { selectFilter("ACTIVE") }
        binding.chipProjSubmitted.setOnClickListener { selectFilter("SUBMITTED") }
        binding.btnViewAllProjects.setOnClickListener { selectFilter("ALL") }
        binding.btnRetryProjects.setOnClickListener { syncProjects(showSkeleton = true) }

        binding.tileQuickBriefs.setOnClickListener { openRoute(ProblemStatementsFragment(), "problem_statements") }
        binding.tileQuickTeams.setOnClickListener { openRoute(TeamsFragment(), "teams") }

        binding.ptrProjects.setOnRefreshListener {
            syncProjects(showSkeleton = Stage3Repository.projects.value.isEmpty(), finishPtr = true)
        }

        applyFilterChipStyles()
        val cached = Stage3Repository.projects.value
        if (cached.isNotEmpty()) {
            renderProjects(cached)
            syncProjects(showSkeleton = false)
        } else {
            syncProjects(showSkeleton = true)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Stage3Repository.projects.collect { list ->
                    if (_binding == null) return@collect
                    if (!isColdLoading || list.isNotEmpty()) {
                        renderProjects(list)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val restoreY = savedScrollY
        if (restoreY > 0) {
            _binding?.scrollProjects?.post { _binding?.scrollProjects?.scrollTo(0, restoreY) }
        }
    }

    private fun selectFilter(next: String) {
        if (next == activeFilter) return
        Haptics.nav(binding.projectsFilterRow, dragging = false)
        activeFilter = next
        applyFilterChipStyles()
        renderProjects(Stage3Repository.projects.value)
    }

    private fun applyFilterChipStyles() {
        val b = _binding ?: return
        val cyan = Color.parseColor("#38BDF8")
        val selectedFill = ColorUtils.setAlphaComponent(cyan, 46)  // ~18%
        val selectedStroke = ColorUtils.setAlphaComponent(cyan, 115) // ~45%
        val unselectedFill = Color.parseColor("#0DFFFFFF") // ~5%
        val unselectedStroke = Color.parseColor("#1AFFFFFF") // ~10%
        val d = resources.displayMetrics.density

        listOf(
            b.chipProjAll to "ALL",
            b.chipProjActive to "ACTIVE",
            b.chipProjSubmitted to "SUBMITTED"
        ).forEach { (chip, key) ->
            val selected = key == activeFilter
            chip.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * d
                setColor(if (selected) selectedFill else unselectedFill)
                setStroke((1f * d).toInt().coerceAtLeast(1), if (selected) selectedStroke else unselectedStroke)
            }
            chip.setTextColor(if (selected) Color.WHITE else Color.parseColor("#CBD5E1"))
        }
    }

    private fun syncProjects(showSkeleton: Boolean, finishPtr: Boolean = false) {
        if (showSkeleton) {
            isColdLoading = true
            hasColdError = false
            showExclusiveState(loading = true, error = false, emptyAll = false, emptyFilter = false)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val res = Stage3Repository.syncFromBackendResult()
            if (_binding == null || !isAdded) return@launch
            isColdLoading = false
            if (finishPtr) binding.ptrProjects.finishRefreshing()
            res.onSuccess { list ->
                hasColdError = false
                renderProjects(list)
            }.onFailure {
                hasColdError = Stage3Repository.projects.value.isEmpty()
                renderProjects(Stage3Repository.projects.value)
            }
        }
    }

    private fun renderProjects(allProjects: List<ProjectItem>) {
        val b = _binding ?: return
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val cyan = Color.parseColor("#38BDF8")
        val green = Color.parseColor("#22C55E")
        val slate = Color.parseColor("#94A3B8")

        // Dynamic real chip labels (no ugly "(0)" when empty)
        val activeCnt = allProjects.count { isActiveStatus(it.status) }
        val submittedCnt = allProjects.count { isSubmittedStatus(it.status) }
        b.chipProjAll.text = if (allProjects.isNotEmpty()) "All ${allProjects.size}" else "All"
        b.chipProjActive.text = if (activeCnt > 0) "Active $activeCnt" else "Active"
        b.chipProjSubmitted.text = if (submittedCnt > 0) "Submitted $submittedCnt" else "Submitted"

        // Top-bar `+ New` visual weight: subtle glass when empty (never competing with white empty CTA!), solid white when populated
        if (allProjects.isEmpty()) {
            b.btnNewProject.setBackgroundResource(DesignR.drawable.bg_glass_pill)
            b.btnNewProject.setTextColor(Color.parseColor("#E2E8F0"))
        } else {
            b.btnNewProject.setBackgroundResource(DesignR.drawable.bg_primary_pill)
            b.btnNewProject.setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_inverse_surface))
        }

        if (isColdLoading && allProjects.isEmpty()) {
            showExclusiveState(loading = true, error = false, emptyAll = false, emptyFilter = false)
            return
        }
        if (hasColdError && allProjects.isEmpty()) {
            showExclusiveState(loading = false, error = true, emptyAll = false, emptyFilter = false)
            return
        }
        if (allProjects.isEmpty()) {
            showExclusiveState(loading = false, error = false, emptyAll = true, emptyFilter = false)
            return
        }

        val filtered = when (activeFilter) {
            "ACTIVE" -> allProjects.filter { isActiveStatus(it.status) }
            "SUBMITTED" -> allProjects.filter { isSubmittedStatus(it.status) }
            else -> allProjects
        }

        if (filtered.isEmpty()) {
            b.tvEmptyFilterTitle.text = if (activeFilter == "ACTIVE") "No active projects" else "No submitted projects"
            showExclusiveState(loading = false, error = false, emptyAll = false, emptyFilter = true)
            return
        }

        showExclusiveState(loading = false, error = false, emptyAll = false, emptyFilter = false)
        b.projectsContainer.removeAllViews()

        filtered.forEach { proj ->
            val submitted = isSubmittedStatus(proj.status)
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(DesignR.drawable.bg_glass_card)
                val pad = (16f * d).toInt()
                setPadding(pad, pad, pad, pad)
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (12f * d).toInt() }
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    savedScrollY = _binding?.scrollProjects?.scrollY ?: savedScrollY
                    UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
                        .replace((requireView().parent as ViewGroup).id, ProjectWorkspaceFragment.newInstance(proj.id))
                        .addToBackStack("workspace")
                        .commit()
                }
            }

            // Row 1: Title + Real Status Pill (Active -> #38BDF8, Submitted -> #22C55E)
            val row1 = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row1.addView(TextView(ctx).apply {
                text = proj.name
                textSize = 16.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (10f * d).toInt()
                }
            })
            val isVerified = proj.status.trim().uppercase().startsWith("VERIFIED")
            val pillColor = if (submitted) green else cyan
            row1.addView(TextView(ctx).apply {
                text = when {
                    isVerified -> "Verified"
                    submitted -> "Submitted"
                    else -> "Active"
                }
                textSize = 10.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(pillColor)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 999f * d
                    setColor(ColorUtils.setAlphaComponent(pillColor, 30))
                    setStroke((1f * d).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(pillColor, 96))
                }
                setPadding((10f * d).toInt(), (4f * d).toInt(), (10f * d).toInt(), (4f * d).toInt())
            })
            card.addView(row1)

            // Description (only if real non-blank value exists)
            if (proj.description.isNotBlank()) {
                card.addView(TextView(ctx).apply {
                    text = proj.description.trimEnd('.')
                    textSize = 13f
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(slate)
                    setPadding(0, (6f * d).toInt(), 0, 0)
                })
            }

            // Row 2: Real Metadata Footer (zero dots) + Open Workspace link
            val footer = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (12f * d).toInt() }
            }
            val metaParts = mutableListOf<String>()
            if (proj.teamName.isNotBlank()) metaParts += proj.teamName
            if (proj.members.isNotEmpty()) metaParts += "${proj.members.size} member${if (proj.members.size == 1) "" else "s"}"
            if (proj.updatedAt.isNotBlank()) metaParts += proj.updatedAt
            footer.addView(TextView(ctx).apply {
                text = metaParts.joinToString("  |  ")
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(Color.parseColor("#CBD5E1"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (10f * d).toInt()
                }
            })
            footer.addView(TextView(ctx).apply {
                text = "Open Workspace  ›"
                textSize = 12.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(cyan)
            })
            card.addView(footer)

            PageMotionBlueprint.attachTactileScalePress(card)
            b.projectsContainer.addView(card)
        }
        Stage3MotionHelper.animateCardsStaggered(b.projectsContainer)
    }

    private fun showExclusiveState(loading: Boolean, error: Boolean, emptyAll: Boolean, emptyFilter: Boolean) {
        val b = _binding ?: return
        b.projectsSkeletonOverlay.root.visibility = if (loading) View.VISIBLE else View.GONE
        b.projectsErrorCard.visibility = if (error) View.VISIBLE else View.GONE
        b.projectsEmptyAllGroup.visibility = if (emptyAll) View.VISIBLE else View.GONE
        b.projectsEmptyFilterCard.visibility = if (emptyFilter) View.VISIBLE else View.GONE
        b.projectsContainer.visibility = if (!loading && !error && !emptyAll && !emptyFilter) View.VISIBLE else View.GONE
    }

    private fun isActiveStatus(status: String): Boolean = !isSubmittedStatus(status)
    private fun isSubmittedStatus(status: String): Boolean {
        val s = status.trim().uppercase()
        return s.startsWith("SUBMITTED") || s.startsWith("VERIFIED")
    }

    private fun openRoute(fragment: Fragment, tag: String) {
        Haptics.nav(binding.root, dragging = false)
        savedScrollY = _binding?.scrollProjects?.scrollY ?: savedScrollY
        UiMotionKit.applyFluidTransition(parentFragmentManager.beginTransaction())
            .replace((requireView().parent as ViewGroup).id, fragment)
            .addToBackStack(tag)
            .commit()
    }

    override fun onDestroyView() {
        savedScrollY = _binding?.scrollProjects?.scrollY ?: savedScrollY
        Stage3MotionHelper.cancelContainerAnimations(_binding?.projectsContainer)
        super.onDestroyView()
        _binding = null
    }
}
