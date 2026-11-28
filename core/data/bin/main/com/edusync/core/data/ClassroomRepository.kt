package com.edusync.core.data

import com.edusync.core.model.AnnouncementItem
import com.edusync.core.model.AssignmentItem
import com.edusync.core.model.AssignmentSubmissionItem
import com.edusync.core.model.ClassroomItem
import com.edusync.core.model.PendingClassroomInvite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ClassroomRepository {

    private val _classrooms = MutableStateFlow(
        listOf(
            ClassroomItem("cls-1", "Data Structures & Algorithms", "DSA204", "Dr. Priya Nair", "priya@edusync.edu", 48),
            ClassroomItem("cls-2", "Professional Communication Lab", "COM101", "Prof. Ananya Rao", "ananya@edusync.edu", 52)
        )
    )
    val classrooms: StateFlow<List<ClassroomItem>> = _classrooms.asStateFlow()

    private val _pendingInvites = MutableStateFlow(
        listOf(
            PendingClassroomInvite("req-1", "cls-3", "Full-Stack Android Lab", "AND305", "Dr. Karthik Raj", "karthik@edusync.edu", "2h ago")
        )
    )
    val pendingInvites: StateFlow<List<PendingClassroomInvite>> = _pendingInvites.asStateFlow()

    private val _announcements = MutableStateFlow(
        listOf(
            AnnouncementItem("a1", "cls-1", "Lab Exam 2 syllabus updated: Trees, Graphs & Dynamic Programming.", "Today, 9:30 AM"),
            AnnouncementItem("a2", "cls-1", "Submit Two Sum & Binary Search assignments before Friday 6 PM.", "Yesterday"),
            AnnouncementItem("a3", "cls-2", "Speaking assessment slots are open in Stage 1 module.", "2 days ago")
        )
    )
    val announcements: StateFlow<List<AnnouncementItem>> = _announcements.asStateFlow()

    private val _assignments = MutableStateFlow(
        listOf(
            AssignmentItem(
                id = "asg-1",
                classroomId = "cls-1",
                title = "Implement Binary Search Tree",
                description = "Write insert, search, and inorder traversal in Python or Kotlin.",
                dueDate = "Due Dec 02",
                xpReward = 75,
                coinReward = 50,
                maxPoints = 100,
                submission = null
            ),
            AssignmentItem(
                id = "asg-2",
                classroomId = "cls-1",
                title = "Two Sum Optimal Solution",
                description = "Solve Two Sum in O(n) using a HashMap.",
                dueDate = "Due Nov 25",
                xpReward = 50,
                coinReward = 30,
                maxPoints = 100,
                submission = AssignmentSubmissionItem("sub-1", "fun twoSum(nums: IntArray, target: Int) { ... }", 95, "Clean O(n) solution!", "GRADED", "Nov 24")
            )
        )
    )
    val assignments: StateFlow<List<AssignmentItem>> = _assignments.asStateFlow()

    fun respondInvite(requestId: String, accept: Boolean) {
        val invite = _pendingInvites.value.find { it.requestId == requestId } ?: return
        _pendingInvites.value = _pendingInvites.value.filterNot { it.requestId == requestId }
        if (accept) {
            _classrooms.value = _classrooms.value + ClassroomItem(
                id = invite.classroomId,
                name = invite.classroomName,
                code = invite.classroomCode,
                facultyName = invite.facultyName,
                facultyEmail = invite.facultyEmail,
                studentCount = 36
            )
        }
    }

    fun joinByCode(code: String): Boolean {
        val clean = code.trim().uppercase()
        if (clean.length < 4) return false
        if (_classrooms.value.any { it.code == clean }) return true
        _classrooms.value = _classrooms.value + ClassroomItem(
            id = "cls-${System.currentTimeMillis()}",
            name = "Classroom $clean",
            code = clean,
            facultyName = "Department Faculty",
            facultyEmail = "faculty@edusync.edu",
            studentCount = 28
        )
        return true
    }

    fun submitAssignment(assignmentId: String, code: String) {
        val target = _assignments.value.find { it.id == assignmentId } ?: return
        _assignments.value = _assignments.value.map {
            if (it.id == assignmentId) {
                it.copy(
                    submission = AssignmentSubmissionItem(
                        id = "sub-${System.currentTimeMillis()}",
                        code = code,
                        grade = null,
                        feedback = null,
                        status = "SUBMITTED",
                        createdAt = "Just now"
                    )
                )
            } else it
        }
        SessionRepository.awardXpAndCoins(target.xpReward, target.coinReward)
    }
}
