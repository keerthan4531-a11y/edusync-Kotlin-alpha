package com.edusync.feature.hod.dashboard

import android.os.Bundle
import android.text.InputType
import android.util.Patterns
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.HodRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LazySectionInflator
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.ApprovalStatus
import com.edusync.core.model.HodApprovalItem
import com.edusync.core.model.HodCalendarEvent
import com.edusync.core.model.HodCourse
import com.edusync.core.model.HodDepartmentSettings
import com.edusync.core.model.HodFacultyMember
import com.edusync.core.model.HodReportItem
import com.edusync.core.model.HodResourceItem
import com.edusync.feature.hod.ai.HodAiFragment
import com.edusync.feature.hod.analytics.HodAnalyticsFragment
import com.edusync.feature.hod.approvals.HodApprovalsFragment
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.common.HodUiLogic
import com.edusync.feature.hod.curriculum.HodCurriculumFragment
import com.edusync.feature.hod.databinding.FragmentHodDashboardBinding
import com.edusync.feature.hod.databinding.LayoutHodDashboardBelowFoldBinding
import com.edusync.feature.hod.faculty.HodFacultyFragment
import com.edusync.feature.hod.reports.HodReportsFragment
import com.edusync.feature.hod.resources.HodResourcesFragment
import com.edusync.feature.hod.settings.HodSettingsFragment
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Calendar

class HodDashboardFragment : Fragment() {

    private var _binding: FragmentHodDashboardBinding? = null
    private val binding get() = _binding!!
    private var belowFoldBinding: LayoutHodDashboardBelowFoldBinding? = null
    private var latestData: DashboardData? = null

    private data class CoreData(
        val approvals: List<HodApprovalItem>,
        val faculty: List<HodFacultyMember>,
        val courses: List<HodCourse>,
        val reports: List<HodReportItem>
    )

    private data class DashboardData(
        val approvals: List<HodApprovalItem>,
        val faculty: List<HodFacultyMember>,
        val courses: List<HodCourse>,
        val reports: List<HodReportItem>,
        val resources: List<HodResourceItem>,
        val settings: HodDepartmentSettings
    )

    private data class HubRow(
        val iconRes: Int,
        val tintRes: Int,
        val title: String,
        val subtitle: String,
        val cta: String,
        val onClick: () -> Unit
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnQuickReport.setOnClickListener {
            Haptics.nav(it, dragging = false)
            go(HodReportsFragment())
        }
        binding.btnHodAi.setOnClickListener {
            Haptics.nav(it, dragging = false)
            go(HodAiFragment())
        }
        binding.btnOpenApprovals.setOnClickListener {
            Haptics.nav(it, dragging = false)
            go(HodApprovalsFragment())
        }
        binding.btnApproveAll.setOnClickListener {
            val count = HodRepository.quickApproveAllPending()
            Haptics.confirm(binding.root)
            GlassToast.show(
                requireContext(),
                if (count > 0) "Approved $count pending requests · dashboard updated"
                else "No pending approvals to clear"
            )
        }
        binding.btnOpenFaculty.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showAddFacultyDialog()
        }
        binding.btnNewReport.setOnClickListener {
            Haptics.nav(it, dragging = false)
            showNewReportDialog()
        }

        binding.kpiFaculty.setOnClickListener { Haptics.nav(it, false); go(HodFacultyFragment()) }
        binding.kpiApprovals.setOnClickListener { Haptics.nav(it, false); go(HodApprovalsFragment()) }
        binding.kpiCourses.setOnClickListener { Haptics.nav(it, false); go(HodCurriculumFragment()) }
        binding.kpiAssets.setOnClickListener { Haptics.nav(it, false); go(HodResourcesFragment()) }
        binding.kpiRating.setOnClickListener { Haptics.nav(it, false); go(HodFacultyFragment()) }
        binding.kpiInactive.setOnClickListener { Haptics.nav(it, false); go(HodFacultyFragment()) }

