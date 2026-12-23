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
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.LazySectionInflator
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.UiSafeInsetsHelper
import com.edusync.core.designsystem.glass.Haptics
import com.edusync.feature.faculty.academics.FacultyAcademicsFragment
import com.edusync.feature.faculty.ai.FacultyAiFragment
import com.edusync.feature.faculty.classrooms.FacultyClassroomsFragment
import com.edusync.feature.faculty.common.FacultyUiHelpers
import com.edusync.feature.faculty.databinding.FragmentFacultyDashboardBinding
import com.edusync.feature.faculty.databinding.LayoutFacultyDashboardBelowFoldBinding
import com.edusync.feature.faculty.schedule.FacultyScheduleFragment
import com.edusync.feature.faculty.students.FacultyStudentsFragment
import com.edusync.feature.faculty.submissions.FacultySubmissionsFragment

class FacultyDashboardFragment : Fragment() {

    private var _binding: FragmentFacultyDashboardBinding? = null
    private val binding get() = _binding!!

    private var _belowFoldBinding: LayoutFacultyDashboardBelowFoldBinding? = null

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
        val ctx = requireContext()
        val session = SessionRepository.session.value
        binding.tvFacultyGreeting.text = "Welcome, ${session?.name ?: "Faculty"}"
        binding.tvFacultySubtitle.text = "${session?.departmentName ?: "Computer Science"} · Academic Hub"

        UiSafeInsetsHelper.applySafeScrollPadding(
            binding.root,
            minTopPad = FacultyUiHelpers.dp(ctx, 106),
            minBottomPad = FacultyUiHelpers.dp(ctx, 116)
        )
        LowRamRenderGuard.optimizeScrollTree(binding.root)

        binding.btnOpenAiAssistant.setOnClickListener {
            Haptics.nav(it, dragging = false)
            FacultyUiHelpers.navigateTo(this, FacultyAiFragment())
        }

