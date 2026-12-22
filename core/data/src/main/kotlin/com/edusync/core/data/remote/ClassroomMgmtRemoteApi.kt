package com.edusync.core.data.remote

import com.edusync.core.model.AnnouncementReactionItem
import com.edusync.core.model.AnnouncementReplyItem
import com.edusync.core.model.ClassroomAnnouncement
import com.edusync.core.model.ClassroomMaterialItem
import com.edusync.core.model.ClassroomPersonItem
import com.edusync.core.model.FacultyClassroom
import com.edusync.core.model.HodClassroomItem
import com.edusync.core.model.PendingClassroomInvite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Modular REST client for Classroom lifecycle management, announcement reactions/replies,
 * materials, invites, safe student roster, unsubmit, leave, and HOD oversight endpoints.
 */
object ClassroomMgmtRemoteApi {

    internal fun parseFacultyClassroom(c: Map<String, Any?>): FacultyClassroom {
        val subj = c.str("subject")
        return FacultyClassroom(
            id = c.str("id").ifBlank { c.str("_id") },
            name = c.str("name"),
            subject = subj,
            code = c.str("code"),
            studentCount = c.intVal("student_count"),
            assignmentCount = c.intVal("assignment_count"),
            description = c.str("description"),
            department = c.str("department").ifBlank { subj },
            semester = c.str("semester"),
            archived = c.bool("archived", false),
            pendingGradingCount = c.intVal("pending_grading_count"),
            pendingInviteCount = c.intVal("pending_invite_count")
        )
    }

    internal fun parseReactions(raw: Map<String, Any?>): List<AnnouncementReactionItem> =
        raw.arr("reactions").map { r ->
            val users = (r["user_ids"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
            AnnouncementReactionItem(
                emoji = r.str("emoji"),
                userIds = users
            )
        }

    internal fun parseReplies(raw: Map<String, Any?>): List<AnnouncementReplyItem> =
        raw.arr("replies").map { r ->
            AnnouncementReplyItem(
                id = r.str("id").ifBlank { r.str("_id") },
                authorId = r.str("author_id"),
                authorName = r.str("author_name"),
                authorRole = r.str("author_role"),
                content = r.str("content"),
                createdAt = r.str("created_at").take(16).replace('T', ' ')
            )
        }

    internal fun parseFacultyAnnouncement(ann: Map<String, Any?>, fallbackClassroomId: String): ClassroomAnnouncement =
        ClassroomAnnouncement(
            id = ann.str("_id").ifBlank { ann.str("id") },
            classroomId = ann.str("classroom_id").ifBlank { fallbackClassroomId },
            author = ann.str("author_name").ifBlank { "Faculty" },
            message = ann.str("message"),
            timestamp = ann.str("created_at").take(16).replace('T', ' '),
            pinned = ann.bool("pinned", false),
            attachmentTag = ann.str("attachment_tag"),
            reactions = parseReactions(ann),
            replies = parseReplies(ann)
        )

    suspend fun createClassroom(
        name: String,
        subject: String,
        department: String,
        semester: String,
        description: String
    ): Result<FacultyClassroom> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "name" to name.trim(),
            "subject" to subject.trim(),
            "department" to department.trim(),
            "semester" to semester.trim(),
            "description" to description.trim()
        )
        EduSyncApiClient.executeAuthed("POST", "/api/faculty/classrooms", body).mapCatching { root ->
            parseFacultyClassroom(root.obj("data") ?: error("Missing classroom data"))
        }
    }

    suspend fun updateClassroom(
        classroomId: String,
        name: String? = null,
        subject: String? = null,
        department: String? = null,
        semester: String? = null,
        description: String? = null,
        archived: Boolean? = null
    ): Result<FacultyClassroom> = withContext(Dispatchers.IO) {
        val pairs = mutableListOf<Pair<String, Any?>>()
        if (name != null) pairs += "name" to name.trim()
        if (subject != null) pairs += "subject" to subject.trim()
        if (department != null) pairs += "department" to department.trim()
        if (semester != null) pairs += "semester" to semester.trim()
        if (description != null) pairs += "description" to description.trim()
        if (archived != null) pairs += "archived" to archived
        val body = MiniJson.obj(*pairs.toTypedArray())
        EduSyncApiClient.executeAuthed("PATCH", "/api/faculty/classrooms/$classroomId", body).mapCatching { root ->
            parseFacultyClassroom(root.obj("data") ?: error("Missing classroom data"))
        }
    }

