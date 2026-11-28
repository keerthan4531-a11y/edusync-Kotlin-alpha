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
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodAnalyticsBinding
import java.util.Locale

class HodAnalyticsFragment : Fragment() {

    private var _binding: FragmentHodAnalyticsBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: Int = 0 // 0=Faculty, 1=Student, 2=Course, 3=Resource, 4=Research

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
            GlassToast.show(requireContext(), "Exported department analytics snapshot")
        }

        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        }
        renderSummary()
        renderTabs()
        renderContent()
    }

    private fun renderSummary() {
        val faculty = HodRepository.faculty()
        val courses = HodRepository.courses()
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
        val ctx = requireContext()
        binding.listContainer.removeAllViews()

        val faculty = HodRepository.faculty()
        val courses = HodRepository.courses()
        val resources = HodRepository.resources()
        val avg = if (faculty.isEmpty()) 0.0 else faculty.sumOf { it.rating } / faculty.size
        val avgText = String.format(Locale.US, "%.1f", avg)
        val activeFaculty = faculty.count { it.status.equals("Active", ignoreCase = true) }

        val summaryCard = HodUiHelpers.createGlassCard(ctx)
        summaryCard.addView(HodUiHelpers.titleText(ctx, "Department Gauges", 15f))
        summaryCard.addView(
            HodUiHelpers.subtitleText(
                ctx,
                "Avg Faculty Rating: $avgText / 5  •  Active Faculty: $activeFaculty  •  Courses: ${courses.size}",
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
        }

        val rows = when (selectedTab) {
            0 -> faculty.map { f ->
                val rating = String.format(Locale.US, "%.1f", f.rating)
                f.name to "${f.classesCount} Courses • Rating $rating • ${f.studentsCount} Students • Workload ${f.workloadPercent}%"
            }
            1 -> listOf(
                "1st Year (120 Students)" to "Avg GPA 7.8 • Pass Rate 94% • Attendance 88%",
                "2nd Year (110 Students)" to "Avg GPA 7.5 • Pass Rate 91% • Attendance 85%",
                "3rd Year (105 Students)" to "Avg GPA 7.9 • Pass Rate 95% • Placement 68%",
                "4th Year (98 Students)" to "Avg GPA 8.1 • Pass Rate 97% • Placement 87%"
            )
            2 -> courses.map { c ->
                "${c.code} ${c.title}" to "${c.type} • ${c.faculty} • ${c.status} • Year ${c.year} Sem ${c.sem}"
            }
            3 -> resources.map { r ->
                r.name to "${r.category} • ${r.location} • ${r.status} • ${r.serial}"
            }
            else -> listOf(
                "Dr. Priya Sharma" to "8 Publications • 124 Citations • 2 Projects • Grants ₹12L",
                "Dr. Meera Nair" to "6 Publications • 98 Citations • 3 Projects • Grants ₹18L",
                "Dr. Arun Kumar" to "5 Publications • 72 Citations • 2 Patents • Grants ₹8L"
            )
        }

        rows.forEach { (title, sub) ->
            val card = HodUiHelpers.createGlassCard(ctx)
            card.addView(HodUiHelpers.titleText(ctx, title, 14f))
            card.addView(HodUiHelpers.subtitleText(ctx, sub, 4))
            binding.listContainer.addView(card)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
