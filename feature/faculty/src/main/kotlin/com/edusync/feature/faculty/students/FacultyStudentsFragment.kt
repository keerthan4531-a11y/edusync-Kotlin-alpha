package com.edusync.feature.faculty.students

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.widget.SwitchCompat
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
    private var isStatsFullScreen: Boolean = false
    private var isMyLeavesFullScreen: Boolean = false
    private var selectedClassroomId: String? = null
    private var searchQuery: String = ""
    private var leaveFilter: String = "ALL"

    private val myLeavesBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (isMyLeavesFullScreen || isStatsFullScreen) {
                isMyLeavesFullScreen = false
                isStatsFullScreen = false
                isEnabled = false
                renderTabs()
                renderContent()
            }
        }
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
        binding.tvTitle.text = "Students"
        binding.tvSubtitle.text = "Attendance, stats & leave management"
        binding.filterScroll.visibility = View.VISIBLE

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, myLeavesBackCallback)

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
                launch { FacultyRepository.attendanceSessionsState.collect { if (_binding != null && selectedTab == 0) renderContent() } }
                launch { FacultyRepository.studentLeavesState.collect { if (_binding != null && selectedTab == 1 && !isMyLeavesFullScreen) renderContent() } }
                launch { FacultyRepository.facultyLeavesState.collect { if (_binding != null && selectedTab == 1 && isMyLeavesFullScreen) renderContent() } }
                launch { FacultyRepository.classroomsState.collect { if (_binding != null && !isMyLeavesFullScreen) renderContent() } }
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
        myLeavesBackCallback.isEnabled = isMyLeavesFullScreen || isStatsFullScreen

        if (isStatsFullScreen) {
            // Full-screen Attendance Stats mode: no top back button (uses phone back button)
            binding.tvTitle.text = "Attendance Stats"
            binding.tvSubtitle.text = "Saved sessions & attendance percentages"
            binding.btnBack.visibility = View.GONE
            binding.filterScroll.visibility = View.GONE
            binding.btnAction.visibility = View.GONE
            return
        }

        if (isMyLeavesFullScreen) {
            // Full-screen My Leaves mode: no top back button (uses phone back button)
            binding.tvTitle.text = "My Leaves"
            binding.tvSubtitle.text = "Your leave applications & HOD status"
            binding.btnBack.visibility = View.GONE
            binding.filterScroll.visibility = View.GONE
            binding.btnAction.visibility = View.VISIBLE
            binding.btnAction.text = "Apply Leave"
            binding.btnAction.setOnClickListener { showApplyFacultyLeaveSheet() }
            return
        }

        binding.tvTitle.text = "Students"
        binding.tvSubtitle.text = "Attendance, stats & leave management"
        binding.btnBack.visibility = if (parentFragmentManager.backStackEntryCount > 0) View.VISIBLE else View.GONE
        binding.filterScroll.visibility = View.VISIBLE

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
        // Only show top action button on Attendance tab; remove Apply Leave from Leaves header
        if (selectedTab == 0) {
            binding.btnAction.visibility = View.VISIBLE
            binding.btnAction.text = "Save"
            binding.btnAction.setOnClickListener { showSaveAttendanceSheet() }
        } else {
            binding.btnAction.visibility = View.GONE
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
        if (isStatsFullScreen) {
            // Full-screen Attendance Stats view (no top back button, uses phone back)
            val statsHeader = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = FacultyUiHelpers.dp(ctx, 12) }
            }
            statsHeader.addView(TextView(ctx).apply {
                text = "ATTENDANCE OVERVIEW"
                textSize = 10.5f
                letterSpacing = 0.09f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
                setPadding(FacultyUiHelpers.dp(ctx, 4), 0, FacultyUiHelpers.dp(ctx, 8), 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            statsHeader.addView(
                FacultyUiHelpers.createPill(
                    ctx,
                    "${selectedClassroomLabel()}  ▾",
                    selected = selectedClassroomId != null,
                    endMarginDp = 0
                ) { showClassroomDropdown() }
            )
            binding.listContainer.addView(statsHeader)

            val sessions = FacultyRepository.attendanceSessions().filter { ses ->
                selectedClassroomId == null || ses.classroomId == selectedClassroomId
            }
            if (sessions.isNotEmpty()) {
                binding.listContainer.addView(FacultyUiHelpers.sectionTitle(ctx, "Saved Attendance Sessions", 4))
                sessions.take(10).forEach { ses ->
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
            if (stats.isNotEmpty()) {
                binding.listContainer.addView(FacultyUiHelpers.sectionTitle(ctx, "Student Percentages", 8))
            }
            stats.forEach { st ->
                val card = FacultyUiHelpers.createGlassCard(ctx)
                card.addView(FacultyUiHelpers.titleText(ctx, "${st.studentName} (${st.rollNumber})", 14f))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Attended: ${st.present} / ${st.total} sessions  •  ${st.percentage}%", 4))
                binding.listContainer.addView(card)
            }
            return
        }

        // First full-width card: Attendance Stats (opens full-screen view)
        val statsCard = FacultyUiHelpers.createGlassCard(ctx, bottomMarginDp = 16).apply {
            isClickable = true
            isFocusable = true
            foreground = ContextCompat.getDrawable(ctx, DesignR.drawable.glass_press)
            setOnClickListener {
                isStatsFullScreen = true
                renderTabs()
                renderContent()
            }
        }
        val statsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val statsLeft = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val sessionCount = FacultyRepository.attendanceSessions().size
        statsLeft.addView(FacultyUiHelpers.titleText(ctx, "Attendance Stats", 16f))
        statsLeft.addView(
            FacultyUiHelpers.subtitleText(
                ctx,
                if (sessionCount > 0) "$sessionCount saved session(s) • Tap to view" else "View saved sessions & student %",
                2
            )
        )
        statsRow.addView(statsLeft)
        statsRow.addView(TextView(ctx).apply {
            text = "Open  ›"
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
            setPadding(FacultyUiHelpers.dp(ctx, 10), 0, 0, 0)
        })
        statsCard.addView(statsRow)
        binding.listContainer.addView(statsCard)

        // MARK ATTENDANCE heading (left) + All Classes dropdown (right)
        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = FacultyUiHelpers.dp(ctx, 12) }
        }
        headerRow.addView(TextView(ctx).apply {
            text = "MARK ATTENDANCE"
            textSize = 10.5f
            letterSpacing = 0.09f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
            setPadding(FacultyUiHelpers.dp(ctx, 4), 0, FacultyUiHelpers.dp(ctx, 8), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        headerRow.addView(
            FacultyUiHelpers.createPill(
                ctx,
                "${selectedClassroomLabel()}  ▾",
                selected = selectedClassroomId != null,
                endMarginDp = 0
            ) { showClassroomDropdown() }
        )
        binding.listContainer.addView(headerRow)

        val allRecords = FacultyRepository.attendanceList(selectedClassroomId)
        val presentCount = allRecords.count { it.present }
        val absentCount = allRecords.size - presentCount
        val allPresent = allRecords.isNotEmpty() && absentCount == 0

        // Dynamic count card with inline All Present / All Absent Toggle on the right
        val controlCard = FacultyUiHelpers.createGlassCard(ctx)
        val classLabel = selectedClassroomId?.let { FacultyRepository.getClassroom(it)?.name } ?: "All Classes"
        val controlRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val summaryCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = FacultyUiHelpers.dp(ctx, 10)
            }
        }
        summaryCol.addView(FacultyUiHelpers.titleText(ctx, "$classLabel  •  $presentCount Present / $absentCount Absent", 14f))
        summaryCol.addView(FacultyUiHelpers.subtitleText(ctx, if (allPresent) "All marked Present" else "Toggle to mark all Present / Absent", 2))

        val markAllSwitch = SwitchCompat(ctx).apply {
            isChecked = allPresent
            isEnabled = allRecords.isNotEmpty()
            setOnCheckedChangeListener { _, isChecked ->
                FacultyRepository.markAllAttendance(isChecked, selectedClassroomId)
                renderContent()
            }
        }
        controlRow.addView(summaryCol)
        controlRow.addView(markAllSwitch)
        controlCard.addView(controlRow)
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
    }

    private fun leaveStatusFilterLabel(code: String): String = when (code) {
        "ALL" -> "All"
        "PENDING" -> "Pending"
        "APPROVED" -> "Approved"
        "FORWARDED_TO_HOD" -> "Forwarded"
        "REJECTED" -> "Rejected"
        else -> code.replace('_', ' ')
    }

    private fun renderLeavesTab(ctx: android.content.Context) {
        if (isMyLeavesFullScreen) {
            // Full-screen My Leaves view (no All Classes dropdown, no back button)
            val myLeaves = FacultyRepository.facultyLeaves()
            FacultyUiHelpers.updateEmptyState(
                binding.emptyStateView,
                myLeaves.isEmpty(),
                badge = "MY LEAVES",
                title = "No Leave Applications",
                subtitle = "Submit a leave application to route automatically to your HOD.",
                actionLabel = "+ Apply Leave"
            ) { showApplyFacultyLeaveSheet() }
            myLeaves.forEach { fl ->
                val card = FacultyUiHelpers.createGlassCard(ctx)
                card.addView(FacultyUiHelpers.titleText(ctx, "${fl.leaveType.code} — ${fl.leaveType.label}", 15f))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "${fl.dateRange}  •  Status: ${fl.status.name.replace('_', ' ')}", 4))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Reason: ${fl.reason}", 4))
                card.addView(FacultyUiHelpers.subtitleText(ctx, "Substitute: ${fl.substituteName}  •  Slots: ${fl.affectedSlots}", 4))
                binding.listContainer.addView(card)
            }
            return
        }

        // First full-width card: My Leaves (opens full-screen view)
        val myLeavesCard = FacultyUiHelpers.createGlassCard(ctx, bottomMarginDp = 16).apply {
            isClickable = true
            isFocusable = true
            foreground = ContextCompat.getDrawable(ctx, DesignR.drawable.glass_press)
            setOnClickListener {
                isMyLeavesFullScreen = true
                renderTabs()
                renderContent()
            }
        }
        val myLeavesRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val myLeavesLeft = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val myLeaveCount = FacultyRepository.facultyLeaves().size
        myLeavesLeft.addView(FacultyUiHelpers.titleText(ctx, "My Leaves", 16f))
        myLeavesLeft.addView(
            FacultyUiHelpers.subtitleText(
                ctx,
                if (myLeaveCount > 0) "$myLeaveCount application(s) • Tap to view or apply" else "View & submit your leave applications",
                2
            )
        )
        val openText = TextView(ctx).apply {
            text = "Open  ›"
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
            setPadding(FacultyUiHelpers.dp(ctx, 10), 0, 0, 0)
        }
        myLeavesRow.addView(myLeavesLeft)
        myLeavesRow.addView(openText)
        myLeavesCard.addView(myLeavesRow)
        binding.listContainer.addView(myLeavesCard)

        // STUDENT LEAVES heading (left) + All Classes & Status dropdowns (right)
        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = FacultyUiHelpers.dp(ctx, 12) }
        }
        val heading = TextView(ctx).apply {
            text = "STUDENT LEAVES"
            textSize = 10.5f
            letterSpacing = 0.09f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface_secondary))
            setPadding(FacultyUiHelpers.dp(ctx, 4), 0, FacultyUiHelpers.dp(ctx, 8), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val classDropdown = FacultyUiHelpers.createPill(
            ctx,
            "${selectedClassroomLabel()}  ▾",
            selected = selectedClassroomId != null,
            endMarginDp = 6
        ) {
            showClassroomDropdown()
        }
        val statusOptions = FacultyUiLogic.studentLeaveFilterOptions()
        val statusDropdown = FacultyUiHelpers.createPill(
            ctx,
            "Status: ${leaveStatusFilterLabel(leaveFilter)}  ▾",
            selected = leaveFilter != "ALL",
            endMarginDp = 0
        ) {}
        statusDropdown.setOnClickListener { anchor ->
            val popup = PopupMenu(ctx, anchor)
            statusOptions.forEachIndexed { idx, code ->
                popup.menu.add(0, idx, idx, leaveStatusFilterLabel(code))
            }
            popup.setOnMenuItemClickListener { item ->
                leaveFilter = statusOptions[item.itemId]
                renderContent()
                true
            }
            popup.show()
        }
        headerRow.addView(heading)
        headerRow.addView(classDropdown)
        headerRow.addView(statusDropdown)
        binding.listContainer.addView(headerRow)

        val selectedCls = selectedClassroomId?.let { FacultyRepository.getClassroom(it) }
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
