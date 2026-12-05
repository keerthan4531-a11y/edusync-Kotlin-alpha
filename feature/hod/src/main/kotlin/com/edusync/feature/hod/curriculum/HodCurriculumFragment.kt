package com.edusync.feature.hod.curriculum

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.databinding.FragmentHodListBinding

class HodCurriculumFragment : Fragment() {

    private var _binding: FragmentHodListBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: Int = 0 // 0=Courses, 1=Syllabus, 2=Calendar, 3=Assignments, 4=Structure
    private var searchQuery: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHodListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvTitle.text = "Curriculum Management"
        binding.tvSubtitle.text = "Courses, syllabus tracker, academic calendar & faculty load"
        binding.filterScroll.visibility = View.VISIBLE
        binding.btnAction.visibility = View.VISIBLE
        syncActionButton()
        binding.btnAction.setOnClickListener {
            if (selectedTab == 2) showAddCalendarEventDialog() else showAddCourseDialog()
        }

        HodUiHelpers.bindHeaderSearch(
            btnSearch = binding.btnSearch,
            etSearch = binding.etSearch,
            hint = "Search courses, syllabus, events or faculty..."
        ) { query ->
            searchQuery = query
            renderContent()
        }

        binding.btnBack.visibility = View.GONE
        renderTabs()
        renderContent()
    }

    private fun renderTabs() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("Courses", "Syllabus", "Calendar", "Assignments", "Structure").forEachIndexed { idx, label ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, label, selected = idx == selectedTab) {
                    selectedTab = idx
                    syncActionButton()
                    renderTabs()
                    renderContent()
                }
            )
        }
    }

    private fun syncActionButton() {
        binding.btnAction.text = if (selectedTab == 2) "+ Add Event" else "+ Add Course"
    }

    private fun renderContent() {
        val ctx = requireContext()
        binding.listContainer.removeAllViews()
        when (selectedTab) {
            0 -> {
                val filtered = HodRepository.courses().filter { c ->
                    searchQuery.isEmpty() ||
                        c.code.contains(searchQuery, ignoreCase = true) ||
                        c.title.contains(searchQuery, ignoreCase = true) ||
                        c.faculty.contains(searchQuery, ignoreCase = true) ||
                        c.type.contains(searchQuery, ignoreCase = true)
                }
                if (filtered.isEmpty()) {
                    binding.listContainer.addView(HodUiHelpers.subtitleText(ctx, "No courses match \"$searchQuery\"."))
                } else {
                    filtered.forEach { c ->
                        val card = HodUiHelpers.createGlassCard(ctx)
                        card.addView(HodUiHelpers.titleText(ctx, "${c.code} — ${c.title}", 15f))
                        card.addView(HodUiHelpers.subtitleText(ctx, "${c.type}  •  ${c.credits} Credits  •  Year ${c.year}, Sem ${c.sem}", 2))
                        card.addView(HodUiHelpers.subtitleText(ctx, "Faculty: ${c.faculty}  •  Status: ${c.status}", 6))
                        binding.listContainer.addView(card)
                    }
                }
            }
            1 -> {
                val (done, total) = HodRepository.syllabusProgress()
                val pct = if (total > 0) (done * 100) / total else 0
                val summary = HodUiHelpers.createGlassCard(ctx)
                summary.addView(
                    HodUiHelpers.progressRow(
                        ctx,
                        "Department Syllabus Completion",
                        "$done / $total ($pct%)",
                        pct,
                        DesignR.color.stage_3_color
                    )
                )
                binding.listContainer.addView(summary)

                val filteredSyllabus = HodRepository.syllabus().filter { s ->
                    searchQuery.isEmpty() ||
                        s.course.contains(searchQuery, ignoreCase = true) ||
                        s.topic.contains(searchQuery, ignoreCase = true) ||
                        s.status.contains(searchQuery, ignoreCase = true) ||
                        "Week ${s.week}".contains(searchQuery, ignoreCase = true)
                }
                if (filteredSyllabus.isEmpty()) {
                    binding.listContainer.addView(HodUiHelpers.subtitleText(ctx, "No syllabus topics match \"$searchQuery\"."))
                }
                filteredSyllabus.forEach { s ->
                    val statusColor = when (s.status) {
                        "Completed" -> DesignR.color.stage_3_color
                        "In Progress" -> DesignR.color.edusync_accent
                        else -> DesignR.color.stage_2_color
                    }
                    val card = HodUiHelpers.createGlassCard(ctx).apply {
                        setOnClickListener {
                            val next = HodRepository.cycleSyllabusStatus(s.course, s.week)
                            renderContent()
                            GlassToast.show(ctx, "${s.course} Week ${s.week}: $next")
                        }
                    }
                    card.addView(HodUiHelpers.statusChip(ctx, s.status, statusColor))
                    card.addView(HodUiHelpers.titleText(ctx, "${s.course} • Week ${s.week}", 15f))
                    card.addView(HodUiHelpers.subtitleText(ctx, s.topic, 4))
                    card.addView(HodUiHelpers.subtitleText(ctx, "Tap to update status", 4))
                    binding.listContainer.addView(card)
                }
            }
            2 -> {
                val events = HodRepository.calendarEvents().filter { ev ->
                    searchQuery.isEmpty() ||
                        ev.date.contains(searchQuery, ignoreCase = true) ||
                        ev.title.contains(searchQuery, ignoreCase = true) ||
                        ev.type.contains(searchQuery, ignoreCase = true)
                }
                if (events.isEmpty()) {
                    val emptyMsg = if (searchQuery.isEmpty()) "No upcoming calendar events." else "No calendar events match \"$searchQuery\"."
                    binding.listContainer.addView(HodUiHelpers.subtitleText(ctx, emptyMsg))
                } else {
                    events.forEach { ev ->
                        val card = HodUiHelpers.createGlassCard(ctx).apply {
                            setOnClickListener {
                                HodUiHelpers.showChoiceSheet(
                                    context = ctx,
                                    title = "Remove Calendar Event?",
                                    subtitle = "${ev.date} — ${ev.title}",
                                    options = listOf("Remove Event" to "Delete from department calendar"),
                                    destructiveIndex = 0
                                ) {
                                    HodRepository.removeCalendarEvent(ev.date, ev.title)
                                    renderContent()
                                    GlassToast.show(ctx, "Removed ${ev.title}")
                                }
                            }
                        }
                        card.addView(HodUiHelpers.titleText(ctx, "${ev.date} — ${ev.title}", 15f))
                        card.addView(HodUiHelpers.subtitleText(ctx, "Category: ${ev.type}  •  Tap to remove", 4))
                        binding.listContainer.addView(card)
                    }
                }
            }
            3 -> {
                val filteredAssignments = HodRepository.courses().filter { c ->
                    searchQuery.isEmpty() ||
                        c.faculty.contains(searchQuery, ignoreCase = true) ||
                        c.code.contains(searchQuery, ignoreCase = true) ||
                        c.title.contains(searchQuery, ignoreCase = true)
                }
                if (filteredAssignments.isEmpty()) {
                    binding.listContainer.addView(HodUiHelpers.subtitleText(ctx, "No course assignments match \"$searchQuery\"."))
                } else {
                    filteredAssignments.forEach { c ->
                        val card = HodUiHelpers.createGlassCard(ctx)
                        card.addView(HodUiHelpers.titleText(ctx, c.faculty, 15f))
                        card.addView(HodUiHelpers.subtitleText(ctx, "Course: ${c.code} (${c.title})  •  ${c.credits} hrs/week", 4))
                        binding.listContainer.addView(card)
                    }
                }
            }
            else -> {
                val years = listOf(
                    "1st Year (Sem 1-2)" to "Core Programming, Discrete Math, Digital Logic",
                    "2nd Year (Sem 3-4)" to "Data Structures, DBMS, OS, Computer Architecture",
                    "3rd Year (Sem 5-6)" to "Machine Learning, Computer Networks, Compiler Design",
                    "4th Year (Sem 7-8)" to "AI Electives, Cloud Computing, Capstone Project"
                ).filter { (yr, desc) ->
                    searchQuery.isEmpty() ||
                        yr.contains(searchQuery, ignoreCase = true) ||
                        desc.contains(searchQuery, ignoreCase = true)
                }
                if (years.isEmpty()) {
                    binding.listContainer.addView(HodUiHelpers.subtitleText(ctx, "No curriculum structure matches \"$searchQuery\"."))
                } else {
                    years.forEach { (yr, desc) ->
                        val card = HodUiHelpers.createGlassCard(ctx)
                        card.addView(HodUiHelpers.titleText(ctx, yr, 15f))
                        card.addView(HodUiHelpers.subtitleText(ctx, desc, 4))
                        binding.listContainer.addView(card)
                    }
                }
            }
        }
        HodUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun showAddCalendarEventDialog() {
        val ctx = requireContext()
        HodUiHelpers.showFormSheet(
            context = ctx,
            title = "Add Calendar Event",
            subtitle = "Schedule an academic milestone or exam",
            confirmLabel = "Add Event",
            fields = listOf(
                HodUiHelpers.ModalField.Text("date", "Date", "e.g., Oct 12"),
                HodUiHelpers.ModalField.Text("title", "Event Title", "e.g., Capstone Review"),
                HodUiHelpers.ModalField.Options(
                    key = "type",
                    label = "Event Category",
                    options = listOf("Academic", "Examination", "Workshop", "Holiday")
                )
            )
        ) { values ->
            val date = values["date"].orEmpty()
            val title = values["title"].orEmpty()
            val type = values["type"].orEmpty().ifEmpty { "Academic" }
            if (date.isEmpty() || title.isEmpty()) {
                GlassToast.show(ctx, "Date and event title are required")
                return@showFormSheet false
            }
            HodRepository.addCalendarEvent(date, title, type)
            renderContent()
            GlassToast.show(ctx, "Added $title")
            true
        }
    }

    private fun showAddCourseDialog() {
        val ctx = requireContext()
        HodUiHelpers.showFormSheet(
            context = ctx,
            title = "Add New Course",
            subtitle = "Assign a course into the curriculum catalog",
            confirmLabel = "Add Course",
            fields = listOf(
                HodUiHelpers.ModalField.Text("code", "Course Code", "e.g., CS502"),
                HodUiHelpers.ModalField.Text("title", "Course Title", "e.g., Deep Learning"),
                HodUiHelpers.ModalField.Options("type", "Course Type", listOf("Core", "Elective", "Lab")),
                HodUiHelpers.ModalField.Options("year", "Year", listOf("1", "2", "3", "4"), selectedIndex = 2),
                HodUiHelpers.ModalField.Text(
                    key = "credits",
                    label = "Credits",
                    hint = "1 - 10",
                    initialValue = "4",
                    inputType = InputType.TYPE_CLASS_NUMBER
                ),
                HodUiHelpers.ModalField.Text("faculty", "Assigned Faculty", "e.g., Dr. Meera Nair")
            )
        ) { values ->
            val code = values["code"].orEmpty().uppercase()
            val title = values["title"].orEmpty()
            val type = values["type"].orEmpty().ifEmpty { "Core" }
            val year = values["year"].orEmpty().toIntOrNull() ?: 3
            val sem = (year * 2) - 1
            val credits = values["credits"].orEmpty().toIntOrNull() ?: 4
            val faculty = values["faculty"].orEmpty().ifEmpty { "Unassigned" }
            if (code.isEmpty() || title.isEmpty()) {
                GlassToast.show(ctx, "Course code and title are required")
                return@showFormSheet false
            }
            if (!HodRepository.addCourse(code, title, credits, type, faculty, year = year, sem = sem)) {
                GlassToast.show(ctx, "Course code $code already exists")
                return@showFormSheet false
            }
            selectedTab = 0
            syncActionButton()
            renderTabs()
            renderContent()
            GlassToast.show(ctx, "Added $code")
            true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
