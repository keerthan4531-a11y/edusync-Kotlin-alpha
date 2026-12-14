package com.edusync.core.data

import com.edusync.core.ai.AiConfig
import com.edusync.core.ai.AiRouteAttempt
import com.edusync.core.model.AiGuardrailPolicy
import com.edusync.core.model.RoutingStreamMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAdminRepositoryTest {

    @After
    fun cleanup() {
        AiAdminRepository.attachStore(load = { null }, save = {})
        AiAdminRepository.resetDefaults()
        AiAdminRepository.clearAttempts()
    }

    @Test
    fun updateTierConfig_enforcesHttpsUrlsAndMasksKeysInExport() {
        assertFalse(
            AiAdminRepository.updateTierConfig(
                tierId = AiConfig.TIER_LLM7,
                endpoint = "http://insecure.example.com/v1",
                modelId = "gpt-test",
                apiKey = "secret12345",
                priority = 3,
                timeoutMs = 15000
            )
        )

        val secretKey = "sk-admin-secret-4567"
        assertTrue(
            AiAdminRepository.updateTierConfig(
                tierId = AiConfig.TIER_LLM7,
                endpoint = "https://secure.example.com/v1/chat/completions",
                modelId = "gpt-secure",
                apiKey = secretKey,
                priority = 2,
                timeoutMs = 15000
            )
        )

        val report = AiAdminRepository.exportSanitizedTelemetryReport()
        assertFalse(report.contains(secretKey))
        assertTrue(report.contains("https://secure.example.com/v1/chat/completions"))
    }

    @Test
    fun telemetryMetrics_computeP50P95AndSuccessRateAccurately() {
        AiAdminRepository.clearAttempts()
        listOf(100L, 200L, 300L, 400L, 1000L).forEachIndexed { idx, ms ->
            AiConfig.recordAttempt(
                AiRouteAttempt("Tier 1", "auto", "https://example.com", idx != 4, "msg", ms)
            )
        }
        assertEquals(80, AiAdminRepository.successRatePercent())
        assertEquals(300L, AiAdminRepository.medianLatencyMs())
        assertTrue(AiAdminRepository.p95LatencyMs() >= 400L)
        val (series, delta) = AiAdminRepository.latencySeries()
        assertEquals(7, series.size)
        assertTrue(delta.contains("80%"))
    }

    @Test
    fun statePersistence_roundTripsTiersRulesAndGuardrails() {
        var snapshot = ""
        AiAdminRepository.attachStore(load = { null }, save = { snapshot = it })
        AiAdminRepository.setTierEnabled(AiConfig.TIER_KILO, false)
        AiAdminRepository.updateGuardrails(
            AiGuardrailPolicy(strictPrivacyFilter = false, maskKeysInLogs = true, blockUnsafePrompts = true, autoFailoverOnTimeout = false)
        )
        val firstRule = AiAdminRepository.routingRules().first()
        AiAdminRepository.updateRoutingRule(firstRule.id, AiConfig.TIER_GEMINI_DIRECT, false, RoutingStreamMode.TEXT, 2048, false)

        val capturedSnapshot = snapshot
        AiAdminRepository.resetDefaults()
        assertTrue(AiAdminRepository.tiers().find { it.id == AiConfig.TIER_KILO }?.enabled == true)

        AiAdminRepository.restoreState(capturedSnapshot)
        assertFalse(AiAdminRepository.tiers().find { it.id == AiConfig.TIER_KILO }!!.enabled)
        assertFalse(AiAdminRepository.guardrails().strictPrivacyFilter)
        val restoredRule = AiAdminRepository.routingRules().first { it.id == firstRule.id }
        assertEquals(AiConfig.TIER_GEMINI_DIRECT, restoredRule.preferredTierId)
        assertEquals(2048, restoredRule.maxTokens)
        assertEquals(RoutingStreamMode.TEXT, restoredRule.mode)
    }
}
