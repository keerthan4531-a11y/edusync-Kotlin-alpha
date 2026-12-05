package com.edusync.core.data

import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.ApprovalStatus
import com.edusync.core.model.HodApprovalItem
import com.edusync.core.model.HodCalendarEvent
import com.edusync.core.model.HodCourse
import com.edusync.core.model.HodDepartmentSettings
import com.edusync.core.model.HodFacultyMember
import com.edusync.core.model.HodReportItem
import com.edusync.core.model.HodResourceItem
import com.edusync.core.model.HodSyllabusTopic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

object HodRepository {

    private var saveStore: ((String) -> Unit)? = null

    private fun seedFaculty() = listOf(
        HodFacultyMember("hf1", "Dr. Priya Sharma", "priya.sharma@edusync.edu", "Active", 3, 142, 12, 4.8, 84),
        HodFacultyMember("hf2", "Dr. Arun Kumar", "arun.kumar@edusync.edu", "Active", 2, 98, 8, 4.5, 76),
        HodFacultyMember("hf3", "Dr. Meera Nair", "meera.nair@edusync.edu", "Active", 3, 130, 14, 4.9, 88),
        HodFacultyMember("hf4", "Dr. Rajan Pillai", "rajan.pillai@edusync.edu", "On Leave", 4, 160, 10, 4.3, 92),
        HodFacultyMember("hf5", "Dr. Sunita Rao", "sunita.rao@edusync.edu", "Active", 2, 85, 6, 4.6, 68)
    )

    private fun seedApprovals() = listOf(
        HodApprovalItem("ha1", "Request to Create ML Community", "Faculty Community", "Dr. Meera Nair", ApprovalPriority.URGENT, ApprovalStatus.PENDING, "Jul 18, 2025", "Jul 20, 2025", "Inter-departmental Machine Learning research community."),
        HodApprovalItem("ha2", "Leave Application — 3 Days", "Faculty Leave", "Dr. Arun Kumar", ApprovalPriority.HIGH, ApprovalStatus.PENDING, "Jul 17, 2025", "Jul 21, 2025", "Medical leave Jul 22-24; classes covered by Dr. Priya Sharma."),
        HodApprovalItem("ha3", "20 Additional Laptops for Lab 102", "Resource Request", "Dr. Rajan Pillai", ApprovalPriority.HIGH, ApprovalStatus.PENDING, "Jul 16, 2025", "Jul 25, 2025", "Upgrade Lab 102 workstations with Core i7 systems."),
        HodApprovalItem("ha4", "Q3 Budget Allocation — Research", "Budget Allocation", "Dr. Priya Sharma", ApprovalPriority.MEDIUM, ApprovalStatus.PENDING, "Jul 15, 2025", "Jul 28, 2025", "Research conference & publication grants for Q3."),
        HodApprovalItem("ha5", "Syllabus Update — CS401", "Curriculum Change", "Dr. Meera Nair", ApprovalPriority.MEDIUM, ApprovalStatus.APPROVED, "Jul 10, 2025", "Jul 15, 2025", "Added 2 new modules on Large Language Models."),
        HodApprovalItem("ha6", "Grade Appeal — 2024CS112", "Student Request", "Student Affairs", ApprovalPriority.MEDIUM, ApprovalStatus.REJECTED, "Jul 05, 2025", "Jul 12, 2025", "Internal marks appeal for CS302.")
    )

    private fun seedCourses() = listOf(
        HodCourse("CS301", "Data Structures & Algorithms", 4, 2, 3, "Core", "Dr. Priya Sharma", "Active"),
        HodCourse("CS302", "Database Management Systems", 3, 2, 3, "Core", "Dr. Arun Kumar", "Active"),
        HodCourse("CS401", "Machine Learning", 4, 3, 5, "Elective", "Dr. Meera Nair", "Active"),
        HodCourse("CS402", "Computer Networks", 3, 3, 5, "Core", "Dr. Rajan Pillai", "Active"),
        HodCourse("CS501", "Artificial Intelligence", 4, 4, 7, "Elective", "Unassigned", "Pending"),
        HodCourse("CS101L", "Programming Lab", 2, 1, 1, "Lab", "Dr. Sunita Rao", "Active")
    )