        FacultyUiHelpers.bindLivePullToRefresh(this, binding.pullToRefresh) {
            renderTopTelemetry()
            renderBelowFoldHub()
            GlassToast.show(requireContext(), "Dashboard telemetry refreshed")
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var pendingRender = false
                merge(
                    FacultyRepository.classroomsState,
                    FacultyRepository.submissionsState,
                    FacultyRepository.studentLeavesState,
                    FacultyRepository.coursePlansState,
                    FacultyRepository.studentsState
                ).collect {
                    if (_binding == null || pendingRender) return@collect
                    pendingRender = true
                    binding.root.post {
                        pendingRender = false
                        if (_binding != null && isAdded) {
                            renderTopTelemetry()
                            renderBelowFoldHub()
                        }
                    }
                }
            }
        }

        renderTopTelemetry()

        LazySectionInflator.inflateAfterFirstFrame(
            hostRoot = binding.root,
            stub = binding.stubFacultyBelowFold
        ) { inflated ->
            if (_binding == null) return@inflateAfterFirstFrame
            val below = LayoutFacultyDashboardBelowFoldBinding.bind(inflated)
            _belowFoldBinding = below

            below.quickFacultyClasses.setOnClickListener {
                Haptics.nav(it, dragging = false)
                FacultyUiHelpers.navigateTo(this, FacultyClassroomsFragment())
            }
            below.quickFacultyGrading.setOnClickListener {
                Haptics.nav(it, dragging = false)
                FacultyUiHelpers.navigateTo(this, FacultySubmissionsFragment())
            }
            below.quickFacultyStudents.setOnClickListener {
                Haptics.nav(it, dragging = false)
                FacultyUiHelpers.navigateTo(this, FacultyStudentsFragment())
            }
            below.quickFacultyPlans.setOnClickListener {
                Haptics.nav(it, dragging = false)
                FacultyUiHelpers.navigateTo(this, FacultyAcademicsFragment())
            }
            renderBelowFoldHub()
        }
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            renderTopTelemetry()
            renderBelowFoldHub()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { FacultyRepository.syncFromBackend() }
        }
    }

    private fun renderTopTelemetry() {
        val avgGrade = FacultyRepository.averageGrade()
        binding.tvStatStudents.text = FacultyRepository.totalStudentsCount().toString()
        binding.tvStatClassrooms.text = FacultyRepository.classrooms().size.toString()
        binding.tvStatPending.text = FacultyRepository.pendingSubmissionsCount().toString()
        binding.tvStatAvgGrade.text = "$avgGrade%"

        val (series, deltaLabel) = FacultyRepository.gradeTrendSeries()
        binding.sparklineFaculty.setData(
            points = series,
            xLabels = listOf("W1", "W2", "W3", "W4", "W5", "W6", "Now"),
            accentColorRes = DesignR.color.edusync_accent
        )
        binding.tvFacultyTrendDelta.text = deltaLabel
    }

    private fun renderBelowFoldHub() {
        val below = _belowFoldBinding ?: return
        val ctx = requireContext()
        below.hubCardsContainer.removeAllViews()

        val items = listOf(
            HubRow(
                DesignR.drawable.ic_briefcase_vec,
                DesignR.color.edusync_accent,
                "Classrooms & Stream",
                "${FacultyRepository.classrooms().size} active courses · Codes & Classwork",
                "Open  ›"
            ) { FacultyUiHelpers.navigateTo(this, FacultyClassroomsFragment()) },
            HubRow(
                DesignR.drawable.ic_shield_vec,
                DesignR.color.xp_gold,
                "Submissions & Grading",
                "${FacultyRepository.pendingSubmissionsCount()} pending reviews across courses",
                "Review  ›"
            ) { FacultyUiHelpers.navigateTo(this, FacultySubmissionsFragment()) },
            HubRow(
                DesignR.drawable.ic_people_vec,
                DesignR.color.stage_1_color,
                "Students & Attendance",
                "${FacultyRepository.pendingStudentLeavesCount()} pending leaves · Bulk attendance",
                "Manage  ›"
            ) { FacultyUiHelpers.navigateTo(this, FacultyStudentsFragment()) },
            HubRow(
                DesignR.drawable.ic_roadmap_vec,
                DesignR.color.stage_3_color,
                "Academics & Lesson Plans",
                "${FacultyRepository.coursePlans().size} course plans · Marks & Period Log",
                "Open  ›"
            ) { FacultyUiHelpers.navigateTo(this, FacultyAcademicsFragment()) },
            HubRow(
                DesignR.drawable.ic_target_vec,
                DesignR.color.stage_2_color,
                "Weekly Timetable",
                "Monday–Friday lectures, labs & slot editor",
                "View  ›"
            ) { FacultyUiHelpers.navigateTo(this, FacultyScheduleFragment()) },
            HubRow(
                DesignR.drawable.ic_people_vec,
                DesignR.color.edusync_accent,
                "Profile & Account",
                "View account details, mail & sign out",
                "Open  ›"
            ) {
                parentFragmentManager.setFragmentResult(
                    "edusync_agent_navigate",
                    androidx.core.os.bundleOf("screen" to "profile")
                )
            }
        )

        val displayFont = ResourcesCompat.getFont(ctx, DesignR.font.edusync_display)
        items.forEachIndexed { index, item ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                foreground = ContextCompat.getDrawable(ctx, DesignR.drawable.glass_press)
                setPadding(
                    0,
                    FacultyUiHelpers.dp(ctx, 15),
                    0,
                    FacultyUiHelpers.dp(ctx, 15)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                setOnClickListener {
                    Haptics.nav(it, dragging = false)
                    item.onClick()
                }
            }

            val icon = ImageView(ctx).apply {
                setImageResource(item.iconRes)
                setColorFilter(ContextCompat.getColor(ctx, item.tintRes))
                val size = FacultyUiHelpers.dp(ctx, 24)
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = FacultyUiHelpers.dp(ctx, 14)
                }
            }

            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(FacultyUiHelpers.titleText(ctx, item.title, 15f))

            val ctaText = TextView(ctx).apply {
                text = item.cta
                textSize = 13f
                typeface = displayFont ?: typeface
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, DesignR.color.edusync_accent))
            }

            row.addView(icon)
            row.addView(textCol)
            row.addView(ctaText)
            below.hubCardsContainer.addView(row)

            if (index < items.lastIndex) {
                below.hubCardsContainer.addView(FacultyUiHelpers.divider(ctx))
            }
        }
        FacultyUiHelpers.applyLuxuryMaterial(below.hubCardsContainer)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _belowFoldBinding = null
        _binding = null
    }
}