    suspend fun regenerateCode(classroomId: String): Result<FacultyClassroom> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed(
                "POST",
                "/api/faculty/classrooms/$classroomId/regenerate-code",
                "{}"
            ).mapCatching { root ->
                parseFacultyClassroom(root.obj("data") ?: error("Missing classroom data"))
            }
        }

    suspend fun deleteClassroom(classroomId: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("DELETE", "/api/faculty/classrooms/$classroomId", null).map { }
    }

    suspend fun leaveClassroom(classroomId: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("POST", "/api/classrooms/$classroomId/leave", "{}").map { }
    }

    suspend fun postAnnouncement(
        classroomId: String,
        message: String,
        pinned: Boolean = false,
        attachmentTag: String = ""
    ): Result<ClassroomAnnouncement> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "message" to message.trim(),
            "pinned" to pinned,
            "attachment_tag" to attachmentTag.trim()
        )
        EduSyncApiClient.executeAuthed(
            "POST",
            "/api/faculty/classrooms/$classroomId/announcements",
            body
        ).mapCatching { root ->
            parseFacultyAnnouncement(root.obj("data") ?: error("Missing announcement"), classroomId)
        }
    }

    suspend fun updateAnnouncement(
        announcementId: String,
        message: String? = null,
        pinned: Boolean? = null
    ): Result<ClassroomAnnouncement> = withContext(Dispatchers.IO) {
        val pairs = mutableListOf<Pair<String, Any?>>()
        if (message != null) pairs += "message" to message.trim()
        if (pinned != null) pairs += "pinned" to pinned
        val body = MiniJson.obj(*pairs.toTypedArray())
        EduSyncApiClient.executeAuthed("PATCH", "/api/faculty/announcements/$announcementId", body).mapCatching { root ->
            parseFacultyAnnouncement(root.obj("data") ?: error("Missing announcement"), "")
        }
    }

    suspend fun deleteAnnouncement(announcementId: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("DELETE", "/api/faculty/announcements/$announcementId", null).map { }
    }

    suspend fun reactAnnouncement(announcementId: String, emoji: String): Result<ClassroomAnnouncement> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("emoji" to emoji)
            EduSyncApiClient.executeAuthed(
                "POST",
                "/api/classrooms/announcements/$announcementId/react",
                body
            ).mapCatching { root ->
                parseFacultyAnnouncement(root.obj("data") ?: error("Missing announcement"), "")
            }
        }

    suspend fun replyAnnouncement(announcementId: String, content: String): Result<ClassroomAnnouncement> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("content" to content.trim())
            EduSyncApiClient.executeAuthed(
                "POST",
                "/api/classrooms/announcements/$announcementId/reply",
                body
            ).mapCatching { root ->
                parseFacultyAnnouncement(root.obj("data") ?: error("Missing announcement"), "")
            }
        }

    suspend fun updateAssignment(
        assignmentId: String,
        title: String,
        description: String,
        dueDate: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "title" to title.trim(),
            "description" to description.trim(),
            "due_date" to dueDate.trim(),
            "max_points" to 100
        )
        EduSyncApiClient.executeAuthed("PATCH", "/api/faculty/assignments/$assignmentId", body).map { }
    }

    suspend fun deleteAssignment(assignmentId: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("DELETE", "/api/faculty/assignments/$assignmentId", null).map { }
    }

    suspend fun unsubmitAssignment(assignmentId: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("DELETE", "/api/assignments/$assignmentId/submission", null).map { }
    }

    suspend fun removeStudent(classroomId: String, studentId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed(
                "DELETE",
                "/api/faculty/classrooms/$classroomId/students/$studentId",
                null
            ).map { }
        }

    suspend fun fetchClassroomInvites(classroomId: String): Result<List<PendingClassroomInvite>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed(
                "GET",
                "/api/faculty/classrooms/$classroomId/invites",
                null
            ).mapCatching { root ->
                root.arr("data").map { m ->
                    PendingClassroomInvite(
                        requestId = m.str("_id").ifBlank { m.str("id") },
                        classroomId = m.str("classroom_id"),
                        classroomName = m.str("classroom_name"),
                        classroomCode = m.str("classroom_code"),
                        facultyName = m.str("faculty_name"),
                        facultyEmail = m.str("faculty_email"),
                        createdAt = m.str("created_at").take(10)
                    )
                }
            }
        }

    suspend fun cancelInvite(inviteId: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("DELETE", "/api/faculty/invites/$inviteId", null).map { }
    }

    suspend fun fetchMaterials(
        classroomId: String,
        asFaculty: Boolean = false
    ): Result<List<ClassroomMaterialItem>> =
        withContext(Dispatchers.IO) {
            val primaryPath = if (asFaculty) {
                "/api/faculty/classrooms/$classroomId/materials"
            } else {
                "/api/classrooms/$classroomId/materials"
            }
            EduSyncApiClient.executeAuthed("GET", primaryPath, null).mapCatching { root ->
                root.arr("data").map { m ->
                    ClassroomMaterialItem(
                        id = m.str("_id").ifBlank { m.str("id") },
                        classroomId = m.str("classroom_id").ifBlank { classroomId },
                        title = m.str("title"),
                        kind = m.str("kind").ifBlank { "LINK" },
                        urlOrContent = m.str("url_or_content"),
                        uploadedBy = m.str("uploaded_by"),
                        createdAt = m.str("created_at").take(16).replace('T', ' ')
                    )
                }
            }
        }

    suspend fun addMaterial(
        classroomId: String,
        title: String,
        kind: String,
        urlOrContent: String
    ): Result<ClassroomMaterialItem> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "title" to title.trim(),
            "kind" to kind.trim().uppercase(),
            "url_or_content" to urlOrContent.trim()
        )
        EduSyncApiClient.executeAuthed(
            "POST",
            "/api/faculty/classrooms/$classroomId/materials",
            body
        ).mapCatching { root ->
            val m = root.obj("data") ?: error("Missing material")
            ClassroomMaterialItem(
                id = m.str("_id").ifBlank { m.str("id") },
                classroomId = m.str("classroom_id").ifBlank { classroomId },
                title = m.str("title"),
                kind = m.str("kind").ifBlank { kind },
                urlOrContent = m.str("url_or_content"),
                uploadedBy = m.str("uploaded_by"),
                createdAt = m.str("created_at").take(16).replace('T', ' ')
            )
        }
    }

    suspend fun deleteMaterial(materialId: String): Result<Unit> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("DELETE", "/api/faculty/materials/$materialId", null).map { }
    }

    suspend fun fetchPeople(classroomId: String): Result<List<ClassroomPersonItem>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed(
                "GET",
                "/api/classrooms/$classroomId/people",
                null
            ).mapCatching { root ->
                root.arr("data").map { p ->
                    ClassroomPersonItem(
                        id = p.str("id").ifBlank { p.str("_id") },
                        name = p.str("name"),
                        role = p.str("role"),
                        department = p.str("department")
                    )
                }
            }
        }

    suspend fun hodListClassrooms(): Result<List<HodClassroomItem>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/hod/classrooms", null).mapCatching { root ->
            root.arr("data").map { c ->
                HodClassroomItem(
                    id = c.str("id").ifBlank { c.str("_id") },
                    name = c.str("name"),
                    code = c.str("code"),
                    department = c.str("department"),
                    semester = c.str("semester"),
                    archived = c.bool("archived", false),
                    facultyId = c.str("faculty_id"),
                    facultyName = c.str("faculty_name"),
                    facultyEmail = c.str("faculty_email"),
                    studentCount = c.intVal("student_count"),
                    assignmentCount = c.intVal("assignment_count"),
                    pendingGradingCount = c.intVal("pending_grading_count"),
                    isDuplicateName = c.bool("is_duplicate_name", false)
                )
            }
        }
    }

    suspend fun hodReassignFaculty(classroomId: String, facultyId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("faculty_id" to facultyId.trim())
            EduSyncApiClient.executeAuthed("PATCH", "/api/hod/classrooms/$classroomId/reassign", body).map { }
        }

    suspend fun hodSetArchived(classroomId: String, archived: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("archived" to archived)
            EduSyncApiClient.executeAuthed("PATCH", "/api/hod/classrooms/$classroomId/archive", body).map { }
        }
}
