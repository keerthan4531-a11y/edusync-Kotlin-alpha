package com.edusync.core.data

import com.edusync.core.model.AttendanceRecord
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
import kotlin.random.Random

object FacultyRepository {

    private val _classrooms = mutableListOf(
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

    private val _announcements = mutableListOf(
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

    private val _assignments = mutableListOf(
        ClassroomAssignment("as1", "fc1", "AVL Tree & Red-Black Balancing", "Nov 30", 100, 42),
        ClassroomAssignment("as2", "fc1", "Dijkstra & A* Pathfinding Lab", "Dec 04", 100, 31),
        ClassroomAssignment("as3", "fc2", "Raft Leader Election Simulator", "Dec 02", 100, 29),
        ClassroomAssignment("as4", "fc3", "Round Robin & MLFQ Scheduler", "Dec 05", 100, 49)
    )

    private val _students = mutableListOf(
        ClassroomStudent("st1", "fc1", "Aarav Sharma", "aarav.sharma@edusync.edu", "22CS001", 94),
        ClassroomStudent("st2", "fc1", "Diya Nair", "diya.nair@edusync.edu", "22CS014", 89),
        ClassroomStudent("st3", "fc1", "Karthik Raja", "karthik.r@edusync.edu", "22CS027", 78),
        ClassroomStudent("st4", "fc2", "Meera Krishnan", "meera.k@edusync.edu", "21CS009", 96),
        ClassroomStudent("st5", "fc2", "Rohan Verma", "rohan.v@edusync.edu", "21CS032", 82),
        ClassroomStudent("st6", "fc3", "Sneha Patel", "sneha.p@edusync.edu", "23CS018", 91)
    )

    private val _submissions = mutableListOf(
        FacultySubmission("sub1", "Aarav Sharma", "aarav.sharma@edusync.edu", "AVL Tree & Red-Black Balancing", "fc1", "CS-301 Data Structures", "Pending", null, "", "2h ago"),
        FacultySubmission("sub2", "Diya Nair", "diya.nair@edusync.edu", "AVL Tree & Red-Black Balancing", "fc1", "CS-301 Data Structures", "Pending", null, "", "3h ago"),
        FacultySubmission("sub3", "Karthik Raja", "karthik.r@edusync.edu", "Dijkstra & A* Pathfinding Lab", "fc1", "CS-301 Data Structures", "Graded", 88, "Clean priority queue implementation.", "1d ago"),
        FacultySubmission("sub4", "Meera Krishnan", "meera.k@edusync.edu", "Raft Leader Election Simulator", "fc2", "CS-402 Distributed Systems", "Graded", 95, "Handles split-vote timeouts well.", "1d ago"),
        FacultySubmission("sub5", "Rohan Verma", "rohan.v@edusync.edu", "Raft Leader Election Simulator", "fc2", "CS-402 Distributed Systems", "Pending", null, "", "5h ago"),
        FacultySubmission("sub6", "Sneha Patel", "sneha.p@edusync.edu", "Round Robin & MLFQ Scheduler", "fc3", "CS-204 Operating Systems", "Graded", 91, "Good starvation prevention logic.", "2d ago")
    )

    private val _studentLeaves = mutableListOf(
        StudentLeaveRequest("sl1", "Karthik Raja", "22CS027", "CS-301 Data Structures", "Inter-college Hackathon Participation (OD)", "Nov 29 - Nov 30", LeaveStatus.PENDING),
        StudentLeaveRequest("sl2", "Rohan Verma", "21CS032", "CS-402 Distributed Systems", "Medical fever & recovery", "Nov 28", LeaveStatus.PENDING),
        StudentLeaveRequest("sl3", "Diya Nair", "22CS014", "CS-301 Data Structures", "Family function", "Nov 25", LeaveStatus.APPROVED, "Approved, catch up on Lab 3.")
    )

    private val _facultyLeaves = mutableListOf(
        FacultyLeaveApplication("fl1", FacultyLeaveType.OD, "Dec 06", "IEEE Systems Symposium Keynote", "Dr. Priya Sundar", "CS-301 (10:00 AM)", LeaveStatus.APPROVED)
    )

    private val _schedule = mutableListOf(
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

    private val _coursePlans = mutableListOf(
        CoursePlan("cp1", "Data Structures & Algorithms", "CSE-A", "3", "2025-2026", "CS301_Course_Plan.pdf", "Nov 15"),
        CoursePlan("cp2", "Distributed Systems", "CSE-B", "7", "2025-2026", "CS402_Syllabus_Plan.pdf", "Nov 18")
    )

    private val _internalMarks = mutableMapOf<String, Int>() // key = "$studentId|$subject|$examType"

    private val _periodLogs = mutableListOf(
        PeriodLogEntry("pl1", "Mon • CS-301 Data Structures", "2025-11-27", "AVL Rotations & Height Balancing", "Assigned 3 practice problems for lab.")
    )

    private val _attendanceState = mutableMapOf<String, Boolean>()

    fun classrooms(): List<FacultyClassroom> = _classrooms.toList()

    fun getClassroom(id: String): FacultyClassroom? = _classrooms.find { it.id == id }

    fun createClassroom(name: String, subject: String, description: String): FacultyClassroom {
        val code = (subject.take(2).uppercase() + Random.nextInt(100, 999) + ('A'..'Z').random())
        val created = FacultyClassroom(
            id = "fc_${System.currentTimeMillis()}",
            name = name,
            subject = subject,
            code = code,
            studentCount = 0,
            assignmentCount = 0,
            description = description
        )
        _classrooms.add(0, created)
        return created
    }

    fun announcementsFor(classroomId: String): List<ClassroomAnnouncement> =
        _announcements.filter { it.classroomId == classroomId }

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
    }

    fun assignmentsFor(classroomId: String): List<ClassroomAssignment> =
        _assignments.filter { it.classroomId == classroomId }

    fun createAssignment(classroomId: String, title: String, dueDate: String, maxMarks: Int) {
        _assignments.add(
            0,
            ClassroomAssignment(
                id = "as_${System.currentTimeMillis()}",
                classroomId = classroomId,
                title = title,
                dueDate = dueDate,
                maxMarks = maxMarks,
                submissionCount = 0
            )
        )
        val idx = _classrooms.indexOfFirst { it.id == classroomId }
        if (idx >= 0) {
            val c = _classrooms[idx]
            _classrooms[idx] = c.copy(assignmentCount = c.assignmentCount + 1)
        }
    }

    fun studentsFor(classroomId: String): List<ClassroomStudent> =
        _students.filter { it.classroomId == classroomId }

    fun allStudents(): List<ClassroomStudent> = _students.toList()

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
    }

    fun submissions(): List<FacultySubmission> = _submissions.toList()

    fun submissionsFor(classroomId: String): List<FacultySubmission> =
        _submissions.filter { it.classroomId == classroomId }

    fun gradeSubmission(submissionId: String, grade: Int, feedback: String) {
        val idx = _submissions.indexOfFirst { it.id == submissionId }
        if (idx >= 0) {
            _submissions[idx] = _submissions[idx].copy(
                status = "Graded",
                grade = grade.coerceIn(0, 100),
                feedback = feedback
            )
        }
    }

    fun attendanceList(classroomId: String? = null): List<AttendanceRecord> {
        val list = if (classroomId == null) _students else _students.filter { it.classroomId == classroomId }
        return list.map { st ->
            AttendanceRecord(
                studentId = st.id,
                studentName = st.name,
                rollNumber = st.rollNumber,
                present = _attendanceState[st.id] ?: true
            )
        }
    }

    fun toggleAttendance(studentId: String) {
        val current = _attendanceState[studentId] ?: true
        _attendanceState[studentId] = !current
    }

    fun studentLeaves(): List<StudentLeaveRequest> = _studentLeaves.toList()

    fun updateStudentLeave(leaveId: String, status: LeaveStatus, remark: String) {
        val idx = _studentLeaves.indexOfFirst { it.id == leaveId }
        if (idx >= 0) {
            _studentLeaves[idx] = _studentLeaves[idx].copy(status = status, facultyRemark = remark)
        }
    }

    fun facultyLeaves(): List<FacultyLeaveApplication> = _facultyLeaves.toList()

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
    }

