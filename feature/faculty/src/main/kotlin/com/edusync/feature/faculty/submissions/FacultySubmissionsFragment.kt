package com.edusync.feature.faculty.submissions

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.faculty.common.FacultyUiHelpers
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
        binding.tvTitle.text = "Assignment Submissions"
        binding.tvSubtitle.text = "Search, filter & grade student work"
        binding.etSearch.visibility = View.VISIBLE
        binding.etSearch.hint = "Search student, assignment or classroom..."
        binding.filterScroll.visibility = View.VISIBLE

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty().trim()
                renderList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        renderFilters()
        renderList()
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

        val items = FacultyRepository.submissions().filter { sub ->
            val matchStatus = statusFilter == "All" || sub.status.equals(statusFilter, ignoreCase = true)
            val matchQuery = searchQuery.isEmpty() ||
                sub.studentName.contains(searchQuery, ignoreCase = true) ||
                sub.assignmentTitle.contains(searchQuery, ignoreCase = true) ||
                sub.classroomName.contains(searchQuery, ignoreCase = true)
            matchStatus && matchQuery
        }

        if (items.isEmpty()) {
            binding.listContainer.addView(FacultyUiHelpers.subtitleText(ctx, "No submissions match your filter."))
            return
        }

        items.forEach { sub ->
            val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener { showGradeDialog(sub.id, sub.studentName, sub.grade, sub.feedback) }
            }
            card.addView(FacultyUiHelpers.titleText(ctx, "${sub.studentName} — ${sub.assignmentTitle}", 14f))
            card.addView(FacultyUiHelpers.subtitleText(ctx, "${sub.classroomName}  •  ${sub.studentEmail}", 2))
            val gradeLine = if (sub.grade != null) "Graded: ${sub.grade}/100" else "Pending Review — Tap to Grade"
            card.addView(FacultyUiHelpers.subtitleText(ctx, "$gradeLine  •  ${sub.submittedAt}", 6))
            if (sub.feedback.isNotEmpty()) {
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Feedback: ${sub.feedback}", 4))
            }
            binding.listContainer.addView(card)
        }
    }

    private fun showGradeDialog(subId: String, studentName: String, currentGrade: Int?, currentFeedback: String) {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etGrade = EditText(ctx).apply {
            hint = "Grade (0-100)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            if (currentGrade != null) setText(currentGrade.toString())
        }
        val etFeedback = EditText(ctx).apply {
            hint = "Feedback for $studentName"
            setText(currentFeedback)
        }
        layout.addView(etGrade)
        layout.addView(etFeedback)

        AlertDialog.Builder(ctx)
            .setTitle("Grade Submission")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val grade = etGrade.text.toString().toIntOrNull()
                if (grade != null) {
                    FacultyRepository.gradeSubmission(subId, grade, etFeedback.text.toString().trim())
                    renderList()
                    GlassToast.show(ctx, "Graded $studentName: $grade/100")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
