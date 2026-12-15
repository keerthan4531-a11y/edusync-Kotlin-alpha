package com.edusync.feature.stage4

import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage4Repository
import com.edusync.core.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage4LogicTest {

    @Test
    fun aptitudeAndMockQuestionsAreValid() {
        assertTrue(Stage4Repository.aptitudeQuestions.all { q -> q.correctIndex in q.options.indices })
        assertTrue(Stage4Repository.mockInterviewQuestions.isNotEmpty())
        assertTrue(Stage4Repository.hiringLeaderboard.isNotEmpty())
    }

    @Test
    fun applyJobAwardsXpOncePerJob() {
        SessionRepository.signInAs(UserRole.STUDENT, "stage4test@edusync.edu")
        val startXp = SessionRepository.session.value!!.xp
        Stage4Repository.applyJob("j2")
        val afterFirst = SessionRepository.session.value!!.xp
        Stage4Repository.applyJob("j2")
        val afterSecond = SessionRepository.session.value!!.xp

        assertTrue(Stage4Repository.jobs.value.first { it.id == "j2" }.applied)
        assertEquals(afterFirst, afterSecond)
        assertEquals(startXp + 40, afterFirst)
    }
}