    fun markAllAttendance(present: Boolean) {
        _students.forEach { _attendanceState[it.id] = present }
    }

    fun attendanceStats(): List<AttendanceStat> {
        return _students.map { st ->
            val isPresent = _attendanceState[st.id] ?: true
            val baseTotal = 20
            val basePresent = (st.attendancePercent * baseTotal) / 100
            AttendanceStat(
                studentId = st.id,
                studentName = st.name,
                rollNumber = st.rollNumber,
                total = baseTotal + 1,
                present = basePresent + if (isPresent) 1 else 0
            )
        }
    }

    fun allScheduleSlots(): List<FacultyScheduleSlot> = _schedule.toList()

    fun scheduleForDay(day: String): List<FacultyScheduleSlot> =
        _schedule.filter { it.dayOfWeek.equals(day, ignoreCase = true) }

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
                studentCount = studentCount,
                type = type
            )
        )
    }

    fun updateScheduleSlot(
        id: String,
        subject: String,
        room: String,
        timeRange: String,
        type: ScheduleSessionType
    ) {
        val idx = _schedule.indexOfFirst { it.id == id }
        if (idx >= 0) {
            _schedule[idx] = _schedule[idx].copy(
                subject = subject,
                room = room,
                timeRange = timeRange,
                type = type
            )
        }
    }

    fun deleteScheduleSlot(id: String) {
        _schedule.removeAll { it.id == id }
    }

    fun coursePlans(): List<CoursePlan> = _coursePlans.toList()

    fun uploadCoursePlan(
        subject: String,
        classGroup: String,
        semester: String,
        academicYear: String,
        fileName: String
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
                uploadedAt = "Just now"
            )
        )
    }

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

    fun saveInternalMark(studentId: String, subject: String, examType: ExamType, score: Int) {
        val key = "$studentId|$subject|${examType.name}"
        _internalMarks[key] = score.coerceIn(0, 100)
    }

    fun periodLogs(): List<PeriodLogEntry> = _periodLogs.toList()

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
    }

    fun totalStudentsCount(): Int = _classrooms.sumOf { it.studentCount }

    fun pendingSubmissionsCount(): Int = _submissions.count { it.status == "Pending" }

    fun pendingStudentLeavesCount(): Int = _studentLeaves.count { it.status == LeaveStatus.PENDING }

    fun averageGrade(): Int {
        val graded = _submissions.mapNotNull { it.grade }
        return if (graded.isEmpty()) 0 else graded.sum() / graded.size
    }
}
