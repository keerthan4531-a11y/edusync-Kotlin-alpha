package com.edusync.core.data.remote

import com.edusync.core.model.AttendanceRecord
import com.edusync.core.model.AttendanceSession
import com.edusync.core.model.ClassroomAnnouncement
import com.edusync.core.model.ClassroomAssignment
import com.edusync.core.model.ClassroomStudent
import com.edusync.core.model.FacultyClassroom
import com.edusync.core.model.FacultyLeaveApplication
import com.edusync.core.model.FacultyLeaveType
import com.edusync.core.model.FacultyScheduleSlot
import com.edusync.core.model.FacultySubmission
import com.edusync.core.model.LeaveStatus
import com.edusync.core.model.ScheduleSessionType
import com.edusync.core.model.StudentLeaveRequest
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
                        submittedAt = s.str("submitted_at").take(16).replace("T", " "),
                        submissionContent = s.str("content")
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

    suspend fun fetchFacultyAssignments(classroomId: String): Result<List<ClassroomAssignment>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed(
                "GET",
                "/api/faculty/classrooms/$classroomId/assignments",
                null
            ).mapCatching { root ->
                root.arr("data").map { a ->
                    ClassroomAssignment(
                        id = a.str("_id").ifBlank { a.str("id") },
                        classroomId = a.str("classroom_id").ifBlank { classroomId },
                        title = a.str("title"),
                        dueDate = a.str("due_date"),
                        maxMarks = a.intVal("max_points", 100),
                        submissionCount = 0
                    )
                }
            }
        }

    suspend fun fetchFacultyAnnouncements(classroomId: String): Result<List<ClassroomAnnouncement>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed(
                "GET",
                "/api/faculty/classrooms/$classroomId/announcements",
                null
            ).mapCatching { root ->
                root.arr("data").map { ann ->
                    ClassroomAnnouncement(
                        id = ann.str("_id").ifBlank { ann.str("id") },
                        classroomId = ann.str("classroom_id").ifBlank { classroomId },
                        author = ann.str("author_name").ifBlank { "Faculty" },
                        message = ann.str("message"),
                        timestamp = ann.str("created_at").take(16).replace("T", " ")
                    )
                }
            }
        }

    suspend fun fetchSchedule(): Result<List<FacultyScheduleSlot>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/faculty/schedule", null).mapCatching { root ->
                root.arr("data").map { s ->
                    val typeEnum = runCatching {
                        ScheduleSessionType.valueOf(s.str("session_type").uppercase())
                    }.getOrDefault(ScheduleSessionType.LECTURE)
                    FacultyScheduleSlot(
                        id = s.str("_id").ifBlank { s.str("id") },
                        dayOfWeek = s.str("day").ifBlank { "Monday" },
                        timeRange = s.str("time_slot").ifBlank { "09:00 AM - 09:50 AM" },
                        subject = s.str("subject"),
                        room = s.str("room"),
                        studentCount = 40,
                        type = typeEnum
                    )
                }
            }
        }

    suspend fun addScheduleSlot(
        day: String,
        timeSlot: String,
        subject: String,
        room: String,
        sessionType: String
    ): Result<FacultyScheduleSlot> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "day" to day.trim(),
            "time_slot" to timeSlot.trim(),
            "subject" to subject.trim(),
            "room" to room.trim(),
            "session_type" to sessionType.trim().uppercase()
        )
        EduSyncApiClient.executeAuthed("POST", "/api/faculty/schedule", body).mapCatching { root ->
            val s = root.obj("data") ?: error("Missing schedule slot data")
            val typeEnum = runCatching {
                ScheduleSessionType.valueOf(s.str("session_type").uppercase())
            }.getOrDefault(ScheduleSessionType.LECTURE)
            FacultyScheduleSlot(
                id = s.str("_id").ifBlank { s.str("id") },
                dayOfWeek = s.str("day").ifBlank { day },
                timeRange = s.str("time_slot").ifBlank { timeSlot },
                subject = s.str("subject"),
                room = s.str("room"),
                studentCount = 40,
                type = typeEnum
            )
        }
    }

    suspend fun markAttendance(
        classroomId: String,
        dateKey: String,
        topic: String,
        entries: List<AttendanceRecord>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val entriesJson = entries.joinToString(prefix = "[", postfix = "]", separator = ",") { rec ->
            MiniJson.obj(
                "student_id" to rec.studentId,
                "student_name" to rec.studentName,
                "present" to rec.present
            )
        }
        val body = """{"classroom_id":"${MiniJson.escape(classroomId)}","date_key":"${MiniJson.escape(dateKey)}","topic":"${MiniJson.escape(topic)}","entries":$entriesJson}"""
        EduSyncApiClient.executeAuthed("POST", "/api/faculty/attendance", body).map { }
    }

    suspend fun fetchClassroomAttendance(
        classroomId: String,
        classroomName: String
    ): Result<List<AttendanceSession>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed(
            "GET",
            "/api/faculty/classrooms/$classroomId/attendance",
            null
        ).mapCatching { root ->
            root.arr("data").map { ses ->
                val entries = ses.arr("entries")
                val present = entries.count { it.bool("present", false) }
                AttendanceSession(
                    id = ses.str("_id").ifBlank { ses.str("id") },
                    classroomId = ses.str("classroom_id").ifBlank { classroomId },
                    classroomName = classroomName.ifBlank { classroomId },
                    date = ses.str("date_key"),
                    slotLabel = ses.str("topic").ifBlank { "Session" },
                    presentCount = present,
                    totalCount = entries.size,
                    timestamp = ses.str("created_at").take(16).replace("T", " ")
                )
            }
        }
    }

    suspend fun recordMark(
        classroomId: String,
        studentId: String,
        studentName: String,
        examType: String,
        marks: Int,
        maxMarks: Int = 100
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "classroom_id" to classroomId,
            "student_id" to studentId,
            "student_name" to studentName,
            "exam_type" to examType,
            "marks" to marks.coerceIn(0, maxMarks),
            "max_marks" to maxMarks
        )
        EduSyncApiClient.executeAuthed("POST", "/api/faculty/marks", body).map { }
    }

    suspend fun fetchAllLeaves(): Result<Pair<List<StudentLeaveRequest>, List<FacultyLeaveApplication>>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/faculty/leaves", null).mapCatching { root ->
                val studentLeaves = mutableListOf<StudentLeaveRequest>()
                val facultyLeaves = mutableListOf<FacultyLeaveApplication>()
                root.arr("data").forEach { lv ->
                    val id = lv.str("_id").ifBlank { lv.str("id") }
                    val requesterRole = lv.str("requester_role").uppercase()
                    val status = when (lv.str("status").uppercase()) {
                        "APPROVED" -> LeaveStatus.APPROVED
                        "REJECTED" -> LeaveStatus.REJECTED
                        "FORWARDED_TO_HOD", "FORWARDED" -> LeaveStatus.FORWARDED_TO_HOD
                        else -> LeaveStatus.PENDING
                    }
                    if (requesterRole == "STUDENT") {
                        studentLeaves += StudentLeaveRequest(
                            id = id,
                            studentName = lv.str("requester_name"),
                            rollNumber = lv.str("requester_id").takeLast(6),
                            classroomName = lv.str("leave_type").ifBlank { "General" },
                            reason = lv.str("reason"),
                            dateRange = lv.str("dates"),
                            status = status,
                            facultyRemark = lv.str("remarks")
                        )
                    } else {
                        val lt = FacultyLeaveType.entries.firstOrNull {
                            it.code.equals(lv.str("leave_type"), ignoreCase = true) ||
                                it.name.equals(lv.str("leave_type"), ignoreCase = true)
                        } ?: FacultyLeaveType.CL
                        facultyLeaves += FacultyLeaveApplication(
                            id = id,
                            leaveType = lt,
                            dateRange = lv.str("dates"),
                            reason = lv.str("reason"),
                            substituteName = lv.str("remarks").ifBlank { "TBD" },
                            affectedSlots = lv.str("requester_name"),
                            status = status
                        )
                    }
                }
                studentLeaves to facultyLeaves
            }
        }

    suspend fun submitLeave(
        leaveType: String,
        dates: String,
        reason: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "leave_type" to leaveType.trim(),
            "dates" to dates.trim(),
            "reason" to reason.trim()
        )
        EduSyncApiClient.executeAuthed("POST", "/api/leaves", body).map { }
    }

    suspend fun reviewLeave(
        leaveId: String,
        approved: Boolean,
        remarks: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "approved" to approved,
            "remarks" to remarks.trim()
        )
        EduSyncApiClient.executeAuthed(
            "POST",
            "/api/faculty/leaves/$leaveId/review",
            body
        ).map { }
    }
}
