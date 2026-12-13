package com.edusync.feature.faculty.common

import com.edusync.core.model.FacultySubmission
import com.edusync.core.model.LeaveStatus
import com.edusync.core.model.StudentLeaveRequest

object FacultyUiLogic {

    /**
     * Validates a score entry in [0, maxScore]. Returns null if blank, non-numeric, or out of range.
     */
    fun parseScoreInRange(raw: String, maxScore: Int = 100): Int? {
        val parsed = raw.trim().toIntOrNull() ?: return null
        return if (parsed in 0..maxScore) parsed else null
    }

    /**
     * Validates a positive integer capacity / attendee count (>= 1). Returns null if invalid.
     */
    fun parsePositiveCount(raw: String, max: Int = 500): Int? {
        val parsed = raw.trim().toIntOrNull() ?: return null
        return if (parsed in 1..max) parsed else null
    }

    fun filterSubmissions(
        all: List<FacultySubmission>,
        statusFilter: String,
        query: String
    ): List<FacultySubmission> {
        val cleanQuery = query.trim()
        return all.filter { sub ->
            val matchStatus = statusFilter.equals("All", ignoreCase = true) ||
                sub.status.equals(statusFilter, ignoreCase = true)
            val matchQuery = cleanQuery.isEmpty() ||
                sub.studentName.contains(cleanQuery, ignoreCase = true) ||
                sub.assignmentTitle.contains(cleanQuery, ignoreCase = true) ||
                sub.classroomName.contains(cleanQuery, ignoreCase = true)
            matchStatus && matchQuery
        }
    }

    fun filterStudentLeaves(
        all: List<StudentLeaveRequest>,
        statusFilter: String
    ): List<StudentLeaveRequest> {
        return all.filter {
            statusFilter == "ALL" || it.status.name == statusFilter
        }
    }

    fun studentLeaveFilterOptions(): List<String> = listOf(
        "ALL",
        LeaveStatus.PENDING.name,
        LeaveStatus.APPROVED.name,
        LeaveStatus.FORWARDED_TO_HOD.name,
        LeaveStatus.REJECTED.name
    )
}
