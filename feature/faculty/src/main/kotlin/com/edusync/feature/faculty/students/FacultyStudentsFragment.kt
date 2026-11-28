package com.edusync.feature.faculty.students

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.FacultyRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.FacultyLeaveType
import com.edusync.core.model.LeaveStatus
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.FragmentFacultyListBinding

class FacultyStudentsFragment : Fragment() {

    private var _binding: FragmentFacultyListBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: Int = 0 // 0=Attendance, 1=Att Stats, 2=Student Leaves, 3=My Leaves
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
        binding.tvTitle.text = "Students & Leave Hub"
        binding.tvSubtitle.text = "Attendance, statistics, student approvals & faculty leaves"
        binding.filterScroll.visibility = View.VISIBLE
        binding.etSearch.visibility = View.VISIBLE
        binding.etSearch.hint = "Search student name or roll number..."
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty().trim()
                renderContent()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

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
        val tabs = listOf("Attendance", "Att. Stats", "Student Leaves", "My Leaves")
        tabs.forEachIndexed { idx, label ->
            binding.filterContainer.addView(
                FacultyUiHelpers.createPill(ctx, label, selected = idx == selectedTab) {
                    selectedTab = idx
                    renderTabs()
                    renderContent()
                }
            )
        }
        binding.btnAction.visibility = when (selectedTab) {
            0 -> View.VISIBLE
            3 -> View.VISIBLE
            else -> View.GONE
        }
        binding.btnAction.text = if (selectedTab == 0) "Save Att." else "+ Apply Leave"
        binding.btnAction.setOnClickListener {
            if (selectedTab == 0) {
                GlassToast.show(ctx, "Attendance saved for today's slot")
            } else {
                showApplyFacultyLeaveDialog()
            }
        }
    }

    private fun renderContent() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()
        when (selectedTab) {
            0 -> {
                val allRecords = FacultyRepository.attendanceList()
                val presentCount = allRecords.count { it.present }
                val absentCount = allRecords.size - presentCount

                val controlCard = FacultyUiHelpers.createGlassCard(ctx)
                controlCard.addView(FacultyUiHelpers.titleText(ctx, "Present: $presentCount  •  Absent: $absentCount", 14f))
                val btnRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = FacultyUiHelpers.dp(ctx, 10) }
                }
                btnRow.addView(FacultyUiHelpers.createPill(ctx, "All Present", selected = true) {
                    FacultyRepository.markAllAttendance(true)
                    renderContent()
                })
                btnRow.addView(FacultyUiHelpers.createPill(ctx, "All Absent", selected = false) {
                    FacultyRepository.markAllAttendance(false)
                    renderContent()
                })
                controlCard.addView(btnRow)
                binding.listContainer.addView(controlCard)

                val records = allRecords.filter {
                    searchQuery.isEmpty() ||
                        it.studentName.contains(searchQuery, ignoreCase = true) ||
                        it.rollNumber.contains(searchQuery, ignoreCase = true)
                }
                records.forEach { rec ->
                    val card = FacultyUiHelpers.createGlassCard(ctx).apply {
                        setOnClickListener {
                            FacultyRepository.toggleAttendance(rec.studentId)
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
                    info.addView(FacultyUiHelpers.subtitleText(ctx, "Roll: ${rec.rollNumber}  •  Tap to toggle", 2))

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
            1 -> {
                val stats = FacultyRepository.attendanceStats().filter {
                    searchQuery.isEmpty() ||
                        it.studentName.contains(searchQuery, ignoreCase = true) ||
                        it.rollNumber.contains(searchQuery, ignoreCase = true)
                }
                stats.forEach { st ->
                    val card = FacultyUiHelpers.createGlassCard(ctx)
                    card.addView(FacultyUiHelpers.titleText(ctx, "${st.studentName} (${st.rollNumber})", 14f))
                    card.addView(FacultyUiHelpers.subtitleText(ctx, "Attended: ${st.present} / ${st.total} sessions  •  ${st.percentage}%", 4))
                    binding.listContainer.addView(card)
                }
            }
            2 -> {
                val filterRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = FacultyUiHelpers.dp(ctx, 10) }
                }
                listOf("ALL", "PENDING", "APPROVED", "REJECTED").forEach { st ->
                    filterRow.addView(FacultyUiHelpers.createPill(ctx, st, selected = st == leaveFilter) {
                        leaveFilter = st
                        renderContent()
                    })
                }
                binding.listContainer.addView(filterRow)

                val leaves = FacultyRepository.studentLeaves().filter { lv ->
                    val matchStatus = leaveFilter == "ALL" || lv.status.name == leaveFilter
                    val matchQuery = searchQuery.isEmpty() ||
                        lv.studentName.contains(searchQuery, ignoreCase = true) ||
                        lv.rollNumber.contains(searchQuery, ignoreCase = true)
                    matchStatus && matchQuery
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
                            promptLeaveRemark(lv.id, LeaveStatus.APPROVED)
                        })
                        actions.addView(FacultyUiHelpers.createPill(ctx, "Reject", selected = false) {
                            promptLeaveRemark(lv.id, LeaveStatus.REJECTED)
                        })
                        actions.addView(FacultyUiHelpers.createPill(ctx, "Forward HOD", selected = false) {
                            promptLeaveRemark(lv.id, LeaveStatus.FORWARDED_TO_HOD)
                        })
                        card.addView(actions)
                    }
                    binding.listContainer.addView(card)
                }
            }
            else -> {
                val myLeaves = FacultyRepository.facultyLeaves()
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
    }

    private fun promptLeaveRemark(leaveId: String, targetStatus: LeaveStatus) {
        val ctx = requireContext()
        val input = EditText(ctx).apply { hint = "Optional faculty remark..." }
        AlertDialog.Builder(ctx)
            .setTitle(targetStatus.name.replace('_', ' '))
            .setView(input)
            .setPositiveButton("Confirm") { _, _ ->
                FacultyRepository.updateStudentLeave(leaveId, targetStatus, input.text.toString().trim())
                renderContent()
                GlassToast.show(ctx, "Updated leave request")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showApplyFacultyLeaveDialog() {
        val ctx = requireContext()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val spinner = Spinner(ctx).apply {
            adapter = ArrayAdapter(
                ctx,
                android.R.layout.simple_spinner_dropdown_item,
                FacultyLeaveType.entries.map { "${it.code} (${it.label})" }
            )
        }
        val etDate = EditText(ctx).apply { hint = "Date Range (e.g., Dec 12 - Dec 13)" }
        val etReason = EditText(ctx).apply { hint = "Reason" }
        val etSub = EditText(ctx).apply { hint = "Substitute Faculty (e.g., Dr. Priya Sundar)" }
        val etSlots = EditText(ctx).apply { hint = "Affected Timetable Slots (e.g., CS-301 9AM)" }

        layout.addView(spinner)
        layout.addView(etDate)
        layout.addView(etReason)
        layout.addView(etSub)
        layout.addView(etSlots)

        AlertDialog.Builder(ctx)
            .setTitle("Apply Faculty Leave")
            .setView(layout)
            .setPositiveButton("Submit") { _, _ ->
                val type = FacultyLeaveType.entries[spinner.selectedItemPosition]
                val date = etDate.text.toString().trim().ifEmpty { "Dec 12" }
                val reason = etReason.text.toString().trim().ifEmpty { "Personal" }
                val sub = etSub.text.toString().trim().ifEmpty { "Dr. Priya Sundar" }
                val slots = etSlots.text.toString().trim().ifEmpty { "Morning Lecture" }
                FacultyRepository.applyFacultyLeave(type, date, reason, sub, slots)
                renderContent()
                GlassToast.show(ctx, "Leave application submitted")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
