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
    val studentId: String = "",
    val batch: String = "",
    val semester: Int = 0,
    val phone: String = "",
    val bio: String = "",
    val github: String = "",
    val linkedin: String = "",
    val skills: String = "",
    val registerNumber: String = "",
    val year: String = "",
    val department: String = "",
    val shareSlug: String = ""
)

data class OtherCertificateItem(
    val id: String,
    val title: String,
    val issuer: String,
    val issueDate: String = "",
    val credentialUrl: String = ""
)

data class ExperienceItem(
    val id: String,
    val roleTitle: String,
    val organization: String,
    val duration: String = "",
    val description: String = ""
)

data class StudentProjectItem(
    val id: String,
    val title: String,
    val techStack: String = "",
    val summary: String = "",
    val projectUrl: String = ""
)
