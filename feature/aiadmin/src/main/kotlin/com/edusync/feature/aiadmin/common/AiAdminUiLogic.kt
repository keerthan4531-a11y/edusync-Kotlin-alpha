package com.edusync.feature.aiadmin.common

import com.edusync.core.ai.AiConfig
import com.edusync.core.ai.AiRouteAttempt
import com.edusync.core.model.AiRoutingRule
import java.net.URI

object AiAdminUiLogic {

    fun validateHttpsEndpoint(raw: String): Boolean {
        val clean = raw.trim()
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }

    fun parseIntInRange(raw: String, min: Int, max: Int): Int? {
        val value = raw.trim().toIntOrNull() ?: return null
        return if (value in min..max) value else null
    }

    fun filterRoutingRules(
        rules: List<AiRoutingRule>,
        modeFilter: String,
        query: String
    ): List<AiRoutingRule> {
        val clean = query.trim()
        return rules.filter { rule ->
            val matchMode = modeFilter.equals("All", ignoreCase = true) ||
                rule.mode.name.equals(modeFilter, ignoreCase = true)
            val matchQuery = clean.isEmpty() ||
                rule.stageLabel.contains(clean, ignoreCase = true) ||
                rule.feature.label.contains(clean, ignoreCase = true) ||
                rule.preferredTierId.contains(clean, ignoreCase = true)
            matchMode && matchQuery
        }
    }

    fun filterAttempts(
        attempts: List<AiRouteAttempt>,
        statusFilter: String,
        query: String
    ): List<AiRouteAttempt> {
        val clean = query.trim()
        return attempts.filter { att ->
            val matchStatus = when (statusFilter) {
                "Success" -> att.success
                "Failed" -> !att.success
                "Image" -> att.tier.contains("Image", ignoreCase = true) || att.tier.contains("Horde", ignoreCase = true)
                else -> true
            }
            val matchQuery = clean.isEmpty() ||
                att.tier.contains(clean, ignoreCase = true) ||
                att.model.contains(clean, ignoreCase = true) ||
                att.detail.contains(clean, ignoreCase = true) ||
                att.endpoint.contains(clean, ignoreCase = true)
            matchStatus && matchQuery
        }
    }

    fun maskApiKey(raw: String): String = AiConfig.maskSecret(raw)
}
