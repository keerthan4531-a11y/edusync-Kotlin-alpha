package com.edusync.core.data

import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.FacultyRemoteApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import com.edusync.core.model.AttendanceRecord
import com.edusync.core.model.AttendanceSession
import com.edusync.core.model.AttendanceStat
import com.edusync.core.model.ClassroomAnnouncement
import com.edusync.core.model.ClassroomAssignment
import com.edusync.core.model.ClassroomStudent
import com.edusync.core.model.CoursePlan
import com.edusync.core.model.ExamType
import com.edusync.core.model.FacultyClassroom
import com.edusync.core.model.FacultyLeaveApplication
import com.edusync.core.model.FacultyLeaveType
import com.edusync.core.model.FacultyScheduleSlot
import com.edusync.core.model.FacultySubmission
import com.edusync.core.model.InternalMarkRecord
import com.edusync.core.model.LeaveStatus
import com.edusync.core.model.PeriodLogEntry
import com.edusync.core.model.ScheduleSessionType
import com.edusync.core.model.StudentLeaveRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random

object FacultyRepository {

    private var saveStore: ((String) -> Unit)? = null

    private fun seedClassrooms() = listOf(
        FacultyClassroom(
            id = "fc1",
            name = "CS-301 Data Structures",
            subject = "Computer Science",
            code = "CS301A",
            studentCount = 48,
            assignmentCount = 4,
            description = "Trees, Graphs, Dynamic Programming & Complexity"
        ),
        FacultyClassroom(
            id = "fc2",
            name = "CS-402 Distributed Systems",
            subject = "Computer Science",
            code = "DS402B",
            studentCount = 36,
            assignmentCount = 3,
            description = "Consensus, Raft, Replication & Fault Tolerance"
        ),
        FacultyClassroom(
            id = "fc3",
            name = "CS-204 Operating Systems",
            subject = "Core Systems",
            code = "OS204C",
            studentCount = 54,
            assignmentCount = 5,
            description = "Scheduling, Virtual Memory & File Systems"
        )
    )

    private fun seedAnnouncements() = listOf(
        ClassroomAnnouncement(
            id = "an1",
            classroomId = "fc1",
            author = "Prof. Arvind Kumar",
            message = "Lab 4 Graph Traversal starter code has been uploaded. Submit before Friday 11:59 PM.",
            timestamp = "Today, 9:15 AM"
        ),
        ClassroomAnnouncement(
            id = "an2",
            classroomId = "fc2",
            author = "Prof. Arvind Kumar",
            message = "Mid-term Raft simulation walkthrough tomorrow in Room 304.",
            timestamp = "Yesterday, 4:30 PM"
        )
    )

    private fun seedAssignments() = listOf(
        ClassroomAssignment("as1", "fc1", "AVL Tree & Red-Black Balancing", "Nov 30", 100, 42),
        ClassroomAssignment("as2", "fc1", "Dijkstra & A* Pathfinding Lab", "Dec 04", 100, 31),
        ClassroomAssignment("as3", "fc2", "Raft Leader Election Simulator", "Dec 02", 100, 29),
        ClassroomAssignment("as4", "fc3", "Round Robin & MLFQ Scheduler", "Dec 05", 100, 49)
    )

    private fun seedStudents() = listOf(
        ClassroomStudent("st1", "fc1", "Aarav Sharma", "aarav.sharma@edusync.edu", "22CS001", 94),
        ClassroomStudent("st2", "fc1", "Diya Nair", "diya.nair@edusync.edu", "22CS014", 89),
        ClassroomStudent("st3", "fc1", "Karthik Raja", "karthik.r@edusync.edu", "22CS027", 78),
        ClassroomStudent("st4", "fc2", "Meera Krishnan", "meera.k@edusync.edu", "21CS009", 96),
        ClassroomStudent("st5", "fc2", "Rohan Verma", "rohan.v@edusync.edu", "21CS032", 82),
        ClassroomStudent("st6", "fc3", "Sneha Patel", "sneha.p@edusync.edu", "23CS018", 91)
    )

    private fun seedSubmissions() = listOf(
        FacultySubmission("sub1", "Aarav Sharma", "aarav.sharma@edusync.edu", "AVL Tree & Red-Black Balancing", "fc1", "CS-301 Data Structures", "Pending", null, "", "2h ago"),
        FacultySubmission("sub2", "Diya Nair", "diya.nair@edusync.edu", "AVL Tree & Red-Black Balancing", "fc1", "CS-301 Data Structures", "Pending", null, "", "3h ago"),
        FacultySubmission("sub3", "Karthik Raja", "karthik.r@edusync.edu", "Dijkstra & A* Pathfinding Lab", "fc1", "CS-301 Data Structures", "Graded", 88, "Clean priority queue implementation.", "1d ago"),
        FacultySubmission("sub4", "Meera Krishnan", "meera.k@edusync.edu", "Raft Leader Election Simulator", "fc2", "CS-402 Distributed Systems", "Graded", 95, "Handles split-vote timeouts well.", "1d ago"),
        FacultySubmission("sub5", "Rohan Verma", "rohan.v@edusync.edu", "Raft Leader Election Simulator", "fc2", "CS-402 Distributed Systems", "Pending", null, "", "5h ago"),
        FacultySubmission("sub6", "Sneha Patel", "sneha.p@edusync.edu", "Round Robin & MLFQ Scheduler", "fc3", "CS-204 Operating Systems", "Graded", 91, "Good starvation prevention logic.", "2d ago")
    )

    private fun seedStudentLeaves() = listOf(
        StudentLeaveRequest("sl1", "Karthik Raja", "22CS027", "CS-301 Data Structures", "Inter-college Hackathon Participation (OD)", "Nov 29 - Nov 30", LeaveStatus.PENDING),
        StudentLeaveRequest("sl2", "Rohan Verma", "21CS032", "CS-402 Distributed Systems", "Medical fever & recovery", "Nov 28", LeaveStatus.PENDING),
        StudentLeaveRequest("sl3", "Diya Nair", "22CS014", "CS-301 Data Structures", "Family function", "Nov 25", LeaveStatus.APPROVED, "Approved, catch up on Lab 3.")
    )

    private fun seedFacultyLeaves() = listOf(
        FacultyLeaveApplication("fl1", FacultyLeaveType.OD, "Dec 06", "IEEE Systems Symposium Keynote", "Dr. Priya Sundar", "CS-301 (10:00 AM)", LeaveStatus.APPROVED)
    )

