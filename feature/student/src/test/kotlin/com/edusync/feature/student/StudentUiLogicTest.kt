package com.edusync.feature.student

import com.edusync.feature.student.common.StudentUiLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudentUiLogicTest {

    @Test
    fun emailValidationRejectsMalformedAddresses() {
        assertTrue(StudentUiLogic.isValidEmail("priya@edusync.edu"))
        assertTrue(StudentUiLogic.isValidEmail("student+1@college.ac.in"))
        assertFalse(StudentUiLogic.isValidEmail(""))
        assertFalse(StudentUiLogic.isValidEmail("priya"))
        assertFalse(StudentUiLogic.isValidEmail("priya@edusync"))
        assertFalse(StudentUiLogic.isValidEmail("priya @edusync.edu"))
    }

    @Test
    fun optionalPhoneAndUrlValidationEnforcesCleanInputs() {
        assertTrue(StudentUiLogic.isValidName("Aarav Kumar"))
        assertFalse(StudentUiLogic.isValidName("A"))

        assertTrue(StudentUiLogic.isValidOptionalPhone(""))
        assertTrue(StudentUiLogic.isValidOptionalPhone("+91 98765 43210"))
        assertFalse(StudentUiLogic.isValidOptionalPhone("123"))
        assertFalse(StudentUiLogic.isValidOptionalPhone("abc9876543"))

        assertTrue(StudentUiLogic.isValidOptionalHttpsUrl(""))
        assertTrue(StudentUiLogic.isValidOptionalHttpsUrl("https://github.com/aarav-dev"))
        assertFalse(StudentUiLogic.isValidOptionalHttpsUrl("http://github.com/aarav-dev"))
        assertFalse(StudentUiLogic.isValidOptionalHttpsUrl("github.com/aarav-dev"))

        assertTrue(StudentUiLogic.isValidClassCode("CS401A"))
        assertFalse(StudentUiLogic.isValidClassCode("CS4"))
        assertFalse(StudentUiLogic.isValidClassCode("CS 401"))
    }

    @Test
    fun computeLevelProgressUsesUnified500XpStep() {
        val p1 = StudentUiLogic.computeLevelProgress(1450, minPercent = 6)
        assertEquals(3, p1.level)
        assertEquals(450, p1.xpIntoLevel)
        assertEquals(90, p1.percent)

        val p2 = StudentUiLogic.computeLevelProgress(500, minPercent = 8)
        assertEquals(2, p2.level)
        assertEquals(0, p2.xpIntoLevel)
        assertEquals(8, p2.percent)
    }
}
