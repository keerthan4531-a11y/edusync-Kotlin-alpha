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

    private val _problemStatementsFlow = MutableStateFlow(problemStatements)
    val problemStatementsState: StateFlow<List<ProblemStatementItem>> = _problemStatementsFlow.asStateFlow()

    private val _syncState = MutableStateFlow(Stage3SyncHelper.SyncState.IDLE)
    val syncState: StateFlow<Stage3SyncHelper.SyncState> = _syncState.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private var saveStore: ((String) -> Unit)? = null

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val raw = runCatching { load() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            restoreState(raw)
        }
    }

    /**
     * Persists a newly created project to MongoDB when authenticated so subsequent syncs never wipe it.
     * Falls back to local persistence only when running offline/demo without an auth token.
     */
    suspend fun createProjectAsync(
        name: String,
        description: String,
        problemId: String? = null
    ): Result<Unit> {
        val trimmedName = name.trim()
        val trimmedDesc = description.trim().ifEmpty { "New engineering project" }
        if (trimmedName.length < 3) {
            return Result.failure(IllegalArgumentException("Project name must be at least 3 characters"))
        }
        if (EduSyncApiClient.hasToken()) {
            val remoteRes = StageRemoteApi.createProject(trimmedName, trimmedDesc, problemId)
            return if (remoteRes.isSuccess) {
                syncFromBackendResult().map { }
            } else {
                remoteRes
            }
        }
        val id = "proj-${System.currentTimeMillis()}"
        val owner = SessionRepository.session.value?.name ?: "Aarav Kumar"
        val newProject = ProjectItem(
            id = id,
            name = trimmedName,
            description = trimmedDesc,
            ownerName = owner,
            status = "ACTIVE",
            problemStatementId = problemId,
            updatedAt = "Just now",
            teamName = "$trimmedName Team",
            members = listOf(TeamMemberItem("stu-1", owner, "OWNER"))
        )
        _projects.value = listOf(newProject) + _projects.value
        _files.value = _files.value + ProjectFileItem(
            id = "f-${System.currentTimeMillis()}",
            projectId = id,
            path = "main.py",
            content = "# $trimmedName\nprint('Initialized')",
            language = "python"
        )
        persist()
        return Result.success(Unit)
    }

    fun createProject(name: String, description: String, problemId: String? = null) {
        if (EduSyncApiClient.hasToken()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                createProjectAsync(name, description, problemId)
            }
            return
        }
        val trimmedName = name.trim()
        val trimmedDesc = description.trim().ifEmpty { "New engineering project" }
        val id = "proj-${System.currentTimeMillis()}"
        val owner = SessionRepository.session.value?.name ?: "Aarav Kumar"
        val newProject = ProjectItem(
            id = id,
            name = trimmedName,
            description = trimmedDesc,
            ownerName = owner,
            status = "ACTIVE",
            problemStatementId = problemId,
            updatedAt = "Just now",
            teamName = "$trimmedName Team",
            members = listOf(TeamMemberItem("stu-1", owner, "OWNER"))
        )
        _projects.value = listOf(newProject) + _projects.value
        _files.value = _files.value + ProjectFileItem(
            id = "f-${System.currentTimeMillis()}",
            projectId = id,
            path = "main.py",
            content = "# $trimmedName\nprint('Initialized')",
            language = "python"
        )
        persist()
    }

    val facultyAdvisors = listOf(
        "Dr. Priya Nair (CSE)",
        "Prof. Karthik Raj (HOD)",
        "Prof. Ananya Rao (Communication)"
    )

    suspend fun submitForVerificationAsync(
        projectId: String,
        facultyName: String = facultyAdvisors.first()
    ): Result<Unit> {
        if (EduSyncApiClient.hasToken()) {
            val res = StageRemoteApi.verifyProject(projectId, facultyName)
            return if (res.isSuccess) {
                SessionRepository.awardXpAndCoins(100, 50)
                syncFromBackendResult().map { }
            } else {
                res
            }
        }
        val target = _projects.value.find { it.id == projectId }
            ?: return Result.failure(IllegalArgumentException("Project not found"))
        if (target.status.uppercase() == "VERIFIED") {
            return Result.failure(IllegalStateException("Project already verified"))
        }
        _projects.value = _projects.value.map {
            if (it.id == projectId) {
                it.copy(status = "VERIFIED", verifiedByFaculty = facultyName, updatedAt = "Just now")
            } else it
        }
        SessionRepository.awardXpAndCoins(100, 50)
        persist()
        return Result.success(Unit)
    }

    fun submitForVerification(projectId: String, facultyName: String = facultyAdvisors.first()) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            submitForVerificationAsync(projectId, facultyName)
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
        syncFromBackendResult()
    }

    suspend fun syncFromBackendResult(): Result<List<ProjectItem>> {
        if (!EduSyncApiClient.hasToken()) {
            return Result.success(_projects.value)
        }
        _syncState.value = Stage3SyncHelper.SyncState.SYNCING
        _lastSyncError.value = null

        // Sync Problem Statements & Discover Teams independently (partial failure isolation)
        Stage3SyncHelper.withRetry { StageRemoteApi.fetchProblemStatements() }
            .onSuccess { if (it.isNotEmpty()) _problemStatementsFlow.value = it }

        Stage3SyncHelper.withRetry { StageRemoteApi.fetchDiscoverTeams() }
            .onSuccess { _discoverTeams.value = it }

        val res = Stage3SyncHelper.withRetry { StageRemoteApi.fetchProjects() }
        res.onSuccess { remote ->
            _projects.value = remote
            val uid = SessionRepository.session.value?.id.orEmpty()
            val mergedFiles = mutableListOf<ProjectFileItem>()
            val mergedVersions = mutableListOf<FileVersionItem>()
            val mergedMessages = mutableListOf<TeamMessageItem>()
            var anyFilesFetched = false
            var anyVersionsFetched = false
            var anyMsgsFetched = false

            remote.forEach { proj ->
                StageRemoteApi.fetchProjectFiles(proj.id).onSuccess {
                    anyFilesFetched = true
                    mergedFiles += it
                }
                StageRemoteApi.fetchProjectVersions(proj.id).onSuccess {
                    anyVersionsFetched = true
                    mergedVersions += it
                }
                StageRemoteApi.fetchProjectMessages(proj.id, uid).onSuccess {
                    anyMsgsFetched = true
                    mergedMessages += it
                }
            }
            if (remote.isEmpty() || anyFilesFetched) _files.value = mergedFiles
            if (remote.isEmpty() || anyVersionsFetched) _versions.value = mergedVersions
            if (remote.isEmpty() || anyMsgsFetched) _teamMessages.value = mergedMessages
            _syncState.value = Stage3SyncHelper.SyncState.SYNCED
            persist()
        }.onFailure { err ->
            _syncState.value = Stage3SyncHelper.SyncState.ERROR
            _lastSyncError.value = Stage3SyncHelper.classify(err).userMessage
        }
        return res
    }

    fun connectLiveChat(projectId: String) {
        if (!EduSyncApiClient.hasToken() || projectId.isBlank()) return
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val syncMessages: () -> Unit = {
            scope.launch {
                val uid = SessionRepository.session.value?.id.orEmpty()
                StageRemoteApi.fetchProjectMessages(projectId, uid).onSuccess { remoteMsgs ->
                    _teamMessages.value = _teamMessages.value.filterNot { it.projectId == projectId } + remoteMsgs
                    persist()
                }
            }
        }
        val syncFilesAndVersions: () -> Unit = {
            scope.launch {
                StageRemoteApi.fetchProjectFiles(projectId).onSuccess { remoteFiles ->
                    _files.value = _files.value.filterNot { it.projectId == projectId } + remoteFiles
                    persist()
                }
                StageRemoteApi.fetchProjectVersions(projectId).onSuccess { remoteVersions ->
                    val projectFileIds = _files.value.filter { it.projectId == projectId }.map { it.id }.toSet()
                    _versions.value = remoteVersions + _versions.value.filterNot { it.fileId in projectFileIds }
                    persist()
                }
            }
        }
        val syncProjects: () -> Unit = {
            scope.launch {
                StageRemoteApi.fetchProjects().onSuccess { remote ->
                    _projects.value = remote
                    persist()
                }
            }
        }

        // Initial catch-up for this project only (never wipes other projects' cached messages)
        syncMessages()

        com.edusync.core.data.remote.Stage3WsClient.connectProjectDetailed(
            projectId = projectId,
            onEvent = { eventType, _ ->
                when (eventType) {
                    "TEAM_CHAT_NEW" -> syncMessages()
                    "PROJECT_FILE_UPDATED", "PROJECT_FILE_DELETED" -> syncFilesAndVersions()
                    "PROJECT_UPDATED", "PROJECT_MEMBER_JOINED", "PROJECT_MEMBER_LEFT", "PROJECT_VERIFIED" -> syncProjects()
                    "PROJECT_CONNECTED" -> Unit
                    else -> syncMessages()
                }
            },
            onReconnected = {
                syncMessages()
                syncFilesAndVersions()
                syncProjects()
            }
        )
    }

    fun disconnectLiveChat() {
        com.edusync.core.data.remote.Stage3WsClient.stop()
    }

    fun linkProblemToProject(projectId: String, problemId: String) {
        _projects.value = _projects.value.map {
            if (it.id == projectId) it.copy(problemStatementId = problemId, updatedAt = "Just now") else it
        }
        persist()
        if (EduSyncApiClient.hasToken()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                Stage3SyncHelper.withRetry {
                    StageRemoteApi.updateProject(projectId = projectId, problemStatementId = problemId)
                }.onFailure { err ->
                    _lastSyncError.value = Stage3SyncHelper.classify(err).userMessage
                }
            }
        }
    }

    suspend fun deleteFileAsync(projectId: String, fileId: String): Result<Unit> {
        val snapshot = _files.value
        _files.value = _files.value.filterNot { it.id == fileId }
        persist()
        if (!EduSyncApiClient.hasToken()) return Result.success(Unit)
        val res = Stage3SyncHelper.withRetry { StageRemoteApi.deleteProjectFile(projectId, fileId) }
        res.onFailure { err ->
            _files.value = snapshot
            _lastSyncError.value = Stage3SyncHelper.classify(err).userMessage
            persist()
        }
        return res
    }

    fun createFile(projectId: String, path: String) {
        val trimmedPath = path.trim()
        val lang = when (trimmedPath.substringAfterLast('.', "").lowercase()) {
            "py" -> "python"
            "js", "ts" -> "javascript"
            "kt" -> "kotlin"
            else -> "plaintext"
        }
        val content = "// $trimmedPath\n"
        _files.value = _files.value + ProjectFileItem(
            id = "f-${System.currentTimeMillis()}",
            projectId = projectId,
            path = trimmedPath,
            content = content,
            language = lang
        )
        persist()
        if (EduSyncApiClient.hasToken()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                StageRemoteApi.saveProjectFile(projectId, trimmedPath, content, lang).onSuccess {
                    StageRemoteApi.fetchProjectFiles(projectId).onSuccess { remoteFiles ->
                        _files.value = _files.value.filterNot { it.projectId == projectId } + remoteFiles
                        persist()
                    }
                }
            }
        }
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
        if (EduSyncApiClient.hasToken()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                StageRemoteApi.saveProjectFile(file.projectId, file.path, newContent, file.language)
            }
        }
    }

    fun sendTeamMessage(projectId: String, content: String) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return
        val user = SessionRepository.session.value?.name ?: "Aarav Kumar"
        _teamMessages.value = _teamMessages.value + TeamMessageItem(
            id = "tm-${System.currentTimeMillis()}",
            projectId = projectId,
            senderName = user,
            isMe = true,
            content = trimmed,
            timeLabel = "Just now"
        )
        persist()
        if (EduSyncApiClient.hasToken()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                StageRemoteApi.sendProjectMessage(projectId, trimmed).onSuccess {
                    val uid = SessionRepository.session.value?.id.orEmpty()
                    StageRemoteApi.fetchProjectMessages(projectId, uid).onSuccess { remoteMsgs ->
                        _teamMessages.value = _teamMessages.value.filterNot { it.projectId == projectId } + remoteMsgs
                        persist()
                    }
                }
            }
        }
    }

    fun addTeamMember(projectId: String, memberName: String) {
        val trimmed = memberName.trim()
        if (trimmed.isEmpty()) return
        _projects.value = _projects.value.map { proj ->
            if (proj.id == projectId) {
                proj.copy(members = proj.members + TeamMemberItem("u-${System.currentTimeMillis()}", trimmed, "MEMBER"))
            } else proj
        }
        persist()
        if (EduSyncApiClient.hasToken()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                val res = if (trimmed.contains("@")) {
                    StageRemoteApi.addProjectMember(projectId = projectId, email = trimmed)
                } else {
                    StageRemoteApi.addProjectMember(projectId = projectId, registerNumber = trimmed)
                }
                res.onSuccess {
                    StageRemoteApi.fetchProjects().onSuccess { remote ->
                        _projects.value = remote
                        persist()
                    }
                }.onFailure { err ->
                    _lastSyncError.value = Stage3SyncHelper.classify(err).userMessage
                }
            }
        }
    }

    suspend fun removeTeamMemberAsync(projectId: String, userId: String): Result<Unit> {
        if (!EduSyncApiClient.hasToken()) {
            _projects.value = _projects.value.map { proj ->
                if (proj.id == projectId) proj.copy(members = proj.members.filterNot { it.userId == userId }) else proj
            }
            persist()
            return Result.success(Unit)
        }
        val res = StageRemoteApi.removeProjectMember(projectId, userId)
        res.onSuccess {
            StageRemoteApi.fetchProjects().onSuccess { remote ->
                _projects.value = remote
                persist()
            }
        }.onFailure { err ->
            _lastSyncError.value = Stage3SyncHelper.classify(err).userMessage
        }
        return res
    }

    fun joinDiscoverTeam(teamId: String) {
        _discoverTeams.value = _discoverTeams.value.map {
            if (it.id == teamId) it.copy(joined = true, memberCount = it.memberCount + 1) else it
        }
        persist()
        if (EduSyncApiClient.hasToken()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                Stage3SyncHelper.withRetry { StageRemoteApi.joinProject(teamId) }
                    .onSuccess { syncFromBackend() }
                    .onFailure { err ->
                        _lastSyncError.value = Stage3SyncHelper.classify(err).userMessage
                    }
            }
        }
    }

    private fun persist() {
        saveStore?.let { save -> runCatching { save(serializeState()) } }
    }

    internal fun serializeState(): String = buildString {
        _projects.value.forEach { p ->
            appendLine(
                PersistenceCodec.joinFields(
                    "PR", p.id, p.name, p.description, p.ownerName, p.status,
                    p.problemStatementId ?: "", p.updatedAt, p.teamName, p.verifiedByFaculty ?: ""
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
                            updatedAt = p[7], teamName = p[8], members = emptyList(),
                            verifiedByFaculty = p.getOrNull(9)?.ifEmpty { null }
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
