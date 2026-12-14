package com.edusync.feature.aiadmin

import com.edusync.core.ai.AiRouteAttempt
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRoutingRule
import com.edusync.core.model.RoutingStreamMode
import com.edusync.feature.aiadmin.common.AiAdminUiLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAdminUiLogicTest {

    @Test
    fun validateHttpsEndpoint_enforcesStrictHttps() {
        assertFalse(AiAdminUiLogic.validateHttpsEndpoint(""))
        assertFalse(AiAdminUiLogic.validateHttpsEndpoint("http://api.example.com/v1"))
        assertFalse(AiAdminUiLogic.validateHttpsEndpoint("ftp://api.example.com"))
        assertFalse(AiAdminUiLogic.validateHttpsEndpoint("https://"))
        assertTrue(AiAdminUiLogic.validateHttpsEndpoint("https://api.llm7.io/v1/chat/completions"))
    }

    @Test
    fun parseIntInRange_validatesNumericBounds() {
        assertNull(AiAdminUiLogic.parseIntInRange("abc", 1, 10))
        assertNull(AiAdminUiLogic.parseIntInRange("0", 1, 10))
        assertNull(AiAdminUiLogic.parseIntInRange("11", 1, 10))
        assertEquals(5, AiAdminUiLogic.parseIntInRange(" 5 ", 1, 10))
    }

    @Test
    fun filterRoutingRules_filtersByModeAndQuery() {
        val rules = listOf(
            AiRoutingRule("r1", "Stage 1 Fluency", AiFeature.CHAT, "tier_1", true, RoutingStreamMode.STREAM, 1024, true),
            AiRoutingRule("r2", "Stage 4 Resume", AiFeature.RESUME_SCORER, "tier_3", true, RoutingStreamMode.TEXT, 1280, true)
        )
        assertEquals(1, AiAdminUiLogic.filterRoutingRules(rules, "Text", "").size)
        assertEquals(1, AiAdminUiLogic.filterRoutingRules(rules, "All", "fluency").size)
        assertEquals(0, AiAdminUiLogic.filterRoutingRules(rules, "Stream", "resume").size)
    }

    @Test
    fun filterAttempts_filtersByStatusAndQuery() {
        val attempts = listOf(
            AiRouteAttempt("Tier 1 • ChatGPT Free", "auto", "https://chatgpt", true, "OK (180ms)", 180L),
            AiRouteAttempt("Tier 3 • LLM7.io", "default", "https://llm7.io", false, "HTTP 429", 410L),
            AiRouteAttempt("Image • AI Horde", "stable-diffusion", "https://aihorde.net", true, "OK", 1900L)
        )
        assertEquals(2, AiAdminUiLogic.filterAttempts(attempts, "Success", "").size)
        assertEquals(1, AiAdminUiLogic.filterAttempts(attempts, "Failed", "").size)
        assertEquals(1, AiAdminUiLogic.filterAttempts(attempts, "Image", "").size)
        assertEquals(1, AiAdminUiLogic.filterAttempts(attempts, "All", "429").size)
    }
}
