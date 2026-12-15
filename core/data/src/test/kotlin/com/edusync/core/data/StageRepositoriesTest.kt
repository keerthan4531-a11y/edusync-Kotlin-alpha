package com.edusync.core.data

import com.edusync.core.model.ResumeDraft
import com.edusync.core.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StageRepositoriesTest {

    @Test
    fun stage1RepositoryPersistsVocabAndChatHistory() {
        var snapshot = ""
        Stage1Repository.attachStore(load = { null }, save = { snapshot = it })
        Stage1Repository.addWord("Syntax | Rule", "Structure\nof code", "இலக்கணம்", "Keep syntax clean")
        Stage1Repository.appendChatMessage(isUser = true, content = "Hello | tutor\nNext line")
        assertTrue(snapshot.isNotBlank())

        Stage1Repository.attachStore(load = { snapshot }, save = {})
        assertTrue(Stage1Repository.vocabWords.value.any { it.word == "Syntax | Rule" && it.meaning == "Structure\nof code" })
        assertTrue(Stage1Repository.chatMessages.value.any { it.content == "Hello | tutor\nNext line" })
    }

    @Test
    fun stage2RepositoryPersistsShopChestAndCourseProgress() {
        var snapshot = ""
        SessionRepository.signInAs(UserRole.STUDENT, "s2@edusync.edu")
        Stage2Repository.attachStore(load = { null }, save = { snapshot = it })

        val chestMsg = Stage2Repository.claimWeeklyChest()
        assertTrue(chestMsg.contains("Claimed") || chestMsg.contains("already claimed"))
        val buyMsg = Stage2Repository.purchaseShopItem("item_shield")
        assertTrue(buyMsg.contains("Purchased") || buyMsg.contains("Already owned"))
        Stage2Repository.toggleCourseModuleComplete("c", "c_1")
        assertTrue(snapshot.isNotBlank())

        Stage2Repository.attachStore(load = { snapshot }, save = {})
        assertTrue(Stage2Repository.chestClaimed.value)
        assertTrue(Stage2Repository.shopItems.value.first { it.id == "item_shield" }.owned)
    }

    @Test
    fun stage3RepositoryPersistsProjectsFilesVersionsAndMessages() {
        var snapshot = ""
        SessionRepository.signInAs(UserRole.STUDENT, "s3@edusync.edu")
        Stage3Repository.attachStore(load = { null }, save = { snapshot = it })

        Stage3Repository.createProject("AI Telemetry", "Tracks metrics | fast", "ps-1")
        val proj = Stage3Repository.projects.value.firstOrNull { it.name == "AI Telemetry" }
        assertNotNull(proj)
        Stage3Repository.createFile(proj!!.id, "engine.kt")
        val file = Stage3Repository.files.value.firstOrNull { it.projectId == proj.id && it.path == "engine.kt" }
        assertNotNull(file)
        Stage3Repository.saveFileContent(file!!.id, "fun run() = 42\n// ok | done")
        Stage3Repository.sendTeamMessage(proj.id, "Synced engine.kt")
        assertTrue(snapshot.isNotBlank())

        Stage3Repository.attachStore(load = { snapshot }, save = {})
        assertTrue(Stage3Repository.projects.value.any { it.name == "AI Telemetry" && it.description == "Tracks metrics | fast" })
        assertEquals("fun run() = 42\n// ok | done", Stage3Repository.files.value.first { it.id == file.id }.content)
        assertTrue(Stage3Repository.teamMessages.value.any { it.projectId == proj.id && it.content == "Synced engine.kt" })
    }

    @Test
    fun stage4RepositoryPersistsJobsLinkedInAlumniAndResumeDraft() {
        var snapshot = ""
        SessionRepository.signInAs(UserRole.STUDENT, "s4@edusync.edu")
        Stage4Repository.attachStore(load = { null }, save = { snapshot = it })

        Stage4Repository.applyJob("j1")
        Stage4Repository.toggleLinkedInItem("li2")
        Stage4Repository.toggleAlumniConnect("al1")
        Stage4Repository.saveResume(
            ResumeDraft(
                fullName = "Aarav Kumar",
                headline = "Kotlin | Systems Engineer",
                summary = "Line A\nLine B",
                skills = "Kotlin, Gradle, XML",
                projects = "EduSync",
                template = "Classic"
            )
        )
        assertTrue(snapshot.isNotBlank())

        Stage4Repository.attachStore(load = { snapshot }, save = {})
        assertTrue(Stage4Repository.jobs.value.first { it.id == "j1" }.applied)
        assertEquals("Classic", Stage4Repository.resumeDraft.value.template)
        assertEquals("Line A\nLine B", Stage4Repository.resumeDraft.value.summary)
    }

    @Test
    fun loginEmailValidatorChecksStrictFormat() {
        assertTrue(SessionRepository.isValidLoginEmail("student@edusync.edu"))
        assertFalse(SessionRepository.isValidLoginEmail(""))
        assertFalse(SessionRepository.isValidLoginEmail("bad-email"))
        assertFalse(SessionRepository.isValidLoginEmail("a@b"))
    }
}
