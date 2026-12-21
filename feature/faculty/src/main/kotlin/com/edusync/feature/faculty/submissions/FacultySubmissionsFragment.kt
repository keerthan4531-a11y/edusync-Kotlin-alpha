package com.edusync.feature.faculty.submissions

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.common.FacultyUiLogic
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding

class FacultySubmissionsFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    private var statusFilter: String = "All"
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
        binding.tvTitle.text = "Assignment Submissions"
        binding.tvSubtitle.text = "Search, filter & grade student work"
        binding.filterScroll.visibility = View.VISIBLE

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
            hint = "Search student, assignment or classroom..."
        ) { query ->
            searchQuery = query
            renderList()
        }
        FacultyUiHelpers.bindLivePullToRefresh(this, binding.pullToRefresh) { renderList() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                FacultyRepository.submissionsState.collect {
                    if (_binding != null) renderList()
                }
            }
        }

        renderFilters()
        renderList()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderList()
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { FacultyRepository.syncFromBackend() }
        }
    }

    private fun renderFilters() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("All", "Pending", "Graded").forEach { filter ->
            binding.filterContainer.addView(
                FacultyUiHelpers.createPill(ctx, filter, selected = filter == statusFilter) {
                    statusFilter = filter
                    renderFilters()
                    renderList()
                }
            )
        }
    }

    private fun renderList() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val items = FacultyUiLogic.filterSubmissions(
            all = FacultyRepository.submissions(),
            statusFilter = statusFilter,
            query = searchQuery
        )

        FacultyUiHelpers.updateEmptyState(
            emptyView = binding.emptyStateView,
            isEmpty = items.isEmpty(),
            badge = "SUBMISSIONS",
            title = "No Matching Submissions",
            subtitle = "Try switching filters or clearing the search box.",
            actionLabel = if (statusFilter != "All" || searchQuery.isNotEmpty()) "Reset Filters" else null
        ) {
            statusFilter = "All"
            searchQuery = ""
            binding.etSearch.setText("")
            renderFilters()
            renderList()
        }

        items.forEach { sub ->
            val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener { showGradeSheet(sub.id, sub.studentName, sub.grade, sub.feedback) }
            }
            card.addView(FacultyUiHelpers.titleText(ctx, "${sub.studentName} — ${sub.assignmentTitle}", 14f))
            card.addView(FacultyUiHelpers.subtitleText(ctx, "${sub.classroomName}  •  ${sub.studentEmail}", 2))
            val gradeLine = if (sub.grade != null) "Graded: ${sub.grade}/100" else "Pending Review — Tap to Grade"
            card.addView(FacultyUiHelpers.subtitleText(ctx, "$gradeLine  •  ${sub.submittedAt}", 6))
            if (sub.submissionContent.isNotBlank()) {
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Work: ${sub.submissionContent.take(180)}", 4))
            }
            if (sub.feedback.isNotEmpty()) {
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Feedback: ${sub.feedback}", 4))
            }
            binding.listContainer.addView(card)
        }
        FacultyUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun showGradeSheet(subId: String, studentName: String, currentGrade: Int?, currentFeedback: String) {
        val ctx = requireContext()
        FacultyUiHelpers.showFormSheet(
            context = ctx,
            title = "Grade $studentName",
            subtitle = "Enter marks from 0 to 100 and optional feedback.",
            confirmLabel = "Save Grade",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text(
                    key = "grade",
                    label = "Marks (0–100)",
                    hint = "0 to 100",
                    initialValue = currentGrade?.toString().orEmpty(),
                    inputType = InputType.TYPE_CLASS_NUMBER
                ),
                FacultyUiHelpers.ModalField.Text(
                    key = "feedback",
                    label = "Feedback",
                    hint = "Feedback for $studentName",
                    initialValue = currentFeedback
                )
            )
        ) { values ->
            val grade = FacultyUiLogic.parseScoreInRange(values["grade"].orEmpty(), 100)
            if (grade == null) {
                GlassToast.show(ctx, "Enter a valid grade between 0 and 100")
                return@showFormSheet false
            }
            val feedback = values["feedback"].orEmpty()
            viewLifecycleOwner.lifecycleScope.launch {
                val res = FacultyRepository.gradeSubmissionRemote(subId, grade, feedback)
                if (!isAdded || _binding == null) return@launch
                res.onSuccess {
                    renderList()
                    GlassToast.show(requireContext(), "Graded $studentName: $grade/100")
                }.onFailure { err ->
                    val errMsg = err.message?.substringAfter(": ")?.ifBlank { "Failed to save grade" }
                        ?: "Failed to save grade"
                    GlassToast.show(requireContext(), errMsg)
                }
            }
            true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
