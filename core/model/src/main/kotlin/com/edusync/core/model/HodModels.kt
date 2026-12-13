package com.edusync.core.model

enum class ApprovalPriority {
    URGENT,
    HIGH,
    MEDIUM,
    LOW
}

enum class ApprovalStatus {
    PENDING,
    APPROVED,
    REJECTED
}

data class HodFacultyMember(
    val id: String,
    val name: String,
    val email: String,
    val status: String, // "Active", "On Leave", "Probation"
    val classesCount: Int,
    val studentsCount: Int,
    val assignmentsCount: Int,
    val rating: Double,
    val workloadPercent: Int
)

data class HodApprovalItem(
    val id: String,
    val title: String,
    val type: String,
    val requester: String,
    val priority: ApprovalPriority,
    val status: ApprovalStatus,
    val submitted: String,
    val due: String,
    val description: String
)

data class HodCourse(
    val code: String,
    val title: String,
    val credits: Int,
    val year: Int,
    val sem: Int,
    val type: String, // "Core", "Elective", "Lab"
    val faculty: String,
    val status: String
)

data class HodSyllabusTopic(
    val course: String,
    val week: Int,
    val topic: String,
    val status: String
)

data class HodCalendarEvent(
    val date: String,
    val title: String,
    val type: String
)

data class HodReportItem(
    val id: String,
    val title: String,
    val type: String,
    val author: String,
    val date: String,
    val format: String,
    val size: String,
    val status: String // "Generated", "Scheduled", "Pending"
)

data class HodResourceItem(
    val id: String,
    val name: String,
    val model: String,
    val serial: String,
    val category: String,
    val location: String,
    val status: String, // "Available", "In Use", "Maintenance"
    val lastMaintenance: String
)

data class HodDepartmentSettings(
    val deptName: String = "Computer Science & Engineering",
    val deptCode: String = "CSE",
    val email: String = "hod.cse@edusync.edu",
    val building: String = "Tech Block A",
    val room: String = "A-401",
    val campus: String = "Main Campus",
    val academicYear: String = "2025-2026",
    val semWeeks: Int = 16
)

data class HodStudentCohort(
    val year: Int,
    val yearLabel: String,
    val studentCount: Int,
    val avgGpa: Double,
    val attendancePercent: Int,
    val completionPercent: Int
)

data class HodResearchMetric(
    val facultyId: String,
    val facultyName: String,
    val publications: Int,
    val citations: Int,
    val activeProjects: Int,
    val grantsLakhs: Double
)
