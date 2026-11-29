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

object HodRepository {

    private val _faculty = mutableListOf(
        HodFacultyMember("hf1", "Dr. Priya Sharma", "priya.sharma@edusync.edu", "Active", 3, 142, 12, 4.8, 84),
        HodFacultyMember("hf2", "Dr. Arun Kumar", "arun.kumar@edusync.edu", "Active", 2, 98, 8, 4.5, 76),
        HodFacultyMember("hf3", "Dr. Meera Nair", "meera.nair@edusync.edu", "Active", 3, 130, 14, 4.9, 88),
        HodFacultyMember("hf4", "Dr. Rajan Pillai", "rajan.pillai@edusync.edu", "On Leave", 4, 160, 10, 4.3, 92),
        HodFacultyMember("hf5", "Dr. Sunita Rao", "sunita.rao@edusync.edu", "Active", 2, 85, 6, 4.6, 68)
    )

    private val _approvals = mutableListOf(
        HodApprovalItem("ha1", "Request to Create ML Community", "Faculty Community", "Dr. Meera Nair", ApprovalPriority.URGENT, ApprovalStatus.PENDING, "Jul 18, 2025", "Jul 20, 2025", "Inter-departmental Machine Learning research community."),
        HodApprovalItem("ha2", "Leave Application — 3 Days", "Faculty Leave", "Dr. Arun Kumar", ApprovalPriority.HIGH, ApprovalStatus.PENDING, "Jul 17, 2025", "Jul 21, 2025", "Medical leave Jul 22-24; classes covered by Dr. Priya Sharma."),
        HodApprovalItem("ha3", "20 Additional Laptops for Lab 102", "Resource Request", "Dr. Rajan Pillai", ApprovalPriority.HIGH, ApprovalStatus.PENDING, "Jul 16, 2025", "Jul 25, 2025", "Upgrade Lab 102 workstations with Core i7 systems."),
        HodApprovalItem("ha4", "Q3 Budget Allocation — Research", "Budget Allocation", "Dr. Priya Sharma", ApprovalPriority.MEDIUM, ApprovalStatus.PENDING, "Jul 15, 2025", "Jul 28, 2025", "Research conference & publication grants for Q3."),
        HodApprovalItem("ha5", "Syllabus Update — CS401", "Curriculum Change", "Dr. Meera Nair", ApprovalPriority.MEDIUM, ApprovalStatus.APPROVED, "Jul 10, 2025", "Jul 15, 2025", "Added 2 new modules on Large Language Models."),
        HodApprovalItem("ha6", "Grade Appeal — 2024CS112", "Student Request", "Student Affairs", ApprovalPriority.MEDIUM, ApprovalStatus.REJECTED, "Jul 05, 2025", "Jul 12, 2025", "Internal marks appeal for CS302.")
    )

    private val _courses = mutableListOf(
        HodCourse("CS301", "Data Structures & Algorithms", 4, 2, 3, "Core", "Dr. Priya Sharma", "Active"),
        HodCourse("CS302", "Database Management Systems", 3, 2, 3, "Core", "Dr. Arun Kumar", "Active"),
        HodCourse("CS401", "Machine Learning", 4, 3, 5, "Elective", "Dr. Meera Nair", "Active"),
        HodCourse("CS402", "Computer Networks", 3, 3, 5, "Core", "Dr. Rajan Pillai", "Active"),
        HodCourse("CS501", "Artificial Intelligence", 4, 4, 7, "Elective", "Unassigned", "Pending"),
        HodCourse("CS101L", "Programming Lab", 2, 1, 1, "Lab", "Dr. Sunita Rao", "Active")
    )

    private val _syllabus = listOf(
        HodSyllabusTopic("CS301", 1, "Arrays, Linked Lists & Asymptotic Analysis", "Completed"),
        HodSyllabusTopic("CS301", 2, "Stacks, Queues & Applications", "Completed"),
        HodSyllabusTopic("CS301", 3, "Binary Trees, BST & AVL Trees", "In Progress"),
        HodSyllabusTopic("CS302", 1, "DBMS Architecture & ER Diagrams", "Completed"),
        HodSyllabusTopic("CS302", 2, "Relational Algebra & SQL Queries", "Completed"),
        HodSyllabusTopic("CS302", 3, "Normalization: 1NF, 2NF, 3NF, BCNF", "Upcoming")
    )

    private val _calendar = listOf(
        HodCalendarEvent("Jul 15", "Mid-Semester Exams Begin", "Examination"),
        HodCalendarEvent("Jul 22", "Project Submission Deadline", "Academic"),
        HodCalendarEvent("Aug 05", "Summer Break", "Holiday"),
        HodCalendarEvent("Sep 01", "Semester End Exams", "Examination"),
        HodCalendarEvent("Sep 10", "AI & LLM Dept Workshop", "Workshop")
    )

