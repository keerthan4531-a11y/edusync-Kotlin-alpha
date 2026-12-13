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
        if (_classrooms.value.any { it.code.equals(clean, ignoreCase = true) }) return true
        val matchedFaculty = FacultyRepository.findClassroomByCode(clean)
        _classrooms.value = _classrooms.value + if (matchedFaculty != null) {
            ClassroomItem(
                id = matchedFaculty.id,
                name = matchedFaculty.name,
                code = matchedFaculty.code,
                facultyName = SessionRepository.session.value?.name ?: "Faculty Lead",
                facultyEmail = SessionRepository.session.value?.email ?: "faculty@edusync.edu",
                studentCount = matchedFaculty.studentCount.coerceAtLeast(1)
            )
        } else {
            ClassroomItem(
                id = "cls-${System.currentTimeMillis()}",
                name = "Classroom $clean",
                code = clean,
                facultyName = "Department Faculty",
                facultyEmail = "faculty@edusync.edu",
                studentCount = 28
            )
        }
        return true
    }

    fun upsertFromFaculty(
        id: String,
        name: String,
        code: String,
        facultyName: String,
        facultyEmail: String,
        studentCount: Int
    ) {
        val item = ClassroomItem(id, name, code, facultyName, facultyEmail, studentCount)
        val exists = _classrooms.value.any { it.id == id || it.code.equals(code, ignoreCase = true) }
        _classrooms.value = if (exists) {
            _classrooms.value.map {
                if (it.id == id || it.code.equals(code, ignoreCase = true)) item else it
            }
        } else {
            _classrooms.value + item
        }
    }

    fun addAnnouncementFromFaculty(classroomId: String, message: String, timestamp: String) {
        val item = AnnouncementItem(
            id = "ann_${System.currentTimeMillis()}",
            classroomId = classroomId,
            content = message,
            createdAt = timestamp
        )
        _announcements.value = listOf(item) + _announcements.value
    }

    fun addAssignmentFromFaculty(
        id: String,
        classroomId: String,
        title: String,
        dueDate: String,
        maxPoints: Int
    ) {
        if (_assignments.value.any { it.id == id }) return
        _assignments.value = listOf(
            AssignmentItem(
                id = id,
                classroomId = classroomId,
                title = title,
                description = "Assigned via Faculty Portal",
                dueDate = dueDate,
                xpReward = 75,
                coinReward = 50,
                maxPoints = maxPoints,
                submission = null
            )
        ) + _assignments.value
    }

    fun applyGradeFromFaculty(
        assignmentTitle: String,
        classroomId: String,
        grade: Int,
        feedback: String
    ) {
        _assignments.value = _assignments.value.map { asg ->
            val sameRoom = classroomId.isBlank() || asg.classroomId == classroomId
            val existingSub = asg.submission
            if (sameRoom && existingSub != null && asg.title.equals(assignmentTitle, ignoreCase = true)) {
                asg.copy(
                    submission = existingSub.copy(
                        grade = grade,
                        feedback = feedback.ifBlank { "Graded by faculty" },
                        status = "GRADED"
                    )
                )
            } else {
                asg
            }
        }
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
        val session = SessionRepository.session.value
        FacultyRepository.recordStudentSubmissionFromStudent(
            classroomId = target.classroomId,
            classroomName = _classrooms.value.find { it.id == target.classroomId }?.name ?: "Classroom",
            assignmentTitle = target.title,
            studentName = session?.name ?: "Student",
            studentEmail = session?.email ?: "student@edusync.edu"
        )
        SessionRepository.awardXpAndCoins(target.xpReward, target.coinReward)
    }
}
