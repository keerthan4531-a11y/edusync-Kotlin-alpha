package com.edusync.feature.hod.analytics

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.model.HodCourse
import com.edusync.core.model.HodFacultyMember
import com.edusync.core.model.HodResearchMetric
import com.edusync.core.model.HodResourceItem
import com.edusync.core.model.HodStudentCohort
import com.edusync.feature.hod.common.HodExportHelper
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.common.HodUiLogic
import com.edusync.feature.hod.databinding.FragmentHodAnalyticsBinding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Locale

class HodAnalyticsFragment : Fragment() {

    private var _binding: FragmentHodAnalyticsBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: Int = 0 // 0=Faculty, 1=Student, 2=Course, 3=Resource, 4=Research
    private var searchQuery: String = ""

    private data class AnalyticsState(
        val faculty: List<HodFacultyMember>,
        val courses: List<HodCourse>,
        val resources: List<HodResourceItem>,
        val cohorts: List<HodStudentCohort>,
        val research: List<HodResearchMetric>
    )

    private var latestState = AnalyticsState(
        faculty = HodRepository.faculty(),
        courses = HodRepository.courses(),
        resources = HodRepository.resources(),
        cohorts = HodRepository.cohorts(),
        research = HodRepository.researchMetrics()
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodAnalyticsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Department Analytics"
        binding.tvSubtitle.text = "Performance KPIs, utilization gauges & insights"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        binding.btnAction.text = "Export"
        binding.btnAction.setOnClickListener {
            HodExportHelper.exportDepartmentAnalyticsCsv(requireContext(), viewLifecycleOwner.lifecycleScope)
        }

        HodUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search metrics, faculty, courses or resources..."
        ) { query ->
            searchQuery = query
            renderContent()
        }

        binding.btnBack.visibility = View.GONE

        HodUiHelpers.bindPullToRefresh(binding.ptrAnalytics) {
            HodRepository.refreshFromSync()
        }