    private val _reports = mutableListOf(
        HodReportItem("hr1", "Monthly Attendance Report", "Attendance", "Dr. Priya Sharma", "Jul 18, 2025", "PDF", "2.4 MB", "Generated"),
        HodReportItem("hr2", "Semester Results Analysis", "Academic", "Dr. Arun Kumar", "Jul 15, 2025", "Excel", "5.1 MB", "Generated"),
        HodReportItem("hr3", "Faculty Performance Q2", "Faculty", "System Auto", "Jul 01, 2025", "PDF", "1.8 MB", "Generated"),
        HodReportItem("hr4", "Lab Equipment Utilization", "Resource", "Dr. Rajan Pillai", "Jun 28, 2025", "CSV", "850 KB", "Generated"),
        HodReportItem("hr5", "Q3 Budget Forecast", "Financial", "Dr. Priya Sharma", "Pending", "Excel", "-", "Scheduled"),
        HodReportItem("hr6", "Weekly Student At-Risk", "Academic", "System Auto", "Pending", "JSON", "-", "Pending")
    )

    private val _resources = mutableListOf(
        HodResourceItem("res1", "Dell OptiPlex 7090", "Core i7, 16GB RAM", "DOP-2023-001", "Computers", "Lab 101", "Available", "Jul 01, 2025"),
        HodResourceItem("res2", "Dell OptiPlex 7090", "Core i7, 16GB RAM", "DOP-2023-002", "Computers", "Lab 101", "In Use", "Jul 01, 2025"),
        HodResourceItem("res3", "Cisco Catalyst 9300", "48-port PoE+", "CS-9300-112", "Networking", "Server Room", "Available", "Jun 15, 2025"),
        HodResourceItem("res4", "NVIDIA Jetson Nano", "Developer Kit V3", "NV-JN-405", "Lab Equipment", "AI Lab", "Maintenance", "Jul 10, 2025"),
        HodResourceItem("res5", "Epson EB-X41", "XGA Projector", "EP-PR-882", "Other", "Room 302", "Available", "May 20, 2025")
    )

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

    private val _settingsState = MutableStateFlow(HodDepartmentSettings())
    val settingsState: StateFlow<HodDepartmentSettings> = _settingsState.asStateFlow()

    val settings: HodDepartmentSettings get() = _settingsState.value

    fun faculty(): List<HodFacultyMember> = _facultyState.value

    fun addFaculty(name: String, email: String) {
        _faculty.add(
            0,
            HodFacultyMember(
                id = "hf_${System.currentTimeMillis()}",
                name = name,
                email = email,
                status = "Active",
                classesCount = 0,
                studentsCount = 0,
                assignmentsCount = 0,
                rating = 4.5,
                workloadPercent = 40
            )
        )
        _facultyState.value = _faculty.toList()
    }

    fun approvals(): List<HodApprovalItem> = _approvalsState.value

    fun pendingApprovals(): List<HodApprovalItem> =
        approvals().filter { it.status == ApprovalStatus.PENDING }

    fun urgentApprovals(): List<HodApprovalItem> =
        pendingApprovals().sortedBy { it.priority.ordinal }

    fun updateApproval(id: String, status: ApprovalStatus) {
        val idx = _approvals.indexOfFirst { it.id == id }
        if (idx >= 0) {
            _approvals[idx] = _approvals[idx].copy(status = status)
            _approvalsState.value = _approvals.toList()
        }
    }

    fun quickApproveAllPending(): Int {
        var count = 0
        _approvals.forEachIndexed { idx, item ->
            if (item.status == ApprovalStatus.PENDING) {
                _approvals[idx] = item.copy(status = ApprovalStatus.APPROVED)
                count++
            }
        }
        if (count > 0) _approvalsState.value = _approvals.toList()
        return count
    }

    fun courses(): List<HodCourse> = _coursesState.value

    fun addCourse(code: String, title: String, credits: Int, type: String, faculty: String) {
        _courses.add(0, HodCourse(code, title, credits, 3, 5, type, faculty, "Active"))
        _coursesState.value = _courses.toList()
    }

    fun syllabus(): List<HodSyllabusTopic> = _syllabus

    fun syllabusProgress(): Pair<Int, Int> =
        _syllabus.count { it.status == "Completed" } to _syllabus.size

    fun calendarEvents(): List<HodCalendarEvent> = _calendar

    fun reports(): List<HodReportItem> = _reportsState.value

    fun generateReport(title: String, type: String, format: String) {
        _reports.add(
            0,
            HodReportItem(
                id = "hr_${System.currentTimeMillis()}",
                title = title,
                type = type,
                author = "HOD Admin",
                date = "Just now",
                format = format,
                size = "1.4 MB",
                status = "Generated"
            )
        )
        _reportsState.value = _reports.toList()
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

    fun addResource(name: String, model: String, serial: String, category: String, location: String) {
        _resources.add(
            0,
            HodResourceItem(
                id = "res_${System.currentTimeMillis()}",
                name = name,
                model = model,
                serial = serial,
                category = category,
                location = location,
                status = "Available",
                lastMaintenance = "Today"
            )
        )
        _resourcesState.value = _resources.toList()
    }

    fun averageFacultyRating(): Double =
        faculty().map { it.rating }.takeIf { it.isNotEmpty() }?.average() ?: 0.0

    fun inactiveFacultyCount(): Int = faculty().count { it.status != "Active" }

    fun updateSettings(updated: HodDepartmentSettings) {
        _settingsState.value = updated
    }

    fun resetSettings() {
        _settingsState.value = HodDepartmentSettings()
    }
}