    private fun seedSyllabus() = listOf(
        HodSyllabusTopic("CS301", 1, "Arrays, Linked Lists & Asymptotic Analysis", "Completed"),
        HodSyllabusTopic("CS301", 2, "Stacks, Queues & Applications", "Completed"),
        HodSyllabusTopic("CS301", 3, "Binary Trees, BST & AVL Trees", "In Progress"),
        HodSyllabusTopic("CS302", 1, "DBMS Architecture & ER Diagrams", "Completed"),
        HodSyllabusTopic("CS302", 2, "Relational Algebra & SQL Queries", "Completed"),
        HodSyllabusTopic("CS302", 3, "Normalization: 1NF, 2NF, 3NF, BCNF", "Upcoming")
    )

    private fun seedCalendar() = listOf(
        HodCalendarEvent("Jul 15", "Mid-Semester Exams Begin", "Examination"),
        HodCalendarEvent("Jul 22", "Project Submission Deadline", "Academic"),
        HodCalendarEvent("Aug 05", "Summer Break", "Holiday"),
        HodCalendarEvent("Sep 01", "Semester End Exams", "Examination"),
        HodCalendarEvent("Sep 10", "AI & LLM Dept Workshop", "Workshop")
    )

    private fun seedReports() = listOf(
        HodReportItem("hr1", "Monthly Attendance Report", "Attendance", "Dr. Priya Sharma", "Jul 18, 2025", "PDF", "2.4 MB", "Generated"),
        HodReportItem("hr2", "Semester Results Analysis", "Academic", "Dr. Arun Kumar", "Jul 15, 2025", "Excel", "5.1 MB", "Generated"),
        HodReportItem("hr3", "Faculty Performance Q2", "Faculty", "System Auto", "Jul 01, 2025", "PDF", "1.8 MB", "Generated"),
        HodReportItem("hr4", "Lab Equipment Utilization", "Resource", "Dr. Rajan Pillai", "Jun 28, 2025", "CSV", "850 KB", "Generated"),
        HodReportItem("hr5", "Q3 Budget Forecast", "Financial", "Dr. Priya Sharma", "Pending", "Excel", "-", "Scheduled"),
        HodReportItem("hr6", "Weekly Student At-Risk", "Academic", "System Auto", "Pending", "JSON", "-", "Pending")
    )

    private fun seedResources() = listOf(
        HodResourceItem("res1", "Dell OptiPlex 7090", "Core i7, 16GB RAM", "DOP-2023-001", "Computers", "Lab 101", "Available", "Jul 01, 2025"),
        HodResourceItem("res2", "Dell OptiPlex 7090", "Core i7, 16GB RAM", "DOP-2023-002", "Computers", "Lab 101", "In Use", "Jul 01, 2025"),
        HodResourceItem("res3", "Cisco Catalyst 9300", "48-port PoE+", "CS-9300-112", "Networking", "Server Room", "Available", "Jun 15, 2025"),
        HodResourceItem("res4", "NVIDIA Jetson Nano", "Developer Kit V3", "NV-JN-405", "Lab Equipment", "AI Lab", "Maintenance", "Jul 10, 2025"),
        HodResourceItem("res5", "Epson EB-X41", "XGA Projector", "EP-PR-882", "Other", "Room 302", "Available", "May 20, 2025")
    )

    private val _faculty = seedFaculty().toMutableList()
    private val _approvals = seedApprovals().toMutableList()
    private val _courses = seedCourses().toMutableList()
    private val _syllabus = seedSyllabus().toMutableList()
    private val _calendar = seedCalendar().toMutableList()
    private val _reports = seedReports().toMutableList()
    private val _resources = seedResources().toMutableList()

