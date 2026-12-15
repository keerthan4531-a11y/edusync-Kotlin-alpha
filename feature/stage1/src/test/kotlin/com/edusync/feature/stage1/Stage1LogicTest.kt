package com.edusync.feature.stage1

import com.edusync.core.data.Stage1Repository
import com.edusync.core.model.Stage1Difficulty
import com.edusync.feature.stage1.common.Stage1AiHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage1LogicTest {

    @Test
    fun difficultyPresetsPreserveExpectedReadingWindows() {
        assertEquals(80, Stage1Difficulty.EASY.readingSeconds)
        assertEquals(60, Stage1Difficulty.MEDIUM.readingSeconds)
        assertEquals(30, Stage1Difficulty.HARD.readingSeconds)
    }

    @Test
    fun buildConvoPromptIncludesRecentHistoryAndUserTurn() {
        Stage1Repository.clearChat()
        val msgId = Stage1Repository.appendChatMessage(isUser = true, content = "How do I improve pronunciation?")
        assertTrue(msgId.startsWith("msg-"))
        val prompt = Stage1AiHarness.buildConvoPrompt(
            history = Stage1Repository.chatMessages.value,
            latestUserMessage = "Give me two short tips."
        )
        assertTrue(prompt.contains("How do I improve pronunciation?"))
        assertTrue(prompt.contains("Give me two short tips."))
    }
}
