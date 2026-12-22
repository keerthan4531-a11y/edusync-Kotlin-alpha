package com.edusync.feature.hod.common

import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.ApprovalStatus
import com.edusync.core.model.HodApprovalItem
import com.edusync.core.model.HodCalendarEvent
import com.edusync.core.model.HodCourse
import com.edusync.core.model.HodFacultyMember
import com.edusync.core.model.HodReportItem
import com.edusync.core.model.HodResearchMetric
import com.edusync.core.model.HodResourceItem
import com.edusync.core.model.HodStudentCohort
import com.edusync.core.model.HodSyllabusTopic
import java.util.Locale

/**
 * Pure-Kotlin filtering, grouping, and KPI calculation logic shared by HOD Fragments and unit tests.
 */
internal object HodUiLogic {

    data class YearStructureSummary(
        val year: Int,
        val title: String,
        val courses: List<HodCourse>,
        val totalCredits: Int,
        val activeCount: Int,
        val pendingCount: Int,
        val summaryLine: String
    )

    fun computeDepartmentHealthScore(
        syllabusCompleted: Int,
        syllabusTotal: Int,
        faculty: List<HodFacultyMember>
    ): Triple<Int, Int, Int> {
        val syllabusPct = if (syllabusTotal > 0) (syllabusCompleted * 100) / syllabusTotal else 80
        val activeRatio = if (faculty.isNotEmpty()) {
            (faculty.count { it.status == "Active" } * 100) / faculty.size
        } else 90
        val avgRating = faculty.map { it.rating }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
        val ratingPct = ((avgRating / 5.0) * 100).toInt().coerceIn(0, 100)
        val healthScore = ((syllabusPct + activeRatio + ratingPct) / 3).coerceIn(45, 99)
        return Triple(healthScore, syllabusPct, activeRatio)
    }

    fun filterFaculty(
        list: List<HodFacultyMember>,
        statusFilter: String,
        query: String
    ): List<HodFacultyMember> = list.filter { member ->
        val matchStatus = statusFilter == "All" || member.status.equals(statusFilter, ignoreCase = true)
        val matchQuery = query.isEmpty() ||
            member.name.contains(query, ignoreCase = true) ||
            member.email.contains(query, ignoreCase = true)
        matchStatus && matchQuery
    }

    fun filterApprovals(
        list: List<HodApprovalItem>,
        statusFilter: String,
        query: String
    ): List<HodApprovalItem> = list.filter { item ->
        val matchStatus = when (statusFilter) {
            "Pending" -> item.status == ApprovalStatus.PENDING
            "Urgent" -> item.priority == ApprovalPriority.URGENT && item.status == ApprovalStatus.PENDING
            "Approved" -> item.status == ApprovalStatus.APPROVED
            "Rejected" -> item.status == ApprovalStatus.REJECTED
            else -> true
        }
        val matchQuery = query.isEmpty() ||
            item.title.contains(query, ignoreCase = true) ||
            item.requester.contains(query, ignoreCase = true)
        matchStatus && matchQuery
    }

    fun filterCourses(list: List<HodCourse>, query: String): List<HodCourse> = list.filter { c ->
        query.isEmpty() ||
            c.code.contains(query, ignoreCase = true) ||
            c.title.contains(query, ignoreCase = true) ||
            c.faculty.contains(query, ignoreCase = true) ||
            c.type.contains(query, ignoreCase = true) ||
            c.status.contains(query, ignoreCase = true)
    }

    fun filterSyllabus(list: List<HodSyllabusTopic>, query: String): List<HodSyllabusTopic> = list.filter { s ->
        query.isEmpty() ||
            s.course.contains(query, ignoreCase = true) ||
            s.topic.contains(query, ignoreCase = true) ||
            s.status.contains(query, ignoreCase = true) ||
            "Week ${s.week}".contains(query, ignoreCase = true)
    }