    private val _facultyState = MutableStateFlow(_faculty.toList())
    val facultyState: StateFlow<List<HodFacultyMember>> = _facultyState.asStateFlow()

    private val _approvalsState = MutableStateFlow(_approvals.toList())
    val approvalsState: StateFlow<List<HodApprovalItem>> = _approvalsState.asStateFlow()

    private val _coursesState = MutableStateFlow(_courses.toList())
    val coursesState: StateFlow<List<HodCourse>> = _coursesState.asStateFlow()

    private val _reportsState = MutableStateFlow(_reports.toList())
    val reportsState: StateFlow<List<HodReportItem>> = _reportsState.asStateFlow()

    private val _resourcesState = MutableStateFlow(_resources.toList())
    val resourcesState: StateFlow<List<HodResourceItem>> = _resourcesState.asStateFlow()

    private val _syllabusState = MutableStateFlow(_syllabus.toList())
    val syllabusState: StateFlow<List<HodSyllabusTopic>> = _syllabusState.asStateFlow()

    private val _calendarState = MutableStateFlow(_calendar.toList())
    val calendarState: StateFlow<List<HodCalendarEvent>> = _calendarState.asStateFlow()

    private val _settingsState = MutableStateFlow(HodDepartmentSettings())
    val settingsState: StateFlow<HodDepartmentSettings> = _settingsState.asStateFlow()

    val settings: HodDepartmentSettings get() = _settingsState.value

    private val emailRegex = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun isValidEmail(email: String): Boolean = emailRegex.matches(email.trim())

