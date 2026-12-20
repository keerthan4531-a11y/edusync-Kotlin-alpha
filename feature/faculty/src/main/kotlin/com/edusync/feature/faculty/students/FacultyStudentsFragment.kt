package com.edusync.feature.faculty.students

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.model.FacultyLeaveType
import com.edusync.core.model.LeaveStatus
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.common.FacultyUiLogic
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding

class FacultyStudentsFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: Int = 0 // 0=Attendance, 1=Leaves
    private var attendanceSubTab: Int = 0 // 0=Mark, 1=Stats
    private var leavesSubTab: Int = 0 // 0=Student Leaves, 1=My Leaves
    private var selectedClassroomId: String? = null
    private var searchQuery: String = ""
    private var leaveFilter: String = "ALL"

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
        binding.tvTitle.text = "Students"
        binding.tvSubtitle.text = "Attendance, stats & leave management"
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
            hint = "Search student name or roll number..."
        ) { query ->
            searchQuery = query
            renderContent()
        }
        FacultyUiHelpers.bindLivePullToRefresh(this, binding.pullToRefresh) { renderContent() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { FacultyRepository.studentsState.collect { if (_binding != null && selectedTab == 0) renderContent() } }
                launch { FacultyRepository.attendanceSessionsState.collect { if (_binding != null && selectedTab == 0 && attendanceSubTab == 1) renderContent() } }
                launch { FacultyRepository.studentLeavesState.collect { if (_binding != null && selectedTab == 1 && leavesSubTab == 0) renderContent() } }
                launch { FacultyRepository.facultyLeavesState.collect { if (_binding != null && selectedTab == 1 && leavesSubTab == 1) renderContent() } }
                launch { FacultyRepository.classroomsState.collect { if (_binding != null) renderContent() } }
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

    private fun renderTabs() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        val tabs = listOf("Attendance", "Leaves")
        tabs.forEachIndexed { idx, label ->
            binding.filterContainer.addView(
                FacultyUiHelpers.createPill(ctx, label, selected = idx == selectedTab) {
                    selectedTab = idx
                    renderTabs()
                    renderContent()
                }
            )
        }
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = if (selectedTab == 0) "Save" else "+ Apply Leave"
        binding.btnAction.setOnClickListener {
            if (selectedTab == 0) {
                showSaveAttendanceSheet()
            } else {
                showApplyFacultyLeaveSheet()
            }
        }
    }

    private fun selectedClassroomLabel(): String {
        val cls = selectedClassroomId?.let { FacultyRepository.getClassroom(it) }
        return if (cls == null) "All Classes" else cls.code
    }

    private fun showClassroomDropdown() {
        val ctx = requireContext()
        val classrooms = FacultyRepository.classrooms()
        val options = buildList {
            add("All Classes" to "Show records across all classrooms")
            classrooms.forEach { cls ->
                add("${cls.name} (${cls.code})" to "${cls.studentCount} students • ${cls.subject}")
            }
        }
        FacultyUiHelpers.showChoiceSheet(
            context = ctx,
            title = "Filter by Classroom",
            subtitle = "Select a classroom to sort Attendance & Leaves",
            options = options
        ) { idx ->
            selectedClassroomId = if (idx == 0) null else classrooms.getOrNull(idx - 1)?.id
            renderContent()
        }
    }

    private fun buildSubHeaderWithDropdown(
        subLabels: List<String>,
        activeSubIndex: Int,
        onSubSelected: (Int) -> Unit
    ): LinearLayout {
        val ctx = requireContext()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = FacultyUiHelpers.dp(ctx, 12) }
        }

        val leftRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        subLabels.forEachIndexed { idx, label ->
            leftRow.addView(
                FacultyUiHelpers.createPill(ctx, label, selected = idx == activeSubIndex, endMarginDp = 6) {
                    onSubSelected(idx)
                }
            )
        }

        val dropdownPill = FacultyUiHelpers.createPill(
            ctx,
            "${selectedClassroomLabel()}  ▾",
            selected = selectedClassroomId != null,
            endMarginDp = 0
        ) {
            showClassroomDropdown()
        }

        container.addView(leftRow)
        container.addView(dropdownPill)
        return container
    }

    private fun renderContent() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()
        when (selectedTab) {
            0 -> renderAttendanceTab(ctx)
            else -> renderLeavesTab(ctx)
        }
        FacultyUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun renderAttendanceTab(ctx: android.content.Context) {
        binding.listContainer.addView(
            buildSubHeaderWithDropdown(
                subLabels = listOf("Mark", "Stats"),
                activeSubIndex = attendanceSubTab
            ) { idx ->
                attendanceSubTab = idx
                renderContent()
            }
        )

        if (attendanceSubTab == 0) {
            val allRecords = FacultyRepository.attendanceList(selectedClassroomId)
            val presentCount = allRecords.count { it.present }
            val absentCount = allRecords.size - presentCount

            val controlCard = FacultyUiHelpers.createGlassCard(ctx)
            val classLabel = selectedClassroomId?.let { FacultyRepository.getClassroom(it)?.name } ?: "All Classes"
            controlCard.addView(FacultyUiHelpers.titleText(ctx, "$classLabel  •  $presentCount Present / $absentCount Absent", 14f))
            val btnRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = FacultyUiHelpers.dp(ctx, 10) }
            }
            btnRow.addView(FacultyUiHelpers.createPill(ctx, "All Present", selected = true) {
                FacultyRepository.markAllAttendance(true, selectedClassroomId)
                renderContent()
            })
            btnRow.addView(FacultyUiHelpers.createPill(ctx, "All Absent", selected = false) {
                FacultyRepository.markAllAttendance(false, selectedClassroomId)
                renderContent()
            })
            controlCard.addView(btnRow)
            binding.listContainer.addView(controlCard)

            val records = allRecords.filter {
                searchQuery.isEmpty() ||
                    it.studentName.contains(searchQuery, ignoreCase = true) ||
                    it.rollNumber.contains(searchQuery, ignoreCase = true)
            }
            FacultyUiHelpers.updateEmptyState(
                binding.emptyStateView,
                records.isEmpty(),
                badge = "ATTENDANCE",
                title = "No Students in Scope",
                subtitle = "Switch classroom filter or enroll students in Classroom Detail.",
                actionLabel = if (selectedClassroomId != null || searchQuery.isNotEmpty()) "Show All" else null
            ) {
                selectedClassroomId = null
                searchQuery = ""
                binding.etSearch.setText("")
                renderContent()
            }

            if (records.isNotEmpty()) {
                binding.listContainer.addView(
                    FacultyUiHelpers.sectionTitle(ctx, "Tap a student to mark Present / Absent", topMarginDp = 4)
                )
            }

            records.forEach { rec ->
                val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                    setOnClickListener {
                        FacultyRepository.toggleAttendance(rec.studentId, selectedClassroomId)
                        renderContent()
                    }
                }
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }
                val info = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                info.addView(FacultyUiHelpers.titleText(ctx, rec.studentName, 14f))
                info.addView(FacultyUiHelpers.subtitleText(ctx, "Roll: ${rec.rollNumber}", 2))

                val badge = TextView(ctx).apply {
                    text = if (rec.present) "PRESENT" else "ABSENT"
                    textSize = 11f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setBackgroundResource(if (rec.present) DesignR.drawable.bg_primary_pill else DesignR.drawable.bg_glass_pill)
                    setTextColor(
                        ContextCompat.getColor(
                            ctx,
                            if (rec.present) DesignR.color.mobile_color_on_inverse_surface else DesignR.color.edusync_accent
                        )
                    )
                    setPadding(
                        FacultyUiHelpers.dp(ctx, 12),
                        FacultyUiHelpers.dp(ctx, 6),
                        FacultyUiHelpers.dp(ctx, 12),
                        FacultyUiHelpers.dp(ctx, 6)
                    )
                }
                row.addView(info)
                row.addView(badge)
                card.addView(row)
                binding.listContainer.addView(card)
            }
        } else {
            val sessions = FacultyRepository.attendanceSessions().filter { ses ->
                selectedClassroomId == null || ses.classroomId == selectedClassroomId
            }
            if (sessions.isNotEmpty()) {
                binding.listContainer.addView(FacultyUiHelpers.sectionTitle(ctx, "Saved Attendance Sessions", 4))
                sessions.take(5).forEach { ses ->
                    val card = FacultyUiHelpers.createGlassCard(ctx, bottomMarginDp = 10)
                    card.addView(FacultyUiHelpers.titleText(ctx, "${ses.classroomName}  •  ${ses.slotLabel}", 14f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "${ses.date}  •  ${ses.presentCount}/${ses.totalCount} Present", 3))
                    binding.listContainer.addView(card)
                }
            }

            val stats = FacultyRepository.attendanceStats(selectedClassroomId).filter {
                searchQuery.isEmpty() ||
                    it.studentName.contains(searchQuery, ignoreCase = true) ||
                    it.rollNumber.contains(searchQuery, ignoreCase = true)
            }
            FacultyUiHelpers.updateEmptyState(
                binding.emptyStateView,
                stats.isEmpty(),
                badge = "STATS",
                title = "No Attendance Records",
                subtitle = "No matching students found for this filter.",
                actionLabel = if (selectedClassroomId != null || searchQuery.isNotEmpty()) "Reset" else null
            ) {
                selectedClassroomId = null
                searchQuery = ""
                binding.etSearch.setText("")
                renderContent()
            }
            stats.forEach { st ->
                val card = FacultyUiHelpers.createGlassCard(ctx)
                card.addView(FacultyUiHelpers.titleText(ctx, "${st.studentName} (${st.rollNumber})", 14f))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Attended: ${st.present} / ${st.total} sessions  •  ${st.percentage}%", 4))
                binding.listContainer.addView(card)
            }
        }
    }

    private fun renderLeavesTab(ctx: android.content.Context) {
        binding.listContainer.addView(
            buildSubHeaderWithDropdown(
                subLabels = listOf("Student Leaves", "My Leaves"),
                activeSubIndex = leavesSubTab
            ) { idx ->
                leavesSubTab = idx
                renderContent()
            }
        )

        val selectedCls = selectedClassroomId?.let { FacultyRepository.getClassroom(it) }

        if (leavesSubTab == 0) {
            val filterRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
            }
            FacultyUiLogic.studentLeaveFilterOptions().forEach { st ->
                val label = when (st) {
                    "ALL" -> "All"
                    "PENDING" -> "Pending"
                    "APPROVED" -> "Approved"
                    "FORWARDED_TO_HOD" -> "Forwarded"
                    "REJECTED" -> "Rejected"
                    else -> st.replace('_', ' ')
                }
                filterRow.addView(FacultyUiHelpers.createPill(ctx, label, selected = st == leaveFilter) {
                    leaveFilter = st
                    renderContent()
                })
            }
            val filterScroll = HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = FacultyUiHelpers.dp(ctx, 10) }
                addView(filterRow)
            }
            binding.listContainer.addView(filterScroll)

            val leaves = FacultyUiLogic.filterStudentLeaves(
                all = FacultyRepository.studentLeaves(),
                statusFilter = leaveFilter
            ).filter { lv ->
                val matchesClass = selectedCls == null ||
                    lv.classroomName.contains(selectedCls.name, ignoreCase = true) ||
                    lv.classroomName.contains(selectedCls.code, ignoreCase = true)
                val matchesQuery = searchQuery.isEmpty() ||
                    lv.studentName.contains(searchQuery, ignoreCase = true) ||
                    lv.rollNumber.contains(searchQuery, ignoreCase = true)
                matchesClass && matchesQuery
            }
            FacultyUiHelpers.updateEmptyState(
                binding.emptyStateView,
                leaves.isEmpty(),
                badge = "STUDENT LEAVES",
                title = "No Leave Requests",
                subtitle = "No student leave requests match this filter.",
                actionLabel = if (leaveFilter != "ALL" || selectedClassroomId != null || searchQuery.isNotEmpty()) "Show All" else null
            ) {
                leaveFilter = "ALL"
                selectedClassroomId = null
                searchQuery = ""
                binding.etSearch.setText("")
                renderContent()
            }
            leaves.forEach { lv ->
                val card = FacultyUiHelpers.createGlassCard(ctx)
                card.addView(FacultyUiHelpers.titleText(ctx, "${lv.studentName} (${lv.rollNumber})", 15f))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "${lv.classroomName}  •  ${lv.dateRange}", 2))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Reason: ${lv.reason}", 6))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Status: ${lv.status.name.replace('_', ' ')}", 6))
                if (lv.facultyRemark.isNotEmpty()) {
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "Remark: ${lv.facultyRemark}", 2))
                }

                if (lv.status == LeaveStatus.PENDING) {
                    val actions = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = FacultyUiHelpers.dp(ctx, 10) }
                    }
                    actions.addView(FacultyUiHelpers.createPill(ctx, "Approve", selected = true) {
                        promptLeaveRemarkSheet(lv.id, LeaveStatus.APPROVED)
                    })
                    actions.addView(FacultyUiHelpers.createPill(ctx, "Reject", selected = false) {
                        promptLeaveRemarkSheet(lv.id, LeaveStatus.REJECTED)
                    })
                    actions.addView(FacultyUiHelpers.createPill(ctx, "Forward HOD", selected = false) {
                        promptLeaveRemarkSheet(lv.id, LeaveStatus.FORWARDED_TO_HOD)
                    })
                    card.addView(actions)
                }
                binding.listContainer.addView(card)
            }
        } else {
            val myLeaves = FacultyRepository.facultyLeaves().filter { fl ->
                selectedCls == null ||
                    fl.affectedSlots.contains(selectedCls.name, ignoreCase = true) ||
                    fl.affectedSlots.contains(selectedCls.code, ignoreCase = true)
            }
            FacultyUiHelpers.updateEmptyState(
                binding.emptyStateView,
                myLeaves.isEmpty(),
                badge = "MY LEAVES",
                title = "No Leave Applications",
                subtitle = if (selectedCls != null) "No leave applications affecting ${selectedCls.code}." else "Submit a leave application to route automatically to your HOD.",
                actionLabel = "+ Apply Leave"
            ) { showApplyFacultyLeaveSheet() }
            myLeaves.forEach { fl ->
                val card = FacultyUiHelpers.createGlassCard(ctx)
                card.addView(FacultyUiHelpers.titleText(ctx, "${fl.leaveType.code} — ${fl.leaveType.label}", 15f))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "${fl.dateRange}  •  Status: ${fl.status.name}", 4))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Reason: ${fl.reason}", 4))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Substitute: ${fl.substituteName}  •  Slots: ${fl.affectedSlots}", 4))
                binding.listContainer.addView(card)
            }
        }
    }

    private fun showSaveAttendanceSheet() {
        val ctx = requireContext()
        val classLabel = selectedClassroomId?.let { FacultyRepository.getClassroom(it)?.name } ?: "All Classrooms"
        val defaultSlot = FacultyRepository.allScheduleSlots().firstOrNull()?.let {
            "${it.dayOfWeek.take(3)} ${it.timeRange}"
        } ?: "Morning Slot"

        FacultyUiHelpers.showFormSheet(
            context = ctx,
            title = "Save Attendance Session",
            subtitle = "Scope: $classLabel",
            confirmLabel = "Save Session",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text(
                    key = "date",
                    label = "Session Date",
                    hint = "YYYY-MM-DD",
                    initialValue = FacultyUiHelpers.currentDateIso()
                ),
                FacultyUiHelpers.ModalField.Text(
                    key = "slot",
                    label = "Timetable Slot",
                    hint = "e.g., 09:00 AM - 09:50 AM",
                    initialValue = defaultSlot
                )
            )
        ) { values ->
            val date = values["date"].orEmpty().ifEmpty { FacultyUiHelpers.currentDateIso() }
            val slot = values["slot"].orEmpty().ifEmpty { defaultSlot }
            val saved = FacultyRepository.saveAttendanceSession(selectedClassroomId, date, slot)
            if (saved == null) {
                GlassToast.show(ctx, "No students in selected classroom scope")
                return@showFormSheet false
            }
            renderContent()
            GlassToast.show(ctx, "Saved ${saved.presentCount}/${saved.totalCount} present (${saved.date})")
            true
        }
    }

    private fun promptLeaveRemarkSheet(leaveId: String, targetStatus: LeaveStatus) {
        val ctx = requireContext()
        FacultyUiHelpers.showFormSheet(
            context = ctx,
            title = targetStatus.name.replace('_', ' '),
            subtitle = if (targetStatus == LeaveStatus.FORWARDED_TO_HOD) "Routes request straight to HOD queue." else "Confirm decision and optional remark.",
            confirmLabel = "Confirm",
            fields = listOf(
                FacultyUiHelpers.ModalField.Text("remark", "Faculty Remark", "Optional remark for student or HOD")
            )
        ) { values ->
            FacultyRepository.updateStudentLeave(leaveId, targetStatus, values["remark"].orEmpty())
            renderContent()
            GlassToast.show(ctx, "Updated leave request")
            true
        }
    }

    private fun showApplyFacultyLeaveSheet() {
        val ctx = requireContext()
        FacultyUiHelpers.showFormSheet(
            context = ctx,
            title = "Apply Faculty Leave",
            subtitle = "Syncs immediately to the HOD Approval Queue.",
            confirmLabel = "Submit",
            fields = listOf(
                FacultyUiHelpers.ModalField.Options(
                    key = "type",
                    label = "Leave Type",
                    options = FacultyLeaveType.entries.map { "${it.code} (${it.label})" }
                ),
                FacultyUiHelpers.ModalField.Text("date", "Date Range", "e.g., Dec 15 - Dec 16", FacultyUiHelpers.currentDateIso()),
                FacultyUiHelpers.ModalField.Text("reason", "Reason", "Reason for leave"),
                FacultyUiHelpers.ModalField.Text("sub", "Substitute Faculty", "e.g., Dr. Priya Sundar", "Dr. Priya Sundar"),
                FacultyUiHelpers.ModalField.Text("slots", "Affected Timetable Slots", "e.g., CS-301 9AM")
            )
        ) { values ->
            val typeStr = values["type"].orEmpty()
            val type = FacultyLeaveType.entries.firstOrNull { typeStr.startsWith(it.code) } ?: FacultyLeaveType.CL
            val date = values["date"].orEmpty().ifEmpty { FacultyUiHelpers.currentDateIso() }
            val reason = values["reason"].orEmpty()
            if (reason.isEmpty()) {
                GlassToast.show(ctx, "Enter leave reason")
                return@showFormSheet false
            }
            val sub = values["sub"].orEmpty().ifEmpty { "Dr. Priya Sundar" }
            val slots = values["slots"].orEmpty().ifEmpty { "Morning Lecture" }
            FacultyRepository.applyFacultyLeave(type, date, reason, sub, slots)
            renderContent()
            GlassToast.show(ctx, "Leave submitted & synced to HOD")
            true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
