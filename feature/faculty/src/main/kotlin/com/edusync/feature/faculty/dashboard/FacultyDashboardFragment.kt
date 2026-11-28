package com.edusync.feature.faculty.dashboard

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.feature.faculty.academics.FacultyAcademicsFragment
import com.edusync.feature.faculty.ai.FacultyAiFragment
import com.edusync.feature.faculty.classrooms.FacultyClassroomsFragment
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.FragmentFacultyDashboardBinding
import com.edusync.feature.faculty.schedule.FacultyScheduleFragment
import com.edusync.feature.faculty.students.FacultyStudentsFragment
import com.edusync.feature.faculty.submissions.FacultySubmissionsFragment

class FacultyDashboardFragment : Fragment() {

    private var _binding: FragmentFacultyDashboardBinding? = null
    private val binding get() = _binding!!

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
        _binding = FragmentFacultyDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val session = SessionRepository.session.value
        binding.tvFacultyGreeting.text = "Welcome, ${session?.name ?: "Faculty"}"
        binding.tvFacultySubtitle.text = "${session?.departmentName ?: "Computer Science"} • Academic Hub"

        binding.btnOpenAiAssistant.setOnClickListener {
            FacultyUiHelpers.navigateTo(this, FacultyAiFragment())
        }
        binding.quickFacultyClasses.setOnClickListener {
            FacultyUiHelpers.navigateTo(this, FacultyClassroomsFragment())
        }
        binding.quickFacultyGrading.setOnClickListener {
            FacultyUiHelpers.navigateTo(this, FacultySubmissionsFragment())
        }
        binding.quickFacultyStudents.setOnClickListener {
            FacultyUiHelpers.navigateTo(this, FacultyStudentsFragment())
        }
        binding.quickFacultyPlans.setOnClickListener {
            FacultyUiHelpers.navigateTo(this, FacultyAcademicsFragment())
        }

        renderStatsAndHub()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) renderStatsAndHub()
    }

    private fun renderStatsAndHub() {
        binding.tvStatStudents.text = FacultyRepository.totalStudentsCount().toString()
        binding.tvStatClassrooms.text = FacultyRepository.classrooms().size.toString()
        binding.tvStatPending.text = FacultyRepository.pendingSubmissionsCount().toString()
        binding.tvStatAvgGrade.text = "${FacultyRepository.averageGrade()}%"

        binding.hubCardsContainer.removeAllViews()
        val ctx = requireContext()

        val items = listOf(
            HubRow(
                DesignR.drawable.ic_briefcase_vec,
                DesignR.color.edusync_accent,
                "Classrooms & Stream",
                "${FacultyRepository.classrooms().size} active courses • Codes & Classwork",
                "Open ›"
            ) { FacultyUiHelpers.navigateTo(this, FacultyClassroomsFragment()) },
            HubRow(
                DesignR.drawable.ic_shield_vec,
                DesignR.color.xp_gold,
                "Submissions & Grading",
                "${FacultyRepository.pendingSubmissionsCount()} pending reviews across courses",
                "Review ›"
            ) { FacultyUiHelpers.navigateTo(this, FacultySubmissionsFragment()) },
            HubRow(
                DesignR.drawable.ic_people_vec,
                DesignR.color.stage_1_color,
                "Students & Attendance",
                "${FacultyRepository.pendingStudentLeavesCount()} pending leaves • Bulk attendance",
                "Manage ›"
            ) { FacultyUiHelpers.navigateTo(this, FacultyStudentsFragment()) },
            HubRow(
                DesignR.drawable.ic_roadmap_vec,
                DesignR.color.stage_3_color,
                "Academics & Lesson Plans",
                "${FacultyRepository.coursePlans().size} course plans • Marks & Period Log",
                "Open ›"
            ) { FacultyUiHelpers.navigateTo(this, FacultyAcademicsFragment()) },
            HubRow(
                DesignR.drawable.ic_target_vec,
                DesignR.color.stage_2_color,
                "Weekly Timetable",
                "Monday–Friday lectures, labs & slot editor",
                "View ›"
            ) { FacultyUiHelpers.navigateTo(this, FacultyScheduleFragment()) }
        )

        items.forEachIndexed { index, item ->
            val row = LinearLayout(ctx).apply {
                orientation = Gravity.CENTER_VERTICAL.let { LinearLayout.HORIZONTAL }
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(DesignR.drawable.bg_neu_inset)
                isClickable = true
                isFocusable = true
                setPadding(
                    FacultyUiHelpers.dp(ctx, 12),
                    FacultyUiHelpers.dp(ctx, 12),
                    FacultyUiHelpers.dp(ctx, 12),
                    FacultyUiHelpers.dp(ctx, 12)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index > 0) topMargin = FacultyUiHelpers.dp(ctx, 8)
                }
                setOnClickListener { item.onClick() }
            }

            val icon = ImageView(ctx).apply {
                setImageResource(item.iconRes)
                setColorFilter(ContextCompat.getColor(ctx, item.tintRes))
                val size = FacultyUiHelpers.dp(ctx, 34)
                val pad = FacultyUiHelpers.dp(ctx, 6)
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = FacultyUiHelpers.dp(ctx, 12)
                }
            }

            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(FacultyUiHelpers.titleText(ctx, item.title))
            textCol.addView(FacultyUiHelpers.subtitleText(ctx, item.subtitle))

            val pill = TextView(ctx).apply {
                text = item.cta
                textSize = 11.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
                setPadding(
                    FacultyUiHelpers.dp(ctx, 12),
                    FacultyUiHelpers.dp(ctx, 6),
                    FacultyUiHelpers.dp(ctx, 12),
                    FacultyUiHelpers.dp(ctx, 6)
                )
            }

            row.addView(icon)
            row.addView(textCol)
            row.addView(pill)
            binding.hubCardsContainer.addView(row)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