        renderTabs()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    HodRepository.facultyState,
                    HodRepository.coursesState,
                    HodRepository.resourcesState
                ) { faculty, courses, resources ->
                    Triple(faculty, courses, resources)
                }.combine(HodRepository.cohortsState) { base, cohorts ->
                    base to cohorts
                }.combine(HodRepository.researchState) { pair, research ->
                    AnalyticsState(
                        faculty = pair.first.first,
                        courses = pair.first.second,
                        resources = pair.first.third,
                        cohorts = pair.second,
                        research = research
                    )
                }.collect { state ->
                    latestState = state
                    renderSummary()
                    renderContent()
                }
            }
        }
    }

    private fun renderSummary() {
        val faculty = latestState.faculty
        val courses = latestState.courses
        val avg = if (faculty.isEmpty()) 0.0 else faculty.sumOf { it.rating } / faculty.size
        binding.tvAvgRating.text = String.format(Locale.US, "%.1f", avg)
        binding.tvFacultyCount.text = faculty.count { it.status.equals("Active", ignoreCase = true) }.toString()
        binding.tvCourseCount.text = courses.size.toString()
    }

    private fun renderTabs() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("Faculty", "Student", "Course", "Resource", "Research").forEachIndexed { idx, label ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, label, selected = idx == selectedTab) {
                    selectedTab = idx
                    renderTabs()
                    renderContent()
                }
            )
        }
    }

    private fun workloadColor(percent: Int): Int = when {
        percent >= 90 -> DesignR.color.stage_4_color
        percent >= 80 -> DesignR.color.stage_1_color
        else -> DesignR.color.stage_2_color
    }

    /** Dependency-free horizontal bar: two weighted views inside an inset track. */
    private fun addBar(
        ctx: Context,
        parent: LinearLayout,
        label: String,
        valueLabel: String,
        percent: Int,
        colorRes: Int
    ) {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = HodUiHelpers.dp(ctx, 8) }
        }
        row.addView(TextView(ctx).apply {
            text = label
            textSize = 11f
            setTextColor(ContextCompat.getColor(ctx, DesignR.color.mobile_color_on_surface))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(ctx).apply {
            text = valueLabel
            textSize = 11f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, colorRes))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        parent.addView(row)

        val filled = percent.coerceIn(0, 100)
        val track = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundResource(DesignR.drawable.bg_neu_inset)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                HodUiHelpers.dp(ctx, 10)
            ).apply { topMargin = HodUiHelpers.dp(ctx, 4) }
        }
        track.addView(View(ctx).apply {
            setBackgroundColor(ContextCompat.getColor(ctx, colorRes))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, filled.toFloat())
        })
        track.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, (100 - filled).toFloat()
            )
        })
        parent.addView(track)
    }

    private fun renderContent() {
        if (_binding == null) return
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val faculty = latestState.faculty
        val courses = latestState.courses
        val resources = latestState.resources
        val cohorts = latestState.cohorts
        val research = latestState.research
        val avg = if (faculty.isEmpty()) 0.0 else faculty.sumOf { it.rating } / faculty.size
        val avgText = String.format(Locale.US, "%.1f", avg)
        val activeFaculty = faculty.count { it.status.equals("Active", ignoreCase = true) }

        val summaryCard = HodUiHelpers.createGlassCard(ctx)
        summaryCard.addView(HodUiHelpers.titleText(ctx, "Department Gauges", 15f))
        summaryCard.addView(
            HodUiHelpers.subtitleText(
                ctx,
                "Avg Faculty Rating: $avgText / 5.0  •  Active Faculty: $activeFaculty  •  Courses: ${courses.size}",
                4
            )
        )
        binding.listContainer.addView(summaryCard)

        when (selectedTab) {
            0 -> {
                val workloadCard = HodUiHelpers.createGlassCard(ctx)
                workloadCard.addView(HodUiHelpers.titleText(ctx, "Faculty Workload", 15f))
                workloadCard.addView(HodUiHelpers.subtitleText(ctx, "Scheduled load per faculty member", 3))
                faculty.forEach { f ->
                    val ratingText = String.format(Locale.US, "%.1f", f.rating)
                    addBar(
                        ctx, workloadCard, f.name, "$ratingText ★  •  ${f.workloadPercent}%",
                        f.workloadPercent, workloadColor(f.workloadPercent)
                    )
                }
                binding.listContainer.addView(workloadCard)
            }
            1 -> {
                val cohortCard = HodUiHelpers.createGlassCard(ctx)
                cohortCard.addView(HodUiHelpers.titleText(ctx, "Cohort Attendance & Completion", 15f))
                cohortCard.addView(HodUiHelpers.subtitleText(ctx, "Live cohort progress across all 4 years", 3))
                cohorts.forEach { c ->
                    addBar(
                        ctx,
                        cohortCard,
                        c.yearLabel,
                        "${c.attendancePercent}% attend · ${c.completionPercent}% pass",
                        c.attendancePercent,
                        if (c.attendancePercent >= 90) DesignR.color.stage_3_color else DesignR.color.edusync_accent
                    )
                }
                binding.listContainer.addView(cohortCard)
            }
            2 -> {
                val totalCourses = courses.size.coerceAtLeast(1)
                val typeCard = HodUiHelpers.createGlassCard(ctx)
                typeCard.addView(HodUiHelpers.titleText(ctx, "Courses by Type", 15f))
                val typeColors = listOf(
                    DesignR.color.stage_1_color,
                    DesignR.color.stage_2_color,
                    DesignR.color.stage_3_color
                )
                listOf("Core", "Elective", "Lab").forEachIndexed { idx, type ->
                    val count = courses.count { it.type.equals(type, ignoreCase = true) }
                    addBar(
                        ctx, typeCard, type, "$count courses",
                        count * 100 / totalCourses, typeColors[idx]
                    )
                }
                binding.listContainer.addView(typeCard)

                val statusCard = HodUiHelpers.createGlassCard(ctx)
                statusCard.addView(HodUiHelpers.titleText(ctx, "Courses by Status", 15f))
                listOf("Active", "Pending").forEachIndexed { idx, status ->
                    val count = courses.count { it.status.equals(status, ignoreCase = true) }
                    val color = if (idx == 0) DesignR.color.stage_3_color else DesignR.color.stage_4_color
                    addBar(ctx, statusCard, status, "$count courses", count * 100 / totalCourses, color)
                }
                binding.listContainer.addView(statusCard)
            }
            3 -> {
                val totalResources = resources.size.coerceAtLeast(1)
                val resourceCard = HodUiHelpers.createGlassCard(ctx)
                resourceCard.addView(HodUiHelpers.titleText(ctx, "Resource Status", 15f))
                val statusColors = listOf(
                    DesignR.color.stage_3_color,
                    DesignR.color.edusync_accent,
                    DesignR.color.stage_4_color
                )
                listOf("Available", "In Use", "Maintenance").forEachIndexed { idx, status ->
                    val count = resources.count { it.status.equals(status, ignoreCase = true) }
                    addBar(
                        ctx, resourceCard, status, "$count items",
                        count * 100 / totalResources, statusColors[idx]
                    )
                }
                binding.listContainer.addView(resourceCard)
            }
            else -> {
                val maxPubs = (research.maxOfOrNull { it.publications } ?: 1).coerceAtLeast(1)
                val researchCard = HodUiHelpers.createGlassCard(ctx)
                researchCard.addView(HodUiHelpers.titleText(ctx, "Research Output & Grants", 15f))
                researchCard.addView(
                    HodUiHelpers.subtitleText(
                        ctx,
                        "Publications: ${research.sumOf { it.publications }} · Citations: ${research.sumOf { it.citations }}",
                        3
                    )
                )
                research.sortedByDescending { it.publications }.forEach { r ->
                    addBar(
                        ctx,
                        researchCard,
                        r.facultyName,
                        "${r.publications} pubs · ${r.citations} cites",
                        (r.publications * 100) / maxPubs,
                        DesignR.color.stage_2_color
                    )
                }
                binding.listContainer.addView(researchCard)
            }
        }

        val rows = when (selectedTab) {
            0 -> faculty.map { f ->
                val rating = String.format(Locale.US, "%.1f", f.rating)
                val courseLabel = if (f.classesCount == 1) "Course" else "Courses"
                val studentLabel = if (f.studentsCount == 1) "Student" else "Students"
                f.name to "${f.classesCount} $courseLabel • Rating $rating • ${f.studentsCount} $studentLabel • Workload ${f.workloadPercent}%"
            }.filter { (t, s) ->
                searchQuery.isEmpty() || t.contains(searchQuery, ignoreCase = true) || s.contains(searchQuery, ignoreCase = true)
            }
            1 -> HodUiLogic.filterCohorts(cohorts, searchQuery)
            2 -> courses.map { c ->
                "${c.code} ${c.title}" to "${c.type} • ${c.faculty} • ${c.status} • Year ${c.year} Sem ${c.sem}"
            }.filter { (t, s) ->
                searchQuery.isEmpty() || t.contains(searchQuery, ignoreCase = true) || s.contains(searchQuery, ignoreCase = true)
            }
            3 -> resources.map { r ->
                r.name to "${r.category} • ${r.location} • ${r.status} • ${r.serial}"
            }.filter { (t, s) ->
                searchQuery.isEmpty() || t.contains(searchQuery, ignoreCase = true) || s.contains(searchQuery, ignoreCase = true)
            }
            else -> HodUiLogic.filterResearch(research, searchQuery)
        }

        HodUiHelpers.updateEmptyState(
            emptyView = binding.emptyAnalyticsState,
            isEmpty = rows.isEmpty(),
            badge = "ANALYTICS",
            title = "No Matching Metrics",
            subtitle = "No analytics entries match \"$searchQuery\".",
            actionLabel = if (searchQuery.isNotEmpty()) "Clear Search" else "Refresh"
        ) {
            if (searchQuery.isNotEmpty()) {
                searchQuery = ""
                binding.etSearch.setText("")
                renderContent()
            } else {
                HodRepository.refreshFromSync()
            }
        }

        if (rows.isEmpty()) {
            binding.listContainer.removeAllViews()
            return
        }

        rows.forEach { (title, sub) ->
            val card = HodUiHelpers.createGlassCard(ctx)
            card.addView(HodUiHelpers.titleText(ctx, title, 14f))
            card.addView(HodUiHelpers.subtitleText(ctx, sub, 4))
            binding.listContainer.addView(card)
        }
        HodUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
