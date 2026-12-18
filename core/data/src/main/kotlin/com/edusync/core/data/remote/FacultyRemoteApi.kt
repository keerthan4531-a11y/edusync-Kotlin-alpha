package com.edusync.core.data.remote

import com.edusync.core.model.FacultyClassroom
import com.edusync.core.model.FacultySubmission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
}
