package com.edusync.core.data.remote

import com.edusync.core.model.AlumniMember
import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.ApprovalStatus
import com.edusync.core.model.CodingChallenge
import com.edusync.core.model.DiscoverTeamItem
import com.edusync.core.model.FacultyClassroom
import com.edusync.core.model.HodApprovalItem
import com.edusync.core.model.FileVersionItem
import com.edusync.core.model.JobOpeningItem
import com.edusync.core.model.ProblemStatementItem
import com.edusync.core.model.ProjectFileItem
import com.edusync.core.model.ProjectItem
import com.edusync.core.model.ResumeDraft
import com.edusync.core.model.TeamMemberItem
import com.edusync.core.model.TeamMessageItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RemoteCodeRunResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val passedAll: Boolean,
    val xpAwarded: Int
)

/**
 * Modular remote API bridge for Stage 1-4, Faculty & HOD live endpoints.
 */
object StageRemoteApi {

    suspend fun fetchStage2Challenges(): Result<List<CodingChallenge>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedGet("/api/stage2/challenges").mapCatching { root ->
            root.arr("data").map { m ->
                val langs = (m["languages"] as? List<*>)?.mapNotNull { it?.toString() }
                    ?: listOf("python", "javascript")
                val starterObj = m.obj("starter_code").orEmpty()
                val starterMap = starterObj.mapValues { (_, v) -> v?.toString().orEmpty() }
                val cases = m.arr("test_cases").map { tc ->
                    tc.str("stdin") to tc.str("expected_stdout")
                }
                CodingChallenge(
                    id = m.str("_id"),
                    title = m.str("title"),
                    description = m.str("description"),
                    difficulty = m.str("difficulty", "Easy"),
                    languages = langs,
                    rewardXp = m.intVal("xp_reward", 100),
                    rewardCoins = m.intVal("coin_reward", 50),
                    initialCode = starterMap,
                    testCases = cases
                )
            }
        }
    }

    suspend fun executeCode(
        language: String,
        sourceCode: String,
        stdin: String = "",
        challengeId: String? = null
    ): Result<RemoteCodeRunResult> = withContext(Dispatchers.IO) {
        val body = if (challengeId != null) {
            MiniJson.obj(
                "language" to language,
                "source_code" to sourceCode,
                "stdin" to stdin,
                "challenge_id" to challengeId
            )
        } else {
            MiniJson.obj(
                "language" to language,
                "source_code" to sourceCode,
                "stdin" to stdin
            )
        }
        EduSyncApiClient.authedPost("/api/compiler/execute", body).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing compiler output")
            RemoteCodeRunResult(
                stdout = d.str("stdout"),
                stderr = d.str("stderr"),
                exitCode = d.intVal("exit_code", 0),
                passedAll = d.bool("passed_all"),
                xpAwarded = d.intVal("xp_awarded", 0)
            )
        }
    }

    suspend fun fetchProblemStatements(): Result<List<ProblemStatementItem>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedGet("/api/problem-statements").mapCatching { root ->
                root.arr("data").map { m ->
                    ProblemStatementItem(
                        id = m.str("_id"),
                        title = m.str("title"),
                        description = m.str("description"),
                        domain = m.str("category")
                    )
                }
            }
        }

    suspend fun fetchProjects(): Result<List<ProjectItem>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedGet("/api/projects").mapCatching { root ->
            root.arr("data").map { m ->
                val memberIds = (m["member_ids"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
                val rawAdvisor = m["verified_by_faculty"]?.toString()?.trim()
                ProjectItem(
                    id = m.str("_id"),
                    name = m.str("name"),
                    description = m.str("description"),
                    ownerName = m.str("owner_name"),
                    status = m.str("status", "ACTIVE"),
                    problemStatementId = m["problem_statement_id"]?.toString()?.takeIf { it.isNotBlank() && it != "null" },
                    updatedAt = m.str("updated_at").take(10),
                    teamName = m.str("team_name"),
                    members = memberIds.mapIndexed { idx, uid ->
                        TeamMemberItem(
                            userId = uid,
                            name = if (idx == 0) m.str("owner_name") else uid,
                            roleInTeam = if (idx == 0) "OWNER" else "MEMBER"
                        )
                    },
                    verifiedByFaculty = rawAdvisor?.takeIf { it.isNotBlank() && it != "null" }
                )
            }
        }
    }

    suspend fun createProject(
        name: String,
        description: String,
        problemId: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "name" to name,
            "description" to description,
            "problem_statement_id" to problemId
        )
        EduSyncApiClient.authedPost("/api/projects", body).map { }
    }

    suspend fun fetchProjectFiles(projectId: String): Result<List<ProjectFileItem>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedGet("/api/projects/$projectId/files").mapCatching { root ->
                root.arr("data").map { m ->
                    ProjectFileItem(
                        id = m.str("_id"),
                        projectId = m.str("project_id"),
                        path = m.str("path"),
                        content = m.str("content"),
                        language = m.str("language", "text")
                    )
                }
            }
        }

    suspend fun saveProjectFile(
        projectId: String,
        path: String,
        content: String,
        language: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("path" to path, "content" to content, "language" to language)
        EduSyncApiClient.authedPost("/api/projects/$projectId/files", body).map { }
    }

    suspend fun fetchProjectVersions(projectId: String): Result<List<FileVersionItem>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedGet("/api/projects/$projectId/versions").mapCatching { root ->
                root.arr("data").map { m ->
                    FileVersionItem(
                        id = m.str("_id"),
                        fileId = m.str("file_id"),
                        filePath = m.str("path"),
                        updatedBy = m.str("author_name"),
                        timestamp = m.str("created_at").take(16).replace('T', ' ')
                    )
                }
            }
        }

    suspend fun fetchProjectMessages(
        projectId: String,
        currentUserId: String
    ): Result<List<TeamMessageItem>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedGet("/api/projects/$projectId/messages").mapCatching { root ->
            root.arr("data").map { m ->
                TeamMessageItem(
                    id = m.str("_id"),
                    projectId = m.str("project_id"),
                    senderName = m.str("sender_name"),
                    isMe = m.str("sender_id") == currentUserId,
                    content = m.str("message"),
                    timeLabel = m.str("created_at").take(16).replace('T', ' ')
                )
            }
        }
    }

    suspend fun sendProjectMessage(projectId: String, message: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedPost(
                "/api/projects/$projectId/messages",
                MiniJson.obj("message" to message)
            ).map { }
        }

    suspend fun verifyProject(projectId: String, facultyAdvisor: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedPost(
                "/api/projects/$projectId/verify",
                MiniJson.obj("faculty_advisor" to facultyAdvisor)
            ).map { }
        }

    suspend fun fetchDiscoverTeams(): Result<List<DiscoverTeamItem>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedGet("/api/projects/discover").mapCatching { root ->
                root.arr("data").map { m ->
                    DiscoverTeamItem(
                        id = m.str("_id").ifBlank { m.str("id") },
                        name = m.str("team_name").ifBlank { m.str("name") },
                        projectTitle = m.str("name").ifBlank { m.str("description") },
                        memberCount = m.intVal("member_count", 1),
                        joined = false
                    )
                }
            }
        }

    suspend fun joinProject(projectId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedPost("/api/projects/$projectId/join", "{}").map { }
        }

    suspend fun updateProject(
        projectId: String,
        name: String? = null,
        description: String? = null,
        teamName: String? = null,
        problemStatementId: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val pairs = mutableListOf<Pair<String, Any?>>()
        if (name != null) pairs += "name" to name
        if (description != null) pairs += "description" to description
        if (teamName != null) pairs += "team_name" to teamName
        if (problemStatementId != null) pairs += "problem_statement_id" to problemStatementId
        EduSyncApiClient.authedPatch(
            "/api/projects/$projectId",
            MiniJson.obj(*pairs.toTypedArray())
        ).map { }
    }

    suspend fun addProjectMember(
        projectId: String,
        userId: String? = null,
        email: String? = null,
        registerNumber: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val pairs = mutableListOf<Pair<String, Any?>>()
        if (!userId.isNullOrBlank()) pairs += "user_id" to userId.trim()
        if (!email.isNullOrBlank()) pairs += "email" to email.trim()
        if (!registerNumber.isNullOrBlank()) pairs += "register_number" to registerNumber.trim()
        EduSyncApiClient.authedPost(
            "/api/projects/$projectId/members",
            MiniJson.obj(*pairs.toTypedArray())
        ).map { }
    }

    suspend fun removeProjectMember(projectId: String, userId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedDelete("/api/projects/$projectId/members/$userId").map { }
        }

    suspend fun deleteProjectFile(projectId: String, fileId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedDelete("/api/projects/$projectId/files/$fileId").map { }
        }

    suspend fun fetchJobs(): Result<List<JobOpeningItem>> = withContext(Dispatchers.IO) {
        val jobsRes = EduSyncApiClient.authedGet("/api/jobs")
        val appsRes = EduSyncApiClient.authedGet("/api/jobs/applications")
        jobsRes.mapCatching { root ->
            val appliedIds = appsRes.getOrNull()?.arr("data")?.map { it.str("job_id") }?.toSet().orEmpty()
            root.arr("data").map { m ->
                val id = m.str("_id")
                val skills = (m["skills"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
                JobOpeningItem(
                    id = id,
                    role = m.str("title"),
                    company = m.str("company"),
                    location = m.str("location"),
                    packageLpa = m.str("ctc"),
                    skillsRequired = skills,
                    matchScore = 85,
                    applied = appliedIds.contains(id)
                )
            }
        }
    }

    suspend fun applyJob(jobId: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedPost("/api/jobs/$jobId/apply", "{}").map { }
    }

    suspend fun fetchResume(): Result<ResumeDraft?> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedGet("/api/resume").mapCatching { root ->
            val d = root.obj("data") ?: return@mapCatching null
            val skillsList = (d["skills"] as? List<*>)
                ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            ResumeDraft(
                fullName = d.str("full_name"),
                headline = d.str("headline"),
                summary = d.str("education"),
                skills = skillsList.joinToString(", "),
                projects = d.str("projects_summary")
            )
        }
    }

    suspend fun saveResume(draft: ResumeDraft): Result<Unit> = withContext(Dispatchers.IO) {
        val skillsJson = draft.skills.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val body = buildString {
            append('{')
            append("\"full_name\":\"").append(MiniJson.escape(draft.fullName)).append("\",")
            append("\"headline\":\"").append(MiniJson.escape(draft.headline)).append("\",")
            append("\"skills\":[").append(skillsJson.joinToString(",") { "\"${MiniJson.escape(it)}\"" }).append("],")
            append("\"projects_summary\":\"").append(MiniJson.escape(draft.projects)).append("\",")
            append("\"education\":\"").append(MiniJson.escape(draft.summary)).append("\"")
            append('}')
        }
        EduSyncApiClient.authedPut("/api/resume", body).map { }
    }

    suspend fun fetchAlumni(): Result<List<AlumniMember>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedGet("/api/alumni").mapCatching { root ->
            root.arr("data").map { m ->
                AlumniMember(
                    id = m.str("_id"),
                    name = m.str("name"),
                    company = m.str("company"),
                    role = m.str("role_title"),
                    batch = m.str("batch"),
                    connected = false
                )
            }
        }
    }

    suspend fun fetchFacultyClassrooms(): Result<List<FacultyClassroom>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedGet("/api/faculty/classrooms").mapCatching { root ->
                root.arr("data").map { m ->
                    FacultyClassroom(
                        id = m.str("_id").ifBlank { m.str("id") },
                        name = m.str("name"),
                        subject = m.str("subject"),
                        code = m.str("code"),
                        studentCount = m.intVal("student_count", 0),
                        assignmentCount = 0,
                        description = m.str("description")
                    )
                }
            }
        }

    suspend fun fetchHodApprovals(): Result<List<HodApprovalItem>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedGet("/api/hod/approvals").mapCatching { root ->
            root.arr("data").map { m ->
                val priority = when (m.str("priority")) {
                    "URGENT" -> ApprovalPriority.URGENT
                    "HIGH" -> ApprovalPriority.HIGH
                    else -> ApprovalPriority.MEDIUM
                }
                val status = when (m.str("status")) {
                    "APPROVED" -> ApprovalStatus.APPROVED
                    "REJECTED" -> ApprovalStatus.REJECTED
                    else -> ApprovalStatus.PENDING
                }
                HodApprovalItem(
                    id = m.str("_id"),
                    title = m.str("title"),
                    type = m.str("category"),
                    requester = m.str("requester_name"),
                    priority = priority,
                    status = status,
                    submitted = m.str("created_at").take(10),
                    due = "-",
                    description = m.str("details")
                )
            }
        }
    }

    suspend fun actHodApproval(approvalId: String, approved: Boolean, remarks: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("approved" to approved, "remarks" to remarks)
            EduSyncApiClient.authedPost("/api/hod/approvals/$approvalId/action", body).map { }
        }
}
