package com.edusync.core.data

import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.StageRemoteApi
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
import kotlinx.coroutines.launch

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

    private var saveStore: ((String) -> Unit)? = null

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val raw = runCatching { load() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            restoreState(raw)
        }
    }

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
        persist()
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
        persist()
        if (EduSyncApiClient.hasToken()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                StageRemoteApi.verifyProject(projectId, facultyName)
                syncFromBackend()
            }
        }
    }

    fun clearMockDataForLiveSession() {
        _projects.value = emptyList()
        _files.value = emptyList()
        _versions.value = emptyList()
        _teamMessages.value = emptyList()
        _discoverTeams.value = emptyList()
    }

    suspend fun syncFromBackend() {
        if (!EduSyncApiClient.hasToken()) return
        StageRemoteApi.fetchProjects().onSuccess { remote ->
            _projects.value = remote
            val firstId = remote.firstOrNull()?.id
            if (firstId != null) {
                StageRemoteApi.fetchProjectFiles(firstId).onSuccess { _files.value = it }
                val uid = SessionRepository.session.value?.id.orEmpty()
                StageRemoteApi.fetchProjectMessages(firstId, uid).onSuccess { _teamMessages.value = it }
            }
            persist()
        }
    }

    fun connectLiveChat(projectId: String) {
        if (!EduSyncApiClient.hasToken() || projectId.isBlank()) return
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        scope.launch {
            val uid = SessionRepository.session.value?.id.orEmpty()
            StageRemoteApi.fetchProjectMessages(projectId, uid).onSuccess { _teamMessages.value = it }
        }
        com.edusync.core.data.remote.Stage3WsClient.connectProject(projectId) {
            scope.launch {
                val uid = SessionRepository.session.value?.id.orEmpty()
                StageRemoteApi.fetchProjectMessages(projectId, uid).onSuccess { _teamMessages.value = it }
            }
        }
    }

    fun disconnectLiveChat() {
        com.edusync.core.data.remote.Stage3WsClient.stop()
    }

    fun linkProblemToProject(projectId: String, problemId: String) {
        _projects.value = _projects.value.map {
            if (it.id == projectId) it.copy(problemStatementId = problemId, updatedAt = "Just now") else it
        }
        persist()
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
        persist()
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
        persist()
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
        persist()
    }

    fun addTeamMember(projectId: String, memberName: String) {
        _projects.value = _projects.value.map { proj ->
            if (proj.id == projectId) {
                proj.copy(members = proj.members + TeamMemberItem("u-${System.currentTimeMillis()}", memberName.trim(), "MEMBER"))
            } else proj
        }
        persist()
    }

    fun joinDiscoverTeam(teamId: String) {
        _discoverTeams.value = _discoverTeams.value.map {
            if (it.id == teamId) it.copy(joined = true, memberCount = it.memberCount + 1) else it
        }
        persist()
    }

    private fun persist() {
        saveStore?.let { save -> runCatching { save(serializeState()) } }
    }

    internal fun serializeState(): String = buildString {
        _projects.value.forEach { p ->
            appendLine(
                PersistenceCodec.joinFields(
                    "PR", p.id, p.name, p.description, p.ownerName, p.status,
                    p.problemStatementId ?: "", p.updatedAt, p.teamName
                )
            )
            p.members.forEach { m ->
                appendLine(PersistenceCodec.joinFields("PM", p.id, m.userId, m.name, m.roleInTeam))
            }
        }
        _files.value.forEach { f ->
            appendLine(PersistenceCodec.joinFields("FL", f.id, f.projectId, f.path, f.content, f.language))
        }
        _versions.value.forEach { v ->
            appendLine(PersistenceCodec.joinFields("VR", v.id, v.fileId, v.filePath, v.updatedBy, v.timestamp))
        }
        _teamMessages.value.forEach { tm ->
            appendLine(PersistenceCodec.joinFields("TM", tm.id, tm.projectId, tm.senderName, tm.isMe, tm.content, tm.timeLabel))
        }
        _discoverTeams.value.filter { it.joined }.forEach { dt ->
            appendLine(PersistenceCodec.joinFields("DT", dt.id))
        }
    }

    internal fun restoreState(raw: String) {
        val projs = mutableListOf<ProjectItem>()
        val membersByProj = mutableMapOf<String, MutableList<TeamMemberItem>>()
        val files = mutableListOf<ProjectFileItem>()
        val versions = mutableListOf<FileVersionItem>()
        val msgs = mutableListOf<TeamMessageItem>()
        val joinedTeamIds = mutableSetOf<String>()

        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = PersistenceCodec.splitFields(line)
                when (p.firstOrNull()) {
                    "PR" -> if (p.size >= 9) {
                        projs += ProjectItem(
                            id = p[1], name = p[2], description = p[3], ownerName = p[4],
                            status = p[5], problemStatementId = p[6].ifEmpty { null },
                            updatedAt = p[7], teamName = p[8], members = emptyList()
                        )
                    }
                    "PM" -> if (p.size >= 5) {
                        membersByProj.getOrPut(p[1]) { mutableListOf() } += TeamMemberItem(p[2], p[3], p[4])
                    }
                    "FL" -> if (p.size >= 6) {
                        files += ProjectFileItem(p[1], p[2], p[3], p[4], p[5])
                    }
                    "VR" -> if (p.size >= 6) {
                        versions += FileVersionItem(p[1], p[2], p[3], p[4], p[5])
                    }
                    "TM" -> if (p.size >= 7) {
                        msgs += TeamMessageItem(p[1], p[2], p[3], p[4].toBoolean(), p[5], p[6])
                    }
                    "DT" -> if (p.size >= 2) {
                        joinedTeamIds += p[1]
                    }
                }
            }
        }
        if (projs.isNotEmpty()) {
            _projects.value = projs.map { it.copy(members = membersByProj[it.id].orEmpty()) }
        }
        if (files.isNotEmpty()) _files.value = files
        if (versions.isNotEmpty()) _versions.value = versions
        if (msgs.isNotEmpty()) _teamMessages.value = msgs
        if (joinedTeamIds.isNotEmpty()) {
            _discoverTeams.value = _discoverTeams.value.map {
                if (it.id in joinedTeamIds && !it.joined) it.copy(joined = true, memberCount = it.memberCount + 1) else it
            }
        }
    }
}
