package com.edusync.feature.hod.curriculum

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodListBinding

class HodCurriculumFragment : Fragment() {

    private var _binding: FragmentHodListBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: Int = 0 // 0=Courses, 1=Syllabus, 2=Calendar, 3=Assignments, 4=Structure

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Curriculum Management"
        binding.tvSubtitle.text = "Courses, syllabus tracker, academic calendar & faculty load"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "+ Add Course"
        binding.btnAction.setOnClickListener { showAddCourseDialog() }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }
        renderTabs()
        renderContent()
    }

    private fun renderTabs() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("Courses", "Syllabus", "Calendar", "Assignments", "Structure").forEachIndexed { idx, label ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, label, selected = idx == selectedTab) {
                    selectedTab = idx
                    renderTabs()
                    renderContent()
                }
            )
        }
    }

    private fun renderContent() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()
        when (selectedTab) {
            0 -> {
                HodRepository.courses().forEach { c ->
                    val card = HodUiHelpers.createGlassCard(ctx)
                    card.addView(HodUiHelpers.titleText(ctx, "${c.code} — ${c.title}", 15f))
                    card.addView(HodUiHelpers.subtitleText(ctx, "${c.type}  •  ${c.credits} Credits  •  Year ${c.year}, Sem ${c.sem}", 2))
                    card.addView(HodUiHelpers.subtitleText(ctx, "Faculty: ${c.faculty}  •  Status: ${c.status}", 6))
                    binding.listContainer.addView(card)
                }
            }
            1 -> {
                HodRepository.syllabus().forEach { s ->
                    val card = HodUiHelpers.createGlassCard(ctx)
                    card.addView(HodUiHelpers.titleText(ctx, "${s.course} • Week ${s.week}", 15f))
                    card.addView(HodUiHelpers.subtitleText(ctx, s.topic, 4))
                    card.addView(HodUiHelpers.subtitleText(ctx, "Status: ${s.status}", 4))
                    binding.listContainer.addView(card)
                }
            }
            2 -> {
                HodRepository.calendarEvents().forEach { ev ->
                    val card = HodUiHelpers.createGlassCard(ctx)
                    card.addView(HodUiHelpers.titleText(ctx, "${ev.date} — ${ev.title}", 15f))
                    card.addView(HodUiHelpers.subtitleText(ctx, "Category: ${ev.type}", 4))
                    binding.listContainer.addView(card)
                }
            }
            3 -> {
                HodRepository.courses().forEach { c ->
                    val card = HodUiHelpers.createGlassCard(ctx)
                    card.addView(HodUiHelpers.titleText(ctx, c.faculty, 15f))
                    card.addView(HodUiHelpers.subtitleText(ctx, "Course: ${c.code} (${c.title})  •  ${c.credits} hrs/week", 4))
                    binding.listContainer.addView(card)
                }
            }
            else -> {
                val years = listOf(
                    "1st Year (Sem 1-2)" to "Core Programming, Discrete Math, Digital Logic",
                    "2nd Year (Sem 3-4)" to "Data Structures, DBMS, OS, Computer Architecture",
                    "3rd Year (Sem 5-6)" to "Machine Learning, Computer Networks, Compiler Design",
                    "4th Year (Sem 7-8)" to "AI Electives, Cloud Computing, Capstone Project"
                )
                years.forEach { (yr, desc) ->
                    val card = HodUiHelpers.createGlassCard(ctx)
                    card.addView(HodUiHelpers.titleText(ctx, yr, 15f))
                    card.addView(HodUiHelpers.subtitleText(ctx, desc, 4))
                    binding.listContainer.addView(card)
                }
            }
        }
    }

    private fun showAddCourseDialog() {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etCode = EditText(ctx).apply { hint = "Course Code (e.g., CS502)" }
        val etTitle = EditText(ctx).apply { hint = "Course Title" }
        val etType = EditText(ctx).apply { hint = "Type (Core / Elective / Lab)"; setText("Elective") }
        val etFaculty = EditText(ctx).apply { hint = "Assigned Faculty" }
        layout.addView(etCode)
        layout.addView(etTitle)
        layout.addView(etType)
        layout.addView(etFaculty)

        AlertDialog.Builder(ctx)
            .setTitle("Add New Course")
            .setView(layout)
            .setPositiveButton("Add") { _, _ ->
                val code = etCode.text.toString().trim().uppercase()
                val title = etTitle.text.toString().trim()
                val type = etType.text.toString().trim().ifEmpty { "Core" }
                val faculty = etFaculty.text.toString().trim().ifEmpty { "Unassigned" }
                if (code.isNotEmpty() && title.isNotEmpty()) {
                    HodRepository.addCourse(code, title, 4, type, faculty)
                    selectedTab = 0
                    renderTabs()
                    renderContent()
                    GlassToast.show(ctx, "Added $code")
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
