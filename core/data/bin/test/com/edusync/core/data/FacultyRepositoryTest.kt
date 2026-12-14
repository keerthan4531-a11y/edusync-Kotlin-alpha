package com.edusync.core.data

import com.edusync.core.model.ExamType
import com.edusync.core.model.FacultyLeaveType
import com.edusync.core.model.LeaveStatus
import com.edusync.core.model.ScheduleSessionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FacultyRepositoryTest {

    @Test
    fun createClassroom_generatesCode_andSyncsToStudentJoinByCode() {
        val created = FacultyRepository.createClassroom(
            name = "CS-499 Quantum Computing",
            subject = "Quantum",
            description = "Qubits & Gates"
        )
        assertTrue(created.code.length == 6)
        assertTrue(ClassroomRepository.joinByCode(created.code))
        val joined = ClassroomRepository.classrooms.value.find { it.code == created.code }
        assertNotNull(joined)
        assertEquals("CS-499 Quantum Computing", joined?.name)
    }

    @Test
    fun announcementAndAssignment_syncBidirectionallyWithClassroomRepository() {
        val cls = FacultyRepository.createClassroom("CS-410 Cloud", "Cloud", "AWS & K8s")
        ClassroomRepository.joinByCode(cls.code)

        FacultyRepository.postAnnouncement(cls.id, "Prof. Test", "Cloud Lab 1 uploaded")
        assertTrue(
            ClassroomRepository.announcements.value.any {
                it.classroomId == cls.id && it.content == "Cloud Lab 1 uploaded"
            }
        )

        FacultyRepository.createAssignment(cls.id, "Docker Compose Service", "Due Dec 22", 100)
        val studentAsg = ClassroomRepository.assignments.value.find {
            it.classroomId == cls.id && it.title == "Docker Compose Service"
        }
        assertNotNull(studentAsg)

        ClassroomRepository.submitAssignment(studentAsg!!.id, "version: '3'\nservices: {}")
        val facultySub = FacultyRepository.submissionsFor(cls.id).find {
            it.assignmentTitle == "Docker Compose Service"
        }
        assertNotNull(facultySub)
        assertEquals("Pending", facultySub?.status)

        FacultyRepository.gradeSubmission(facultySub!!.id, 94, "Clean compose file")
        val gradedAsg = ClassroomRepository.assignments.value.find { it.id == studentAsg.id }
        assertEquals(94, gradedAsg?.submission?.grade)
        assertEquals("GRADED", gradedAsg?.submission?.status)
    }

    @Test
    fun scopedAttendance_andSessionSaving_persistsAcrossRestore() {
        val initialFc1 = FacultyRepository.attendanceList("fc1")
        assertTrue(initialFc1.isNotEmpty())
        val firstStudent = initialFc1.first()

        FacultyRepository.toggleAttendance(firstStudent.studentId, "fc1")
        val session = FacultyRepository.saveAttendanceSession("fc1", "2026-12-13", "09:00 AM")
        assertNotNull(session)
        assertEquals("fc1", session?.classroomId)

        var savedSnapshot = ""
        FacultyRepository.attachStore(load = { null }, save = { savedSnapshot = it })
        FacultyRepository.saveInternalMark(firstStudent.studentId, "Data Structures", ExamType.CIA1, 87)
        FacultyRepository.uploadCoursePlan("Compilers", "CSE-A", "5", "2026-2027", "plan.pdf", "content://test/plan.pdf")
        FacultyRepository.addScheduleSlot("Monday", "04:15 PM - 05:00 PM", "Remedial", "Room 101", 25, ScheduleSessionType.TUTORIAL)

        assertTrue(savedSnapshot.isNotBlank())
        FacultyRepository.restoreState(savedSnapshot)

        val restoredMarks = FacultyRepository.internalMarks("Data Structures", "CSE-A", ExamType.CIA1)
        assertEquals(87, restoredMarks.find { it.studentId == firstStudent.studentId }?.scoredMark)
        val restoredPlan = FacultyRepository.coursePlans().find { it.fileName == "plan.pdf" }
        assertEquals("content://test/plan.pdf", restoredPlan?.fileUri)
        assertTrue(FacultyRepository.attendanceSessions().any { it.classroomId == "fc1" && it.date == "2026-12-13" })
    }

    @Test
    fun facultyAndForwardedStudentLeaves_syncImmediatelyToHod() {
        val reason = "Research conference presentation ${System.nanoTime()}"
        FacultyRepository.applyFacultyLeave(
            leaveType = FacultyLeaveType.OD,
            dateRange = "Dec 20 - Dec 21",
            reason = reason,
            substituteName = "Dr. Test Sub",
            affectedSlots = "CS-301"
        )
        assertTrue(HodRepository.approvals().any { it.description.contains(reason) })

        val pendingStudentLeave = FacultyRepository.studentLeaves().firstOrNull { it.status == LeaveStatus.PENDING }
        if (pendingStudentLeave != null) {
            FacultyRepository.updateStudentLeave(pendingStudentLeave.id, LeaveStatus.FORWARDED_TO_HOD, "Requires HOD sign-off")
            assertTrue(HodRepository.approvals().any { it.id == "hod_sl_${pendingStudentLeave.id}" })
        }
    }

    @Test
    fun gradeTrendSeries_returnsValidPointsAndDeltaLabel() {
        val (series, delta) = FacultyRepository.gradeTrendSeries()
        assertEquals(7, series.size)
        assertTrue(delta.endsWith("↑") || delta.endsWith("↓"))
        assertTrue(FacultyRepository.buildAiSnapshotContext().contains("Active Classrooms"))
    }
}
