package com.edusync.core.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RemoteStudentClassroomAttendance(
    val classroomId: String,
    val classroomName: String,
    val attended: Int,
    val total: Int,
    val percent: Double,
    val status: String
)

data class RemoteStudentAttendanceSummary(
    val overallAttended: Int,
    val overallTotal: Int,
    val overallPercent: Double,
    val classrooms: List<RemoteStudentClassroomAttendance>
)

data class RemoteStudentInternalMark(
    val id: String,
    val classroomId: String,
    val examType: String,
    val marks: Int,
    val maxMarks: Int,
    val updatedAt: String
)

data class RemoteStudentLeave(
    val id: String,
    val leaveType: String,
    val dates: String,
    val reason: String,
    val status: String,
    val remarks: String,
    val createdAt: String
)

/**
 * Modular REST client for real-time Student Academics:
 * Attendance (`/api/student/attendance`), Internal Marks (`/api/student/marks`),
 * and Leave / OD requests (`/api/leaves`).
 */
object StudentAcademicsRemoteApi {

    suspend fun fetchAttendance(): Result<RemoteStudentAttendanceSummary> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/student/attendance", null).mapCatching { root ->
                val d = root.obj("data") ?: error("Missing attendance data")
                val list = d.arr("classrooms").map { c ->
                    RemoteStudentClassroomAttendance(
                        classroomId = c.str("classroom_id"),
                        classroomName = c.str("classroom_name"),
                        attended = c.intVal("attended"),
                        total = c.intVal("total"),
                        percent = (c["percent"] as? Number)?.toDouble() ?: 0.0,
                        status = c.str("status").ifBlank { "SAFE" }
                    )
                }
                RemoteStudentAttendanceSummary(
                    overallAttended = d.intVal("overall_attended"),
                    overallTotal = d.intVal("overall_total"),
                    overallPercent = (d["overall_percent"] as? Number)?.toDouble() ?: 0.0,
                    classrooms = list
                )
            }
        }

    suspend fun fetchMarks(): Result<List<RemoteStudentInternalMark>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/student/marks", null).mapCatching { root ->
                root.arr("data").map { m ->
                    RemoteStudentInternalMark(
                        id = m.str("_id").ifBlank { m.str("id") },
                        classroomId = m.str("classroom_id"),
                        examType = m.str("exam_type"),
                        marks = m.intVal("marks"),
                        maxMarks = m.intVal("max_marks", 100),
                        updatedAt = m.str("updated_at").take(10)
                    )
                }
            }
        }

    suspend fun fetchMyLeaves(): Result<List<RemoteStudentLeave>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/leaves", null).mapCatching { root ->
                root.arr("data").map { l ->
                    RemoteStudentLeave(
                        id = l.str("_id").ifBlank { l.str("id") },
                        leaveType = l.str("leave_type"),
                        dates = l.str("dates"),
                        reason = l.str("reason"),
                        status = l.str("status").ifBlank { "PENDING" },
                        remarks = l.str("remarks"),
                        createdAt = l.str("created_at").take(10)
                    )
                }
            }
        }

    suspend fun submitLeave(
        leaveType: String,
        dates: String,
        reason: String
    ): Result<RemoteStudentLeave> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "leave_type" to leaveType.trim().uppercase(),
            "dates" to dates.trim(),
            "reason" to reason.trim()
        )
        EduSyncApiClient.executeAuthed("POST", "/api/leaves", body).mapCatching { root ->
            val l = root.obj("data") ?: error("Missing leave response")
            RemoteStudentLeave(
                id = l.str("_id").ifBlank { l.str("id") },
                leaveType = l.str("leave_type"),
                dates = l.str("dates"),
                reason = l.str("reason"),
                status = l.str("status").ifBlank { "PENDING" },
                remarks = l.str("remarks"),
                createdAt = l.str("created_at").take(10)
            )
        }
    }
}
