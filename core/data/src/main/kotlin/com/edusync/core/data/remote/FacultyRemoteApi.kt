package com.edusync.core.data.remote

import com.edusync.core.model.ClassroomStudent
import com.edusync.core.model.FacultyClassroom
import com.edusync.core.model.FacultySubmission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RemoteClassroomMessage(
    val id: String,
    val classroomId: String,
    val senderId: String,
    val senderName: String,
    val senderRole: String,
    val content: String,
    val createdAt: String
)

/**
 * Modular REST client for Faculty endpoints (`/api/faculty/...`).
 */
object FacultyRemoteApi {

    suspend fun fetchFacultyClassrooms(): Result<List<FacultyClassroom>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/faculty/classrooms", null).mapCatching { root ->
                root.arr("data").map { c ->
                    FacultyClassroom(
                        id = c.str("id"),
                        name = c.str("name"),
                        subject = c.str("subject"),
                        code = c.str("code"),
                        studentCount = c.intVal("student_count"),
                        assignmentCount = c.intVal("assignment_count"),
                        description = c.str("description")
                    )
                }
            }
        }

    suspend fun fetchGradingQueue(): Result<List<FacultySubmission>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/faculty/grading/queue", null).mapCatching { root ->
                root.arr("data").map { s ->
                    FacultySubmission(
                        id = s.str("_id").ifBlank { s.str("id") },
                        studentName = s.str("student_name"),
                        studentEmail = s.str("student_email"),
                        assignmentTitle = s.str("assignment_id"),
                        classroomId = s.str("classroom_id"),
                        classroomName = s.str("classroom_id"),
                        status = if (s.str("status").equals("GRADED", ignoreCase = true)) "Graded" else "Pending",
                        grade = if (s["score"] == null) null else s.intVal("score"),
                        feedback = s.str("feedback"),
                        submittedAt = s.str("submitted_at").take(16)
                    )
                }
            }
        }

    suspend fun createClassroom(
        name: String,
        subject: String,
        description: String
    ): Result<FacultyClassroom> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "name" to name.trim(),
            "subject" to subject.trim(),
            "description" to description.trim()
        )
        EduSyncApiClient.executeAuthed("POST", "/api/faculty/classrooms", body).mapCatching { root ->
            val c = root.obj("data") ?: error("Missing classroom data")
            FacultyClassroom(
                id = c.str("id"),
                name = c.str("name"),
                subject = c.str("subject"),
                code = c.str("code"),
                studentCount = c.intVal("student_count"),
                assignmentCount = 0,
                description = c.str("description")
            )
        }
    }

    suspend fun postAnnouncement(classroomId: String, message: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("message" to message.trim())
            EduSyncApiClient.executeAuthed(
                "POST",
                "/api/faculty/classrooms/$classroomId/announcements",
                body
            ).map { }
        }

    suspend fun createAssignment(
        classroomId: String,
        title: String,
        description: String,
        dueDate: String,
        maxPoints: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "title" to title.trim(),
            "description" to description.trim().ifBlank { title.trim() },
            "due_date" to dueDate.trim(),
            "max_points" to maxPoints.coerceIn(10, 500),
            "xp_reward" to 75,
            "coin_reward" to 40
        )
        EduSyncApiClient.executeAuthed(
            "POST",
            "/api/faculty/classrooms/$classroomId/assignments",
            body
        ).map { }
    }

    suspend fun fetchClassroomStudents(classroomId: String): Result<List<ClassroomStudent>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed(
                "GET",
                "/api/faculty/classrooms/$classroomId/students",
                null
            ).mapCatching { root ->
                root.arr("data").map { st ->
                    ClassroomStudent(
                        id = st.str("id").ifBlank { st.str("_id") },
                        classroomId = classroomId,
                        name = st.str("name"),
                        email = st.str("email"),
                        rollNumber = st.str("department").ifBlank { "STU" },
                        attendancePercent = 100
                    )
                }
            }
        }

    suspend fun gradeSubmission(
        submissionId: String,
        score: Int,
        feedback: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("score" to score, "feedback" to feedback.trim())
        EduSyncApiClient.executeAuthed(
            "POST",
            "/api/faculty/submissions/$submissionId/grade",
            body
        ).map { }
    }

    suspend fun inviteStudent(classroomId: String, studentEmail: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("student_email" to studentEmail.trim())
            EduSyncApiClient.executeAuthed(
                "POST",
                "/api/faculty/classrooms/$classroomId/invite",
                body
            ).map { }
        }

    suspend fun fetchClassroomMessages(classroomId: String): Result<List<RemoteClassroomMessage>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed(
                "GET",
                "/api/classrooms/$classroomId/messages",
                null
            ).mapCatching { root ->
                root.arr("data").map { m ->
                    RemoteClassroomMessage(
                        id = m.str("_id").ifBlank { m.str("id") },
                        classroomId = m.str("classroom_id"),
                        senderId = m.str("sender_id"),
                        senderName = m.str("sender_name"),
                        senderRole = m.str("sender_role"),
                        content = m.str("content"),
                        createdAt = m.str("created_at").take(16).replace("T", " ")
                    )
                }
            }
        }

    suspend fun sendClassroomMessage(
        classroomId: String,
        content: String
    ): Result<RemoteClassroomMessage> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("content" to content.trim())
        EduSyncApiClient.executeAuthed(
            "POST",
            "/api/classrooms/$classroomId/messages",
            body
        ).mapCatching { root ->
            val m = root.obj("data") ?: error("Missing message data")
            RemoteClassroomMessage(
                id = m.str("_id").ifBlank { m.str("id") },
                classroomId = m.str("classroom_id"),
                senderId = m.str("sender_id"),
                senderName = m.str("sender_name"),
                senderRole = m.str("sender_role"),
                content = m.str("content"),
                createdAt = m.str("created_at").take(16).replace("T", " ")
            )
        }
    }
}
