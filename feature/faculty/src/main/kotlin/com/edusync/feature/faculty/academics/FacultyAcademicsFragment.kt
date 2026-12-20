package com.edusync.feature.faculty.academics

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.model.ExamType
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.common.FacultyUiLogic
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding

class FacultyAcademicsFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: Int = 0 // 0=Course Plans, 1=Internal Marks, 2=Period Log
    private var selectedSubject: String = "Data Structures"
    private var selectedClassGroup: String = "CSE-A"
    private var selectedExamType: ExamType = ExamType.CIA1

    private val pdfPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null || _binding == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val fileName = resolveFileName(uri) ?: "Course_Plan.pdf"
        showUploadCoursePlanSheet(initialFileName = fileName, pickedUri = uri.toString())
    }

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
        binding.tvTitle.text = "Academics & Lesson Plans"
        binding.tvSubtitle.text = "Course plans, internal marks & daily period logs"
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
        FacultyUiHelpers.bindLivePullToRefresh(this, binding.pullToRefresh) { renderContent() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { FacultyRepository.coursePlansState.collect { if (_binding != null && selectedTab == 0) renderContent() } }
                launch { FacultyRepository.studentsState.collect { if (_binding != null && selectedTab == 1) renderContent() } }
                launch { FacultyRepository.periodLogsState.collect { if (_binding != null && selectedTab == 2) renderContent() } }
            }
        }

        renderTabs()
        renderContent()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderContent()
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { FacultyRepository.syncFromBackend() }
        }
    }

    private fun resolveFileName(uri: Uri): String? {
        val resolver = context?.contentResolver ?: return null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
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
                0 -> showCoursePlanUploadChoice()
                1 -> showMarksFilterSheet()
                else -> showAddPeriodLogSheet()
            }
        }
    }

    private fun renderContent() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        when (selectedTab) {
            0 -> {
                val plans = FacultyRepository.coursePlans()
                FacultyUiHelpers.updateEmptyState(
                    binding.emptyStateView,
                    plans.isEmpty(),
                    badge = "COURSE PLANS",
                    title = "No Course Plans Uploaded",
                    subtitle = "Attach a syllabus or course plan PDF for your classes.",
                    actionLabel = "+ Upload Plan"
                ) { showCoursePlanUploadChoice() }

                plans.forEach { plan ->
                    val hasUri = plan.fileUri.isNotBlank()
                    val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                        if (hasUri) {
                            setOnClickListener { openPdfUri(plan.fileUri, plan.fileName) }
                        }
                    }
                    card.addView(FacultyUiHelpers.titleText(ctx, plan.subject, 15f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "${plan.classGroup}  •  Sem ${plan.semester} (${plan.academicYear})", 2))
                    val actionSuffix = if (hasUri) "  •  Tap to Preview" else ""
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "PDF: ${plan.fileName}  •  ${plan.uploadedAt}$actionSuffix", 6))
                    binding.listContainer.addView(card)
                }
            }
            1 -> {
                val headerCard = FacultyUiHelpers.createGlassCard(ctx)
                headerCard.addView(FacultyUiHelpers.titleText(ctx, "$selectedSubject ($selectedClassGroup) • ${selectedExamType.label}", 14f))
                headerCard.addView(FacultyUiHelpers.subtitleText(ctx, "Tap any student to enter or update marks (/100). Tap 'Filter Marks' above to switch exam.", 4))
                binding.listContainer.addView(headerCard)

                val records = FacultyRepository.internalMarks(selectedSubject, selectedClassGroup, selectedExamType)
                FacultyUiHelpers.updateEmptyState(
                    binding.emptyStateView,
                    records.isEmpty(),
                    badge = "INTERNAL MARKS",
                    title = "No Student Roster Found",
                    subtitle = "Add students to a classroom first to record internal marks."
                )
                records.forEach { rec ->
                    val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                        setOnClickListener { showEditMarkSheet(rec.studentId, rec.studentName, rec.scoredMark) }
                    }
                    card.addView(FacultyUiHelpers.titleText(ctx, "${rec.studentName} (${rec.rollNumber})", 14f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "${selectedExamType.name}: ${rec.scoredMark} / ${rec.maxMark}", 4))
                    binding.listContainer.addView(card)
                }
            }
            else -> {
                val logs = FacultyRepository.periodLogs()
                FacultyUiHelpers.updateEmptyState(
                    binding.emptyStateView,
                    logs.isEmpty(),
                    badge = "PERIOD LOG",
                    title = "No Period Logs Yet",
                    subtitle = "Record covered syllabus topics and session notes after each class.",
                    actionLabel = "+ Log Period"
                ) { showAddPeriodLogSheet() }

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
        FacultyUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun openPdfUri(uriStr: String, fileName: String) {
        val ctx = requireContext()
        val uri = runCatching { Uri.parse(uriStr) }.getOrNull()
        if (uri == null || !uri.scheme.equals("content", ignoreCase = true)) {
            GlassToast.show(ctx, "Invalid or unsupported PDF link")
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Open $fileName"))
        }.onFailure {
            GlassToast.show(ctx, "No PDF viewer available for $fileName")
        }
    }

    private fun showCoursePlanUploadChoice() {
        val ctx = requireContext()
        FacultyUiHelpers.showChoiceSheet(
            context = ctx,
            title = "Upload Course Plan",
            subtitle = "Attach an actual PDF document or enter plan metadata.",
            options = listOf(
                "Pick PDF from Device" to "Select a .pdf file using the system document picker",
                "Enter Plan Details" to "Record course plan filename without local attachment"
            )
        ) { idx ->
            when (idx) {
                0 -> {
                    runCatching {
                        pdfPickerLauncher.launch(arrayOf("application/pdf"))
                    }.onFailure {
                        GlassToast.show(ctx, "Document picker unavailable")
                        showUploadCoursePlanSheet()
                    }
                }
                else -> showUploadCoursePlanSheet()
            }
        }
    }

    private fun showUploadCoursePlanSheet(initialFileName: String = "", pickedUri: String = "") {
        val ctx = requireContext()
        val year = FacultyUiHelpers.currentAcademicYear()
        FacultyUiHelpers.showFormSheet(
            context = ctx,
            title = "Upload Course Plan PDF",
            subtitle = if (pickedUri.isNotEmpty()) "PDF attached from device ($year)" else "Academic Year $year",
            confirmLabel = "Upload",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("subject", "Subject", "e.g., Compiler Design"),
                FacultyUiHelpers.ModalField.Text("classGroup", "Class Group", "e.g., CSE-A", "CSE-A"),
                FacultyUiHelpers.ModalField.Text("semester", "Semester", "1–8", "5", InputType.TYPE_CLASS_NUMBER),
                FacultyUiHelpers.ModalField.Text("fileName", "PDF Filename", "e.g., CS305_Plan.pdf", initialFileName)
            )
        ) { values ->
            val subj = values["subject"].orEmpty()
            if (subj.isEmpty()) {
                GlassToast.show(ctx, "Enter subject title")
                return@showFormSheet false
            }
            val cls = values["classGroup"].orEmpty().ifEmpty { "CSE-A" }
            val semNum = FacultyUiLogic.parsePositiveCount(values["semester"].orEmpty().ifEmpty { "5" }, max = 12)
            if (semNum == null) {
                GlassToast.show(ctx, "Enter valid semester (1–12)")
                return@showFormSheet false
            }
            val sem = semNum.toString()
            val file = values["fileName"].orEmpty().ifEmpty { "${subj.replace(' ', '_')}.pdf" }
            FacultyRepository.uploadCoursePlan(subj, cls, sem, year, file, pickedUri)
            renderContent()
            GlassToast.show(ctx, "Uploaded $file")
            true
        }
    }

    private fun showMarksFilterSheet() {
        val ctx = requireContext()
        val examOptions = ExamType.entries.map { it.name }
        FacultyUiHelpers.showFormSheet(
            context = ctx,
            title = "Internal Marks Filter",
            subtitle = "Choose subject, class section, and exam type.",
            confirmLabel = "Load Roster",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("subject", "Subject", "Subject", selectedSubject),
                FacultyUiHelpers.ModalField.Text("classGroup", "Class Group", "CSE-A", selectedClassGroup),
                FacultyUiHelpers.ModalField.Options("examType", "Exam Type", examOptions, ExamType.entries.indexOf(selectedExamType))
            )
        ) { values ->
            selectedSubject = values["subject"].orEmpty().ifEmpty { "Data Structures" }
            selectedClassGroup = values["classGroup"].orEmpty().ifEmpty { "CSE-A" }
            selectedExamType = ExamType.entries.firstOrNull { it.name == values["examType"] } ?: ExamType.CIA1
            renderContent()
            true
        }
    }

    private fun showEditMarkSheet(studentId: String, studentName: String, currentMark: Int) {
        val ctx = requireContext()
        FacultyUiHelpers.showFormSheet(
            context = ctx,
            title = "$studentName — ${selectedExamType.name}",
            subtitle = "$selectedSubject ($selectedClassGroup) · 0 to 100",
            confirmLabel = "Save Score",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text(
                    key = "score",
                    label = "Marks (0–100)",
                    hint = "Enter 0 to 100",
                    initialValue = currentMark.toString(),
                    inputType = InputType.TYPE_CLASS_NUMBER
                )
            )
        ) { values ->
            val score = FacultyUiLogic.parseScoreInRange(values["score"].orEmpty(), 100)
            if (score == null) {
                GlassToast.show(ctx, "Enter valid score between 0 and 100")
                return@showFormSheet false
            }
            FacultyRepository.saveInternalMark(studentId, selectedSubject, selectedExamType, score)
            renderContent()
            GlassToast.show(ctx, "Saved $score/100")
            true
        }
    }

    private fun showAddPeriodLogSheet() {
        val ctx = requireContext()
        val slots = FacultyRepository.allScheduleSlots()
        val slotLabels = if (slots.isEmpty()) listOf("General Session") else slots.map { "${it.dayOfWeek.take(3)} • ${it.subject}" }
        val today = FacultyUiHelpers.currentDateIso()

        FacultyUiHelpers.showFormSheet(
            context = ctx,
            title = "Log Daily Period Topic",
            subtitle = "Track covered syllabus units & notes.",
            confirmLabel = "Save Log",
            fields = listOf(
                FacultyUiHelpers.ModalField.Options("slot", "Timetable Slot", slotLabels, 0),
                FacultyUiHelpers.ModalField.Text("date", "Date (YYYY-MM-DD)", "YYYY-MM-DD", today),
                FacultyUiHelpers.ModalField.Text("topic", "Topic Covered", "e.g., Red-Black Tree Insertions"),
                FacultyUiHelpers.ModalField.Text("notes", "Session Notes", "Optional homework or notes")
            )
        ) { values ->
            val topic = values["topic"].orEmpty()
            if (topic.isEmpty()) {
                GlassToast.show(ctx, "Enter topic covered")
                return@showFormSheet false
            }
            val slotLabel = values["slot"].orEmpty().ifEmpty { slotLabels.first() }
            val date = values["date"].orEmpty().ifEmpty { today }
            val notes = values["notes"].orEmpty()
            FacultyRepository.addPeriodLog(slotLabel, date, topic, notes)
            renderContent()
            GlassToast.show(ctx, "Period log saved")
            true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
