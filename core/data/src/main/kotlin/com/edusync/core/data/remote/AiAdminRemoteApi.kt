package com.edusync.core.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RemoteAiBundle(
    val maxPromptChars: Int,
    val blockPii: Boolean,
    val requireAcademicContext: Boolean,
    val activeTiersCount: Int,
    val routingRulesCount: Int
)

/**
 * Modular REST client for AI Admin Config Sync & Telemetry (`/api/ai-admin/...`).
 * Client-IP AI inference stays on Android `:core:ai`; backend provides policy sync + telemetry.
 */
object AiAdminRemoteApi {

    suspend fun fetchClientBundle(): Result<RemoteAiBundle> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/ai-admin/client-bundle", null).mapCatching { root ->
            val data = root.obj("data") ?: error("Missing client bundle")
            val guardrails = data.obj("guardrails")
            RemoteAiBundle(
                maxPromptChars = guardrails?.intVal("max_prompt_chars", 4000) ?: 4000,
                blockPii = guardrails?.bool("block_pii", true) ?: true,
                requireAcademicContext = guardrails?.bool("require_academic_context", true) ?: true,
                activeTiersCount = data.arr("tiers").size,
                routingRulesCount = data.arr("routing_rules").size
            )
        }
    }

    suspend fun reportTelemetry(
        featureKey: String,
        tierUsed: String,
        provider: String,
        modelId: String,
        latencyMs: Long,
        success: Boolean,
        errorCode: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj(
            "feature_key" to featureKey,
            "tier_used" to tierUsed,
            "provider" to provider,
            "model_id" to modelId,
            "latency_ms" to latencyMs,
            "success" to success,
            "error_code" to errorCode
        )
        EduSyncApiClient.executeAuthed("POST", "/api/ai-admin/telemetry", body).map { }
    }
}
