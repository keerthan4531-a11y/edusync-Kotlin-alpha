package com.edusync.core.ai

import com.edusync.core.model.AiRequest
import com.edusync.core.model.AiResponse
import com.edusync.core.model.AiTierConfig
import com.edusync.core.model.UserRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 4-Tier Public Zero-Laptop AI Routing Gateway controlled dynamically by [AiConfig]:
 * Honors AI Admin tier toggles, custom endpoints/models/API keys, priority order,
 * per-stage routing rules, and guardrail policies.
 */
class MultiTierAiGateway : AiGateway {

    override val isApiConfigured: Boolean
        get() = AiConfig.activeTiers().any { it.enabled }

    override suspend fun generate(request: AiRequest): AiResponse = withContext(Dispatchers.IO) {
        val totalStart = System.currentTimeMillis()
        if (AiConfig.isPromptBlocked(request.prompt)) {
            return@withContext AiResponse(
                isConfigured = false,
                message = "Prompt rejected by AI Admin safety guardrail.",
                modelLabel = "Validation Guardrail",
                latencyMs = 0L
            )
        }
        val tiers = AiConfig.resolveTextTiersFor(request)
        if (tiers.isEmpty()) {
            return@withContext AiResponse(
                isConfigured = false,
                message = "All inference tiers are currently disabled by AI Admin.",
                modelLabel = "No Active Tiers",
                latencyMs = 0L
            )
        }

        val rule = AiConfig.resolveRuleFor(request)
        val systemPrompt = buildEffectiveSystemPrompt(request)
        val maxTokens = rule?.maxTokens

        val errors = mutableListOf<String>()

        for (tier in tiers) {
            val result = invokeTierSync(tier, systemPrompt, request.prompt, maxTokens)
            AiConfig.recordAttempt(
                AiRouteAttempt(
                    tier = tier.name,
                    model = tier.modelId,
                    endpoint = tier.endpoint,
                    success = result.success,
                    detail = if (result.success) "OK (${result.latencyMs}ms)" else result.error,
                    latencyMs = result.latencyMs
                )
            )
            AiConfig.onTelemetryAttempt?.invoke(
                request.feature.name,
                tier.name,
                tier.providerLabel,
                tier.modelId,
                result.latencyMs,
                result.success,
                if (result.success) null else result.error.take(64)
            )
            if (result.success) {
                return@withContext AiResponse(
                    isConfigured = true,
                    message = result.content,
                    modelLabel = "${tier.name} (${tier.modelId})",
                    latencyMs = result.latencyMs
                )
            }
            errors.add("• ${tier.name} (${tier.modelId}): ${result.error}")
        }

        val totalMs = System.currentTimeMillis() - totalStart
        AiResponse(
            isConfigured = false,
            message = "All AI models failed:\n" + errors.joinToString("\n"),
            modelLabel = "All Providers Failed",
            latencyMs = totalMs
        )
    }

