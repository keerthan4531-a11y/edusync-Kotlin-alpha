package com.edusync.feature.faculty.classrooms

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
import kotlinx.coroutines.launch
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding

class FacultyClassroomsFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    private var searchQuery: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFacultyListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        binding.tvTitle.text = "Faculty Classrooms"
        binding.tvSubtitle.text = "Manage courses, join codes & assignments"
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Create"
        binding.btnAction.setOnClickListener { openCreateSheet() }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = FacultyUiHelpers.dp(ctx, 6),
            minBottomPad = FacultyUiHelpers.dp(ctx, 116)
        )
        LowRamRenderGuard.optimizeScrollTree(binding.root)
        FacultyUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search classroom, subject or code..."
        ) { query ->
            searchQuery = query
            renderClassrooms()
        }
        FacultyUiHelpers.bindLivePullToRefresh(this, binding.pullToRefresh) { renderClassrooms() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                FacultyRepository.classroomsState.collect {
                    if (_binding != null) renderClassrooms()
                }
            }
        }
        renderClassrooms()
    }

    private fun openCreateSheet() {
        CreateClassroomBottomSheet { renderClassrooms() }
            .show(parentFragmentManager, "CreateClassroomBottomSheet")
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderClassrooms()
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { FacultyRepository.syncFromBackend() }
        }
    }

    private fun renderClassrooms() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()
        val classrooms = FacultyRepository.classrooms().filter { cls ->
            searchQuery.isEmpty() ||
                cls.name.contains(searchQuery, ignoreCase = true) ||
                cls.subject.contains(searchQuery, ignoreCase = true) ||
                cls.code.contains(searchQuery, ignoreCase = true) ||
                cls.description.contains(searchQuery, ignoreCase = true)
        }

        FacultyUiHelpers.updateEmptyState(
            emptyView = binding.emptyStateView,
            isEmpty = classrooms.isEmpty(),
            badge = "CLASSROOMS",
            title = if (searchQuery.isNotEmpty()) "No Matching Classrooms" else "No Classrooms Yet",
            subtitle = if (searchQuery.isNotEmpty()) {
                "No courses match \"$searchQuery\"."
            } else {
                "Create a classroom to generate a student join code and stream announcements."
            },
            actionLabel = if (searchQuery.isNotEmpty()) "Clear Search" else "+ Create Classroom"
        ) {
            if (searchQuery.isNotEmpty()) {
                searchQuery = ""
                binding.etSearch.setText("")
                renderClassrooms()
            } else {
                openCreateSheet()
            }
        }

        classrooms.forEach { cls ->
            val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener {
                    FacultyUiHelpers.navigateTo(
                        this@FacultyClassroomsFragment,
                        FacultyClassroomDetailFragment.newInstance(cls.id)
                    )
                }
            }

            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val titleCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            titleCol.addView(FacultyUiHelpers.titleText(ctx, cls.name, 16f))
            titleCol.addView(FacultyUiHelpers.subtitleText(ctx, cls.subject, 2))

            val codeBadge = TextView(ctx).apply {
                text = "Code: ${cls.code}"
                textSize = 11f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
                setPadding(
                    FacultyUiHelpers.dp(ctx, 10),
                    FacultyUiHelpers.dp(ctx, 5),
                    FacultyUiHelpers.dp(ctx, 10),
                    FacultyUiHelpers.dp(ctx, 5)
                )
            }

            topRow.addView(titleCol)
            topRow.addView(codeBadge)
            card.addView(topRow)

            if (cls.description.isNotEmpty()) {
                card.addView(FacultyUiHelpers.subtitleText(ctx, cls.description, 8))
            }

            val metrics = TextView(ctx).apply {
                val studentLabel = if (cls.studentCount == 1) "Student" else "Students"
                val assignmentLabel = if (cls.assignmentCount == 1) "Assignment" else "Assignments"
                text = "${cls.studentCount} $studentLabel  •  ${cls.assignmentCount} $assignmentLabel"
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = FacultyUiHelpers.dp(ctx, 10) }
            }
            card.addView(metrics)
            binding.listContainer.addView(card)
        }
        FacultyUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
