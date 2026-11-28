package com.edusync.feature.faculty.dashboard

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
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
        binding.tvFacultySubtitle.text = "${session?.email ?: "faculty@edusync.edu"} • Academic Hub"

        binding.btnOpenAiAssistant.setOnClickListener {
            FacultyUiHelpers.navigateTo(this, FacultyAiFragment())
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
            Triple(
                "Classrooms",
                "${FacultyRepository.classrooms().size} active courses • Codes, Stream & Classwork",
                Pair("Open", { FacultyUiHelpers.navigateTo(this, FacultyClassroomsFragment()) })
            ),
            Triple(
                "Submissions & Grading",
                "${FacultyRepository.pendingSubmissionsCount()} pending reviews across classrooms",
                Pair("Review", { FacultyUiHelpers.navigateTo(this, FacultySubmissionsFragment()) })
            ),
            Triple(
                "Students, Attendance & Leaves",
                "${FacultyRepository.pendingStudentLeavesCount()} pending student leaves • Apply Faculty Leave",
                Pair("Manage", { FacultyUiHelpers.navigateTo(this, FacultyStudentsFragment()) })
            ),
            Triple(
                "Academics & Lesson Plans",
                "${FacultyRepository.coursePlans().size} course plans • Internal Marks & Period Log",
                Pair("Open", { FacultyUiHelpers.navigateTo(this, FacultyAcademicsFragment()) })
            ),
            Triple(
                "Weekly Schedule & Timetable",
                "Monday - Friday lectures, labs & CRUD slot manager",
                Pair("View", { FacultyUiHelpers.navigateTo(this, FacultyScheduleFragment()) })
            )
        )

        items.forEach { (title, subtitle, actionPair) ->
            val card = FacultyUiHelpers.createGlassCard(ctx).apply {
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
            textCol.addView(FacultyUiHelpers.titleText(ctx, title))
            textCol.addView(FacultyUiHelpers.subtitleText(ctx, subtitle))

            val pill = TextView(ctx).apply {
                text = actionPair.first
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(DesignR.drawable.bg_glass_pill)
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
                setPadding(
                    FacultyUiHelpers.dp(ctx, 12),
                    FacultyUiHelpers.dp(ctx, 6),
                    FacultyUiHelpers.dp(ctx, 12),
                    FacultyUiHelpers.dp(ctx, 6)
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