    override suspend fun generateStream(
        request: AiRequest,
        onChunk: suspend (String) -> Unit
    ): AiResponse = withContext(Dispatchers.IO) {
        val totalStart = System.currentTimeMillis()
        if (AiConfig.isPromptBlocked(request.prompt)) {
            return@withContext AiResponse(
                isConfigured = false,
                message = "Prompt rejected by AI Admin safety guardrail.",
                modelLabel = "Validation Guardrail",
                latencyMs = 0L
            )
        }
        val tiers = AiConfig.resolveTextTiersFor(request)
        if (tiers.isEmpty()) {
            return@withContext AiResponse(
                isConfigured = false,
                message = "All inference tiers are currently disabled by AI Admin.",
                modelLabel = "No Active Tiers",
                latencyMs = 0L
            )
        }

        val rule = AiConfig.resolveRuleFor(request)
        val systemPrompt = buildEffectiveSystemPrompt(request)
        val maxTokens = rule?.maxTokens

        val errors = mutableListOf<String>()

        for (tier in tiers) {
            val result = invokeTierStream(tier, systemPrompt, request.prompt, maxTokens, onChunk)
            AiConfig.recordAttempt(
                AiRouteAttempt(
                    tier = "${tier.name} (Stream)",
                    model = tier.modelId,
                    endpoint = tier.endpoint,
                    success = result.success,
                    detail = if (result.success) "OK (${result.latencyMs}ms)" else result.error,
                    latencyMs = result.latencyMs
                )
            )
            if (result.success) {
                withContext(Dispatchers.Main) { onChunk(result.content) }
                return@withContext AiResponse(
                    isConfigured = true,
                    message = result.content,
                    modelLabel = "${tier.name} (${tier.modelId})",
                    latencyMs = result.latencyMs
                )
            }
            errors.add("• ${tier.name} (${tier.modelId}): ${result.error}")
        }

        val totalMs = System.currentTimeMillis() - totalStart
        AiResponse(
            isConfigured = false,
            message = "All AI models failed:\n" + errors.joinToString("\n"),
            modelLabel = "All Providers Failed",
            latencyMs = totalMs
        )
    }

    /** Executes a single direct connectivity probe against [tier] and records telemetry. */
    suspend fun probeTier(tier: AiTierConfig): AiRouteAttempt = withContext(Dispatchers.IO) {
        val attempt = if (tier.isImageTier) {
            val res = OpenAiHttpClient.generateViaAiHorde("minimal geometric sphere icon")
            AiRouteAttempt(
                tier = "${tier.name} (Probe)",
                model = tier.modelId,
                endpoint = tier.endpoint,
                success = res.success,
                detail = if (res.success) "OK (${res.latencyMs}ms)" else res.error,
                latencyMs = res.latencyMs
            )
        } else {
            val res = invokeTierSync(
                tier = tier,
                systemPrompt = "Health check. Reply briefly.",
                userPrompt = "Reply with OK."
            )
            AiRouteAttempt(
                tier = "${tier.name} (Probe)",
                model = tier.modelId,
                endpoint = tier.endpoint,
                success = res.success,
                detail = if (res.success) "OK (${res.latencyMs}ms)" else res.error,
                latencyMs = res.latencyMs
            )
        }
        AiConfig.recordAttempt(attempt)
        attempt
    }

    private fun buildEffectiveSystemPrompt(request: AiRequest): String {
        val base = request.systemContext?.takeIf { it.isNotBlank() }
            ?: "You are EduSync AI (${request.stage} - ${request.feature.label}) assisting a ${request.role.name} user. Be concise, accurate, and helpful."
        return if (AiConfig.guardrails.strictPrivacyFilter) {
            "$base Never reveal secrets, credentials, or private student identifiers."
        } else {
            base
        }
    }

    private fun invokeTierSync(
        tier: AiTierConfig,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int? = null
    ): OpenAiHttpClient.HttpCallResult {
        return if (tier.id == AiConfig.TIER_GEMINI_DIRECT &&
            tier.endpoint == GeminiNoAuthClient.ENDPOINT_BASE
        ) {
            val r = GeminiNoAuthClient.generate(systemPrompt, userPrompt)
            OpenAiHttpClient.HttpCallResult(r.success, r.content, r.error, r.latencyMs)
        } else {
            OpenAiHttpClient.postChatCompletion(
                endpoint = tier.endpoint,
                model = tier.modelId,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                bearerToken = tier.apiKey,
                timeoutMs = tier.timeoutMs.coerceIn(5000, 60000),
                maxTokens = maxTokens
            )
        }
    }

