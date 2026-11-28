package com.edusync.feature.faculty.academics

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import androidx.fragment.app.Fragment
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.ExamType
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding

class FacultyAcademicsFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: Int = 0 // 0=Course Plans, 1=Internal Marks, 2=Period Log
    private var selectedSubject: String = "Data Structures"
    private var selectedClassGroup: String = "CSE-A"
    private var selectedExamType: ExamType = ExamType.CIA1

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFacultyListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Academics & Lesson Plans"
        binding.tvSubtitle.text = "Course plans, internal marks & daily period logs"
        binding.filterScroll.visibility = View.VISIBLE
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
        listOf("Course Plans", "Internal Marks", "Period Log").forEachIndexed { idx, label ->
            binding.filterContainer.addView(
                FacultyUiHelpers.createPill(ctx, label, selected = idx == selectedTab) {
                    selectedTab = idx
                    renderTabs()
                    renderContent()
                }
            )
        }
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = when (selectedTab) {
            0 -> "+ Upload Plan"
            1 -> "Filter Marks"
            else -> "+ Log Period"
        }
        binding.btnAction.setOnClickListener {
            when (selectedTab) {
                0 -> showUploadCoursePlanDialog()
                1 -> showMarksFilterDialog()
                else -> showAddPeriodLogDialog()
            }
        }
    }

    private fun renderContent() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        when (selectedTab) {
            0 -> {
                val plans = FacultyRepository.coursePlans()
                plans.forEach { plan ->
                    val card = FacultyUiHelpers.createGlassCard(ctx)
                    card.addView(FacultyUiHelpers.titleText(ctx, plan.subject, 15f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "${plan.classGroup}  •  Sem ${plan.semester} (${plan.academicYear})", 2))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "PDF: ${plan.fileName}  •  Uploaded ${plan.uploadedAt}", 6))
                    binding.listContainer.addView(card)
                }
            }
            1 -> {
                val headerCard = FacultyUiHelpers.createGlassCard(ctx)
                headerCard.addView(FacultyUiHelpers.titleText(ctx, "$selectedSubject ($selectedClassGroup) • ${selectedExamType.label}", 14f))
                headerCard.addView(FacultyUiHelpers.subtitleText(ctx, "Tap any student to enter or update marks (/100). Tap 'Filter Marks' above to switch exam.", 4))
                binding.listContainer.addView(headerCard)

                val records = FacultyRepository.internalMarks(selectedSubject, selectedClassGroup, selectedExamType)
                records.forEach { rec ->
                    val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                        setOnClickListener { showEditMarkDialog(rec.studentId, rec.studentName, rec.scoredMark) }
                    }
                    card.addView(FacultyUiHelpers.titleText(ctx, "${rec.studentName} (${rec.rollNumber})", 14f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "${selectedExamType.name}: ${rec.scoredMark} / ${rec.maxMark}", 4))
                    binding.listContainer.addView(card)
                }
            }
            else -> {
                val logs = FacultyRepository.periodLogs()
                logs.forEach { log ->
                    val card = FacultyUiHelpers.createGlassCard(ctx)
                    card.addView(FacultyUiHelpers.titleText(ctx, log.topicCovered, 15f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "${log.slotLabel}  •  ${log.date}", 2))
                    if (log.notes.isNotEmpty()) {
                        card.addView(FacultyUiHelpers.subtitleText(ctx, log.notes, 6))
                    }
                    binding.listContainer.addView(card)
                }
            }
        }
    }

    private fun showUploadCoursePlanDialog() {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etSubject = EditText(ctx).apply { hint = "Subject (e.g., Compiler Design)" }
        val etClass = EditText(ctx).apply { hint = "Class Group (e.g., CSE-A)" }
        val etSem = EditText(ctx).apply { hint = "Semester (e.g., 5)"; setText("5") }
        val etFile = EditText(ctx).apply { hint = "PDF Filename (e.g., CS305_Plan.pdf)" }
        layout.addView(etSubject)
        layout.addView(etClass)
        layout.addView(etSem)
        layout.addView(etFile)

        AlertDialog.Builder(ctx)
            .setTitle("Upload Course Plan PDF")
            .setView(layout)
            .setPositiveButton("Upload") { _, _ ->
                val subj = etSubject.text.toString().trim()
                val cls = etClass.text.toString().trim().ifEmpty { "CSE-A" }
                val sem = etSem.text.toString().trim().ifEmpty { "1" }
                val file = etFile.text.toString().trim().ifEmpty { "${subj.replace(' ', '_')}.pdf" }
                if (subj.isNotEmpty()) {
                    FacultyRepository.uploadCoursePlan(subj, cls, sem, "2025-2026", file)
                    renderContent()
                    GlassToast.show(ctx, "Uploaded $file")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showMarksFilterDialog() {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etSubj = EditText(ctx).apply { hint = "Subject"; setText(selectedSubject) }
        val etClass = EditText(ctx).apply { hint = "Class Group"; setText(selectedClassGroup) }
        val spinner = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, ExamType.entries.map { it.name })
            setSelection(ExamType.entries.indexOf(selectedExamType))
        }
        layout.addView(etSubj)
        layout.addView(etClass)
        layout.addView(spinner)

        AlertDialog.Builder(ctx)
            .setTitle("Internal Marks Filter")
            .setView(layout)
            .setPositiveButton("Load Roster") { _, _ ->
                selectedSubject = etSubj.text.toString().trim().ifEmpty { "Data Structures" }
                selectedClassGroup = etClass.text.toString().trim().ifEmpty { "CSE-A" }
                selectedExamType = ExamType.entries[spinner.selectedItemPosition]
                renderContent()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showEditMarkDialog(studentId: String, studentName: String, currentMark: Int) {
        val ctx = requireContext()
        val input = EditText(ctx).apply {
            hint = "Score (0-100)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(currentMark.toString())
        }
        AlertDialog.Builder(ctx)
            .setTitle("$studentName — ${selectedExamType.name}")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val score = input.text.toString().toIntOrNull()
                if (score != null) {
                    FacultyRepository.saveInternalMark(studentId, selectedSubject, selectedExamType, score)
                    renderContent()
                    GlassToast.show(ctx, "Saved $score/100")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAddPeriodLogDialog() {
        val ctx = requireContext()
        val slots = FacultyRepository.allScheduleSlots()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val slotSpinner = Spinner(ctx).apply {
            adapter = ArrayAdapter(
                ctx,
                android.R.layout.simple_spinner_dropdown_item,
                slots.map { "${it.dayOfWeek.take(3)} • ${it.subject}" }
            )
        }
        val etDate = EditText(ctx).apply { hint = "Date (YYYY-MM-DD)"; setText("2025-11-28") }
        val etTopic = EditText(ctx).apply { hint = "Topic Covered" }
        val etNotes = EditText(ctx).apply { hint = "Session Notes (optional)" }
        layout.addView(slotSpinner)
        layout.addView(etDate)
        layout.addView(etTopic)
        layout.addView(etNotes)

        AlertDialog.Builder(ctx)
            .setTitle("Log Daily Period Topic")
            .setView(layout)
            .setPositiveButton("Save Log") { _, _ ->
                val topic = etTopic.text.toString().trim()
                if (topic.isNotEmpty() && slots.isNotEmpty()) {
                    val slot = slots[slotSpinner.selectedItemPosition]
                    FacultyRepository.addPeriodLog(
                        slotLabel = "${slot.dayOfWeek.take(3)} • ${slot.subject}",
                        date = etDate.text.toString().trim().ifEmpty { "2025-11-28" },
                        topicCovered = topic,
                        notes = etNotes.text.toString().trim()
                    )
                    renderContent()
                    GlassToast.show(ctx, "Period log saved")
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