    fun sanitizeInstitutionalEmail(name: String): String {
        val local = name.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), ".")
            .trim('.')
            .ifEmpty { "faculty" }
        return "$local@edusync.edu"
    }

    fun normalizeReportFormat(raw: String): String = when (raw.trim().uppercase(Locale.US)) {
        "EXCEL", "XLSX", "XLS" -> "Excel"
        "CSV" -> "CSV"
        "JSON" -> "JSON"
        else -> "PDF"
    }

    /** Connects an external persistence provider and restores any saved state snapshot. */
    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val snapshot = runCatching { load() }.getOrNull()
        if (!snapshot.isNullOrBlank()) {
            restoreState(snapshot)
        }
    }

    /** Restores default seed records; primarily used for tests or clean resets. */
    @Synchronized
    fun resetAllToSeed(clearStore: Boolean = false) {
        _faculty.apply { clear(); addAll(seedFaculty()) }
        _approvals.apply { clear(); addAll(seedApprovals()) }
        _courses.apply { clear(); addAll(seedCourses()) }
        _syllabus.apply { clear(); addAll(seedSyllabus()) }
        _calendar.apply { clear(); addAll(seedCalendar()) }
        _reports.apply { clear(); addAll(seedReports()) }
        _resources.apply { clear(); addAll(seedResources()) }
        _settingsState.value = HodDepartmentSettings()
        emitAll()
        if (clearStore) saveStore = null else persist()
    }

    fun faculty(): List<HodFacultyMember> = _facultyState.value

    @Synchronized
    fun addFaculty(name: String, email: String): Boolean {
        val cleanName = name.trim()
        val cleanEmail = email.trim().lowercase(Locale.US)
        if (cleanName.isEmpty() || !isValidEmail(cleanEmail)) return false
        if (_faculty.any { it.email.equals(cleanEmail, ignoreCase = true) }) return false
        _faculty.add(
            0,
            HodFacultyMember(
                id = "hf_${System.currentTimeMillis()}_${_faculty.size}",
                name = cleanName,
                email = cleanEmail,
                status = "Active",
                classesCount = 0,
                studentsCount = 0,
                assignmentsCount = 0,
                rating = 4.5,
                workloadPercent = 40
            )
        )
        _facultyState.value = _faculty.toList()
        persist()
        return true
    }

    @Synchronized
    fun updateFacultyStatusAndWorkload(id: String, status: String, workloadPercent: Int) {
        val idx = _faculty.indexOfFirst { it.id == id }
        if (idx >= 0) {
            _faculty[idx] = _faculty[idx].copy(
                status = status,
                workloadPercent = workloadPercent.coerceIn(0, 100)
            )
            _facultyState.value = _faculty.toList()
            persist()
        }
    }

    fun approvals(): List<HodApprovalItem> = _approvalsState.value

    fun pendingApprovals(): List<HodApprovalItem> =
        approvals().filter { it.status == ApprovalStatus.PENDING }

    fun urgentApprovals(): List<HodApprovalItem> =
        pendingApprovals().sortedBy { it.priority.ordinal }

    @Synchronized
    fun updateApproval(id: String, status: ApprovalStatus) {
        val idx = _approvals.indexOfFirst { it.id == id }
        if (idx >= 0) {
            _approvals[idx] = _approvals[idx].copy(status = status)
            _approvalsState.value = _approvals.toList()
            persist()
        }
    }

    @Synchronized
    fun quickApproveAllPending(): Int {
        var count = 0
        _approvals.forEachIndexed { idx, item ->
            if (item.status == ApprovalStatus.PENDING) {
                _approvals[idx] = item.copy(status = ApprovalStatus.APPROVED)
                count++
            }
        }
        if (count > 0) {
            _approvalsState.value = _approvals.toList()
            persist()
        }
        return count
    }

    fun courses(): List<HodCourse> = _coursesState.value

    @Synchronized
    fun addCourse(
        code: String,
        title: String,
        credits: Int,
        type: String,
        faculty: String,
        year: Int = 3,
        sem: Int = 5
    ): Boolean {
        val cleanCode = code.trim().uppercase(Locale.US)
        val cleanTitle = title.trim()
        if (cleanCode.isEmpty() || cleanTitle.isEmpty()) return false
        if (_courses.any { it.code.equals(cleanCode, ignoreCase = true) }) return false
        _courses.add(
            0,
            HodCourse(
                code = cleanCode,
                title = cleanTitle,
                credits = credits.coerceIn(1, 10),
                year = year.coerceIn(1, 4),
                sem = sem.coerceIn(1, 8),
                type = type.trim().ifEmpty { "Core" },
                faculty = faculty.trim().ifEmpty { "Unassigned" },
                status = "Active"
            )
        )
        _coursesState.value = _courses.toList()
        persist()
        return true
    }

    fun syllabus(): List<HodSyllabusTopic> = _syllabusState.value

    fun syllabusProgress(): Pair<Int, Int> {
        val list = syllabus()
        return list.count { it.status == "Completed" } to list.size
    }

    @Synchronized
    fun cycleSyllabusStatus(course: String, week: Int): String {
        val idx = _syllabus.indexOfFirst { it.course == course && it.week == week }
        if (idx < 0) return ""
        val next = when (_syllabus[idx].status) {
            "Upcoming" -> "In Progress"
            "In Progress" -> "Completed"
            else -> "Upcoming"
        }
        _syllabus[idx] = _syllabus[idx].copy(status = next)
        _syllabusState.value = _syllabus.toList()
        persist()
        return next
    }

    fun calendarEvents(): List<HodCalendarEvent> = _calendarState.value

    @Synchronized
    fun addCalendarEvent(date: String, title: String, type: String): Boolean {
        val cleanDate = date.trim()
        val cleanTitle = title.trim()
        if (cleanDate.isEmpty() || cleanTitle.isEmpty()) return false
        _calendar.add(0, HodCalendarEvent(cleanDate, cleanTitle, type.trim().ifEmpty { "Academic" }))
        _calendarState.value = _calendar.toList()
        persist()
        return true
    }

    @Synchronized
    fun removeCalendarEvent(date: String, title: String): Boolean {
        val idx = _calendar.indexOfFirst { it.date == date && it.title == title }
        if (idx < 0) return false
        _calendar.removeAt(idx)
        _calendarState.value = _calendar.toList()
        persist()
        return true
    }

    fun reports(): List<HodReportItem> = _reportsState.value

    @Synchronized
    fun generateReport(title: String, type: String, format: String): Boolean {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return false
        _reports.add(
            0,
            HodReportItem(
                id = "hr_${System.currentTimeMillis()}_${_reports.size}",
                title = cleanTitle,
                type = type.trim().ifEmpty { "Academic" },
                author = "HOD Admin",
                date = "Just now",
                format = normalizeReportFormat(format),
                size = "1.4 MB",
                status = "Generated"
            )
        )
        _reportsState.value = _reports.toList()
        persist()
        return true
    }

    @Synchronized
    fun markReportGenerated(id: String): HodReportItem? {
        val idx = _reports.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val updated = _reports[idx].copy(
            status = "Generated",
            date = if (_reports[idx].date == "Pending") "Just now" else _reports[idx].date,
            size = if (_reports[idx].size == "-") "1.2 MB" else _reports[idx].size
        )
        _reports[idx] = updated
        _reportsState.value = _reports.toList()
        persist()
        return updated
    }

    fun resources(): List<HodResourceItem> = _resourcesState.value

    /** Available, In Use, Maintenance counts. */
    fun resourceStatusCounts(): Triple<Int, Int, Int> {
        val all = resources()
        return Triple(
            all.count { it.status == "Available" },
            all.count { it.status == "In Use" },
            all.count { it.status == "Maintenance" }
        )
    }

    @Synchronized
    fun addResource(name: String, model: String, serial: String, category: String, location: String): Boolean {
        val cleanName = name.trim()
        val cleanSerial = serial.trim()
        if (cleanName.isEmpty() || cleanSerial.isEmpty()) return false
        if (_resources.any { it.serial.equals(cleanSerial, ignoreCase = true) }) return false
        _resources.add(
            0,
            HodResourceItem(
                id = "res_${System.currentTimeMillis()}_${_resources.size}",
                name = cleanName,
                model = model.trim().ifEmpty { "Standard" },
                serial = cleanSerial,
                category = category.trim().ifEmpty { "Lab Equipment" },
                location = location.trim().ifEmpty { "Lab 101" },
                status = "Available",
                lastMaintenance = "Today"
            )
        )
        _resourcesState.value = _resources.toList()
        persist()
        return true
    }

    @Synchronized
    fun updateResourceStatus(id: String, status: String, lastMaintenance: String? = null) {
        val idx = _resources.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val existing = _resources[idx]
            _resources[idx] = existing.copy(
                status = status,
                lastMaintenance = lastMaintenance ?: existing.lastMaintenance
            )
            _resourcesState.value = _resources.toList()
            persist()
        }
    }

    fun averageFacultyRating(): Double =
        faculty().map { it.rating }.takeIf { it.isNotEmpty() }?.average() ?: 0.0

    fun inactiveFacultyCount(): Int = faculty().count { it.status != "Active" }

    @Synchronized
    fun updateSettings(updated: HodDepartmentSettings) {
        _settingsState.value = updated
        persist()
    }

    @Synchronized
    fun resetSettings() {
        _settingsState.value = HodDepartmentSettings()
        persist()
    }

    private fun emitAll() {
        _facultyState.value = _faculty.toList()
        _approvalsState.value = _approvals.toList()
        _coursesState.value = _courses.toList()
        _syllabusState.value = _syllabus.toList()
        _calendarState.value = _calendar.toList()
        _reportsState.value = _reports.toList()
        _resourcesState.value = _resources.toList()
    }

    private fun persist() {
        saveStore?.let { save ->
            runCatching { save(serializeState()) }
        }
    }

    internal fun serializeState(): String = buildString {
        _faculty.forEach { f ->
            appendLine(joinFields("F", f.id, f.name, f.email, f.status, f.classesCount, f.studentsCount, f.assignmentsCount, f.rating, f.workloadPercent))
        }
        _approvals.forEach { a ->
            appendLine(joinFields("A", a.id, a.title, a.type, a.requester, a.priority.name, a.status.name, a.submitted, a.due, a.description))
        }
        _courses.forEach { c ->
            appendLine(joinFields("C", c.code, c.title, c.credits, c.year, c.sem, c.type, c.faculty, c.status))
        }
        _syllabus.forEach { s ->
            appendLine(joinFields("Y", s.course, s.week, s.topic, s.status))
        }
        _calendar.forEach { e ->
            appendLine(joinFields("E", e.date, e.title, e.type))
        }
        _reports.forEach { r ->
            appendLine(joinFields("R", r.id, r.title, r.type, r.author, r.date, r.format, r.size, r.status))
        }
        _resources.forEach { x ->
            appendLine(joinFields("X", x.id, x.name, x.model, x.serial, x.category, x.location, x.status, x.lastMaintenance))
        }
        val s = _settingsState.value
        appendLine(joinFields("S", s.deptName, s.deptCode, s.email, s.building, s.room, s.campus, s.academicYear, s.semWeeks))
    }

    internal fun restoreState(raw: String) {
        val fac = mutableListOf<HodFacultyMember>()
        val app = mutableListOf<HodApprovalItem>()
        val crs = mutableListOf<HodCourse>()
        val syl = mutableListOf<HodSyllabusTopic>()
        val cal = mutableListOf<HodCalendarEvent>()
        val rep = mutableListOf<HodReportItem>()
        val res = mutableListOf<HodResourceItem>()
        var parsedSettings: HodDepartmentSettings? = null

        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = splitFields(line)
                when (p.firstOrNull()) {
                    "F" -> if (p.size >= 10) fac += HodFacultyMember(p[1], p[2], p[3], p[4], p[5].toInt(), p[6].toInt(), p[7].toInt(), p[8].toDouble(), p[9].toInt())
                    "A" -> if (p.size >= 10) app += HodApprovalItem(p[1], p[2], p[3], p[4], ApprovalPriority.valueOf(p[5]), ApprovalStatus.valueOf(p[6]), p[7], p[8], p[9])
                    "C" -> if (p.size >= 9) crs += HodCourse(p[1], p[2], p[3].toInt(), p[4].toInt(), p[5].toInt(), p[6], p[7], p[8])
                    "Y" -> if (p.size >= 5) syl += HodSyllabusTopic(p[1], p[2].toInt(), p[3], p[4])
                    "E" -> if (p.size >= 4) cal += HodCalendarEvent(p[1], p[2], p[3])
                    "R" -> if (p.size >= 9) rep += HodReportItem(p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8])
                    "X" -> if (p.size >= 9) res += HodResourceItem(p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8])
                    "S" -> if (p.size >= 9) parsedSettings = HodDepartmentSettings(p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8].toInt())
                }
            }
        }
        if (fac.isNotEmpty()) _faculty.apply { clear(); addAll(fac) }
        if (app.isNotEmpty()) _approvals.apply { clear(); addAll(app) }
        if (crs.isNotEmpty()) _courses.apply { clear(); addAll(crs) }
        if (syl.isNotEmpty()) _syllabus.apply { clear(); addAll(syl) }
        if (cal.isNotEmpty()) _calendar.apply { clear(); addAll(cal) }
        if (rep.isNotEmpty()) _reports.apply { clear(); addAll(rep) }
        if (res.isNotEmpty()) _resources.apply { clear(); addAll(res) }
        parsedSettings?.let { _settingsState.value = it }
        emitAll()
    }

    private fun joinFields(vararg values: Any): String =
        values.joinToString("|") { escapeField(it.toString()) }

    private fun escapeField(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '|' -> append("\\p")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(ch)
            }
        }
    }

    private fun splitFields(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < line.length) {
                when (line[i + 1]) {
                    '\\' -> current.append('\\')
                    'p' -> current.append('|')
                    'n' -> current.append('\n')
                    'r' -> current.append('\r')
                    else -> current.append(line[i + 1])
                }
                i += 2
            } else if (ch == '|') {
                result.add(current.toString())
                current.clear()
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        result.add(current.toString())
        return result
    }
}
