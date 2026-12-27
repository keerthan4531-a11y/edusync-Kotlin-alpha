package com.edusync.core.data.remote

import com.edusync.core.model.ExperienceItem
import com.edusync.core.model.OtherCertificateItem
import com.edusync.core.model.StudentAcademicProfile
import com.edusync.core.model.StudentProjectItem
import com.edusync.core.model.UserRole
import com.edusync.core.model.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RemoteProfileSnapshot(
    val user: UserSession,
    val academic: StudentAcademicProfile,
    val hasExtendedFields: Boolean = true
)

/**
 * Modular REST client for extended student profile (`/api/users/profile`)
 * and portfolio CRUD (`/api/portfolio/...`).
 */
object ProfilePortfolioRemoteApi {

    suspend fun fetchProfile(): Result<RemoteProfileSnapshot> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedGet("/api/users/profile").mapCatching { root ->
            parseSnapshot(root.obj("data") ?: error("Missing profile data"))
        }
    }

    suspend fun updateProfile(
        name: String,
        email: String = "",
        registerNumber: String,
        year: String,
        departmentName: String,
        phone: String,
        bio: String,
        skills: List<String>,
        githubUrl: String,
        linkedinUrl: String
    ): Result<RemoteProfileSnapshot> = withContext(Dispatchers.IO) {
        val body = buildString {
            append('{')
            append("\"name\":").append('"').append(MiniJson.escape(name.trim())).append('"')
            if (email.trim().isNotEmpty()) {
                append(",\"email\":").append('"').append(MiniJson.escape(email.trim().lowercase())).append('"')
            }
            append(",\"register_number\":").append('"').append(MiniJson.escape(registerNumber.trim().uppercase())).append('"')
            append(",\"year\":").append('"').append(MiniJson.escape(year.trim())).append('"')
            if (departmentName.trim().length >= 2) {
                append(",\"department_name\":").append('"').append(MiniJson.escape(departmentName.trim())).append('"')
            }
            append(",\"phone\":").append('"').append(MiniJson.escape(phone.trim())).append('"')
            append(",\"bio\":").append('"').append(MiniJson.escape(bio.trim())).append('"')
            append(",\"github_url\":").append('"').append(MiniJson.escape(githubUrl.trim())).append('"')
            append(",\"linkedin_url\":").append('"').append(MiniJson.escape(linkedinUrl.trim())).append('"')
            append(",\"skills\":[")
            skills.take(25).forEachIndexed { idx, s ->
                if (idx > 0) append(',')
                append('"').append(MiniJson.escape(s.trim())).append('"')
            }
            append("]}")
        }
        EduSyncApiClient.authedPut("/api/users/profile", body).mapCatching { root ->
            parseSnapshot(root.obj("data") ?: error("Missing updated profile"))
        }
    }

    private fun parseSnapshot(u: Map<String, Any?>): RemoteProfileSnapshot {
        val role = when (u.str("role")) {
            "FACULTY" -> UserRole.FACULTY
            "HOD" -> UserRole.HOD
            "AI_ADMIN" -> UserRole.AI_ADMIN
            else -> UserRole.STUDENT
        }
        val dept = u.str("department_name")
        val regNo = u["register_number"]?.toString()?.takeUnless { it == "null" }.orEmpty()
        val year = u["year"]?.toString()?.takeUnless { it == "null" }.orEmpty()
        val phone = u["phone"]?.toString()?.takeUnless { it == "null" }.orEmpty()
        val bio = u["bio"]?.toString()?.takeUnless { it == "null" }.orEmpty()
        val github = u["github_url"]?.toString()?.takeUnless { it == "null" }.orEmpty()
        val linkedin = u["linkedin_url"]?.toString()?.takeUnless { it == "null" }.orEmpty()
        val shareSlug = u["profile_share_slug"]?.toString()?.takeUnless { it == "null" }.orEmpty()
        val skillsList = (u["skills"] as? List<*>)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            ?.take(25)
            .orEmpty()

        val user = UserSession(
            id = u.str("id"),
            name = u.str("name"),
            email = u.str("email"),
            role = role,
            xp = u.intVal("xp", 0),
            coins = u.intVal("coins", 0),
            level = u.intVal("level", 1),
            currentStreak = u.intVal("current_streak", 0),
            longestStreak = u.intVal("longest_streak", 0),
            departmentName = dept.ifBlank { "Computer Science" }
        )
        val academic = StudentAcademicProfile(
            studentId = regNo,
            batch = "",
            semester = 0,
            phone = phone,
            bio = bio,
            github = github,
            linkedin = linkedin,
            skills = skillsList.joinToString(", "),
            registerNumber = regNo,
            year = year,
            department = dept,
            shareSlug = shareSlug.ifBlank { regNo.lowercase().ifBlank { user.id } }
        )
        val hasExtended = u.containsKey("profile_share_slug") || u.containsKey("register_number") || u.containsKey("skills")
        return RemoteProfileSnapshot(
            user = user,
            academic = academic,
            hasExtendedFields = hasExtended
        )
    }

    // ---- Other Certificates ----

    suspend fun fetchOtherCertificates(): Result<List<OtherCertificateItem>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.authedGet("/api/portfolio/other-certificates").mapCatching { root ->
                root.arr("data").map { c ->
                    OtherCertificateItem(
                        id = c.str("_id").ifBlank { c.str("id") },
                        title = c.str("title"),
                        issuer = c.str("issuer"),
                        issueDate = c.str("issue_date"),
                        credentialUrl = c.str("credential_url")
                    )
                }
            }
        }

    suspend fun createOtherCertificate(
        title: String,
        issuer: String,
        issueDate: String,
        credentialUrl: String
    ): Result<OtherCertificateItem> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "title" to title.trim(),
            "issuer" to issuer.trim(),
            "issue_date" to issueDate.trim(),
            "credential_url" to credentialUrl.trim()
        )
        EduSyncApiClient.authedPost("/api/portfolio/other-certificates", body).mapCatching { root ->
            val c = root.obj("data") ?: error("Missing certificate")
            OtherCertificateItem(
                id = c.str("_id").ifBlank { c.str("id") },
                title = c.str("title"),
                issuer = c.str("issuer"),
                issueDate = c.str("issue_date"),
                credentialUrl = c.str("credential_url")
            )
        }
    }

    suspend fun deleteOtherCertificate(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedDelete("/api/portfolio/other-certificates/$id").map { }
    }

    // ---- Experiences ----

    suspend fun fetchExperiences(): Result<List<ExperienceItem>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedGet("/api/portfolio/experiences").mapCatching { root ->
            root.arr("data").map { e ->
                ExperienceItem(
                    id = e.str("_id").ifBlank { e.str("id") },
                    roleTitle = e.str("role_title"),
                    organization = e.str("organization"),
                    duration = e.str("duration"),
                    description = e.str("description")
                )
            }
        }
    }

    suspend fun createExperience(
        roleTitle: String,
        organization: String,
        duration: String,
        description: String
    ): Result<ExperienceItem> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "role_title" to roleTitle.trim(),
            "organization" to organization.trim(),
            "duration" to duration.trim(),
            "description" to description.trim()
        )
        EduSyncApiClient.authedPost("/api/portfolio/experiences", body).mapCatching { root ->
            val e = root.obj("data") ?: error("Missing experience")
            ExperienceItem(
                id = e.str("_id").ifBlank { e.str("id") },
                roleTitle = e.str("role_title"),
                organization = e.str("organization"),
                duration = e.str("duration"),
                description = e.str("description")
            )
        }
    }

    suspend fun deleteExperience(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedDelete("/api/portfolio/experiences/$id").map { }
    }

    // ---- Projects ----

    suspend fun fetchProjects(): Result<List<StudentProjectItem>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedGet("/api/portfolio/projects").mapCatching { root ->
            root.arr("data").map { p ->
                StudentProjectItem(
                    id = p.str("_id").ifBlank { p.str("id") },
                    title = p.str("title"),
                    techStack = p.str("tech_stack"),
                    summary = p.str("summary"),
                    projectUrl = p.str("project_url")
                )
            }
        }
    }

    suspend fun createProject(
        title: String,
        techStack: String,
        summary: String,
        projectUrl: String
    ): Result<StudentProjectItem> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "title" to title.trim(),
            "tech_stack" to techStack.trim(),
            "summary" to summary.trim(),
            "project_url" to projectUrl.trim()
        )
        EduSyncApiClient.authedPost("/api/portfolio/projects", body).mapCatching { root ->
            val p = root.obj("data") ?: error("Missing project")
            StudentProjectItem(
                id = p.str("_id").ifBlank { p.str("id") },
                title = p.str("title"),
                techStack = p.str("tech_stack"),
                summary = p.str("summary"),
                projectUrl = p.str("project_url")
            )
        }
    }

    suspend fun deleteProject(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.authedDelete("/api/portfolio/projects/$id").map { }
    }
}
