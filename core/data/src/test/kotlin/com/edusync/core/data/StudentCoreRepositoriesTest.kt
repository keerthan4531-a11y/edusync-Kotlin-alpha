package com.edusync.core.data

import com.edusync.core.data.remote.AuthTokens
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudentCoreRepositoriesTest {

    @Test
    fun levelForXpMatchesStudentProgressFormula() {
        assertEquals(1, SessionRepository.levelForXp(0))
        assertEquals(1, SessionRepository.levelForXp(499))
        assertEquals(2, SessionRepository.levelForXp(500))
        assertEquals(3, SessionRepository.levelForXp(1450))
        assertEquals(4, SessionRepository.levelForXp(1500))
        assertEquals(1, SessionRepository.levelForXp(-100))
    }

    @Test
    fun sessionRepositoryPersistsProfileAndXpAcrossAttachStore() {
        var snapshot = ""
        SessionRepository.attachStore(load = { null }, save = { snapshot = it })
        SessionRepository.signInAs(UserRole.STUDENT, "aarav@edusync.edu")
        val initialXp = SessionRepository.session.value!!.xp
        SessionRepository.awardXpAndCoins(100, 25)
        SessionRepository.updateProfile(
            name = "Aarav | K.",
            phone = "+91 98765 00001",
            bio = "Line 1\nLine 2 | Kotlin",
            github = "https://github.com/aarav-dev",
            linkedin = "https://linkedin.com/in/aarav-dev",
            skills = "Kotlin, Android"
        )
        assertTrue(snapshot.isNotBlank())

        // Reset session then restore from persisted snapshot
        SessionRepository.signOut()
        SessionRepository.attachStore(load = { snapshot }, save = {})
        SessionRepository.signInAs(UserRole.STUDENT, "aarav@edusync.edu")
        val restored = SessionRepository.session.value
        assertNotNull(restored)
        assertEquals("Aarav | K.", restored!!.name)
        assertEquals(initialXp + 100, restored.xp)
        assertEquals(SessionRepository.levelForXp(initialXp + 100), restored.level)
        assertEquals("Line 1\nLine 2 | Kotlin", SessionRepository.academicProfile.value.bio)
    }

    @Test
    fun sessionRepositoryMigratesLegacyTokenSnapshotAndRestoresFullUsRecord() {
        // Reset shared singletons left behind by other tests in this class.
        EduSyncApiClient.attachTokenCallbacks(null, onChange = {})
        SessionRepository.signOut()
        val token = fakeJwt("""{"sub":"stu-9","email":"keerthan@edusync.edu","role":"STUDENT"}""")
        EduSyncApiClient.attachTokenCallbacks(AuthTokens(token, "refresh"), onChange = {})
        try {
            var saved = ""
            val legacy = "ST|Keerthan|220|45|3|9\nAP|EDU1|2024-2028|5|+91|bio|gh|li|Kotlin"
            SessionRepository.attachStore(load = { legacy }, save = { saved = it })
            val migrated = SessionRepository.session.value
            assertNotNull(migrated)
            assertEquals("Keerthan", migrated!!.name)
            assertEquals("keerthan@edusync.edu", migrated.email)
            assertEquals(UserRole.STUDENT, migrated.role)
            assertEquals(220, migrated.xp)
            assertEquals(45, migrated.coins)
            assertEquals(3, migrated.currentStreak)
            assertEquals(9, migrated.longestStreak)
            assertTrue(saved.contains("US|stu-9|Keerthan|keerthan@edusync.edu|STUDENT|220|45|"))

            SessionRepository.updateProfile(
                name = "Keerthan R",
                phone = "+91 98765 00001",
                bio = "Bio",
                github = "https://github.com/keerthan",
                linkedin = "https://linkedin.com/in/keerthan",
                skills = "Kotlin, SQL"
            )
            assertTrue(saved.contains("US|stu-9|Keerthan R|keerthan@edusync.edu|STUDENT|"))

            // Cold restart restores the full US session straight from the persisted record.
            SessionRepository.attachStore(load = { saved }, save = { saved = it })
            val restored = SessionRepository.session.value
            assertNotNull(restored)
            assertEquals("Keerthan R", restored!!.name)
            assertEquals(220, restored.xp)
            assertEquals(45, restored.coins)

            // Without an auth token the US record must never auto-sign-in.
            EduSyncApiClient.attachTokenCallbacks(null, onChange = {})
            SessionRepository.signOut()
            SessionRepository.attachStore(load = { saved }, save = { saved = it })
            assertEquals(null, SessionRepository.session.value)
        } finally {
            EduSyncApiClient.attachTokenCallbacks(null, onChange = {})
            SessionRepository.signOut()
        }
    }

    private fun fakeJwt(payloadJson: String): String {
        val enc = java.util.Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"HS256","typ":"JWT"}""".toByteArray(Charsets.UTF_8))
        val payload = enc.encodeToString(payloadJson.toByteArray(Charsets.UTF_8))
        return "$header.$payload.signature"
    }

    @Test
    fun mailRepositoryMarksSingleNotificationReadAndPersistsEscapedMail() {
        var snapshot = ""
        MailAndNotifRepository.attachStore(load = { null }, save = { snapshot = it })
        MailAndNotifRepository.markNotificationRead("n1")
        val n1 = MailAndNotifRepository.notifications.value.find { it.id == "n1" }
        assertNotNull(n1)
        assertFalse(n1!!.isNew)

        MailAndNotifRepository.sendMail("priya@edusync.edu", "Test | Sub", "Line A\nLine B")
        assertTrue(snapshot.isNotBlank())

        MailAndNotifRepository.attachStore(load = { snapshot }, save = {})
        val sent = MailAndNotifRepository.mails.value.find { it.subject == "Test | Sub" }
        assertNotNull(sent)
        assertEquals("Line A\nLine B", sent!!.body)
        assertFalse(MailAndNotifRepository.notifications.value.find { it.id == "n1" }!!.isNew)
    }

    @Test
    fun studentAndClassroomRepositoriesPersistDailyChallengesTasksAndSubmissions() {
        var studentSnap = ""
        var classSnap = ""
        SessionRepository.signInAs(UserRole.STUDENT, "stu@edusync.edu")
        StudentRepository.attachStore(load = { null }, save = { studentSnap = it })
        ClassroomRepository.attachStore(load = { null }, save = { classSnap = it })

        StudentRepository.completeDailyChallenge("medium")
        StudentRepository.toggleTaskCompleted(2)
        assertTrue(studentSnap.isNotBlank())

        assertTrue(ClassroomRepository.joinByCode("CS901A"))
        ClassroomRepository.submitAssignment("asg-1", "fun solve() { return | ok }")
        assertTrue(classSnap.isNotBlank())

        StudentRepository.attachStore(load = { studentSnap }, save = {})
        assertTrue(StudentRepository.dailyChallenges.value.medium.isDone)
        assertTrue(StudentRepository.learningTasks.value.find { it.id == 2 }!!.completed)

        ClassroomRepository.attachStore(load = { classSnap }, save = {})
        assertTrue(ClassroomRepository.classrooms.value.any { it.code == "CS901A" })
        val asg1 = ClassroomRepository.assignments.value.find { it.id == "asg-1" }
        assertNotNull(asg1?.submission)
        assertEquals("fun solve() { return | ok }", asg1!!.submission!!.code)
    }

    @Test
    fun toggleTaskDoesNotFarmDuplicateXp() {
        SessionRepository.signInAs(UserRole.STUDENT, "stu@edusync.edu")
        StudentRepository.attachStore(load = { null }, save = {})
        val task = StudentRepository.learningTasks.value.find { it.id == 3 }!!
        val xpBefore = SessionRepository.session.value!!.xp
        val coinsBefore = SessionRepository.session.value!!.coins

        StudentRepository.toggleTaskCompleted(3) // mark done -> awards once
        val xpAfterFirst = SessionRepository.session.value!!.xp
        val coinsAfterFirst = SessionRepository.session.value!!.coins
        assertEquals(xpBefore + task.xpReward, xpAfterFirst)
        assertEquals(coinsBefore + task.coinsReward, coinsAfterFirst)

        StudentRepository.toggleTaskCompleted(3) // uncheck
        StudentRepository.toggleTaskCompleted(3) // re-check -> must NOT award again
        assertEquals(xpAfterFirst, SessionRepository.session.value!!.xp)
        assertEquals(coinsAfterFirst, SessionRepository.session.value!!.coins)
    }
}
