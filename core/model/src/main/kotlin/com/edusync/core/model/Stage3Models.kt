package com.edusync.core.model

data class ProblemStatementItem(
    val id: String,
    val title: String,
    val description: String,
    val domain: String
)

data class ProjectFileItem(
    val id: String,
    val projectId: String,
    val path: String,
    val content: String,
    val language: String
)

data class FileVersionItem(
    val id: String,
    val fileId: String,
    val filePath: String,
    val updatedBy: String,
    val timestamp: String
)

data class TeamMemberItem(
    val userId: String,
    val name: String,
    val roleInTeam: String
)

data class TeamMessageItem(
    val id: String,
    val projectId: String,
    val senderName: String,
    val isMe: Boolean,
    val content: String,
    val timeLabel: String
)

data class ProjectItem(
    val id: String,
    val name: String,
    val description: String,
    val ownerName: String,
    val status: String, // "ACTIVE", "SUBMITTED", "VERIFIED"
    val problemStatementId: String? = null,
    val updatedAt: String,
    val teamName: String,
    val members: List<TeamMemberItem>,
    val verifiedByFaculty: String? = null
)

data class DiscoverTeamItem(
    val id: String,
    val name: String,
    val projectTitle: String,
    val memberCount: Int,
    val joined: Boolean = false
)