    fun filterCalendar(list: List<HodCalendarEvent>, query: String): List<HodCalendarEvent> = list.filter { ev ->
        query.isEmpty() ||
            ev.date.contains(query, ignoreCase = true) ||
            ev.title.contains(query, ignoreCase = true) ||
            ev.type.contains(query, ignoreCase = true)
    }

    fun buildStructureByYear(
        courses: List<HodCourse>,
        query: String
    ): List<YearStructureSummary> {
        val grouped = courses.groupBy { it.year }
        return (1..4).mapNotNull { year ->
            val yearCourses = grouped[year].orEmpty().sortedBy { it.sem }
            val semStart = (year * 2) - 1
            val semEnd = year * 2
            val ordinal = when (year) {
                1 -> "1st Year"
                2 -> "2nd Year"
                3 -> "3rd Year"
                else -> "4th Year"
            }
            val title = "$ordinal (Sem $semStart-$semEnd)"
            val summaryLine = if (yearCourses.isEmpty()) {
                "No courses mapped to Year $year yet · tap + Add Course to assign"
            } else {
                yearCourses.joinToString(" • ") { "${it.code} ${it.title} (${it.faculty})" }
            }
            val matches = query.isEmpty() ||
                title.contains(query, ignoreCase = true) ||
                summaryLine.contains(query, ignoreCase = true)
            if (!matches) {
                null
            } else {
                YearStructureSummary(
                    year = year,
                    title = title,
                    courses = yearCourses,
                    totalCredits = yearCourses.sumOf { it.credits },
                    activeCount = yearCourses.count { it.status.equals("Active", ignoreCase = true) },
                    pendingCount = yearCourses.count { !it.status.equals("Active", ignoreCase = true) },
                    summaryLine = summaryLine
                )
            }
        }
    }

    fun filterReports(
        list: List<HodReportItem>,
        statusTab: String,
        query: String
    ): List<HodReportItem> = list.filter { r ->
        val matchTab = statusTab == "All" || r.status.equals(statusTab, ignoreCase = true)
        val matchSearch = query.isEmpty() ||
            r.title.contains(query, ignoreCase = true) ||
            r.type.contains(query, ignoreCase = true) ||
            r.author.contains(query, ignoreCase = true)
        matchTab && matchSearch
    }

    fun filterResources(
        list: List<HodResourceItem>,
        statusTab: String,
        query: String
    ): List<HodResourceItem> = list.filter { res ->
        val matchTab = statusTab == "All" || res.status.equals(statusTab, ignoreCase = true)
        val matchSearch = query.isEmpty() ||
            res.name.contains(query, ignoreCase = true) ||
            res.serial.contains(query, ignoreCase = true) ||
            res.location.contains(query, ignoreCase = true)
        matchTab && matchSearch
    }

    fun filterCohorts(list: List<HodStudentCohort>, query: String): List<Pair<String, String>> =
        list.map { c ->
            val gpa = String.format(Locale.US, "%.1f", c.avgGpa)
            val studentLabel = if (c.studentCount == 1) "Student" else "Students"
            "${c.yearLabel} · ${c.studentCount} $studentLabel" to
                "Avg GPA $gpa • Attendance ${c.attendancePercent}% • Completion ${c.completionPercent}%"
        }.filter { (t, s) ->
            query.isEmpty() || t.contains(query, ignoreCase = true) || s.contains(query, ignoreCase = true)
        }

    fun filterResearch(list: List<HodResearchMetric>, query: String): List<Pair<String, String>> =
        list.sortedByDescending { it.publications }.map { r ->
            val grant = String.format(Locale.US, "%.1f", r.grantsLakhs)
            r.facultyName to
                "${r.publications} Publications • ${r.citations} Citations • ${r.activeProjects} Active Projects • ₹${grant}L Grants"
        }.filter { (t, s) ->
            query.isEmpty() || t.contains(query, ignoreCase = true) || s.contains(query, ignoreCase = true)
        }
}
