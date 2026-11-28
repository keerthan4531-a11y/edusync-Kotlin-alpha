package com.edusync.feature.hod.dashboard

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.HodRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.ApprovalStatus
import com.edusync.feature.hod.analytics.HodAnalyticsFragment
import com.edusync.feature.hod.approvals.HodApprovalsFragment
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.curriculum.HodCurriculumFragment
import com.edusync.feature.hod.databinding.FragmentHodDashboardBinding
import com.edusync.feature.hod.faculty.HodFacultyFragment
import com.edusync.feature.hod.reports.HodReportsFragment
import com.edusync.feature.hod.resources.HodResourcesFragment
import com.edusync.feature.hod.settings.HodSettingsFragment

class HodDashboardFragment : Fragment() {

    private var _binding: FragmentHodDashboardBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val session = SessionRepository.session.value
        val settings = HodRepository.settings
        binding.tvHodDept.text = settings.deptName
        binding.tvHodGreeting.text = "Welcome, ${session?.name ?: "HOD"}"
        binding.tvHodSubtitle.text = "Academic Year ${settings.academicYear} • Department Overview"

        binding.btnQuickReport.setOnClickListener {
            HodUiHelpers.navigateTo(this, HodReportsFragment())
        }

        renderStatsAndHub()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderStatsAndHub()
    }

    private fun renderStatsAndHub() {
        binding.tvStatFaculty.text = HodRepository.faculty().size.toString()
        binding.tvStatApprovals.text = HodRepository.approvals().count { it.status == ApprovalStatus.PENDING }.toString()
        binding.tvStatCourses.text = HodRepository.courses().size.toString()
        binding.tvStatAssets.text = HodRepository.resources().size.toString()

        binding.hubCardsContainer.removeAllViews()
        val ctx = requireContext()

        val modules = listOf(
            Triple(
                "Faculty Management",
                "${HodRepository.faculty().size} members • Workload, ratings & onboarding",
                Pair("Open", { HodUiHelpers.navigateTo(this, HodFacultyFragment()) })
            ),
            Triple(
                "Approvals Queue",
                "${HodRepository.approvals().count { it.status == ApprovalStatus.PENDING }} pending requests • Leaves, budgets & communities",
                Pair("Review", { HodUiHelpers.navigateTo(this, HodApprovalsFragment()) })
            ),
            Triple(
                "Curriculum & Syllabus",
                "${HodRepository.courses().size} courses • Syllabus, Calendar & Assignments",
                Pair("Manage", { HodUiHelpers.navigateTo(this, HodCurriculumFragment()) })
            ),
            Triple(
                "Department Analytics",
                "Faculty, Student, Course, Resource & Research KPIs",
                Pair("Inspect", { HodUiHelpers.navigateTo(this, HodAnalyticsFragment()) })
            ),
            Triple(
                "Department Reports",
                "${HodRepository.reports().size} reports • Attendance, Results & Budgets",
                Pair("View", { HodUiHelpers.navigateTo(this, HodReportsFragment()) })
            ),
            Triple(
                "Lab & Resource Assets",
                "${HodRepository.resources().size} tracked items • Equipment, software & maintenance",
                Pair("Manage", { HodUiHelpers.navigateTo(this, HodResourcesFragment()) })
            ),
            Triple(
                "Department Settings",
                "${HodRepository.settings.deptCode} • Building ${HodRepository.settings.building}, Academic config",
                Pair("Config", { HodUiHelpers.navigateTo(this, HodSettingsFragment()) })
            )
        )

        modules.forEach { (title, subtitle, actionPair) ->
            val card = HodUiHelpers.createGlassCard(ctx).apply {
                setOnClickListener { actionPair.second() }
            }
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(HodUiHelpers.titleText(ctx, title))
            textCol.addView(HodUiHelpers.subtitleText(ctx, subtitle))

            val pill = TextView(ctx).apply {
                text = actionPair.first
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
                setPadding(
                    HodUiHelpers.dp(ctx, 12),
                    HodUiHelpers.dp(ctx, 6),
                    HodUiHelpers.dp(ctx, 12),
                    HodUiHelpers.dp(ctx, 6)
                )
            }

            row.addView(textCol)
            row.addView(pill)
            card.addView(row)
            binding.hubCardsContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