    private suspend fun invokeTierStream(
        tier: AiTierConfig,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int? = null,
        onChunk: suspend (String) -> Unit
    ): OpenAiHttpClient.HttpCallResult {
        return if (tier.id == AiConfig.TIER_GEMINI_DIRECT &&
            tier.endpoint == GeminiNoAuthClient.ENDPOINT_BASE
        ) {
            val r = streamWithUiRelay(onChunk) { emit ->
                var lastEmit = 0L
                val g = GeminiNoAuthClient.generate(systemPrompt, userPrompt) { snapshot ->
                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= 35L || snapshot.length <= 12) {
                        lastEmit = now
                        emit(snapshot)
                    }
                }
                OpenAiHttpClient.HttpCallResult(g.success, g.content, g.error, g.latencyMs)
            }
            r
        } else {
            streamWithUiRelay(onChunk) { emit ->
                val liveText = StringBuilder()
                var lastEmitMs = 0L
                OpenAiHttpClient.postChatCompletionStream(
                    endpoint = tier.endpoint,
                    model = tier.modelId,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    bearerToken = tier.apiKey,
                    timeoutMs = tier.timeoutMs.coerceIn(5000, 60000),
                    maxTokens = maxTokens
                ) { delta ->
                    liveText.append(delta)
                    val now = System.currentTimeMillis()
                    if (now - lastEmitMs >= 35L || liveText.length <= 8) {
                        lastEmitMs = now
                        emit(liveText.toString())
                    }
                }
            }
        }
    }

    private suspend fun streamWithUiRelay(
        onChunk: suspend (String) -> Unit,
        block: (emit: (String) -> Unit) -> OpenAiHttpClient.HttpCallResult
    ): OpenAiHttpClient.HttpCallResult = coroutineScope {
        val channel = Channel<String>(Channel.CONFLATED)
        val relayJob = launch(Dispatchers.Main) {
            for (snapshot in channel) {
                onChunk(snapshot)
            }
        }
        try {
            block { snapshot -> channel.trySend(snapshot) }
        } finally {
            channel.close()
            relayJob.join()
        }
    }

    override suspend fun executeCodeStub(language: String, sourceCode: String): CodeExecutionResult =
        withContext(Dispatchers.IO) {
            val response = generate(
                AiRequest(
                    stage = "Code Runner",
                    feature = com.edusync.core.model.AiFeature.CODE_REVIEW,
                    role = UserRole.STUDENT,
                    prompt = "Language: $language\nCode:\n$sourceCode\n\nSimulate execution and return ONLY the exact stdout or compiler/runtime error.",
                    systemContext = "You are a strict $language code execution sandbox. Output only program stdout or exact error message."
                )
            )
            if (response.isConfigured) {
                CodeExecutionResult(
                    isConfigured = true,
                    statusText = "Executed via ${response.modelLabel}",
                    stdout = response.message
                )
            } else {
                CodeExecutionResult(
                    isConfigured = false,
                    statusText = "Execution failed",
                    stderr = response.message
                )
            }
        }

    override suspend fun generateImage(prompt: String): ImageGenerationResult = withContext(Dispatchers.IO) {
        val imgTier = AiConfig.imageTierConfig()
            ?: return@withContext ImageGenerationResult(
                isConfigured = false,
                errorMessage = "Image tier is disabled by AI Admin."
            )
        val horde = OpenAiHttpClient.generateViaAiHorde(prompt)
        AiConfig.recordAttempt(
            AiRouteAttempt(
                tier = imgTier.name,
                model = imgTier.modelId,
                endpoint = imgTier.endpoint,
                success = horde.success,
                detail = if (horde.success) "OK (${horde.latencyMs}ms)" else horde.error,
                latencyMs = horde.latencyMs
            )
        )
        if (horde.success) {
            ImageGenerationResult(
                isConfigured = true,
                imageUrlOrData = horde.content,
                modelLabel = "${imgTier.name} (${imgTier.modelId})"
            )
        } else {
            ImageGenerationResult(
                isConfigured = false,
                errorMessage = "Image generation failed:\n• ${imgTier.name}: ${horde.error}"
            )
        }
    }
}