    private fun seedSchedule() = listOf(
        FacultyScheduleSlot("sch1", "Monday", "09:00 AM - 09:50 AM", "CS-301 Data Structures", "Hall A-201", 48, ScheduleSessionType.LECTURE),
        FacultyScheduleSlot("sch2", "Monday", "02:20 PM - 04:00 PM", "CS-301 DS Lab", "Lab 2", 48, ScheduleSessionType.LAB),
        FacultyScheduleSlot("sch3", "Tuesday", "11:00 AM - 11:50 AM", "CS-402 Distributed Systems", "Hall B-104", 36, ScheduleSessionType.LECTURE),
        FacultyScheduleSlot("sch4", "Tuesday", "03:20 PM - 04:10 PM", "CS-402 Tutorial", "Conf Room 1", 12, ScheduleSessionType.TUTORIAL),
        FacultyScheduleSlot("sch5", "Wednesday", "09:00 AM - 09:50 AM", "CS-204 Operating Systems", "Hall A-105", 54, ScheduleSessionType.LECTURE),
        FacultyScheduleSlot("sch6", "Wednesday", "01:30 PM - 03:10 PM", "CS-402 Systems Lab", "Cloud Lab", 36, ScheduleSessionType.LAB),
        FacultyScheduleSlot("sch7", "Thursday", "11:00 AM - 11:50 AM", "CS-301 Data Structures", "Hall A-201", 48, ScheduleSessionType.LECTURE),
        FacultyScheduleSlot("sch8", "Thursday", "03:20 PM - 04:10 PM", "Final Year Project Mentoring", "Advisor Cabin", 8, ScheduleSessionType.PROJECT),
        FacultyScheduleSlot("sch9", "Friday", "09:50 AM - 10:40 AM", "CS-204 Operating Systems", "Hall A-105", 54, ScheduleSessionType.LECTURE),
        FacultyScheduleSlot("sch10", "Friday", "02:20 PM - 04:00 PM", "Coding Club Activity", "Seminar Hall", 54, ScheduleSessionType.ACTIVITY)
    )

    private fun seedCoursePlans() = listOf(
        CoursePlan("cp1", "Data Structures & Algorithms", "CSE-A", "3", "2026-2027", "CS301_Course_Plan.pdf", "Synced"),
        CoursePlan("cp2", "Distributed Systems", "CSE-B", "7", "2026-2027", "CS402_Syllabus_Plan.pdf", "Synced")
    )

    private fun seedPeriodLogs() = listOf(
        PeriodLogEntry("pl1", "Mon • CS-301 Data Structures", "2026-12-12", "AVL Rotations & Height Balancing", "Assigned 3 practice problems for lab.")
    )

    private val _classrooms = seedClassrooms().toMutableList()
    private val _announcements = seedAnnouncements().toMutableList()
    private val _assignments = seedAssignments().toMutableList()
    private val _students = seedStudents().toMutableList()
    private val _submissions = seedSubmissions().toMutableList()
    private val _studentLeaves = seedStudentLeaves().toMutableList()
    private val _facultyLeaves = seedFacultyLeaves().toMutableList()
    private val _schedule = seedSchedule().toMutableList()
    private val _coursePlans = seedCoursePlans().toMutableList()
    private val _internalMarks = mutableMapOf<String, Int>()
    private val _periodLogs = seedPeriodLogs().toMutableList()
    private val _attendanceState = mutableMapOf<String, Boolean>()
    private val _attendanceSessions = mutableListOf<AttendanceSession>()

    private val _classroomsState = MutableStateFlow(_classrooms.toList())
    val classroomsState: StateFlow<List<FacultyClassroom>> = _classroomsState.asStateFlow()

    private val _announcementsState = MutableStateFlow(_announcements.toList())
    val announcementsState: StateFlow<List<ClassroomAnnouncement>> = _announcementsState.asStateFlow()

    private val _assignmentsState = MutableStateFlow(_assignments.toList())
    val assignmentsState: StateFlow<List<ClassroomAssignment>> = _assignmentsState.asStateFlow()

    private val _studentsState = MutableStateFlow(_students.toList())
    val studentsState: StateFlow<List<ClassroomStudent>> = _studentsState.asStateFlow()

    private val _submissionsState = MutableStateFlow(_submissions.toList())
    val submissionsState: StateFlow<List<FacultySubmission>> = _submissionsState.asStateFlow()

    private val _studentLeavesState = MutableStateFlow(_studentLeaves.toList())
    val studentLeavesState: StateFlow<List<StudentLeaveRequest>> = _studentLeavesState.asStateFlow()

    private val _facultyLeavesState = MutableStateFlow(_facultyLeaves.toList())
    val facultyLeavesState: StateFlow<List<FacultyLeaveApplication>> = _facultyLeavesState.asStateFlow()

    private val _scheduleState = MutableStateFlow(_schedule.toList())
    val scheduleState: StateFlow<List<FacultyScheduleSlot>> = _scheduleState.asStateFlow()

    private val _coursePlansState = MutableStateFlow(_coursePlans.toList())
    val coursePlansState: StateFlow<List<CoursePlan>> = _coursePlansState.asStateFlow()

    private val _periodLogsState = MutableStateFlow(_periodLogs.toList())
    val periodLogsState: StateFlow<List<PeriodLogEntry>> = _periodLogsState.asStateFlow()

