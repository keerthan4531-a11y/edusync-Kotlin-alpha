package com.edusync.feature.stage3

import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage3Repository
import com.edusync.core.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage3LogicTest {

    @Test
    fun createFileDetectsLanguageFromExtensionAndVersionsContent() {
        SessionRepository.signInAs(UserRole.STUDENT, "stage3test@edusync.edu")
        Stage3Repository.createFile("proj-1", "Solver.kt")
        val created = Stage3Repository.files.value.last { it.projectId == "proj-1" && it.path == "Solver.kt" }
        assertEquals("kotlin", created.language)

        val beforeVersions = Stage3Repository.versions.value.size
        Stage3Repository.saveFileContent(created.id, "fun main() = println(\"OK\")")
        assertEquals(beforeVersions + 1, Stage3Repository.versions.value.size)
        assertTrue(Stage3Repository.versions.value.first().filePath == "Solver.kt")
    }
}
