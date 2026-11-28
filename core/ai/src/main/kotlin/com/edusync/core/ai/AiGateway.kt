package com.edusync.core.ai

import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.AiResponse

/**
 * Unified AI Gateway for EduSync.
 * Until Phase 6 wires E:\free api, all AI calls safely return "Waiting for API config".
 */
interface AiGateway {
    val isApiConfigured: Boolean
    suspend fun generate(request: AiRequest): AiResponse
    suspend fun generateStream(request: AiRequest, onChunk: suspend (String) -> Unit): AiResponse {
        val res = generate(request)
        if (res.isConfigured && res.message.isNotBlank()) onChunk(res.message)
        return res
    }
    suspend fun executeCodeStub(language: String, sourceCode: String): CodeExecutionResult
    suspend fun generateImage(prompt: String): ImageGenerationResult
}

data class ImageGenerationResult(
    val isConfigured: Boolean,
    val imageUrlOrData: String = "",
    val modelLabel: String = "",
    val errorMessage: String = ""
)

data class CodeExecutionResult(
    val isConfigured: Boolean,
    val statusText: String,
    val stdout: String = "",
    val stderr: String = ""
)

class WaitingForApiConfigAiGateway : AiGateway {
    override val isApiConfigured: Boolean = false

    override suspend fun generate(request: AiRequest): AiResponse {
        return AiResponse(
            isConfigured = false,
            message = WAITING_MESSAGE,
            modelLabel = "Pending (${request.feature.label})",
            latencyMs = 0L
        )
    }

    override suspend fun executeCodeStub(language: String, sourceCode: String): CodeExecutionResult {
        return CodeExecutionResult(
            isConfigured = false,
            statusText = WAITING_MESSAGE
        )
    }

    override suspend fun generateImage(prompt: String): ImageGenerationResult {
        return ImageGenerationResult(
            isConfigured = false,
            errorMessage = WAITING_MESSAGE
        )
    }

    companion object {
        const val WAITING_MESSAGE = "Waiting for API config"
    }
}

object AiServiceLocator {
    @Volatile
    var gateway: AiGateway = WaitingForApiConfigAiGateway()
}