    private val _attendanceSessionsState = MutableStateFlow(_attendanceSessions.toList())
    val attendanceSessionsState: StateFlow<List<AttendanceSession>> = _attendanceSessionsState.asStateFlow()

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val saved = runCatching { load() }.getOrNull()
        if (!saved.isNullOrBlank()) {
            restoreState(saved)
        } else {
            emitAll()
        }
    }

    @Synchronized
    fun classrooms(): List<FacultyClassroom> = _classrooms.toList()

    @Synchronized
    fun getClassroom(id: String): FacultyClassroom? = _classrooms.find { it.id == id }

    @Synchronized
    fun findClassroomByCode(code: String): FacultyClassroom? =
        _classrooms.find { it.code.equals(code.trim(), ignoreCase = true) }

    @Synchronized
    fun createClassroom(name: String, subject: String, description: String): FacultyClassroom {
        val cleanPrefix = subject.filter { it.isLetterOrDigit() }.take(2).uppercase(Locale.US).ifBlank { "ED" }
        val existingCodes = _classrooms.mapTo(mutableSetOf()) { it.code.uppercase(Locale.US) }
        var code: String
        do {
            code = "$cleanPrefix${Random.nextInt(100, 999)}${('A'..'Z').random()}"
        } while (code in existingCodes)

        val created = FacultyClassroom(
            id = "fc_${System.currentTimeMillis()}",
            name = name.trim(),
            subject = subject.trim(),
            code = code,
            studentCount = 0,
            assignmentCount = 0,
            description = description.trim()
        )
        _classrooms.add(0, created)
        emitAll()
        persist()
        runCatching {
            val session = SessionRepository.session.value
            ClassroomRepository.upsertFromFaculty(
                id = created.id,
                name = created.name,
                code = created.code,
                facultyName = session?.name ?: "Faculty Lead",
                facultyEmail = session?.email ?: "faculty@edusync.edu",
                studentCount = 1
            )
        }
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                FacultyRemoteApi.createClassroom(name, subject, description)
                    .onSuccess { syncFromBackend() }
            }
        }
        return created
    }

    @Synchronized
    fun announcementsFor(classroomId: String): List<ClassroomAnnouncement> =
        _announcements.filter { it.classroomId == classroomId }

    @Synchronized
    fun postAnnouncement(classroomId: String, author: String, message: String) {
        _announcements.add(
            0,
            ClassroomAnnouncement(
                id = "an_${System.currentTimeMillis()}",
                classroomId = classroomId,
                author = author,
                message = message,
                timestamp = "Just now"
            )
        )
        emitAll()
        persist()
        runCatching {
            ClassroomRepository.addAnnouncementFromFaculty(classroomId, message, "Just now")
        }
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                FacultyRemoteApi.postAnnouncement(classroomId, message)
            }
        }
    }

    @Synchronized
    fun assignmentsFor(classroomId: String): List<ClassroomAssignment> =
        _assignments.filter { it.classroomId == classroomId }

    suspend fun createClassroomRemote(
        name: String,
        subject: String,
        description: String,
        department: String = subject,
        semester: String = ""
    ): Result<FacultyClassroom> {
        if (!EduSyncApiClient.hasToken()) {
            val local = createClassroom(name, subject, description).copy(
                department = department.trim().ifBlank { subject.trim() },
                semester = semester.trim()
            )
            synchronized(this) {
                val idx = _classrooms.indexOfFirst { it.id == local.id }
                if (idx >= 0) _classrooms[idx] = local
                emitAll()
                persist()
            }
            return Result.success(local)
        }
        val res = com.edusync.core.data.remote.ClassroomMgmtRemoteApi.createClassroom(
            name = name,
            subject = subject,
            department = department,
            semester = semester,
            description = description
        )
        res.onSuccess { created ->
            synchronized(this) {
                _classrooms.removeAll { it.id == created.id }
                _classrooms.add(0, created)
                emitAll()
                persist()
            }
            syncFromBackend()
        }
        return res
    }

    @Synchronized
    fun replaceClassroom(updated: FacultyClassroom) {
        val idx = _classrooms.indexOfFirst { it.id == updated.id }
        if (idx >= 0) _classrooms[idx] = updated else _classrooms.add(0, updated)
        emitAll()
        persist()
    }

    @Synchronized
    fun removeClassroomLocal(classroomId: String) {
        _classrooms.removeAll { it.id == classroomId }
        _announcements.removeAll { it.classroomId == classroomId }
        _assignments.removeAll { it.classroomId == classroomId }
        _students.removeAll { it.classroomId == classroomId }
        _submissions.removeAll { it.classroomId == classroomId }
        emitAll()
        persist()
    }

    @Synchronized
    fun replaceAnnouncement(updated: ClassroomAnnouncement) {
        val idx = _announcements.indexOfFirst { it.id == updated.id }
        if (idx >= 0) _announcements[idx] = updated
        emitAll()
        persist()
    }

    @Synchronized
    fun removeAnnouncementLocal(announcementId: String) {
        _announcements.removeAll { it.id == announcementId }
        emitAll()
        persist()
    }

    @Synchronized
    fun removeAssignmentLocal(assignmentId: String) {
        _assignments.removeAll { it.id == assignmentId }
        emitAll()
        persist()
    }

    @Synchronized
    fun removeStudentLocal(classroomId: String, studentId: String) {
        _students.removeAll { it.classroomId == classroomId && it.id == studentId }
        val idx = _classrooms.indexOfFirst { it.id == classroomId }
        if (idx >= 0) {
            val c = _classrooms[idx]
            _classrooms[idx] = c.copy(studentCount = (c.studentCount - 1).coerceAtLeast(0))
        }
        emitAll()
        persist()
    }

    suspend fun postAnnouncementRemote(
        classroomId: String,
        author: String,
        message: String
    ): Result<Unit> {
        if (!EduSyncApiClient.hasToken()) {
            postAnnouncement(classroomId, author, message)
            return Result.success(Unit)
        }
        val res = FacultyRemoteApi.postAnnouncement(classroomId, message)
        res.onSuccess {
            synchronized(this) {
                _announcements.add(
                    0,
                    ClassroomAnnouncement(
                        id = "an_${System.currentTimeMillis()}",
                        classroomId = classroomId,
                        author = author,
                        message = message,
                        timestamp = "Just now"
                    )
                )
                emitAll()
                persist()
            }
            runCatching { ClassroomRepository.addAnnouncementFromFaculty(classroomId, message, "Just now") }
        }
        return res
    }

    suspend fun createAssignmentRemote(
        classroomId: String,
        title: String,
        dueDate: String,
        maxMarks: Int
    ): Result<Unit> {
        val safeMarks = maxMarks.coerceIn(10, 500)
        if (!EduSyncApiClient.hasToken()) {
            createAssignment(classroomId, title, dueDate, safeMarks)
            return Result.success(Unit)
        }
        val res = FacultyRemoteApi.createAssignment(
            classroomId = classroomId,
            title = title,
            description = title,
            dueDate = dueDate,
            maxPoints = safeMarks
        )
        res.onSuccess {
            synchronized(this) {
                val id = "as_${System.currentTimeMillis()}"
                _assignments.add(
                    0,
                    ClassroomAssignment(
                        id = id,
                        classroomId = classroomId,
                        title = title,
                        dueDate = dueDate,
                        maxMarks = safeMarks,
                        submissionCount = 0
                    )
                )
                val idx = _classrooms.indexOfFirst { it.id == classroomId }
                if (idx >= 0) {
                    val c = _classrooms[idx]
                    _classrooms[idx] = c.copy(assignmentCount = c.assignmentCount + 1)
                }
                emitAll()
                persist()
            }
            syncFromBackend()
        }
        return res
    }

    suspend fun inviteStudentRemote(
        classroomId: String,
        name: String,
        email: String,
        rollNumber: String
    ): Result<Unit> {
        if (!EduSyncApiClient.hasToken()) {
            addStudentToClassroom(classroomId, name, email, rollNumber)
            return Result.success(Unit)
        }
        val res = FacultyRemoteApi.inviteStudent(classroomId, email)
        res.onSuccess { syncFromBackend() }
        return res
    }

    @Synchronized
    fun createAssignment(classroomId: String, title: String, dueDate: String, maxMarks: Int) {
        val id = "as_${System.currentTimeMillis()}"
        val safeMarks = maxMarks.coerceIn(1, 500)
        _assignments.add(
            0,
            ClassroomAssignment(
                id = id,
                classroomId = classroomId,
                title = title,
                dueDate = dueDate,
                maxMarks = safeMarks,
                submissionCount = 0
            )
        )
        val idx = _classrooms.indexOfFirst { it.id == classroomId }
        if (idx >= 0) {
            val c = _classrooms[idx]
            _classrooms[idx] = c.copy(assignmentCount = c.assignmentCount + 1)
        }
        emitAll()
        persist()
        runCatching {
            ClassroomRepository.addAssignmentFromFaculty(id, classroomId, title, dueDate, safeMarks)
        }
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                FacultyRemoteApi.createAssignment(
                    classroomId = classroomId,
                    title = title,
                    description = title,
                    dueDate = dueDate,
                    maxPoints = safeMarks
                ).onSuccess { syncFromBackend() }
            }
        }
    }

    @Synchronized
    fun studentsFor(classroomId: String): List<ClassroomStudent> =
        _students.filter { it.classroomId == classroomId }

    @Synchronized
    fun allStudents(): List<ClassroomStudent> = _students.toList()

    @Synchronized
    fun addStudentToClassroom(classroomId: String, name: String, email: String, rollNumber: String) {
        _students.add(
            ClassroomStudent(
                id = "st_${System.currentTimeMillis()}",
                classroomId = classroomId,
                name = name,
                email = email,
                rollNumber = rollNumber,
                attendancePercent = 100
            )
        )
        val idx = _classrooms.indexOfFirst { it.id == classroomId }
        if (idx >= 0) {
            val c = _classrooms[idx]
            _classrooms[idx] = c.copy(studentCount = c.studentCount + 1)
        }
        emitAll()
        persist()
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                FacultyRemoteApi.inviteStudent(classroomId, email)
                    .onSuccess { syncFromBackend() }
            }
        }
    }

    @Synchronized
    fun submissions(): List<FacultySubmission> = _submissions.toList()

    @Synchronized
    fun submissionsFor(classroomId: String): List<FacultySubmission> =
        _submissions.filter { it.classroomId == classroomId }

    @Synchronized
    fun gradeSubmission(submissionId: String, grade: Int, feedback: String) {
        val idx = _submissions.indexOfFirst { it.id == submissionId }
        if (idx >= 0) {
            val clamped = grade.coerceIn(0, 100)
            val updated = _submissions[idx].copy(
                status = "Graded",
                grade = clamped,
                feedback = feedback
            )
            _submissions[idx] = updated
            emitAll()
            persist()
            runCatching {
                ClassroomRepository.applyGradeFromFaculty(
                    assignmentTitle = updated.assignmentTitle,
                    classroomId = updated.classroomId,
                    grade = clamped,
                    feedback = feedback
                )
            }
            if (EduSyncApiClient.hasToken()) {
                CoroutineScope(Dispatchers.IO).launch {
                    FacultyRemoteApi.gradeSubmission(submissionId, clamped, feedback)
                        .onSuccess { syncFromBackend() }
                }
            }
        }
    }

    suspend fun gradeSubmissionRemote(
        submissionId: String,
        grade: Int,
        feedback: String
    ): Result<Unit> {
        val clamped = grade.coerceIn(0, 100)
        if (!EduSyncApiClient.hasToken()) {
            gradeSubmission(submissionId, clamped, feedback)
            return Result.success(Unit)
        }
        val res = FacultyRemoteApi.gradeSubmission(submissionId, clamped, feedback)
        res.onSuccess {
            synchronized(this) {
                val idx = _submissions.indexOfFirst { it.id == submissionId }
                if (idx >= 0) {
                    val updated = _submissions[idx].copy(
                        status = "Graded",
                        grade = clamped,
                        feedback = feedback
                    )
                    _submissions[idx] = updated
                    emitAll()
                    persist()
                    runCatching {
                        ClassroomRepository.applyGradeFromFaculty(
                            assignmentTitle = updated.assignmentTitle,
                            classroomId = updated.classroomId,
                            grade = clamped,
                            feedback = feedback
                        )
                    }
                }
            }
            syncFromBackend()
        }
        return res
    }

    @Synchronized
    fun recordStudentSubmissionFromStudent(
        classroomId: String,
        classroomName: String,
        assignmentTitle: String,
        studentName: String,
        studentEmail: String
    ) {
        val existingIdx = _submissions.indexOfFirst {
            it.assignmentTitle.equals(assignmentTitle, ignoreCase = true) &&
                it.studentEmail.equals(studentEmail, ignoreCase = true)
        }
        if (existingIdx >= 0) return
        _submissions.add(
            0,
            FacultySubmission(
                id = "sub_${System.currentTimeMillis()}",
                studentName = studentName,
                studentEmail = studentEmail,
                assignmentTitle = assignmentTitle,
                classroomId = classroomId,
                classroomName = classroomName,
                status = "Pending",
                grade = null,
                feedback = "",
                submittedAt = "Just now"
            )
        )
        val assignIdx = _assignments.indexOfFirst {
            it.classroomId == classroomId && it.title.equals(assignmentTitle, ignoreCase = true)
        }
        if (assignIdx >= 0) {
            val cur = _assignments[assignIdx]
            _assignments[assignIdx] = cur.copy(submissionCount = cur.submissionCount + 1)
        }
        emitAll()
        persist()
    }

    private fun attendanceKey(classroomId: String, studentId: String): String = "$classroomId|$studentId"

    @Synchronized
    fun attendanceList(classroomId: String? = null): List<AttendanceRecord> {
        val list = if (classroomId.isNullOrBlank()) _students else _students.filter { it.classroomId == classroomId }
        return list.map { st ->
            val key = attendanceKey(st.classroomId, st.id)
            val present = _attendanceState[key] ?: _attendanceState[st.id] ?: true
            AttendanceRecord(
                studentId = st.id,
                studentName = st.name,
                rollNumber = st.rollNumber,
                present = present
            )
        }
    }

    @Synchronized
    fun toggleAttendance(studentId: String, classroomId: String? = null) {
        val targetClassroom = classroomId ?: _students.find { it.id == studentId }?.classroomId.orEmpty()
        val key = attendanceKey(targetClassroom, studentId)
        val current = _attendanceState[key] ?: _attendanceState[studentId] ?: true
        _attendanceState[key] = !current
        _attendanceState[studentId] = !current
        persist()
    }

    @Synchronized
    fun markAllAttendance(present: Boolean, classroomId: String? = null) {
        val target = if (classroomId.isNullOrBlank()) _students else _students.filter { it.classroomId == classroomId }
        target.forEach { st ->
            _attendanceState[attendanceKey(st.classroomId, st.id)] = present
            _attendanceState[st.id] = present
        }
        persist()
    }

    @Synchronized
    fun saveAttendanceSession(
        classroomId: String?,
        date: String,
        slotLabel: String
    ): AttendanceSession? {
        val records = attendanceList(classroomId)
        if (records.isEmpty()) return null
        val cId = classroomId?.takeIf { it.isNotBlank() } ?: "ALL"
        val cName = if (cId == "ALL") "All Classrooms" else getClassroom(cId)?.name ?: cId
        val presentCount = records.count { it.present }
        val session = AttendanceSession(
            id = "att_${System.currentTimeMillis()}",
            classroomId = cId,
            classroomName = cName,
            date = date.trim(),
            slotLabel = slotLabel.trim(),
            presentCount = presentCount,
            totalCount = records.size,
            timestamp = "Saved"
        )
        _attendanceSessions.removeAll {
            it.classroomId == cId && it.date.equals(session.date, ignoreCase = true) && it.slotLabel.equals(session.slotLabel, ignoreCase = true)
        }
        _attendanceSessions.add(0, session)
        val affectedIds = records.mapTo(mutableSetOf()) { it.studentId }
        records.forEach { rec ->
            val stIdx = _students.indexOfFirst { it.id == rec.studentId }
            if (stIdx >= 0 && affectedIds.contains(rec.studentId)) {
                val st = _students[stIdx]
                val stats = computeStatForStudent(st)
                _students[stIdx] = st.copy(attendancePercent = stats.percentage.coerceIn(0, 100))
            }
        }
        emitAll()
        persist()
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                val byClassroom = if (cId == "ALL") {
                    records.groupBy { rec ->
                        _students.find { it.id == rec.studentId }?.classroomId.orEmpty()
                    }.filterKeys { it.isNotBlank() }
                } else {
                    mapOf(cId to records)
                }
                byClassroom.forEach { (roomId, roomEntries) ->
                    FacultyRemoteApi.markAttendance(
                        classroomId = roomId,
                        dateKey = session.date,
                        topic = session.slotLabel,
                        entries = roomEntries
                    )
                }
                syncFromBackend()
            }
        }
        return session
    }

    @Synchronized
    fun attendanceSessions(): List<AttendanceSession> = _attendanceSessions.toList()

    private fun computeStatForStudent(st: ClassroomStudent): AttendanceStat {
        val isPresent = _attendanceState[attendanceKey(st.classroomId, st.id)] ?: _attendanceState[st.id] ?: true
        val matchingSessions = _attendanceSessions.count { it.classroomId == "ALL" || it.classroomId == st.classroomId }
        val baseTotal = 20 + matchingSessions
        val basePresent = ((st.attendancePercent * baseTotal) / 100)
        return AttendanceStat(
            studentId = st.id,
            studentName = st.name,
            rollNumber = st.rollNumber,
            total = baseTotal + 1,
            present = (basePresent + if (isPresent) 1 else 0).coerceAtMost(baseTotal + 1)
        )
    }

    @Synchronized
    fun attendanceStats(classroomId: String? = null): List<AttendanceStat> {
        val list = if (classroomId.isNullOrBlank()) _students else _students.filter { it.classroomId == classroomId }
        return list.map { computeStatForStudent(it) }
    }

    @Synchronized
    fun studentLeaves(): List<StudentLeaveRequest> = _studentLeaves.toList()

    @Synchronized
    fun updateStudentLeave(leaveId: String, status: LeaveStatus, remark: String) {
        val idx = _studentLeaves.indexOfFirst { it.id == leaveId }
        if (idx >= 0) {
            _studentLeaves[idx] = _studentLeaves[idx].copy(status = status, facultyRemark = remark)
            emitAll()
            persist()
            if (status == LeaveStatus.FORWARDED_TO_HOD || status == LeaveStatus.APPROVED || status == LeaveStatus.REJECTED) {
                runCatching { HodRepository.refreshFromSync() }
            }
            if (EduSyncApiClient.hasToken() && (status == LeaveStatus.APPROVED || status == LeaveStatus.REJECTED)) {
                CoroutineScope(Dispatchers.IO).launch {
                    FacultyRemoteApi.reviewLeave(
                        leaveId = leaveId,
                        approved = status == LeaveStatus.APPROVED,
                        remarks = remark
                    ).onSuccess { syncFromBackend() }
                }
            }
        }
    }

    @Synchronized
    fun facultyLeaves(): List<FacultyLeaveApplication> = _facultyLeaves.toList()

    @Synchronized
    fun applyFacultyLeave(
        leaveType: FacultyLeaveType,
        dateRange: String,
        reason: String,
        substituteName: String,
        affectedSlots: String
    ) {
        _facultyLeaves.add(
            0,
            FacultyLeaveApplication(
                id = "fl_${System.currentTimeMillis()}",
                leaveType = leaveType,
                dateRange = dateRange,
                reason = reason,
                substituteName = substituteName,
                affectedSlots = affectedSlots,
                status = LeaveStatus.PENDING
            )
        )
        emitAll()
        persist()
        runCatching { HodRepository.refreshFromSync() }
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                FacultyRemoteApi.submitLeave(
                    leaveType = leaveType.code,
                    dates = dateRange,
                    reason = reason
                ).onSuccess { syncFromBackend() }
            }
        }
    }

    @Synchronized
    fun allScheduleSlots(): List<FacultyScheduleSlot> = _schedule.toList()

    @Synchronized
    fun scheduleForDay(day: String): List<FacultyScheduleSlot> =
        _schedule.filter { it.dayOfWeek.equals(day, ignoreCase = true) }

    @Synchronized
    fun addScheduleSlot(
        dayOfWeek: String,
        timeRange: String,
        subject: String,
        room: String,
        studentCount: Int,
        type: ScheduleSessionType
    ) {
        _schedule.add(
            FacultyScheduleSlot(
                id = "sch_${System.currentTimeMillis()}",
                dayOfWeek = dayOfWeek,
                timeRange = timeRange,
                subject = subject,
                room = room,
                studentCount = studentCount.coerceAtLeast(1),
                type = type
            )
        )
        emitAll()
        persist()
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                FacultyRemoteApi.addScheduleSlot(
                    day = dayOfWeek,
                    timeSlot = timeRange,
                    subject = subject,
                    room = room,
                    sessionType = type.name
                ).onSuccess { syncFromBackend() }
            }
        }
    }

    @Synchronized
    fun updateScheduleSlot(
        id: String,
        subject: String,
        room: String,
        timeRange: String,
        type: ScheduleSessionType,
        studentCount: Int? = null
    ) {
        val idx = _schedule.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val cur = _schedule[idx]
            _schedule[idx] = cur.copy(
                subject = subject,
                room = room,
                timeRange = timeRange,
                type = type,
                studentCount = (studentCount ?: cur.studentCount).coerceAtLeast(1)
            )
            emitAll()
            persist()
        }
    }

    @Synchronized
    fun deleteScheduleSlot(id: String) {
        _schedule.removeAll { it.id == id }
        emitAll()
        persist()
    }

    @Synchronized
    fun coursePlans(): List<CoursePlan> = _coursePlans.toList()

    @Synchronized
    fun uploadCoursePlan(
        subject: String,
        classGroup: String,
        semester: String,
        academicYear: String,
        fileName: String,
        fileUri: String = ""
    ) {
        _coursePlans.add(
            0,
            CoursePlan(
                id = "cp_${System.currentTimeMillis()}",
                subject = subject,
                classGroup = classGroup,
                semester = semester,
                academicYear = academicYear,
                fileName = fileName,
                uploadedAt = "Just now",
                fileUri = fileUri
            )
        )
        emitAll()
        persist()
    }

    @Synchronized
    fun internalMarks(subject: String, classGroup: String, examType: ExamType): List<InternalMarkRecord> {
        return _students.map { st ->
            val key = "${st.id}|$subject|${examType.name}"
            val mark = _internalMarks[key] ?: (75 + (st.name.length * 3) % 22)
            InternalMarkRecord(
                studentId = st.id,
                studentName = st.name,
                rollNumber = st.rollNumber,
                subject = subject,
                classGroup = classGroup,
                examType = examType,
                scoredMark = mark
            )
        }
    }

    @Synchronized
    fun saveInternalMark(studentId: String, subject: String, examType: ExamType, score: Int) {
        val clamped = score.coerceIn(0, 100)
        val key = "$studentId|$subject|${examType.name}"
        _internalMarks[key] = clamped
        persist()
        if (EduSyncApiClient.hasToken()) {
            val student = _students.find { it.id == studentId }
            val classroomId = student?.classroomId.orEmpty().ifBlank {
                _classrooms.firstOrNull()?.id.orEmpty()
            }
            if (classroomId.isNotBlank()) {
                CoroutineScope(Dispatchers.IO).launch {
                    FacultyRemoteApi.recordMark(
                        classroomId = classroomId,
                        studentId = studentId,
                        studentName = student?.name ?: "Student",
                        examType = examType.name,
                        marks = clamped,
                        maxMarks = 100
                    )
                }
            }
        }
    }

    @Synchronized
    fun periodLogs(): List<PeriodLogEntry> = _periodLogs.toList()

    @Synchronized
    fun addPeriodLog(slotLabel: String, date: String, topicCovered: String, notes: String) {
        _periodLogs.add(
            0,
            PeriodLogEntry(
                id = "pl_${System.currentTimeMillis()}",
                slotLabel = slotLabel,
                date = date,
                topicCovered = topicCovered,
                notes = notes
            )
        )
        emitAll()
        persist()
    }

    @Synchronized
    fun totalStudentsCount(): Int = _classrooms.sumOf { it.studentCount }

    @Synchronized
    fun pendingSubmissionsCount(): Int = _submissions.count { it.status == "Pending" }

    @Synchronized
    fun pendingStudentLeavesCount(): Int = _studentLeaves.count { it.status == LeaveStatus.PENDING }

    @Synchronized
    fun averageGrade(): Int {
        val graded = _submissions.mapNotNull { it.grade }
        return if (graded.isEmpty()) 0 else graded.sum() / graded.size
    }

    /**
     * Computes live 7-point grade/performance telemetry series & trend delta from repository state.
     */
    @Synchronized
    fun gradeTrendSeries(): Pair<List<Float>, String> {
        val gradedScores = _submissions.mapNotNull { it.grade?.toFloat() }
        val avgAtt = _students.map { it.attendancePercent.toFloat() }.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: 85f
        val currentAvg = if (gradedScores.isNotEmpty()) gradedScores.average().toFloat() else avgAtt
        val baseline = (avgAtt * 0.45f + currentAvg * 0.55f - 6f).coerceIn(55f, 92f)
        val tail = gradedScores.takeLast(3)
        val series = buildList {
            add(baseline)
            add((baseline + 1.8f).coerceIn(50f, 100f))
            add((baseline + 0.9f).coerceIn(50f, 100f))
            add((baseline + 3.1f).coerceIn(50f, 100f))
            add(tail.getOrElse(0) { (baseline + currentAvg) / 2f })
            add(tail.getOrElse(1) { ((baseline + currentAvg * 2f) / 3f) })
            add(currentAvg)
        }
        val delta = series.last() - series.first()
        val sign = if (delta >= 0f) "+" else ""
        val arrow = if (delta >= 0f) "↑" else "↓"
        val formattedDelta = String.format(Locale.US, "%s%.1f%% %s", sign, (delta * 10f).roundToInt() / 10f, arrow)
        return series to formattedDelta
    }

    @Synchronized
    fun buildAiSnapshotContext(): String {
        val avg = averageGrade()
        val pendingSubs = pendingSubmissionsCount()
        val pendingLeaves = pendingStudentLeavesCount()
        val forwardedLeaves = _studentLeaves.count { it.status == LeaveStatus.FORWARDED_TO_HOD }
        val classesSummary = _classrooms.joinToString("; ") {
            "${it.name} (${it.code}): ${it.studentCount} students, ${it.assignmentCount} assignments"
        }
        val subSummary = _submissions.filter { it.status == "Pending" }.take(5).joinToString("; ") {
            "${it.studentName} - ${it.assignmentTitle} (${it.classroomName})"
        }.ifBlank { "None" }
        return buildString {
            appendLine("Live EduSync Faculty Workspace Snapshot:")
            appendLine("- Active Classrooms (${_classrooms.size}): $classesSummary")
            appendLine("- Total Students: ${totalStudentsCount()} | Roster Records: ${_students.size}")
            appendLine("- Pending Submissions: $pendingSubs (Queue: $subSummary) | Avg Grade: $avg%")
            appendLine("- Student Leaves: $pendingLeaves Pending, $forwardedLeaves Forwarded to HOD")
            appendLine("- Course Plans: ${_coursePlans.size} | Period Logs: ${_periodLogs.size} | Saved Attendance Sessions: ${_attendanceSessions.size}")
            appendLine("Answer using ONLY these live faculty numbers cleanly and concisely.")
        }
    }

    /** Updates a faculty leave decision initiated from the HOD approvals queue. */
    @Synchronized
    fun updateFacultyLeaveStatus(leaveId: String, status: LeaveStatus): Boolean {
        val idx = _facultyLeaves.indexOfFirst { it.id == leaveId }
        if (idx < 0) return false
        _facultyLeaves[idx] = _facultyLeaves[idx].copy(status = status)
        emitAll()
        persist()
        return true
    }

    /** Mirrors an active HOD curriculum course assignment into Faculty course plans. */
    @Synchronized
    fun syncCourseFromHod(
        code: String,
        title: String,
        facultyName: String,
        sem: Int,
        academicYear: String
    ) {
        val planLabel = "${code}_Course_Plan.pdf"
        val existingIdx = _coursePlans.indexOfFirst {
            it.subject.equals(title, ignoreCase = true) || it.fileName.startsWith(code, ignoreCase = true)
        }
        if (existingIdx >= 0) {
            _coursePlans[existingIdx] = _coursePlans[existingIdx].copy(
                subject = title,
                classGroup = "${facultyName.substringBefore(" ").ifBlank { "CSE" }} · Sem $sem",
                semester = sem.toString(),
                academicYear = academicYear,
                uploadedAt = "Synced by HOD"
            )
        } else {
            _coursePlans.add(
                0,
                CoursePlan(
                    id = "cp_hod_${code.lowercase(Locale.US)}",
                    subject = title,
                    classGroup = "${facultyName.substringBefore(" ").ifBlank { "CSE" }} · Sem $sem",
                    semester = sem.toString(),
                    academicYear = academicYear,
                    fileName = planLabel,
                    uploadedAt = "Synced by HOD"
                )
            )
        }
        emitAll()
        persist()
    }

    private fun emitAll() {
        _classroomsState.value = _classrooms.toList()
        _announcementsState.value = _announcements.toList()
        _assignmentsState.value = _assignments.toList()
        _studentsState.value = _students.toList()
        _submissionsState.value = _submissions.toList()
        _studentLeavesState.value = _studentLeaves.toList()
        _facultyLeavesState.value = _facultyLeaves.toList()
        _scheduleState.value = _schedule.toList()
        _coursePlansState.value = _coursePlans.toList()
        _periodLogsState.value = _periodLogs.toList()
        _attendanceSessionsState.value = _attendanceSessions.toList()
    }

    private fun persist() {
        saveStore?.let { save ->
            runCatching { save(serializeState()) }
        }
    }

    internal fun serializeState(): String = buildString {
        _classrooms.forEach { c ->
            appendLine(joinFields("CL", c.id, c.name, c.subject, c.code, c.studentCount, c.assignmentCount, c.description, c.department, c.semester, c.archived, c.pendingGradingCount, c.pendingInviteCount))
        }
        _announcements.forEach { a ->
            appendLine(joinFields("AN", a.id, a.classroomId, a.author, a.message, a.timestamp, a.pinned, a.attachmentTag))
        }
        _assignments.forEach { a ->
            appendLine(joinFields("AS", a.id, a.classroomId, a.title, a.dueDate, a.maxMarks, a.submissionCount))
        }
        _students.forEach { s ->
            appendLine(joinFields("ST", s.id, s.classroomId, s.name, s.email, s.rollNumber, s.attendancePercent))
        }
        _submissions.forEach { s ->
            appendLine(joinFields("SB", s.id, s.studentName, s.studentEmail, s.assignmentTitle, s.classroomId, s.classroomName, s.status, s.grade?.toString() ?: "", s.feedback, s.submittedAt, s.submissionContent))
        }
        _studentLeaves.forEach { l ->
            appendLine(joinFields("SL", l.id, l.studentName, l.rollNumber, l.classroomName, l.reason, l.dateRange, l.status.name, l.facultyRemark))
        }
        _facultyLeaves.forEach { l ->
            appendLine(joinFields("FL", l.id, l.leaveType.name, l.dateRange, l.reason, l.substituteName, l.affectedSlots, l.status.name))
        }
        _schedule.forEach { s ->
            appendLine(joinFields("SC", s.id, s.dayOfWeek, s.timeRange, s.subject, s.room, s.studentCount, s.type.name))
        }
        _coursePlans.forEach { p ->
            appendLine(joinFields("CP", p.id, p.subject, p.classGroup, p.semester, p.academicYear, p.fileName, p.uploadedAt, p.fileUri))
        }
        _periodLogs.forEach { p ->
            appendLine(joinFields("PL", p.id, p.slotLabel, p.date, p.topicCovered, p.notes))
        }
        _attendanceSessions.forEach { s ->
            appendLine(joinFields("AT", s.id, s.classroomId, s.classroomName, s.date, s.slotLabel, s.presentCount, s.totalCount, s.timestamp))
        }
        _internalMarks.forEach { (k, v) ->
            appendLine(joinFields("MK", k, v))
        }
        _attendanceState.forEach { (k, v) ->
            appendLine(joinFields("AV", k, v))
        }
    }

    internal fun restoreState(raw: String) {
        val cls = mutableListOf<FacultyClassroom>()
        val ann = mutableListOf<ClassroomAnnouncement>()
        val asg = mutableListOf<ClassroomAssignment>()
        val stu = mutableListOf<ClassroomStudent>()
        val sub = mutableListOf<FacultySubmission>()
        val stl = mutableListOf<StudentLeaveRequest>()
        val fcl = mutableListOf<FacultyLeaveApplication>()
        val sch = mutableListOf<FacultyScheduleSlot>()
        val cp = mutableListOf<CoursePlan>()
        val pl = mutableListOf<PeriodLogEntry>()
        val ats = mutableListOf<AttendanceSession>()
        val mk = mutableMapOf<String, Int>()
        val av = mutableMapOf<String, Boolean>()

        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = splitFields(line)
                when (p.firstOrNull()) {
                    "CL" -> if (p.size >= 8) cls += FacultyClassroom(
                        id = p[1], name = p[2], subject = p[3], code = p[4],
                        studentCount = p[5].toInt(), assignmentCount = p[6].toInt(), description = p[7],
                        department = p.getOrElse(8) { p[3] },
                        semester = p.getOrElse(9) { "" },
                        archived = p.getOrElse(10) { "false" }.toBoolean(),
                        pendingGradingCount = p.getOrElse(11) { "0" }.toIntOrNull() ?: 0,
                        pendingInviteCount = p.getOrElse(12) { "0" }.toIntOrNull() ?: 0
                    )
                    "AN" -> if (p.size >= 6) ann += ClassroomAnnouncement(
                        id = p[1], classroomId = p[2], author = p[3], message = p[4], timestamp = p[5],
                        pinned = p.getOrElse(6) { "false" }.toBoolean(),
                        attachmentTag = p.getOrElse(7) { "" }
                    )
                    "AS" -> if (p.size >= 7) asg += ClassroomAssignment(p[1], p[2], p[3], p[4], p[5].toInt(), p[6].toInt())
                    "ST" -> if (p.size >= 7) stu += ClassroomStudent(p[1], p[2], p[3], p[4], p[5], p[6].toInt())
                    "SB" -> if (p.size >= 11) sub += FacultySubmission(p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8].toIntOrNull(), p[9], p[10], p.getOrElse(11) { "" })
                    "SL" -> if (p.size >= 9) stl += StudentLeaveRequest(p[1], p[2], p[3], p[4], p[5], p[6], LeaveStatus.valueOf(p[7]), p[8])
                    "FL" -> if (p.size >= 8) fcl += FacultyLeaveApplication(p[1], FacultyLeaveType.valueOf(p[2]), p[3], p[4], p[5], p[6], LeaveStatus.valueOf(p[7]))
                    "SC" -> if (p.size >= 8) sch += FacultyScheduleSlot(p[1], p[2], p[3], p[4], p[5], p[6].toInt(), ScheduleSessionType.valueOf(p[7]))
                    "CP" -> if (p.size >= 8) cp += CoursePlan(p[1], p[2], p[3], p[4], p[5], p[6], p[7], p.getOrElse(8) { "" })
                    "PL" -> if (p.size >= 6) pl += PeriodLogEntry(p[1], p[2], p[3], p[4], p[5])
                    "AT" -> if (p.size >= 9) ats += AttendanceSession(p[1], p[2], p[3], p[4], p[5], p[6].toInt(), p[7].toInt(), p[8])
                    "MK" -> if (p.size >= 3) mk[p[1]] = p[2].toInt()
                    "AV" -> if (p.size >= 3) av[p[1]] = p[2].toBoolean()
                }
            }
        }
        if (cls.isNotEmpty()) _classrooms.apply { clear(); addAll(cls) }
        if (ann.isNotEmpty()) _announcements.apply { clear(); addAll(ann) }
        if (asg.isNotEmpty()) _assignments.apply { clear(); addAll(asg) }
        if (stu.isNotEmpty()) _students.apply { clear(); addAll(stu) }
        if (sub.isNotEmpty()) _submissions.apply { clear(); addAll(sub) }
        if (stl.isNotEmpty()) _studentLeaves.apply { clear(); addAll(stl) }
        if (fcl.isNotEmpty()) _facultyLeaves.apply { clear(); addAll(fcl) }
        if (sch.isNotEmpty()) _schedule.apply { clear(); addAll(sch) }
        if (cp.isNotEmpty()) _coursePlans.apply { clear(); addAll(cp) }
        if (pl.isNotEmpty()) _periodLogs.apply { clear(); addAll(pl) }
        _attendanceSessions.apply { clear(); addAll(ats) }
        _internalMarks.apply { clear(); putAll(mk) }
        _attendanceState.apply { clear(); putAll(av) }
        emitAll()
    }

    fun clearMockDataForLiveSession() {
        _classrooms.clear()
        _announcements.clear()
        _assignments.clear()
        _students.clear()
        _submissions.clear()
        _studentLeaves.clear()
        _facultyLeaves.clear()
        _periodLogs.clear()
        _attendanceSessions.clear()
        emitAll()
    }

    @Volatile
    private var lastSyncAtMs: Long = 0L

    suspend fun syncFromBackend(force: Boolean = false) {
        if (!EduSyncApiClient.hasToken()) return
        val now = System.currentTimeMillis()
        if (!force && now - lastSyncAtMs < 3500L) return
        lastSyncAtMs = now

        coroutineScope {
            val roomNamesDeferred = launch {
                val roomNames = mutableMapOf<String, String>()
                FacultyRemoteApi.fetchFacultyClassrooms().onSuccess { items ->
                    synchronized(this@FacultyRepository) {
                        _classrooms.clear()
                        _classrooms.addAll(items)
                        _classroomsState.value = _classrooms.toList()
                    }
                    items.forEach { roomNames[it.id] = it.name }

                    val refreshedStudents = java.util.Collections.synchronizedList(mutableListOf<ClassroomStudent>())
                    val refreshedAttendance = java.util.Collections.synchronizedList(mutableListOf<AttendanceSession>())
                    val refreshedAssignments = java.util.Collections.synchronizedList(mutableListOf<ClassroomAssignment>())
                    val refreshedAnnouncements = java.util.Collections.synchronizedList(mutableListOf<ClassroomAnnouncement>())
                    var anyAssignmentsFetched = false
                    var anyAnnouncementsFetched = false

                    coroutineScope {
                        for (cls in items) {
                            launch {
                                FacultyRemoteApi.fetchClassroomStudents(cls.id).onSuccess { stuList ->
                                    refreshedStudents.addAll(stuList)
                                }
                            }
                            launch {
                                FacultyRemoteApi.fetchClassroomAttendance(cls.id, cls.name).onSuccess { attList ->
                                    refreshedAttendance.addAll(attList)
                                }
                            }
                            launch {
                                FacultyRemoteApi.fetchFacultyAssignments(cls.id).onSuccess { asgList ->
                                    anyAssignmentsFetched = true
                                    refreshedAssignments.addAll(asgList)
                                }
                            }
                            launch {
                                FacultyRemoteApi.fetchFacultyAnnouncements(cls.id).onSuccess { annList ->
                                    anyAnnouncementsFetched = true
                                    refreshedAnnouncements.addAll(annList)
                                }
                            }
                        }
                    }
                    synchronized(this@FacultyRepository) {
                        if (items.isNotEmpty()) {
                            _students.clear()
                            _students.addAll(refreshedStudents)
                            _studentsState.value = _students.toList()
                        }
                        if (refreshedAttendance.isNotEmpty()) {
                            _attendanceSessions.clear()
                            _attendanceSessions.addAll(refreshedAttendance.sortedByDescending { it.date })
                            _attendanceSessionsState.value = _attendanceSessions.toList()
                        }
                        if (anyAssignmentsFetched) {
                            _assignments.clear()
                            _assignments.addAll(refreshedAssignments)
                            _assignmentsState.value = _assignments.toList()
                            val counts = refreshedAssignments.groupingBy { it.classroomId }.eachCount()
                            val updatedRooms = _classrooms.map { c ->
                                c.copy(assignmentCount = counts[c.id] ?: c.assignmentCount)
                            }
                            _classrooms.clear()
                            _classrooms.addAll(updatedRooms)
                            _classroomsState.value = _classrooms.toList()
                        }
                        if (anyAnnouncementsFetched) {
                            _announcements.clear()
                            _announcements.addAll(refreshedAnnouncements)
                            _announcementsState.value = _announcements.toList()
                        }
                    }
                }
            }
            roomNamesDeferred.join()
            launch {
                FacultyRemoteApi.fetchGradingQueue().onSuccess { subs ->
                    val resolved = subs.map { s ->
                        val clsName = synchronized(this@FacultyRepository) { getClassroom(s.classroomId)?.name }
                            ?: s.classroomName
                        val asgTitle = synchronized(this@FacultyRepository) {
                            _assignments.find { it.id == s.assignmentTitle }?.title
                        } ?: s.assignmentTitle
                        s.copy(classroomName = clsName, assignmentTitle = asgTitle)
                    }
                    synchronized(this@FacultyRepository) {
                        // Update submission counts per assignment from real queue
                        val subCounts = subs.groupingBy { it.assignmentTitle }.eachCount()
                        if (subCounts.isNotEmpty() && _assignments.isNotEmpty()) {
                            val updatedAsgs = _assignments.map { a ->
                                a.copy(submissionCount = subCounts[a.id] ?: a.submissionCount)
                            }
                            _assignments.clear()
                            _assignments.addAll(updatedAsgs)
                            _assignmentsState.value = _assignments.toList()
                        }
                        _submissions.clear()
                        _submissions.addAll(resolved)
                        _submissionsState.value = _submissions.toList()
                    }
                }
            }
            launch {
                FacultyRemoteApi.fetchSchedule().onSuccess { slots ->
                    if (slots.isNotEmpty()) {
                        synchronized(this@FacultyRepository) {
                            _schedule.clear()
                            _schedule.addAll(slots)
                            _scheduleState.value = _schedule.toList()
                        }
                    }
                }
            }
            launch {
                FacultyRemoteApi.fetchAllLeaves().onSuccess { (stuLeaves, facLeaves) ->
                    synchronized(this@FacultyRepository) {
                        _studentLeaves.clear()
                        _studentLeaves.addAll(stuLeaves)
                        _studentLeavesState.value = _studentLeaves.toList()
                        _facultyLeaves.clear()
                        _facultyLeaves.addAll(facLeaves)
                        _facultyLeavesState.value = _facultyLeaves.toList()
                    }
                }
            }
        }
        persist()
    }

    private fun joinFields(vararg values: Any): String =
        values.joinToString("|") { escapeField(it.toString()) }

    private fun escapeField(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '|' -> append("\\p")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(ch)
            }
        }
    }

    private fun splitFields(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < line.length) {
                when (line[i + 1]) {
                    '\\' -> current.append('\\')
                    'p' -> current.append('|')
                    'n' -> current.append('\n')
                    'r' -> current.append('\r')
                    else -> current.append(line[i + 1])
                }
                i += 2
            } else if (ch == '|') {
                result.add(current.toString())
                current.clear()
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        result.add(current.toString())
        return result
    }
}
