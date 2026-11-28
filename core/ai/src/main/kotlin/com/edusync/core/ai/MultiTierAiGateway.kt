package com.edusync.core.ai

import com.edusync.core.model.AiRequest
import com.edusync.core.model.AiResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 5-Tier AI Routing Gateway:
 * 1. ChatGPT Free (https://chatgpt-proxy-chi-five.vercel.app/v1/chat/completions)
 * 2. E:\free api -> gemini-3.7-flash (Nexus Zero-Auth)
 * 3. E:\free api -> gpt-5.6-luna-b (Bolatu Route)
 * 4. LLM7.io (https://api.llm7.io/v1/chat/completions)
 * 5. Kilo Code (https://api.kilo.ai/api/gateway/chat/completions -> kilo-auto/free)
 *
 * Image Generation:
 * 1. E:\free api -> /v1/images/generations (channel-snap)
 * 2. ChatGPT Free -> gpt-image-1
 */
class MultiTierAiGateway : AiGateway {

    override val isApiConfigured: Boolean = true

    override suspend fun generate(request: AiRequest): AiResponse = withContext(Dispatchers.IO) {
        val totalStart = System.currentTimeMillis()
        val systemPrompt = request.systemContext?.takeIf { it.isNotBlank() }
            ?: "You are EduSync AI (${request.stage} - ${request.feature.label}) assisting a ${request.role.name} user. Be concise, accurate, and helpful."

        val errors = mutableListOf<String>()
        val freeApiUrl = "${AiConfig.freeApiBaseUrl.trimEnd('/')}/v1/chat/completions"

        val tiers = listOf(
            Triple("Tier 1 • ChatGPT Free", AiConfig.chatGptFreeUrl, Pair(AiConfig.MODEL_CHATGPT_FREE, "")),
            Triple("Tier 2A • Gemini 3.7 Flash", freeApiUrl, Pair(AiConfig.MODEL_GEMINI_NEXUS, AiConfig.freeApiKey)),
            Triple("Tier 2B • GPT-5.6 Luna B", freeApiUrl, Pair(AiConfig.MODEL_GPT_LUNA, AiConfig.freeApiKey)),
            Triple("Tier 3 • LLM7.io", AiConfig.llm7Url, Pair(AiConfig.MODEL_LLM7, AiConfig.llm7ApiKey)),
            Triple("Tier 4 • Kilo Code", AiConfig.kiloUrl, Pair(AiConfig.MODEL_KILO, ""))
        )

        for ((tierName, endpoint, modelAndKey) in tiers) {
            val (model, key) = modelAndKey
            val result = OpenAiHttpClient.postChatCompletion(
                endpoint = endpoint,
                model = model,
                systemPrompt = systemPrompt,
                userPrompt = request.prompt,
                bearerToken = key
            )
            AiConfig.recordAttempt(
                AiRouteAttempt(
                    tier = tierName,
                    model = model,
                    endpoint = endpoint,
                    success = result.success,
                    detail = if (result.success) "OK (${result.latencyMs}ms)" else result.error,
                    latencyMs = result.latencyMs
                )
            )
            if (result.success) {
                return@withContext AiResponse(
                    isConfigured = true,
                    message = result.content,
                    modelLabel = "$tierName ($model)",
                    latencyMs = result.latencyMs
                )
            }
            errors.add("• $tierName ($model): ${result.error}")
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
        val systemPrompt = request.systemContext?.takeIf { it.isNotBlank() }
            ?: "You are EduSync AI (${request.stage} - ${request.feature.label}) assisting a ${request.role.name} user. Be concise, accurate, and helpful."

        val errors = mutableListOf<String>()
        val freeApiUrl = "${AiConfig.freeApiBaseUrl.trimEnd('/')}/v1/chat/completions"

        val tiers = listOf(
            Triple("Tier 1 • ChatGPT Free", AiConfig.chatGptFreeUrl, Pair(AiConfig.MODEL_CHATGPT_FREE, "")),
            Triple("Tier 2A • Gemini 3.7 Flash", freeApiUrl, Pair(AiConfig.MODEL_GEMINI_NEXUS, AiConfig.freeApiKey)),
            Triple("Tier 2B • GPT-5.6 Luna B", freeApiUrl, Pair(AiConfig.MODEL_GPT_LUNA, AiConfig.freeApiKey)),
            Triple("Tier 3 • LLM7.io", AiConfig.llm7Url, Pair(AiConfig.MODEL_LLM7, AiConfig.llm7ApiKey)),
            Triple("Tier 4 • Kilo Code", AiConfig.kiloUrl, Pair(AiConfig.MODEL_KILO, ""))
        )

        for ((tierName, endpoint, modelAndKey) in tiers) {
            val (model, key) = modelAndKey
            val liveText = StringBuilder()
            var lastEmitMs = 0L
            val result = OpenAiHttpClient.postChatCompletionStream(
                endpoint = endpoint,
                model = model,
                systemPrompt = systemPrompt,
                userPrompt = request.prompt,
                bearerToken = key
            ) { delta ->
                liveText.append(delta)
                val now = System.currentTimeMillis()
                if (now - lastEmitMs >= 35L || liveText.length <= 8) {
                    lastEmitMs = now
                    kotlinx.coroutines.runBlocking {
                        withContext(Dispatchers.Main) {
                            onChunk(liveText.toString())
                        }
                    }
                }
            }
            AiConfig.recordAttempt(
                AiRouteAttempt(
                    tier = "$tierName (Stream)",
                    model = model,
                    endpoint = endpoint,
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
                    modelLabel = "$tierName ($model)",
                    latencyMs = result.latencyMs
                )
            }
            errors.add("• $tierName ($model): ${result.error}")
        }

        val totalMs = System.currentTimeMillis() - totalStart
        AiResponse(
            isConfigured = false,
            message = "All AI models failed:\n" + errors.joinToString("\n"),
            modelLabel = "All Providers Failed",
            latencyMs = totalMs
        )
    }

    override suspend fun executeCodeStub(language: String, sourceCode: String): CodeExecutionResult =
        withContext(Dispatchers.IO) {
            val response = generate(
                AiRequest(
                    stage = "Code Runner",
                    feature = com.edusync.core.model.AiFeature.CODE_REVIEW,
                    role = com.edusync.core.model.UserRole.STUDENT,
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
        val errors = mutableListOf<String>()

        // Tier 1: Direct Public Anonymous AI Horde (works even when laptop is OFF)
        val horde = OpenAiHttpClient.generateViaAiHorde(prompt)
        AiConfig.recordAttempt(
            AiRouteAttempt(
                tier = "Image • AI Horde (Public)",
                model = "stable-diffusion",
                endpoint = "https://aihorde.net/api/v2/generate/async",
                success = horde.success,
                detail = if (horde.success) "OK (${horde.latencyMs}ms)" else horde.error,
                latencyMs = horde.latencyMs
            )
        )
        if (horde.success) {
            return@withContext ImageGenerationResult(
                isConfigured = true,
                imageUrlOrData = horde.content,
                modelLabel = "AI Horde (Public Free)"
            )
        }
        errors.add("• AI Horde: ${horde.error}")

        // Tier 2: E:\free api (if local/deployed gateway is reachable)
        val freeImgUrl = "${AiConfig.freeApiBaseUrl.trimEnd('/')}/v1/images/generations"
        val primary = OpenAiHttpClient.postImageGeneration(
            endpoint = freeImgUrl,
            model = AiConfig.imageModel,
            prompt = prompt,
            bearerToken = AiConfig.freeApiKey,
            timeoutMs = 8000
        )
        if (primary.success) {
            return@withContext ImageGenerationResult(
                isConfigured = true,
                imageUrlOrData = primary.content,
                modelLabel = "E:\\free api (${AiConfig.imageModel})"
            )
        }
        errors.add("• E:\\free api (${AiConfig.imageModel}): ${primary.error}")

        ImageGenerationResult(
            isConfigured = false,
            errorMessage = "Image generation failed:\n" + errors.joinToString("\n")
        )
    }
}
