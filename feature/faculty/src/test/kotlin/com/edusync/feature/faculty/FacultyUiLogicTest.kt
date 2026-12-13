package com.edusync.feature.faculty

import com.edusync.core.model.FacultySubmission
import com.edusync.core.model.LeaveStatus
import com.edusync.core.model.StudentLeaveRequest
import com.edusync.feature.faculty.common.FacultyUiLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FacultyUiLogicTest {

    @Test
    fun parseScoreInRange_enforcesBounds() {
        assertNull(FacultyUiLogic.parseScoreInRange(""))
        assertNull(FacultyUiLogic.parseScoreInRange("abc"))
        assertNull(FacultyUiLogic.parseScoreInRange("-1"))
        assertNull(FacultyUiLogic.parseScoreInRange("101"))
        assertEquals(0, FacultyUiLogic.parseScoreInRange("0"))
        assertEquals(85, FacultyUiLogic.parseScoreInRange(" 85 "))
        assertEquals(100, FacultyUiLogic.parseScoreInRange("100"))
    }

    @Test
    fun parsePositiveCount_enforcesBounds() {
        assertNull(FacultyUiLogic.parsePositiveCount("0"))
        assertNull(FacultyUiLogic.parsePositiveCount("-5"))
        assertNull(FacultyUiLogic.parsePositiveCount("501", max = 500))
        assertEquals(42, FacultyUiLogic.parsePositiveCount("42", max = 500))
    }

    @Test
    fun studentLeaveFilterOptions_includesForwardedToHod_andFiltersCorrectly() {
        val options = FacultyUiLogic.studentLeaveFilterOptions()
        assertTrue(options.contains(LeaveStatus.FORWARDED_TO_HOD.name))

        val leaves = listOf(
            StudentLeaveRequest("1", "A", "01", "CS301", "OD", "Dec 1", LeaveStatus.PENDING),
            StudentLeaveRequest("2", "B", "02", "CS301", "Medical", "Dec 2", LeaveStatus.FORWARDED_TO_HOD),
            StudentLeaveRequest("3", "C", "03", "CS301", "Event", "Dec 3", LeaveStatus.APPROVED)
        )
        val forwarded = FacultyUiLogic.filterStudentLeaves(leaves, LeaveStatus.FORWARDED_TO_HOD.name)
        assertEquals(1, forwarded.size)
        assertEquals("2", forwarded.first().id)
    }

    @Test
    fun filterSubmissions_filtersByStatusAndQuery() {
        val list = listOf(
            FacultySubmission("s1", "Aarav", "a@e.edu", "AVL Tree", "fc1", "CS-301", "Pending", null, "", "1h"),
            FacultySubmission("s2", "Diya", "d@e.edu", "Raft", "fc2", "CS-402", "Graded", 92, "Nice", "2h")
        )
        assertEquals(1, FacultyUiLogic.filterSubmissions(list, "Pending", "").size)
        assertEquals(1, FacultyUiLogic.filterSubmissions(list, "All", "raft").size)
        assertEquals(0, FacultyUiLogic.filterSubmissions(list, "Pending", "raft").size)
    }
}
