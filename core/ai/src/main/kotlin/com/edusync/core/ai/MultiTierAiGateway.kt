package com.edusync.core.ai

import com.edusync.core.model.AiRequest
import com.edusync.core.model.AiResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 4-Tier Public Zero-Laptop AI Routing Gateway:
 * 1. ChatGPT Free (https://chatgpt-proxy-chi-five.vercel.app/v1/chat/completions)
 * 2. Direct Gemini 3.7 Flash (https://gemini.google.com/_/BardChatUi/data/assistant.lamda.BardFrontendService/StreamGenerate)
 * 3. LLM7.io (https://api.llm7.io/v1/chat/completions)
 * 4. Kilo Code (https://api.kilo.ai/api/gateway/chat/completions -> kilo-auto/free)
 *
 * Image Generation:
 * 1. AI Horde Public Async (https://aihorde.net/api/v2/generate/async)
 */
class MultiTierAiGateway : AiGateway {

    override val isApiConfigured: Boolean = true

    override suspend fun generate(request: AiRequest): AiResponse = withContext(Dispatchers.IO) {
        val totalStart = System.currentTimeMillis()
        val systemPrompt = request.systemContext?.takeIf { it.isNotBlank() }
            ?: "You are EduSync AI (${request.stage} - ${request.feature.label}) assisting a ${request.role.name} user. Be concise, accurate, and helpful."

        val errors = mutableListOf<String>()

        // Tier 1: ChatGPT Free Proxy
        val t1 = OpenAiHttpClient.postChatCompletion(
            endpoint = AiConfig.chatGptFreeUrl,
            model = AiConfig.MODEL_CHATGPT_FREE,
            systemPrompt = systemPrompt,
            userPrompt = request.prompt
        )
        AiConfig.recordAttempt(
            AiRouteAttempt("Tier 1 • ChatGPT Free", AiConfig.MODEL_CHATGPT_FREE, AiConfig.chatGptFreeUrl, t1.success, if (t1.success) "OK (${t1.latencyMs}ms)" else t1.error, t1.latencyMs)
        )
        if (t1.success) {
            return@withContext AiResponse(true, t1.content, "Tier 1 • ChatGPT Free (${AiConfig.MODEL_CHATGPT_FREE})", t1.latencyMs)
        }
        errors.add("• Tier 1 • ChatGPT Free: ${t1.error}")

        // Tier 2: Direct Gemini 3.7 Flash (Zero-Auth, works without laptop)
        val t2 = GeminiNoAuthClient.generate(systemPrompt, request.prompt)
        AiConfig.recordAttempt(
            AiRouteAttempt("Tier 2 • Gemini 3.7 Flash", AiConfig.MODEL_GEMINI_NEXUS, AiConfig.geminiDirectUrl, t2.success, if (t2.success) "OK (${t2.latencyMs}ms)" else t2.error, t2.latencyMs)
        )
        if (t2.success) {
            return@withContext AiResponse(true, t2.content, "Tier 2 • Gemini 3.7 Flash (Direct)", t2.latencyMs)
        }
        errors.add("• Tier 2 • Gemini 3.7 Flash: ${t2.error}")

        val fallbacks = listOf(
            Triple("Tier 3 • LLM7.io", AiConfig.llm7Url, Pair(AiConfig.MODEL_LLM7, AiConfig.llm7ApiKey)),
            Triple("Tier 4 • Kilo Code", AiConfig.kiloUrl, Pair(AiConfig.MODEL_KILO, ""))
        )

        for ((tierName, endpoint, modelAndKey) in fallbacks) {
            val (model, key) = modelAndKey
            val result = OpenAiHttpClient.postChatCompletion(
                endpoint = endpoint,
                model = model,
                systemPrompt = systemPrompt,
                userPrompt = request.prompt,
                bearerToken = key
            )
            AiConfig.recordAttempt(
                AiRouteAttempt(tierName, model, endpoint, result.success, if (result.success) "OK (${result.latencyMs}ms)" else result.error, result.latencyMs)
            )
            if (result.success) {
                return@withContext AiResponse(true, result.content, "$tierName ($model)", result.latencyMs)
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

        // Tier 1: ChatGPT Free Proxy (Stream)
        val t1 = streamWithUiRelay(onChunk) { emit ->
            val liveT1 = StringBuilder()
            var lastEmitT1 = 0L
            OpenAiHttpClient.postChatCompletionStream(
                endpoint = AiConfig.chatGptFreeUrl,
                model = AiConfig.MODEL_CHATGPT_FREE,
                systemPrompt = systemPrompt,
                userPrompt = request.prompt
            ) { delta ->
                liveT1.append(delta)
                val now = System.currentTimeMillis()
                if (now - lastEmitT1 >= 35L || liveT1.length <= 8) {
                    lastEmitT1 = now
                    emit(liveT1.toString())
                }
            }
        }
        AiConfig.recordAttempt(
            AiRouteAttempt("Tier 1 • ChatGPT Free (Stream)", AiConfig.MODEL_CHATGPT_FREE, AiConfig.chatGptFreeUrl, t1.success, if (t1.success) "OK (${t1.latencyMs}ms)" else t1.error, t1.latencyMs)
        )
        if (t1.success) {
            withContext(Dispatchers.Main) { onChunk(t1.content) }
            return@withContext AiResponse(true, t1.content, "Tier 1 • ChatGPT Free (${AiConfig.MODEL_CHATGPT_FREE})", t1.latencyMs)
        }
        errors.add("• Tier 1 • ChatGPT Free: ${t1.error}")

        // Tier 2: Direct Gemini 3.7 Flash (Stream)
        val t2 = streamWithUiRelay(onChunk) { emit ->
            var lastEmitT2 = 0L
            GeminiNoAuthClient.generate(systemPrompt, request.prompt) { snapshot ->
                val now = System.currentTimeMillis()
                if (now - lastEmitT2 >= 35L || snapshot.length <= 12) {
                    lastEmitT2 = now
                    emit(snapshot)
                }
            }
        }
        AiConfig.recordAttempt(
            AiRouteAttempt("Tier 2 • Gemini 3.7 Flash (Stream)", AiConfig.MODEL_GEMINI_NEXUS, AiConfig.geminiDirectUrl, t2.success, if (t2.success) "OK (${t2.latencyMs}ms)" else t2.error, t2.latencyMs)
        )
        if (t2.success) {
            withContext(Dispatchers.Main) { onChunk(t2.content) }
            return@withContext AiResponse(true, t2.content, "Tier 2 • Gemini 3.7 Flash (Direct)", t2.latencyMs)
        }
        errors.add("• Tier 2 • Gemini 3.7 Flash: ${t2.error}")

        val fallbacks = listOf(
            Triple("Tier 3 • LLM7.io", AiConfig.llm7Url, Pair(AiConfig.MODEL_LLM7, AiConfig.llm7ApiKey)),
            Triple("Tier 4 • Kilo Code", AiConfig.kiloUrl, Pair(AiConfig.MODEL_KILO, ""))
        )

        for ((tierName, endpoint, modelAndKey) in fallbacks) {
            val (model, key) = modelAndKey
            val result = streamWithUiRelay(onChunk) { emit ->
                val liveText = StringBuilder()
                var lastEmitMs = 0L
                OpenAiHttpClient.postChatCompletionStream(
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
                        emit(liveText.toString())
                    }
                }
            }
            AiConfig.recordAttempt(
                AiRouteAttempt("$tierName (Stream)", model, endpoint, result.success, if (result.success) "OK (${result.latencyMs}ms)" else result.error, result.latencyMs)
            )
            if (result.success) {
                withContext(Dispatchers.Main) { onChunk(result.content) }
                return@withContext AiResponse(true, result.content, "$tierName ($model)", result.latencyMs)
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

        ImageGenerationResult(
            isConfigured = false,
            errorMessage = "Image generation failed:\n" + errors.joinToString("\n")
        )
    }
}
