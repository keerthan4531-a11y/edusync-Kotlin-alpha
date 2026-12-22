package com.edusync.feature.hod.curriculum

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.edusync.core.data.HodRepository
import com.edusync.core.data.remote.ClassroomMgmtRemoteApi
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.designsystem.R as DesignR
import com.edusync.core.designsystem.UIengine.GlassOptionPickerBottomSheet
import com.edusync.core.model.HodCalendarEvent
import com.edusync.core.model.HodClassroomItem
import com.edusync.core.model.HodCourse
import com.edusync.core.model.HodSyllabusTopic
import com.edusync.feature.hod.common.HodUiHelpers
import com.edusync.feature.hod.common.HodUiLogic
import com.edusync.feature.hod.databinding.FragmentHodListBinding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class HodCurriculumFragment : Fragment() {

    private var _binding: FragmentHodListBinding? = null
    private val binding get() = _binding!!

    private var selectedTab: Int = 0 // 0=Courses, 1=Syllabus, 2=Calendar, 3=Assignments, 4=Structure, 5=Classrooms
    private var searchQuery: String = ""
    private var hodClassrooms: List<HodClassroomItem> = emptyList()

    private data class CurriculumState(
        val courses: List<HodCourse>,
        val syllabus: List<HodSyllabusTopic>,
        val calendar: List<HodCalendarEvent>
    )

    private var latestState = CurriculumState(
        courses = HodRepository.courses(),
        syllabus = HodRepository.syllabus(),
        calendar = HodRepository.calendarEvents()
    )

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
            when (selectedTab) {
                2 -> showAddCalendarEventDialog()
                5 -> exportHodClassroomsCsv()
                else -> showAddCourseDialog()
            }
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

        HodUiHelpers.bindPullToRefresh(binding.ptrList) {
            HodRepository.refreshFromSync()
        }

        renderTabs()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    HodRepository.coursesState,
                    HodRepository.syllabusState,
                    HodRepository.calendarState
                ) { courses, syllabus, calendar ->
                    CurriculumState(courses, syllabus, calendar)
                }.collect { state ->
                    latestState = state
                    renderContent()
                }
            }
        }
    }

    private fun renderTabs() {
        val ctx = requireContext()
        binding.filterContainer.removeAllViews()
        listOf("Courses", "Syllabus", "Calendar", "Assignments", "Structure", "Classrooms").forEachIndexed { idx, label ->
            binding.filterContainer.addView(
                HodUiHelpers.createPill(ctx, label, selected = idx == selectedTab) {
                    selectedTab = idx
                    syncActionButton()
                    renderTabs()
                    if (idx == 5) fetchHodClassrooms()
                    renderContent()
                }
            )
        }
    }

    private fun syncActionButton() {
        binding.btnAction.text = when (selectedTab) {
            2 -> "+ Add Event"
            5 -> "Export CSV"
            else -> "+ Add Course"
        }
    }

    private fun fetchHodClassrooms() {
        if (!EduSyncApiClient.hasToken()) return
        viewLifecycleOwner.lifecycleScope.launch {
            ClassroomMgmtRemoteApi.hodListClassrooms().onSuccess { list ->
                hodClassrooms = list
                if (_binding != null && selectedTab == 5) renderContent()
            }.onFailure { err ->
                if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Failed to load classrooms")
            }
        }
    }

    private fun exportHodClassroomsCsv() {
        if (hodClassrooms.isEmpty()) {
            GlassToast.show(requireContext(), "No classrooms to export")
            return
        }
        val csv = buildString {
            appendLine("Code,Name,Department,Semester,Faculty,Students,Assignments,Pending Grading,Archived,Duplicate Flag")
            hodClassrooms.forEach { c ->
                appendLine("\"${c.code}\",\"${c.name}\",\"${c.department}\",\"${c.semester}\",\"${c.facultyName}\",${c.studentCount},${c.assignmentCount},${c.pendingGradingCount},${c.archived},${c.isDuplicateName}")
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Department Classrooms Report")
            putExtra(Intent.EXTRA_TEXT, csv)
        }
        startActivity(Intent.createChooser(intent, "Export Classrooms CSV"))
    }

    private fun renderContent() {
        if (_binding == null) return
        val ctx = requireContext()
        binding.listContainer.removeAllViews()
        var isEmpty = false
        var emptyBadge = "CURRICULUM"
        var emptyTitle = "Nothing to Show"
        var emptySub = "No items match \"$searchQuery\"."

        when (selectedTab) {
            0 -> {
                val filtered = HodUiLogic.filterCourses(latestState.courses, searchQuery)
                isEmpty = filtered.isEmpty()
                emptyBadge = "COURSES"
                emptyTitle = "No Courses Found"
                emptySub = if (searchQuery.isEmpty()) "Add a course to populate the catalog." else "No courses match \"$searchQuery\"."
                filtered.forEach { c ->
                    val statusColor = if (c.status.equals("Active", ignoreCase = true)) {
                        DesignR.color.stage_3_color
                    } else {
                        DesignR.color.stage_4_color
                    }
                    val card = HodUiHelpers.createGlassCard(ctx).apply {
                        setOnClickListener { showEditCourseDialog(c) }
                    }
                    card.addView(HodUiHelpers.statusChip(ctx, "${c.status} · ${c.type}", statusColor))
                    card.addView(HodUiHelpers.titleText(ctx, "${c.code} — ${c.title}", 15f))
                    card.addView(
                        HodUiHelpers.subtitleText(
                            ctx,
                            "${c.credits} Credits  •  Year ${c.year}, Sem ${c.sem}",
                            3
                        )
                    )
                    card.addView(
                        HodUiHelpers.subtitleText(
                            ctx,
                            "Faculty: ${c.faculty}  •  Tap to assign faculty or toggle status",
                            5
                        )
                    )
                    binding.listContainer.addView(card)
                }
            }
            1 -> {
                val done = latestState.syllabus.count { it.status == "Completed" }
                val total = latestState.syllabus.size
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

                val filteredSyllabus = HodUiLogic.filterSyllabus(latestState.syllabus, searchQuery)
                isEmpty = filteredSyllabus.isEmpty()
                emptyBadge = "SYLLABUS"
                emptyTitle = "No Topics Match"
                emptySub = "No syllabus topics match \"$searchQuery\"."
                filteredSyllabus.forEach { s ->
                    val statusColor = when (s.status) {
                        "Completed" -> DesignR.color.stage_3_color
                        "In Progress" -> DesignR.color.edusync_accent
                        else -> DesignR.color.stage_2_color
                    }
                    val card = HodUiHelpers.createGlassCard(ctx).apply {
                        setOnClickListener {
                            val next = HodRepository.cycleSyllabusStatus(s.course, s.week)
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
                val events = HodUiLogic.filterCalendar(latestState.calendar, searchQuery)
                isEmpty = events.isEmpty()
                emptyBadge = "CALENDAR"
                emptyTitle = "No Calendar Events"
                emptySub = if (searchQuery.isEmpty()) "No upcoming calendar events scheduled." else "No calendar events match \"$searchQuery\"."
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
                                GlassToast.show(ctx, "Removed ${ev.title}")
                            }
                        }
                    }
                    card.addView(HodUiHelpers.titleText(ctx, "${ev.date} — ${ev.title}", 15f))
                    card.addView(HodUiHelpers.subtitleText(ctx, "Category: ${ev.type}  •  Tap to remove", 4))
                    binding.listContainer.addView(card)
                }
            }
            3 -> {
                val filteredAssignments = HodUiLogic.filterCourses(latestState.courses, searchQuery)
                isEmpty = filteredAssignments.isEmpty()
                emptyBadge = "FACULTY LOAD"
                emptyTitle = "No Course Assignments"
                emptySub = "No course assignments match \"$searchQuery\"."
                filteredAssignments.forEach { c ->
                    val statusColor = if (c.faculty.equals("Unassigned", ignoreCase = true)) {
                        DesignR.color.stage_4_color
                    } else {
                        DesignR.color.edusync_accent
                    }
                    val card = HodUiHelpers.createGlassCard(ctx).apply {
                        setOnClickListener { showEditCourseDialog(c) }
                    }
                    card.addView(HodUiHelpers.statusChip(ctx, "${c.status} · ${c.credits} hrs/wk", statusColor))
                    card.addView(HodUiHelpers.titleText(ctx, c.faculty, 15f))
                    card.addView(
                        HodUiHelpers.subtitleText(
                            ctx,
                            "Course: ${c.code} (${c.title})  •  Tap to reassign faculty",
                            4
                        )
                    )
                    binding.listContainer.addView(card)
                }
            }
            5 -> {
                val filtered = hodClassrooms.filter { c ->
                    searchQuery.isEmpty() ||
                        c.name.contains(searchQuery, ignoreCase = true) ||
                        c.code.contains(searchQuery, ignoreCase = true) ||
                        c.department.contains(searchQuery, ignoreCase = true) ||
                        c.facultyName.contains(searchQuery, ignoreCase = true) ||
                        c.semester.contains(searchQuery, ignoreCase = true)
                }
                isEmpty = filtered.isEmpty()
                emptyBadge = "CLASSROOMS"
                emptyTitle = "No Department Classrooms"
                emptySub = if (!EduSyncApiClient.hasToken()) "Sign in as HOD to audit live classrooms." else "No classrooms match your search."
                filtered.forEach { c ->
                    val card = HodUiHelpers.createGlassCard(ctx).apply {
                        setOnClickListener { showHodClassroomActions(c) }
                    }
                    val (badge, chipColor) = when {
                        c.archived -> "ARCHIVED" to DesignR.color.mobile_color_on_surface_secondary
                        c.isDuplicateName -> "DUPLICATE" to DesignR.color.color_danger_action
                        c.studentCount == 0 -> "EMPTY" to DesignR.color.xp_gold
                        else -> "ACTIVE" to DesignR.color.stage_3_color
                    }
                    card.addView(HodUiHelpers.statusChip(ctx, badge, chipColor))
                    card.addView(HodUiHelpers.titleText(ctx, "${c.name}  (${c.code})", 15f))
                    val deptSem = listOfNotNull(
                        c.department.takeIf { it.isNotBlank() },
                        c.semester.takeIf { it.isNotBlank() }
                    ).joinToString("  •  ")
                    if (deptSem.isNotBlank()) card.addView(HodUiHelpers.subtitleText(ctx, deptSem, 3))
                    val stuLbl = if (c.studentCount == 1) "Student" else "Students"
                    card.addView(
                        HodUiHelpers.subtitleText(
                            ctx,
                            "Faculty: ${c.facultyName}  •  ${c.studentCount} $stuLbl  •  ${c.assignmentCount} Tasks  •  ${c.pendingGradingCount} Pending",
                            4
                        )
                    )
                    binding.listContainer.addView(card)
                }
            }
            else -> {
                val years = HodUiLogic.buildStructureByYear(latestState.courses, searchQuery)
                isEmpty = years.isEmpty()
                emptyBadge = "STRUCTURE"
                emptyTitle = "No Structure Match"
                emptySub = "No year structure matches \"$searchQuery\"."
                years.forEach { yr ->
                    val card = HodUiHelpers.createGlassCard(ctx)
                    val chipColor = if (yr.pendingCount > 0) DesignR.color.stage_4_color else DesignR.color.stage_3_color
                    card.addView(
                        HodUiHelpers.statusChip(
                            ctx,
                            "${yr.courses.size} Courses · ${yr.totalCredits} Credits",
                            chipColor
                        )
                    )
                    card.addView(HodUiHelpers.titleText(ctx, yr.title, 15f))
                    card.addView(HodUiHelpers.subtitleText(ctx, yr.summaryLine, 4))
                    if (yr.pendingCount > 0) {
                        card.addView(
                            HodUiHelpers.subtitleText(
                                ctx,
                                "${yr.pendingCount} pending/unassigned — switch to Courses to assign",
                                4
                            )
                        )
                    }
                    binding.listContainer.addView(card)
                }
            }
        }

        HodUiHelpers.updateEmptyState(
            emptyView = binding.emptyListState,
            isEmpty = isEmpty,
            badge = emptyBadge,
            title = emptyTitle,
            subtitle = emptySub,
            actionLabel = if (searchQuery.isNotEmpty()) "Clear Search" else if (selectedTab == 2) "+ Add Event" else "+ Add Course"
        ) {
            if (searchQuery.isNotEmpty()) {
                searchQuery = ""
                binding.etSearch.setText("")
                renderContent()
            } else if (selectedTab == 2) {
                showAddCalendarEventDialog()
            } else {
                showAddCourseDialog()
            }
        }
        HodUiHelpers.applyLuxuryMaterial(binding.listContainer)
    }

    private fun showHodClassroomActions(c: HodClassroomItem) {
        val archiveLabel = if (c.archived) "Restore Class" else "Archive Class"
        GlassOptionPickerBottomSheet.show(
            fragmentManager = parentFragmentManager,
            title = "${c.name} (${c.code})",
            options = listOf("Reassign Faculty", archiveLabel),
            selectedIndex = -1
        ) { idx, _ ->
            if (idx == 0) {
                val facultyList = HodRepository.faculty()
                if (facultyList.isEmpty()) {
                    GlassToast.show(requireContext(), "No faculty directory loaded")
                    return@show
                }
                GlassOptionPickerBottomSheet.show(
                    fragmentManager = parentFragmentManager,
                    title = "Select New Faculty",
                    options = facultyList.map { "${it.name} (${it.email})" },
                    selectedIndex = -1
                ) { fIdx, _ ->
                    val target = facultyList[fIdx]
                    viewLifecycleOwner.lifecycleScope.launch {
                        ClassroomMgmtRemoteApi.hodReassignFaculty(c.id, target.id).onSuccess {
                            fetchHodClassrooms()
                            if (isAdded) GlassToast.show(requireContext(), "Reassigned to ${target.name}")
                        }.onFailure { err ->
                            if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Reassign failed")
                        }
                    }
                }
            } else {
                val nextArchived = !c.archived
                viewLifecycleOwner.lifecycleScope.launch {
                    ClassroomMgmtRemoteApi.hodSetArchived(c.id, nextArchived).onSuccess {
                        fetchHodClassrooms()
                        if (isAdded) GlassToast.show(requireContext(), if (nextArchived) "Class archived" else "Class restored")
                    }.onFailure { err ->
                        if (isAdded) GlassToast.show(requireContext(), err.message?.substringAfter(": ") ?: "Action failed")
                    }
                }
            }
        }
    }

    private fun showEditCourseDialog(course: HodCourse) {
        val ctx = requireContext()
        val facultyOptions = buildList {
            addAll(HodRepository.faculty().map { it.name })
            if (!contains(course.faculty)) add(course.faculty)
            if (!contains("Unassigned")) add("Unassigned")
        }
        val selectedFacIdx = facultyOptions.indexOfFirst {
            it.equals(course.faculty, ignoreCase = true)
        }.coerceAtLeast(0)
        val statusOptions = listOf("Active", "Pending")
        val selectedStatusIdx = statusOptions.indexOfFirst {
            it.equals(course.status, ignoreCase = true)
        }.coerceAtLeast(0)

        HodUiHelpers.showFormSheet(
            context = ctx,
            title = "${course.code} — ${course.title}",
            subtitle = "Assign faculty & manage course activation status",
            confirmLabel = "Save Assignment",
            fields = listOf(
                HodUiHelpers.ModalField.Options("faculty", "Assigned Faculty", facultyOptions, selectedFacIdx),
                HodUiHelpers.ModalField.Options("status", "Course Status", statusOptions, selectedStatusIdx)
            )
        ) { values ->
            val chosenFaculty = values["faculty"].orEmpty().ifEmpty { course.faculty }
            val chosenStatus = values["status"].orEmpty().ifEmpty { course.status }
            if (chosenStatus.equals("Active", ignoreCase = true) &&
                chosenFaculty.equals("Unassigned", ignoreCase = true)
            ) {
                GlassToast.show(ctx, "Assign a faculty member before activating ${course.code}")
                return@showFormSheet false
            }
            HodRepository.assignCourseFacultyAndStatus(course.code, chosenFaculty, chosenStatus)
            GlassToast.show(ctx, "${course.code}: $chosenFaculty ($chosenStatus)")
            true
        }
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
            GlassToast.show(ctx, "Added $code")
            true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
