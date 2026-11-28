package com.edusync.core.data

import com.edusync.core.model.DiscoverTeamItem
import com.edusync.core.model.FileVersionItem
import com.edusync.core.model.ProblemStatementItem
import com.edusync.core.model.ProjectFileItem
import com.edusync.core.model.ProjectItem
import com.edusync.core.model.TeamMemberItem
import com.edusync.core.model.TeamMessageItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object Stage3Repository {

    val problemStatements = listOf(
        ProblemStatementItem(
            "ps-1",
            "Smart Campus Energy Optimizer",
            "Build an IoT + ML dashboard to monitor and optimize classroom electricity consumption in real time.",
            "SIH • CleanTech"
        ),
        ProblemStatementItem(
            "ps-2",
            "Vernacular Voice Tutor for Rural Schools",
            "Create an offline-capable mobile app that teaches STEM concepts using local language speech synthesis.",
            "SIH • EdTech"
        ),
        ProblemStatementItem(
            "ps-3",
            "Automated Attendance via Edge Vision",
            "Design a privacy-preserving classroom attendance tracker using on-device face embeddings.",
            "Industry • AI"
        )
    )

    private val _projects = MutableStateFlow(
        listOf(
            ProjectItem(
                id = "proj-1",
                name = "EduSync Campus Assistant",
                description = "Multi-module Kotlin & Next.js campus companion with offline-first sync.",
                ownerName = "Aarav Kumar",
                status = "ACTIVE",
                problemStatementId = "ps-2",
                updatedAt = "Today",
                teamName = "Alpha Builders",
                members = listOf(
                    TeamMemberItem("stu-1", "Aarav Kumar", "OWNER"),
                    TeamMemberItem("stu-2", "Divya Sharma", "MEMBER"),
                    TeamMemberItem("stu-3", "Rohan Verma", "MEMBER")
                )
            )
        )
    )
    val projects: StateFlow<List<ProjectItem>> = _projects.asStateFlow()

    private val _files = MutableStateFlow(
        listOf(
            ProjectFileItem("f1", "proj-1", "main.py", "def start_app():\n    print('EduSync Project Running')\n\nstart_app()", "python"),
            ProjectFileItem("f2", "proj-1", "README.md", "# EduSync Campus Assistant\nBuilt in Stage 3 Workspace.", "markdown")
        )
    )
    val files: StateFlow<List<ProjectFileItem>> = _files.asStateFlow()

    private val _versions = MutableStateFlow(
        listOf(
            FileVersionItem("v1", "f1", "main.py", "Aarav Kumar", "10:30 AM"),
            FileVersionItem("v2", "f2", "README.md", "Divya Sharma", "Yesterday")
        )
    )
    val versions: StateFlow<List<FileVersionItem>> = _versions.asStateFlow()

    private val _teamMessages = MutableStateFlow(
        listOf(
            TeamMessageItem("tm1", "proj-1", "Divya Sharma", false, "I pushed the README updates!", "10:12 AM"),
            TeamMessageItem("tm2", "proj-1", "Aarav Kumar", true, "Awesome, testing main.py now.", "10:15 AM")
        )
    )
    val teamMessages: StateFlow<List<TeamMessageItem>> = _teamMessages.asStateFlow()

    private val _discoverTeams = MutableStateFlow(
        listOf(
            DiscoverTeamItem("dt1", "Cloud Ninjas", "Smart Campus Energy Optimizer", 3, false),
            DiscoverTeamItem("dt2", "Visionaries", "Edge Attendance Tracker", 2, false)
        )
    )
    val discoverTeams: StateFlow<List<DiscoverTeamItem>> = _discoverTeams.asStateFlow()

    fun createProject(name: String, description: String, problemId: String? = null) {
        val id = "proj-${System.currentTimeMillis()}"
        val owner = SessionRepository.session.value?.name ?: "Aarav Kumar"
        val newProject = ProjectItem(
            id = id,
            name = name.trim(),
            description = description.trim().ifEmpty { "New engineering project" },
            ownerName = owner,
            status = "ACTIVE",
            problemStatementId = problemId,
            updatedAt = "Just now",
            teamName = "${name.trim()} Team",
            members = listOf(TeamMemberItem("stu-1", owner, "OWNER"))
        )
        _projects.value = listOf(newProject) + _projects.value
        _files.value = _files.value + ProjectFileItem(
            id = "f-${System.currentTimeMillis()}",
            projectId = id,
            path = "main.py",
            content = "# ${name.trim()}\nprint('Initialized')",
            language = "python"
        )
    }

    val facultyAdvisors = listOf(
        "Dr. Priya Nair (CSE)",
        "Prof. Karthik Raj (HOD)",
        "Prof. Ananya Rao (Communication)"
    )

    fun submitForVerification(projectId: String, facultyName: String = facultyAdvisors.first()) {
        _projects.value = _projects.value.map {
            if (it.id == projectId) it.copy(status = "SUBMITTED ($facultyName)") else it
        }
        SessionRepository.awardXpAndCoins(100, 50)
    }

    fun linkProblemToProject(projectId: String, problemId: String) {
        _projects.value = _projects.value.map {
            if (it.id == projectId) it.copy(problemStatementId = problemId, updatedAt = "Just now") else it
        }
    }

    fun createFile(projectId: String, path: String) {
        val lang = when (path.substringAfterLast('.', "").lowercase()) {
            "py" -> "python"
            "js", "ts" -> "javascript"
            "kt" -> "kotlin"
            else -> "plaintext"
        }
        _files.value = _files.value + ProjectFileItem(
            id = "f-${System.currentTimeMillis()}",
            projectId = projectId,
            path = path.trim(),
            content = "// $path\n",
            language = lang
        )
    }

    fun saveFileContent(fileId: String, newContent: String) {
        val file = _files.value.find { it.id == fileId } ?: return
        _files.value = _files.value.map {
            if (it.id == fileId) it.copy(content = newContent) else it
        }
        val user = SessionRepository.session.value?.name ?: "Aarav Kumar"
        _versions.value = listOf(
            FileVersionItem("v-${System.currentTimeMillis()}", fileId, file.path, user, "Just now")
        ) + _versions.value
    }

    fun sendTeamMessage(projectId: String, content: String) {
        val user = SessionRepository.session.value?.name ?: "Aarav Kumar"
        _teamMessages.value = _teamMessages.value + TeamMessageItem(
            id = "tm-${System.currentTimeMillis()}",
            projectId = projectId,
            senderName = user,
            isMe = true,
            content = content.trim(),
            timeLabel = "Just now"
        )
    }

    fun addTeamMember(projectId: String, memberName: String) {
        _projects.value = _projects.value.map { proj ->
            if (proj.id == projectId) {
                proj.copy(members = proj.members + TeamMemberItem("u-${System.currentTimeMillis()}", memberName.trim(), "MEMBER"))
            } else proj
        }
    }

    fun joinDiscoverTeam(teamId: String) {
        _discoverTeams.value = _discoverTeams.value.map {
            if (it.id == teamId) it.copy(joined = true, memberCount = it.memberCount + 1) else it
        }
    }
}
