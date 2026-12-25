package com.edusync.core.model

data class ClassroomItem(
    val id: String,
    val name: String,
    val code: String,
    val facultyName: String,
    val facultyEmail: String,
    val studentCount: Int,
    val department: String = "",
    val semester: String = "",
    val assignmentCount: Int = 0,
    val attendancePercent: Int? = null
)

data class PendingClassroomInvite(
    val requestId: String,
    val classroomId: String,
    val classroomName: String,
    val classroomCode: String,
    val facultyName: String,
    val facultyEmail: String,
    val createdAt: String
)

data class AnnouncementItem(
    val id: String,
    val classroomId: String,
    val content: String,
    val createdAt: String,
    val authorName: String = "Faculty",
    val pinned: Boolean = false,
    val attachmentTag: String = "",
    val reactions: List<AnnouncementReactionItem> = emptyList(),
    val replies: List<AnnouncementReplyItem> = emptyList()
)

data class AssignmentSubmissionItem(
    val id: String,
    val code: String,
    val grade: Int?,
    val feedback: String?,
    val status: String, // "SUBMITTED", "GRADED"
    val createdAt: String
)

data class AssignmentItem(
    val id: String,
    val classroomId: String,
    val title: String,
    val description: String,
    val dueDate: String,
    val xpReward: Int,
    val coinReward: Int,
    val maxPoints: Int,
    val submission: AssignmentSubmissionItem? = null
)

enum class MailFolder { INBOX, SENT, STARRED, TRASH }

data class MailUser(
    val id: String,
    val name: String,
    val email: String
)

data class MailItem(
    val id: String,
    val sender: MailUser,
    val recipient: MailUser,
    val subject: String,
    val body: String,
    val isRead: Boolean,
    val isStarred: Boolean,
    val isTrash: Boolean,
    val isSentByMe: Boolean,
    val createdAt: String
)

data class NotificationItem(
    val id: String,
    val title: String,
    val message: String,
    val timeLabel: String,
    val category: String, // "ACADEMIC", "NOTICES", "ACTIVITY", "SYSTEM" (plus legacy aliases)
    val isNew: Boolean,
    val type: String = "",
    val priority: String = "ROUTINE", // "HIGH" or "ROUTINE"
    val actorName: String = "",
    val targetType: String = "", // "ASSIGNMENT", "NOTICE", "GRADE", "LEADERBOARD", "MESSAGE", "SECURITY"
    val targetId: String = "",
    val createdAtIso: String = "",
    val groupKey: String = ""
)

data class StudentAcademicProfile(
    val studentId: String = "EDU2026-CS042",
    val batch: String = "2024-2028",
    val semester: Int = 5,
    val phone: String = "+91 98765 43210",
    val bio: String = "Building full-stack & mobile skills step by step.",
    val github: String = "https://github.com/aarav-dev",
    val linkedin: String = "https://linkedin.com/in/aarav-kumar",
    val skills: String = "Kotlin, Python, Data Structures, SQL"
)
