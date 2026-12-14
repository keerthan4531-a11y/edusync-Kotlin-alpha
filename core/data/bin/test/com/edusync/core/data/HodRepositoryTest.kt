package com.edusync.core.data

import com.edusync.core.model.ApprovalStatus
import com.edusync.core.model.FacultyLeaveType
import com.edusync.core.model.LeaveStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HodRepositoryTest {

    @Before
    fun setUp() {
        HodRepository.resetAllToSeed(clearStore = true)
    }

    @Test
    fun sanitizeInstitutionalEmail_removesRepeatedDotsAndSymbols() {
        assertEquals("dr.a.k.sharma@edusync.edu", HodRepository.sanitizeInstitutionalEmail("Dr. A. K.  Sharma!!"))
        assertEquals("faculty@edusync.edu", HodRepository.sanitizeInstitutionalEmail("   "))
    }

    @Test
    fun addFaculty_rejectsInvalidAndDuplicateEmails() {
        assertFalse(HodRepository.addFaculty("", "a@edusync.edu"))
        assertFalse(HodRepository.addFaculty("Dr. Test", "not-an-email"))
        assertTrue(HodRepository.addFaculty("Dr. Kavitha Rao", "Kavitha.Rao@edusync.edu"))
        // Duplicate check is case-insensitive
        assertFalse(HodRepository.addFaculty("Dr. Kavitha Clone", "kavitha.rao@edusync.edu"))
    }

    @Test
    fun updateFacultyWorkload_clampsBetweenZeroAndHundred() {
        val target = HodRepository.faculty().first()
        HodRepository.updateFacultyStatusAndWorkload(target.id, "On Leave", 150)
        assertEquals(100, HodRepository.faculty().first { it.id == target.id }.workloadPercent)

        HodRepository.updateFacultyStatusAndWorkload(target.id, "Active", -25)
        assertEquals(0, HodRepository.faculty().first { it.id == target.id }.workloadPercent)
    }

    @Test
    fun addCourse_rejectsDuplicateCodeAndNormalizes() {
        assertFalse(HodRepository.addCourse("cs301", "Duplicate DSA", 4, "Core", "Dr. Priya"))
        assertTrue(HodRepository.addCourse(" cs601 ", "Distributed Systems", 12, "Elective", "Dr. Arun", year = 9, sem = 10))
        val added = HodRepository.courses().first { it.code == "CS601" }
        assertEquals(10, added.credits)
        assertEquals(4, added.year)
        assertEquals(8, added.sem)
    }

    @Test
    fun addResource_rejectsDuplicateSerialCaseInsensitively() {
        assertFalse(HodRepository.addResource("Duplicate PC", "OptiPlex", "dop-2023-001", "Computers", "Lab 101"))
        assertTrue(HodRepository.addResource("Oscilloscope", "Tektronix", "TEK-990", "Lab Equipment", "ECE Lab"))
    }

    @Test
    fun removeCalendarEvent_removesOnlyFirstMatch() {
        assertTrue(HodRepository.addCalendarEvent("Oct 12", "Review", "Academic"))
        assertTrue(HodRepository.addCalendarEvent("Oct 12", "Review", "Academic"))
        val beforeCount = HodRepository.calendarEvents().count { it.date == "Oct 12" && it.title == "Review" }
        assertEquals(2, beforeCount)

        assertTrue(HodRepository.removeCalendarEvent("Oct 12", "Review"))
        val afterCount = HodRepository.calendarEvents().count { it.date == "Oct 12" && it.title == "Review" }
        assertEquals(1, afterCount)
    }

    @Test
    fun normalizeReportFormat_normalizesAllSupportedTypes() {
        assertEquals("Excel", HodRepository.normalizeReportFormat("xlsx"))
        assertEquals("Excel", HodRepository.normalizeReportFormat("  Excel "))
        assertEquals("CSV", HodRepository.normalizeReportFormat("csv"))
        assertEquals("JSON", HodRepository.normalizeReportFormat("json"))
        assertEquals("PDF", HodRepository.normalizeReportFormat("unknown"))
    }

    @Test
    fun quickApproveAndSyllabusCycle_updateLiveState() {
        val approved = HodRepository.quickApproveAllPending()
        assertTrue(approved > 0)
        assertTrue(HodRepository.pendingApprovals().isEmpty())
        assertTrue(HodRepository.approvals().all { it.status != ApprovalStatus.PENDING })

        val next = HodRepository.cycleSyllabusStatus("CS302", 3)
        assertEquals("In Progress", next)
        assertEquals("Completed", HodRepository.cycleSyllabusStatus("CS302", 3))
    }

    @Test
    fun attachStore_persistsAndRestoresStateAcrossReset() {
        var savedSnapshot: String? = null
        HodRepository.attachStore(
            load = { savedSnapshot },
            save = { savedSnapshot = it }
        )

        assertTrue(HodRepository.addFaculty("Dr. Persisted User", "persisted@edusync.edu"))
        val updatedSettings = HodRepository.settings.copy(deptCode = "AI-ML", room = "B-202")
        HodRepository.updateSettings(updatedSettings)
        assertNotNull(savedSnapshot)

        // Wipe in-memory state cleanly, then re-attach store to verify restore
        val snapshotCopy = savedSnapshot
        HodRepository.resetAllToSeed(clearStore = true)
        assertEquals("CSE", HodRepository.settings.deptCode)

        HodRepository.attachStore(load = { snapshotCopy }, save = {})
        assertEquals("AI-ML", HodRepository.settings.deptCode)
        assertEquals("B-202", HodRepository.settings.room)
        assertTrue(HodRepository.faculty().any { it.email == "persisted@edusync.edu" })
        assertEquals(4, HodRepository.cohorts().size)
        assertEquals(5, HodRepository.researchMetrics().size)
    }

    @Test
    fun assignCourseFacultyAndStatus_updatesCourseAndSyncsToFacultyPlans() {
        assertTrue(HodRepository.assignCourseFacultyAndStatus("CS501", "Dr. Meera Nair", "Active"))
        val updated = HodRepository.courses().first { it.code == "CS501" }
        assertEquals("Dr. Meera Nair", updated.faculty)
        assertEquals("Active", updated.status)
        assertTrue(FacultyRepository.coursePlans().any { it.fileName.startsWith("CS501") })

        assertEquals("Pending", HodRepository.toggleCourseStatus("CS501"))
        assertEquals("Pending", HodRepository.courses().first { it.code == "CS501" }.status)
    }

    @Test
    fun refreshFromSync_importsPendingFacultyLeavesAndSyncsDecisionBack() {
        FacultyRepository.applyFacultyLeave(
            leaveType = FacultyLeaveType.CL,
            dateRange = "Dec 20 - Dec 21",
            reason = "Academic conference travel",
            substituteName = "Dr. Priya Sharma",
            affectedSlots = "CS-301 (10:00 AM)"
        )
        val createdLeave = FacultyRepository.facultyLeaves().first()
        HodRepository.refreshFromSync()

        val syncedApprovalId = "hod_fl_${createdLeave.id}"
        assertTrue(HodRepository.approvals().any { it.id == syncedApprovalId && it.status == ApprovalStatus.PENDING })

        HodRepository.updateApproval(syncedApprovalId, ApprovalStatus.APPROVED)
        val syncedLeave = FacultyRepository.facultyLeaves().first { it.id == createdLeave.id }
        assertEquals(LeaveStatus.APPROVED, syncedLeave.status)
    }
}