        HodUiHelpers.bindPullToRefresh(binding.ptrHodDashboard) {
            HodRepository.refreshFromSync()
        }

        LazySectionInflator.inflateAfterFirstFrame(binding.root, binding.stubBelowFold) { inflated ->
            if (_binding == null) return@inflateAfterFirstFrame
            belowFoldBinding = LayoutHodDashboardBelowFoldBinding.bind(inflated)
            latestData?.let { renderBelowFold(requireContext(), it) }
        }

        HodRepository.refreshFromSync()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    HodRepository.approvalsState,
                    HodRepository.facultyState,
                    HodRepository.coursesState,
                    HodRepository.reportsState
                ) { approvals, faculty, courses, reports ->
                    CoreData(approvals, faculty, courses, reports)
                }
                    .combine(HodRepository.resourcesState) { core, resources -> core to resources }
                    .combine(HodRepository.settingsState) { pair, settings ->
                        DashboardData(
                            approvals = pair.first.approvals,
                            faculty = pair.first.faculty,
                            courses = pair.first.courses,
                            reports = pair.first.reports,
                            resources = pair.second,
                            settings = settings
                        )
                    }
                    .combine(HodRepository.syllabusState) { data, _ -> data }
                    .combine(HodRepository.calendarState) { data, _ -> data }
                    .collect { data -> render(data) }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                SessionRepository.session.collect { session ->
                    if (_binding != null) binding.tvHodGreeting.text = greeting(session?.name)
                }
            }
        }
    }

    private fun greeting(name: String?): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val salutation = when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
        val trimmed = name?.trim().orEmpty()
        val display = trimmed.substringBefore(" ").takeIf { it.length > 3 }
            ?: trimmed.ifEmpty { "HOD" }
        return "$salutation, $display"
    }

    private fun render(data: DashboardData) {
        if (_binding == null) return
        val ctx = requireContext()
        val pending = data.approvals.filter { it.status == ApprovalStatus.PENDING }

        binding.tvHodDept.text = data.settings.deptName
        binding.tvHodSubtitle.text =
            "Academic Year ${data.settings.academicYear} · ${data.settings.campus}"
        binding.tvDeptCodeChip.text = data.settings.deptCode

        val totalWeeks = data.settings.semWeeks.coerceAtLeast(1)
        val currentWeek = ((Calendar.getInstance().get(Calendar.WEEK_OF_YEAR) - 1) % totalWeeks) + 1
        binding.pbSemester.max = totalWeeks
        binding.pbSemester.progress = currentWeek
        binding.tvSemesterWeek.text = "Week $currentWeek of $totalWeeks · ${data.settings.building}"

        binding.tvStatFaculty.text = data.faculty.size.toString()
        binding.tvStatApprovals.text = pending.size.toString()
        binding.tvStatCourses.text = data.courses.size.toString()
        binding.tvStatAssets.text = data.resources.size.toString()
        val rating = data.faculty.map { it.rating }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
        binding.tvStatRating.text = String.format(java.util.Locale.US, "%.1f", rating)
        binding.tvStatInactive.text = data.faculty.count { it.status != "Active" }.toString()

        // Compute live executive Department Health score & momentum trend
        val syllabus = HodRepository.syllabusProgress()
        val (healthScore, syllabusPct, activeRatio) = HodUiLogic.computeDepartmentHealthScore(
            syllabusCompleted = syllabus.first,
            syllabusTotal = syllabus.second,
            faculty = data.faculty
        )

        binding.hodHealthRing.setStrokeWidthDp(6.5f)
        binding.hodHealthRing.setProgressPercent(healthScore, animate = true)
        binding.tvHodHealthScore.text = "$healthScore%"
        binding.tvHodHealthSummary.text = "Syllabus $syllabusPct% · Active faculty $activeRatio%"
        binding.hodTrendSparkline.setData(
            points = listOf(
                (healthScore - 11).coerceAtLeast(40).toFloat(),
                (healthScore - 8).coerceAtLeast(42).toFloat(),
                (healthScore - 9).coerceAtLeast(44).toFloat(),
                (healthScore - 5).coerceAtLeast(48).toFloat(),
                (healthScore - 2).coerceAtLeast(52).toFloat(),
                healthScore.toFloat()
            ),
            xLabels = listOf("W3", "W4", "W5", "W6", "W7", "Now"),
            accentColorRes = DesignR.color.stage_3_color
        )

        latestData = data
        renderAttention(ctx, pending)
        renderBelowFold(ctx, data)
    }

    private fun renderBelowFold(ctx: android.content.Context, data: DashboardData) {
        val below = belowFoldBinding ?: return
        renderPulse(ctx, below, data.faculty, data.resources)
        renderCalendar(ctx, below)
        renderModules(ctx, below, data)
    }

    private fun renderAttention(ctx: android.content.Context, pending: List<HodApprovalItem>) {
        binding.attentionContainer.removeAllViews()
        val urgent = pending.count { it.priority == ApprovalPriority.URGENT }
        binding.tvAttentionCount.text = if (pending.isEmpty()) {
            "No pending requests"
        } else {
            "Top ${minOf(3, pending.size)} of ${pending.size} pending · $urgent urgent"
        }
        HodUiHelpers.updateEmptyState(
            emptyView = binding.emptyAttentionState,
            isEmpty = pending.isEmpty(),
            badge = "ALL CAUGHT UP",
            title = "Executive Queue Clear",
            subtitle = "All pending department requests have been reviewed.",
            actionLabel = "Refresh"
        ) {
            HodRepository.refreshFromSync()
        }

        pending.sortedBy { it.priority.ordinal }.take(3).forEach { item ->
            binding.attentionContainer.addView(
                HodUiHelpers.attentionCard(
                    ctx,
                    item,
                    { decide(item.id, ApprovalStatus.APPROVED, "Approved") },
                    { decide(item.id, ApprovalStatus.REJECTED, "Declined") }
                )
            )
        }
        HodUiHelpers.applyLuxuryMaterial(binding.attentionContainer)
    }

    private fun decide(id: String, status: ApprovalStatus, verb: String) {
        HodRepository.updateApproval(id, status)
        Haptics.confirm(binding.root)
        GlassToast.show(requireContext(), "$verb request · dashboard updated")
    }

    private fun renderPulse(
        ctx: android.content.Context,
        below: LayoutHodDashboardBelowFoldBinding,
        faculty: List<HodFacultyMember>,
        resources: List<HodResourceItem>
    ) {
        below.pulseContainer.removeAllViews()
        below.pulseContainer.addView(
            HodUiHelpers.subtitleText(ctx, "Live signals from the faculty directory & lab inventory", 0)
        )

        faculty.sortedByDescending { it.workloadPercent }.take(3).forEach { member ->
            val color = if (member.workloadPercent >= 85) DesignR.color.status_high
            else DesignR.color.edusync_accent
            below.pulseContainer.addView(
                HodUiHelpers.progressRow(
                    ctx,
                    member.name,
                    "${member.workloadPercent}% workload",
                    member.workloadPercent,
                    color,
                    14
                )
            )
        }

        val syllabus = HodRepository.syllabusProgress()
        val syllabusPct = if (syllabus.second > 0) syllabus.first * 100 / syllabus.second else 0
        below.pulseContainer.addView(
            HodUiHelpers.progressRow(
                ctx,
                "Syllabus completion",
                "${syllabus.first}/${syllabus.second} topics",
                syllabusPct,
                DesignR.color.stage_3_color,
                16
            )
        )

        val (available, inUse, maintenance) = HodRepository.resourceStatusCounts()
        val total = resources.size
        below.pulseContainer.addView(
            HodUiHelpers.progressRow(
                ctx,
                "Lab assets available",
                "$available of $total · $inUse in use, $maintenance maintenance",
                if (total > 0) available * 100 / total else 0,
                DesignR.color.stage_2_color,
                16
            )
        )
    }

    private fun renderCalendar(ctx: android.content.Context, below: LayoutHodDashboardBelowFoldBinding) {
        below.calendarContainer.removeAllViews()
        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        val events = HodRepository.calendarEvents().take(3)
        if (events.isEmpty()) {
            below.calendarContainer.addView(
                HodUiHelpers.subtitleText(ctx, "No upcoming academic calendar events.", 4)
            )
            return
        }
        events.forEachIndexed { index, event ->
            val color = calendarColor(event)
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, HodUiHelpers.dp(ctx, 14), 0, HodUiHelpers.dp(ctx, 14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            row.addView(TextView(ctx).apply {
                text = event.date.uppercase()
                textSize = 10.5f
                letterSpacing = 0.06f
                typeface = displayFont ?: typeface
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, color))
                minWidth = HodUiHelpers.dp(ctx, 74)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = HodUiHelpers.dp(ctx, 12) }
            })
            row.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(HodUiHelpers.titleText(ctx, event.title, 14.5f))
                addView(HodUiHelpers.subtitleText(ctx, event.type, 2))
            })
            below.calendarContainer.addView(row)
            if (index < events.lastIndex) {
                below.calendarContainer.addView(HodUiHelpers.divider(ctx))
            }
        }
    }

    private fun calendarColor(event: HodCalendarEvent): Int = when (event.type) {
        "Examination" -> DesignR.color.stage_1_color
        "Holiday" -> DesignR.color.status_success
        "Workshop" -> DesignR.color.xp_gold
        else -> DesignR.color.edusync_accent
    }

    private fun renderModules(
        ctx: android.content.Context,
        below: LayoutHodDashboardBelowFoldBinding,
        data: DashboardData
    ) {
        below.hubCardsContainer.removeAllViews()
        val pending = data.approvals.count { it.status == ApprovalStatus.PENDING }
        val (available, _, maintenance) = HodRepository.resourceStatusCounts()

        val modules = listOf(
            HubRow(
                DesignR.drawable.ic_people_vec, DesignR.color.edusync_accent,
                "Faculty Management",
                "${data.faculty.size} members · Workload, ratings & onboarding",
                "Open"
            ) { go(HodFacultyFragment()) },
            HubRow(
                DesignR.drawable.ic_shield_vec, DesignR.color.status_high,
                "Approvals Queue",
                "$pending pending requests · Leaves, budgets & communities",
                "Review"
            ) { go(HodApprovalsFragment()) },
            HubRow(
                DesignR.drawable.ic_roadmap_vec, DesignR.color.stage_1_color,
                "Curriculum & Syllabus",
                "${data.courses.size} courses · Syllabus, Calendar & Assignments",
                "Manage"
            ) { go(HodCurriculumFragment()) },
            HubRow(
                DesignR.drawable.ic_target_vec, DesignR.color.stage_2_color,
                "Department Analytics",
                "Faculty, Student, Course, Resource & Research KPIs",
                "Inspect"
            ) { go(HodAnalyticsFragment()) },
            HubRow(
                DesignR.drawable.ic_briefcase_vec, DesignR.color.stage_3_color,
                "Department Reports",
                "${data.reports.size} reports · Attendance, Results & Budgets",
                "View"
            ) { go(HodReportsFragment()) },
            HubRow(
                DesignR.drawable.ic_bolt_vec, DesignR.color.xp_gold,
                "Lab & Resource Assets",
                "$available available, $maintenance in maintenance · Equipment & software",
                "Manage"
            ) { go(HodResourcesFragment()) },
            HubRow(
                DesignR.drawable.ic_terminal_vec, DesignR.color.stage_4_color,
                "Department Settings",
                "${data.settings.deptCode} · Building ${data.settings.building}, Academic config",
                "Config"
            ) { go(HodSettingsFragment()) },
            HubRow(
                DesignR.drawable.ic_people_vec, DesignR.color.edusync_accent,
                "Profile & Account",
                "View account details, mail & sign out",
                "Open"
            ) {
                parentFragmentManager.setFragmentResult(
                    "edusync_agent_navigate",
                    androidx.core.os.bundleOf("screen" to "profile")
                )
            }
        )

        modules.forEachIndexed { index, item ->
            below.hubCardsContainer.addView(
                HodUiHelpers.iconRow(
                    ctx,
                    item.iconRes,
                    item.tintRes,
                    item.title,
                    item.subtitle,
                    item.cta,
                    item.onClick
                )
            )
            if (index < modules.lastIndex) {
                below.hubCardsContainer.addView(HodUiHelpers.divider(ctx))
            }
        }
        HodUiHelpers.applyLuxuryMaterial(below.hubCardsContainer)
    }

    private fun showAddFacultyDialog() {
        val ctx = requireContext()
        HodUiHelpers.showFormSheet(
            context = ctx,
            title = "Add Faculty Member",
            subtitle = "Onboard a new member to the department directory",
            confirmLabel = "Add Faculty",
            fields = listOf(
                HodUiHelpers.ModalField.Text("name", "Full Name", "e.g., Dr. Kavitha Rao"),
                HodUiHelpers.ModalField.Text(
                    key = "email",
                    label = "Institutional Email (optional)",
                    hint = "Leave blank to auto-generate @edusync.edu",
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                )
            )
        ) { values ->
            val name = values["name"].orEmpty()
            if (name.isEmpty()) {
                GlassToast.show(ctx, "Enter a faculty name")
                return@showFormSheet false
            }
            val email = values["email"].orEmpty().ifEmpty {
                HodRepository.sanitizeInstitutionalEmail(name)
            }
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                GlassToast.show(ctx, "Enter a valid email address")
                return@showFormSheet false
            }
            if (!HodRepository.addFaculty(name, email)) {
                GlassToast.show(ctx, "A faculty member with $email already exists")
                return@showFormSheet false
            }
            Haptics.confirm(binding.root)
            GlassToast.show(ctx, "$name added to the faculty directory")
            true
        }
    }

    private fun showNewReportDialog() {
        val ctx = requireContext()
        HodUiHelpers.showFormSheet(
            context = ctx,
            title = "Generate Report",
            subtitle = "Create a department summary ready to share",
            confirmLabel = "Generate",
            fields = listOf(
                HodUiHelpers.ModalField.Text("title", "Report Title", "e.g., Monthly Lab Audit"),
                HodUiHelpers.ModalField.Options(
                    key = "type",
                    label = "Category",
                    options = listOf("Academic", "Attendance", "Faculty", "Resource", "Financial")
                ),
                HodUiHelpers.ModalField.Options(
                    key = "format",
                    label = "Export Format",
                    options = listOf("PDF", "Excel", "CSV", "JSON")
                )
            )
        ) { values ->
            val title = values["title"].orEmpty()
            if (title.isEmpty()) {
                GlassToast.show(ctx, "Enter a report title")
                return@showFormSheet false
            }
            val type = values["type"].orEmpty().ifEmpty { "Academic" }
            val format = values["format"].orEmpty().ifEmpty { "PDF" }
            HodRepository.generateReport(title, type, format)
            Haptics.confirm(binding.root)
            GlassToast.show(ctx, "$title ($format) generated")
            true
        }
    }

    private fun go(target: Fragment) {
        HodUiHelpers.navigateTo(this, target)
    }

    override fun onDestroyView() {
        belowFoldBinding = null
        latestData = null
        super.onDestroyView()
        _binding = null
    }
}
