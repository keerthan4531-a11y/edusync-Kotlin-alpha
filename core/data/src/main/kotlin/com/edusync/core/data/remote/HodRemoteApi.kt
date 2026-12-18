package com.edusync.core.data.remote

import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.ApprovalStatus
import com.edusync.core.model.HodApprovalItem
import com.edusync.core.model.HodCourse
import com.edusync.core.model.HodFacultyMember
import com.edusync.core.model.HodResourceItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Modular REST client for HOD endpoints (`/api/hod/...`).
 */
object HodRemoteApi {

    suspend fun fetchFacultyDirectory(): Result<List<HodFacultyMember>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/hod/faculty", null).mapCatching { root ->
                root.arr("data").map { f ->
                    HodFacultyMember(
                        id = f.str("_id").ifBlank { f.str("id") },
                        name = f.str("name"),
                        email = f.str("email"),
                        status = if (f.bool("is_active", true)) "Active" else "Inactive",
                        classesCount = f.intVal("courses_count", 2),
                        studentsCount = f.intVal("total_students", 60),
                        assignmentsCount = f.intVal("publications_count", 3),
                        rating = 4.6,
                        workloadPercent = f.intVal("workload_percent", 75)
                    )
                }
            }
        }

    suspend fun fetchApprovals(): Result<List<HodApprovalItem>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/hod/approvals", null).mapCatching { root ->
                root.arr("data").map { a ->
                    val priority = when (a.str("priority").uppercase()) {
                        "URGENT" -> ApprovalPriority.URGENT
                        "HIGH" -> ApprovalPriority.HIGH
                        "LOW" -> ApprovalPriority.LOW
                        else -> ApprovalPriority.MEDIUM
                    }
                    val status = when (a.str("status").uppercase()) {
                        "APPROVED" -> ApprovalStatus.APPROVED
                        "REJECTED" -> ApprovalStatus.REJECTED
                        else -> ApprovalStatus.PENDING
                    }
                    HodApprovalItem(
                        id = a.str("_id").ifBlank { a.str("id") },
                        title = a.str("title"),
                        type = a.str("category").ifBlank { a.str("kind").ifBlank { a.str("type") } },
                        requester = a.str("requester_name").ifBlank { a.str("requested_by_name") },
                        priority = priority,
                        status = status,
                        submitted = a.str("created_at").take(10),
                        due = a.str("deadline").ifBlank { "This Week" },
                        description = a.str("details").ifBlank { a.str("description") }
                    )
                }
            }
        }

    suspend fun actOnApproval(approvalId: String, approve: Boolean, note: String = ""): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj(
                "approved" to approve,
                "remarks" to note.trim()
            )
            EduSyncApiClient.executeAuthed(
                "POST",
                "/api/hod/approvals/$approvalId/action",
                body
            ).map { }
        }

    suspend fun fetchCourses(): Result<List<HodCourse>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/hod/courses", null).mapCatching { root ->
                root.arr("data").map { c ->
                    HodCourse(
                        code = c.str("code"),
                        title = c.str("title"),
                        credits = c.intVal("credits", 3),
                        year = c.intVal("year", 2),
                        sem = c.intVal("semester", 3),
                        type = c.str("course_type").ifBlank { "Core" },
                        faculty = c.str("faculty_name").ifBlank { c.str("instructor").ifBlank { "Unassigned" } },
                        status = c.str("status").ifBlank { "Active" }
                    )
                }
            }
        }

    suspend fun fetchResources(): Result<List<HodResourceItem>> =
        withContext(Dispatchers.IO) {
            EduSyncApiClient.executeAuthed("GET", "/api/hod/resources", null).mapCatching { root ->
                root.arr("data").map { r ->
                    HodResourceItem(
                        id = r.str("_id").ifBlank { r.str("id") },
                        name = r.str("name"),
                        model = r.str("specs"),
                        serial = r.str("asset_tag").ifBlank { r.str("serial_number") },
                        category = r.str("category"),
                        location = r.str("location"),
                        status = r.str("status").ifBlank { "Available" },
                        lastMaintenance = r.str("updated_at").ifBlank { r.str("last_maintained") }.take(10)
                    )
                }
            }
        }
}
