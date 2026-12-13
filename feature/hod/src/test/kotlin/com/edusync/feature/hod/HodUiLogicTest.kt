package com.edusync.feature.hod

import com.edusync.core.data.HodRepository
import com.edusync.core.model.ApprovalPriority
import com.edusync.core.model.ApprovalStatus
import com.edusync.feature.hod.common.HodUiLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HodUiLogicTest {

    @Before
    fun setUp() {
        HodRepository.resetAllToSeed(clearStore = true)
    }

    @Test
    fun computeDepartmentHealthScore_calculatesBoundedMetrics() {
        val (score, syllabusPct, activeRatio) = HodUiLogic.computeDepartmentHealthScore(
            syllabusCompleted = 4,
            syllabusTotal = 6,
            faculty = HodRepository.faculty()
        )
        assertEquals(66, syllabusPct)
        assertEquals(80, activeRatio)
        assertTrue(score in 45..99)
    }

    @Test
    fun filterFacultyAndApprovals_respectStatusAndSearchQuery() {
        val onLeave = HodUiLogic.filterFaculty(HodRepository.faculty(), "On Leave", "")
        assertEquals(1, onLeave.size)
        assertEquals("Dr. Rajan Pillai", onLeave.first().name)

        val urgent = HodUiLogic.filterApprovals(HodRepository.approvals(), "Urgent", "ML Community")
        assertEquals(1, urgent.size)
        assertEquals(ApprovalPriority.URGENT, urgent.first().priority)
        assertEquals(ApprovalStatus.PENDING, urgent.first().status)
    }

    @Test
    fun buildStructureByYear_groupsLiveCoursesAcrossYears() {
        val structure = HodUiLogic.buildStructureByYear(HodRepository.courses(), "")
        assertEquals(4, structure.size)
        val year4 = structure.first { it.year == 4 }
        assertEquals(1, year4.courses.size)
        assertEquals(1, year4.pendingCount)

        HodRepository.assignCourseFacultyAndStatus("CS501", "Dr. Meera Nair", "Active")
        val updatedYear4 = HodUiLogic.buildStructureByYear(HodRepository.courses(), "CS501").first()
        assertEquals(0, updatedYear4.pendingCount)
        assertEquals(1, updatedYear4.activeCount)
        assertTrue(updatedYear4.summaryLine.contains("Dr. Meera Nair"))
    }

    @Test
    fun filterReportsResourcesCohortsAndResearch_filterCorrectly() {
        val generatedPdf = HodUiLogic.filterReports(HodRepository.reports(), "Generated", "Attendance")
        assertEquals(1, generatedPdf.size)

        val maintenance = HodUiLogic.filterResources(HodRepository.resources(), "Maintenance", "Jetson")
        assertEquals(1, maintenance.size)

        val cohorts = HodUiLogic.filterCohorts(HodRepository.cohorts(), "3rd Year")
        assertEquals(1, cohorts.size)
        assertTrue(cohorts.first().second.contains("Avg GPA"))

        val research = HodUiLogic.filterResearch(HodRepository.researchMetrics(), "Meera")
        assertEquals(1, research.size)
        assertTrue(research.first().second.contains("Publications"))
    }
}
