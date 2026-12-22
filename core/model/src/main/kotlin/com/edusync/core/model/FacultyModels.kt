package com.edusync.core.model

enum class ScheduleSessionType {
    LECTURE,
    LAB,
    TUTORIAL,
    PROJECT,
    ACTIVITY
}

enum class ExamType(val label: String) {
    CIA1("CIA 1"),
    CIA2("CIA 2"),
    MODEL("Model Exam"),
    PRACTICAL("Practical")
}

enum class LeaveStatus {
    PENDING,
    APPROVED,
    REJECTED,
    FORWARDED_TO_HOD
}

enum class FacultyLeaveType(val code: String, val label: String) {
    CL("CL", "Casual Leave"),
    ML("ML", "Medical Leave"),
    OD("OD", "On Duty"),
    COMP_OFF("COMP_OFF", "Compensatory Off")
}

data class FacultyClassroom(
    val id: String,
    val name: String,
    val subject: String,
    val code: String,
    val studentCount: Int,
    val assignmentCount: Int,
    val description: String = "",
    val department: String = subject,
    val semester: String = "",
    val archived: Boolean = false,
    val pendingGradingCount: Int = 0,
    val pendingInviteCount: Int = 0
)

data class AnnouncementReactionItem(
    val emoji: String,
    val userIds: List<String> = emptyList()
)

data class AnnouncementReplyItem(
    val id: String,
    val authorId: String,
    val authorName: String,
    val authorRole: String,
    val content: String,
    val createdAt: String
)

data class ClassroomAnnouncement(
    val id: String,
    val classroomId: String,
    val author: String,
    val message: String,
    val timestamp: String,
    val pinned: Boolean = false,
    val attachmentTag: String = "",
    val reactions: List<AnnouncementReactionItem> = emptyList(),
    val replies: List<AnnouncementReplyItem> = emptyList()
)

data class ClassroomMaterialItem(
    val id: String,
    val classroomId: String,
    val title: String,
    val kind: String,
    val urlOrContent: String,
    val uploadedBy: String,
    val createdAt: String
)

data class ClassroomPersonItem(
    val id: String,
    val name: String,
    val role: String,
    val department: String
)

data class HodClassroomItem(
    val id: String,
    val name: String,
    val code: String,
    val department: String,
    val semester: String,
    val archived: Boolean,
    val facultyId: String,
    val facultyName: String,
    val facultyEmail: String,
    val studentCount: Int,
    val assignmentCount: Int,
    val pendingGradingCount: Int,
    val isDuplicateName: Boolean
)

data class ClassroomAssignment(
    val id: String,
    val classroomId: String,
    val title: String,
    val dueDate: String,
    val maxMarks: Int,
    val submissionCount: Int
)

data class ClassroomStudent(
    val id: String,
    val classroomId: String,
    val name: String,
    val email: String,
    val rollNumber: String,
    val attendancePercent: Int
)

data class FacultySubmission(
    val id: String,
    val studentName: String,
    val studentEmail: String,
    val assignmentTitle: String,
    val classroomId: String,
    val classroomName: String,
    val status: String, // "Pending" or "Graded"
    val grade: Int?,
    val feedback: String = "",
    val submittedAt: String,
    val submissionContent: String = ""
)

data class StudentLeaveRequest(
    val id: String,
    val studentName: String,
    val rollNumber: String,
    val classroomName: String,
    val reason: String,
    val dateRange: String,
    val status: LeaveStatus = LeaveStatus.PENDING,
    val facultyRemark: String = ""
)

data class FacultyLeaveApplication(
    val id: String,
    val leaveType: FacultyLeaveType,
    val dateRange: String,
    val reason: String,
    val substituteName: String,
    val affectedSlots: String,
    val status: LeaveStatus = LeaveStatus.PENDING
)

data class FacultyScheduleSlot(
    val id: String,
    val dayOfWeek: String, // "Monday".."Friday"
    val timeRange: String,
    val subject: String,
    val room: String,
    val studentCount: Int,
    val type: ScheduleSessionType
)

data class AttendanceRecord(
    val studentId: String,
    val studentName: String,
    val rollNumber: String,
    val present: Boolean
)

data class AttendanceStat(
    val studentId: String,
    val studentName: String,
    val rollNumber: String,
    val total: Int,
    val present: Int
) {
    val percentage: Int get() = if (total == 0) 0 else (present * 100) / total
}

data class AttendanceSession(
    val id: String,
    val classroomId: String,
    val classroomName: String,
    val date: String,
    val slotLabel: String,
    val presentCount: Int,
    val totalCount: Int,
    val timestamp: String
)

data class CoursePlan(
    val id: String,
    val subject: String,
    val classGroup: String,
    val semester: String,
    val academicYear: String,
    val fileName: String,
    val uploadedAt: String,
    val fileUri: String = ""
)

data class InternalMarkRecord(
    val studentId: String,
    val studentName: String,
    val rollNumber: String,
    val subject: String,
    val classGroup: String,
    val examType: ExamType,
    val scoredMark: Int,
    val maxMark: Int = 100
)

data class PeriodLogEntry(
    val id: String,
    val slotLabel: String,
    val date: String,
    val topicCovered: String,
    val notes: String
)
